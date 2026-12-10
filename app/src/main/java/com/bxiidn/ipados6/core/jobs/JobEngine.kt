package com.bxiidn.ipados6.core.jobs

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.PowerManager
import android.os.StatFs
import com.bxiidn.ipados6.core.Paths
import com.bxiidn.ipados6.core.SettingsStore
import com.bxiidn.ipados6.core.catalog.CatalogRepository
import com.bxiidn.ipados6.core.catalog.Firmware
import com.bxiidn.ipados6.core.ipsw.BuildManifest
import com.bxiidn.ipados6.core.ipsw.HostedSelection
import com.bxiidn.ipados6.core.system.InstalledMember
import com.bxiidn.ipados6.core.system.InstalledSystem
import com.bxiidn.ipados6.core.system.SystemConfig
import com.bxiidn.ipados6.core.system.SystemStore
import com.bxiidn.ipados6.core.zip.FileSource
import com.bxiidn.ipados6.core.zip.HttpRangeSource
import com.bxiidn.ipados6.core.zip.MemberExtractor
import com.bxiidn.ipados6.core.zip.RandomSource
import com.bxiidn.ipados6.core.zip.UriSource
import com.bxiidn.ipados6.core.zip.ZipDirectory
import com.bxiidn.ipados6.core.zip.toHex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Runs downloads and installs one at a time per job, with pause, resume and cancel that keep partial work. */
class JobEngine(
    private val context: Context,
    private val store: JobStore,
    private val paths: Paths,
    private val systems: SystemStore,
    private val catalog: CatalogRepository,
    private val settings: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stopRequests = ConcurrentHashMap<String, JobState>()
    private val running = ConcurrentHashMap.newKeySet<String>()

    val jobs get() = store.jobs

    private class StopException(val to: JobState, msg: String) : IOException(msg)

    // ---- queueing ---------------------------------------------------------------------------------------------

    fun enqueueDownload(fw: Firmware): Job {
        require(fw.isAppleHost) { "Hanya server Apple yang diterima." }
        store.jobs.value.firstOrNull { it.kind == JobKind.DOWNLOAD && it.source == fw.url && !it.state.finished }?.let { return it }
        val job = Job(
            id = UUID.randomUUID().toString(), kind = JobKind.DOWNLOAD,
            title = "iPadOS ${fw.version} (${fw.build}) · ${fw.identifier}", firmware = fw,
            source = fw.url, target = File(paths.downloads, fw.fileName).absolutePath, total = fw.bytes,
        )
        store.put(job)
        start(job.id)
        return job
    }

    /** Takes only the needed members from Apple's server with HTTP Range: no full IPSW on the device. */
    fun enqueueInstallRemote(fw: Firmware): Job {
        require(fw.isAppleHost) { "Hanya server Apple yang diterima." }
        return enqueueInstall(fw.url, fw, "iPadOS ${fw.version} (${fw.build})", systemId(fw.version, fw.build))
    }

    /** From a downloaded IPSW (downloads/) or one picked in the file picker (content:// URI). */
    fun enqueueInstallLocal(source: String, fw: Firmware?, label: String): Job =
        enqueueInstall(source, fw, label, fw?.let { systemId(it.version, it.build) } ?: "pending-${UUID.randomUUID().toString().take(8)}")

    private fun enqueueInstall(source: String, fw: Firmware?, title: String, systemId: String): Job {
        store.jobs.value.firstOrNull { it.kind == JobKind.INSTALL && it.source == source && !it.state.finished }?.let { return it }
        val job = Job(UUID.randomUUID().toString(), JobKind.INSTALL, "Instal $title", fw, source, systemId)
        store.put(job)
        start(job.id)
        return job
    }

    fun systemId(version: String, build: String) = "ipados-$version-$build"

    // ---- control ----------------------------------------------------------------------------------------------

    fun start(id: String) {
        val job = store.get(id) ?: return
        if (job.state.finished && job.state != JobState.FAILED) return
        if (!running.add(id)) return
        stopRequests.remove(id)
        store.update(id) { it.copy(state = JobState.RUNNING, message = "", bytesPerSecond = 0) }
        WorkService.ensureRunning(context)
        scope.launch {
            try {
                when (job.kind) {
                    JobKind.DOWNLOAD -> runDownload(id)
                    JobKind.INSTALL -> runInstall(id)
                }
            } catch (e: StopException) {
                store.update(id) { it.copy(state = e.to, message = e.message ?: "", bytesPerSecond = 0) }
                if (e.to == JobState.CANCELED) cleanup(store.get(id))
            } catch (e: MemberExtractor.Stopped) {
                val to = stopRequests[id] ?: JobState.PAUSED
                store.update(id) { it.copy(state = to, message = if (to == JobState.PAUSED) "Dijeda" else "Dibatalkan", bytesPerSecond = 0) }
                if (to == JobState.CANCELED) cleanup(store.get(id))
            } catch (e: Throwable) {
                store.update(id) { it.copy(state = JobState.FAILED, message = e.message ?: e.javaClass.simpleName, bytesPerSecond = 0) }
            } finally {
                running.remove(id)
                stopRequests.remove(id)
            }
        }
    }

    fun pause(id: String) {
        if (id in running) stopRequests[id] = JobState.PAUSED
        else store.update(id) { if (it.state == JobState.QUEUED) it.copy(state = JobState.PAUSED) else it }
    }

    fun cancel(id: String) {
        if (id in running) stopRequests[id] = JobState.CANCELED
        else {
            store.update(id) { it.copy(state = JobState.CANCELED, message = "Dibatalkan") }
            cleanup(store.get(id))
        }
    }

    fun remove(id: String) {
        val j = store.get(id) ?: return
        if (id in running) return
        if (!j.state.finished || j.state == JobState.CANCELED) cleanup(j)
        store.remove(id)
    }

    fun anyRunning(): Boolean = running.isNotEmpty()

    private fun cleanup(job: Job?) {
        job ?: return
        if (job.kind == JobKind.DOWNLOAD) File(job.target + ".part").delete()
        if (job.kind == JobKind.INSTALL && systems.get(job.target) == null) systems.dir(job.target).deleteRecursively()
    }

    private fun checkStop(id: String) {
        stopRequests[id]?.let { throw StopException(it, if (it == JobState.PAUSED) "Dijeda" else "Dibatalkan") }
    }

    /** Download policy: Wi-Fi only (setting) and a pause while Android reports the device as severely hot. */
    private fun checkConditions(remote: Boolean) {
        val s = settings.state.value
        if (remote && s.wifiOnly) {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
            if (!unmetered) throw StopException(JobState.PAUSED, "Menunggu Wi-Fi (setelan: unduh hanya lewat Wi-Fi)")
        }
        if (s.pauseWhenHot) {
            val pm = context.getSystemService(PowerManager::class.java)
            if (pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE)
                throw StopException(JobState.PAUSED, "Dijeda: Android melaporkan suhu tinggi")
        }
    }

    // ---- download ---------------------------------------------------------------------------------------------

    private fun runDownload(id: String) {
        val job = store.get(id)!!
        val fw = job.firmware ?: throw IOException("Data firmware hilang")
        val dest = File(job.target)
        val part = File(job.target + ".part")
        if (!(dest.exists() && dest.length() == fw.bytes)) {
            checkConditions(true)
            val needed = fw.bytes - (if (part.exists()) part.length() else 0L)
            ensureSpace(paths.downloads, needed + (256L shl 20))
            var have = if (part.exists()) part.length() else 0L
            val c = URL(fw.url).openConnection() as HttpURLConnection
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", CatalogRepository.USER_AGENT)
            c.setRequestProperty("Accept-Encoding", "identity")
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            try {
                val code = c.responseCode
                when {
                    code == 416 && have == fw.bytes -> Unit
                    code == 206 -> Unit
                    code == 200 -> have = 0
                    else -> throw IOException("Server Apple menjawab HTTP $code")
                }
                if (code != 416) {
                    val total = if (code == 206) have + c.contentLengthLong else c.contentLengthLong.takeIf { it > 0 } ?: fw.bytes
                    store.update(id) { it.copy(total = total, done = have) }
                    c.inputStream.use { ins ->
                        FileOutputStream(part, have > 0).use { out ->
                            val buf = ByteArray(1 shl 20)
                            var done = have
                            var lastT = System.nanoTime()
                            var lastB = done
                            var lastCheck = lastT
                            while (true) {
                                val r = ins.read(buf)
                                if (r < 0) break
                                out.write(buf, 0, r)
                                done += r
                                val now = System.nanoTime()
                                if (now - lastT > 500_000_000L) {
                                    val bps = ((done - lastB) * 1_000_000_000L / (now - lastT))
                                    lastT = now; lastB = done
                                    store.update(id, persist = false) { it.copy(done = done, bytesPerSecond = bps) }
                                    checkStop(id)
                                    if (now - lastCheck > 5_000_000_000L) { lastCheck = now; checkConditions(true) }
                                }
                            }
                            out.fd.sync()
                            store.update(id) { it.copy(done = done) }
                        }
                    }
                }
            } finally {
                c.disconnect()
            }
            if (part.length() != fw.bytes && fw.bytes > 0) throw IOException("Unduhan terputus: ${part.length()} dari ${fw.bytes} byte")
            if (!part.renameTo(dest)) throw IOException("Tidak bisa menyimpan ${dest.name}")
        }
        // Integrity: SHA-256 when the index has it, otherwise SHA-1 (both as published for Apple's file).
        val (algo, want) = when {
            fw.sha256 != null -> "SHA-256" to fw.sha256
            fw.sha1 != null -> "SHA-1" to fw.sha1
            else -> null to null
        }
        if (algo == null || want == null) {
            store.update(id) { it.copy(state = JobState.DONE, done = dest.length(), message = "Selesai. Indeks tidak menyediakan hash untuk diverifikasi.") }
            return
        }
        store.update(id) { it.copy(state = JobState.VERIFYING, done = 0, total = dest.length(), message = "Memverifikasi $algo", bytesPerSecond = 0) }
        val md = MessageDigest.getInstance(algo)
        dest.inputStream().use { ins ->
            val buf = ByteArray(1 shl 20)
            var done = 0L
            var last = 0L
            while (true) {
                val r = ins.read(buf)
                if (r < 0) break
                md.update(buf, 0, r)
                done += r
                if (done - last > (64L shl 20)) {
                    last = done
                    store.update(id, persist = false) { it.copy(done = done) }
                    checkStop(id)
                }
            }
        }
        val got = md.digest().toHex()
        if (!got.equals(want, ignoreCase = true)) {
            dest.delete()
            throw IOException("$algo tidak cocok. File dihapus; unduh ulang.")
        }
        store.update(id) { it.copy(state = JobState.DONE, done = dest.length(), total = dest.length(), message = "$algo cocok dengan indeks") }
    }

    // ---- install ----------------------------------------------------------------------------------------------

    private fun openSource(src: String): RandomSource = when {
        src.startsWith("https://") -> HttpRangeSource(src, CatalogRepository.USER_AGENT)
        src.startsWith("content://") -> UriSource(context.contentResolver, Uri.parse(src))
        else -> FileSource(File(src))
    }

    private fun runInstall(id: String) {
        val job0 = store.get(id)!!
        checkConditions(job0.isRemote)
        store.update(id) { it.copy(message = "Membaca direktori IPSW") }
        openSource(job0.source).use { source ->
            val zip = ZipDirectory.read(source)
            val bmMember = zip["BuildManifest.plist"] ?: throw IOException("BuildManifest.plist tidak ada: ini bukan IPSW.")
            val bmBytes = zip.openMember(bmMember).use { it.readBytes() }
            val bm = BuildManifest.parse(bmBytes.inputStream())
            if (bm.supportedProductTypes.isEmpty() || bm.supportedProductTypes.any { !it.startsWith("iPad") })
                throw IOException("IPSW ini bukan iPadOS (${bm.supportedProductTypes.joinToString()}). Hanya firmware iPad yang diterima.")
            val major = bm.productVersion.substringBefore('.').toIntOrNull() ?: 0
            val profile = catalog.profile(major)
            val identity = bm.eraseIdentity(profile.board) ?: throw IOException("Tidak ada build identity Erase di BuildManifest.")
            val picks = HostedSelection.pick(identity)
            val members = picks.map { p -> p to (zip[p.component.path] ?: throw IOException("Anggota ${p.component.path} tidak ada di IPSW.")) }

            // A local IPSW chosen without catalog data gets its id from its own manifest.
            var sysId = job0.target
            if (sysId.startsWith("pending-")) {
                sysId = systemId(bm.productVersion, bm.productBuildVersion)
                store.update(id) { it.copy(target = sysId, title = "Instal iPadOS ${bm.productVersion} (${bm.productBuildVersion})") }
            }
            val dir = systems.dir(sysId)
            val fwDir = File(dir, "firmware").apply { mkdirs() }
            File(fwDir, "BuildManifest.plist").writeBytes(bmBytes)
            zip["Restore.plist"]?.let { m -> zip.openMember(m).use { ins -> File(fwDir, "Restore.plist").outputStream().use { ins.copyTo(it) } } }

            val progressFile = File(dir, "install-progress.json")
            val completed = runCatching { JSONObject(progressFile.readText()) }.getOrDefault(JSONObject())
            val total = members.sumOf { it.second.size }
            val already = members.filter { completed.has(it.first.role) }.sumOf { it.second.size }
            ensureSpace(paths.systems, total - already + (512L shl 20))
            store.update(id) { it.copy(total = total, done = already) }

            var base = already
            val results = ArrayList<InstalledMember>()
            for ((pick, m) in members) {
                if (completed.has(pick.role)) {
                    results += InstalledMember.fromJson(completed.getJSONObject(pick.role))
                    continue
                }
                checkStop(id)
                val out = File(fwDir, "${pick.role}/${m.name.substringAfterLast('/')}")
                val aea = m.name.endsWith(".aea")
                val algo = if (aea) null else pick.component.digestAlgorithm
                store.update(id) { it.copy(message = "Mengambil ${m.name.substringAfterLast('/')}") }
                var lastT = System.nanoTime()
                var lastB = base
                val r = MemberExtractor.extract(zip, m, out, listOfNotNull(algo)) { done, _ ->
                    val now = System.nanoTime()
                    val abs = base + done
                    if (now - lastT > 500_000_000L) {
                        val bps = (abs - lastB) * 1_000_000_000L / (now - lastT)
                        lastT = now; lastB = abs
                        store.update(id, persist = false) { it.copy(done = abs, bytesPerSecond = bps) }
                    }
                    stopRequests[id] == null
                }
                if (!r.crcOk) {
                    out.delete()
                    throw IOException("CRC-32 ${m.name} tidak cocok: data rusak saat diambil. Coba lagi.")
                }
                val digest = when {
                    aea -> "aea"
                    algo == null -> "none"
                    r.digests[algo].equals(pick.component.digestHex, true) -> "match"
                    else -> "mismatch"
                }
                val rec = InstalledMember(pick.role, m.name, out.relativeTo(dir).path, m.size, true, digest)
                results += rec
                completed.put(pick.role, rec.toJson())
                progressFile.writeText(completed.toString())
                base += m.size
                store.update(id) { it.copy(done = base) }
            }

            val old = systems.get(sysId)
            val sys = InstalledSystem(
                id = sysId, major = major, version = bm.productVersion, build = bm.productBuildVersion,
                identifier = job0.firmware?.identifier ?: bm.supportedProductTypes.first(),
                board = identity.deviceClass, source = if (job0.isRemote) "apple" else "local",
                installedAt = System.currentTimeMillis(), members = results,
                config = old?.config ?: SystemConfig(ramMb = 0, dataDiskGb = profile.dataDiskGb),
                runtimeVersion = RUNTIME_LAYOUT_VERSION,
            )
            systems.save(sys)
            systems.ensureDisk(sysId)
            progressFile.delete()
            val matched = results.count { it.digest == "match" }
            val compared = results.count { it.digest == "match" || it.digest == "mismatch" }
            val enc = results.count { it.digest == "aea" }
            store.update(id) {
                it.copy(
                    state = JobState.DONE, done = total,
                    message = "${results.size} komponen, CRC-32 cocok semua; digest Apple cocok $matched/$compared" +
                        (if (enc > 0) "; $enc terenkripsi AEA" else ""),
                )
            }
        }
    }

    private fun ensureSpace(dir: File, bytes: Long) {
        val free = StatFs(dir.absolutePath).availableBytes
        if (free < bytes) {
            throw StopException(JobState.PAUSED, "Ruang kurang: perlu ${gb(bytes)}, tersedia ${gb(free)}")
        }
    }

    private fun gb(b: Long) = String.format(java.util.Locale.US, "%.1f GB", b / 1e9)

    companion object {
        /** Bumped when the on-disk layout of an installed system changes; data disks are never touched by it. */
        const val RUNTIME_LAYOUT_VERSION = 1
    }
}
