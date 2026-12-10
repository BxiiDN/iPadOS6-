package com.bxiidn.ipados6.core.engine

import android.content.Context
import com.bxiidn.ipados6.core.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** The engine as built into this APK (assets/engine/engine.json, written by engine/build.sh in CI). */
data class EngineInfo(
    val bundled: Boolean,
    val oneios: String?,
    val virgl: String?,
    val drm2kgsl: Boolean,
    val ndk: String?,
    val builtAt: String?,
    val xnuhostSha: String?,
    val xnuhostBytes: Long,
)

/** The outcome of one engine program run. */
data class EngineRun(
    val kind: String,
    val args: List<String>,
    val startedAt: Long,
    val millis: Long,
    val exitCode: Int?,
    val timedOut: Boolean,
    val status: Status,
    val summary: String,
    val logFile: File,
) {
    /** Exit codes above 128 are deaths by signal: 159 is SIGSYS, Android's seccomp filter refusing a system call. */
    val signal: Int? get() = exitCode?.takeIf { it > 128 }?.minus(128)

    fun toJson(): JSONObject = JSONObject().put("kind", kind).put("args", args.joinToString(" ")).put("startedAt", startedAt)
        .put("millis", millis).put("exitCode", exitCode).put("signal", signal).put("timedOut", timedOut)
        .put("status", status.name).put("summary", summary).put("log", logFile.name)

    companion object {
        fun fromJson(o: JSONObject, dir: File) = EngineRun(
            kind = o.getString("kind"), args = o.optString("args").split(' ').filter { it.isNotEmpty() },
            startedAt = o.optLong("startedAt"), millis = o.optLong("millis"),
            exitCode = if (o.isNull("exitCode")) null else o.optInt("exitCode"), timedOut = o.optBoolean("timedOut"),
            status = Status.parse(o.optString("status")), summary = o.optString("summary"), logFile = File(dir, o.optString("log")),
        )
    }
}

/** The live log of the engine: the last lines of whatever runs now (and of the last run), for the boot console. */
class LiveLog(private val capacity: Int = 4000) {
    private val lines = ArrayDeque<String>()
    private val flow = MutableStateFlow<List<String>>(emptyList())
    val state: StateFlow<List<String>> = flow
    private var lastPublish = 0L

    @Synchronized
    fun clear() {
        lines.clear()
        flow.value = emptyList()
    }

    @Synchronized
    fun add(line: String) {
        lines.addLast(line)
        while (lines.size > capacity) lines.removeFirst()
        val now = System.nanoTime()
        if (now - lastPublish > 100_000_000L) {
            lastPublish = now
            flow.value = lines.toList()
        }
    }

    @Synchronized
    fun flush() { flow.value = lines.toList() }
}

/**
 * Runs the engine's programs, which the APK carries as native libraries (the only directory an app may execute from):
 * libxnuhost.so (OneiOS's xnuhost) and libgpuctl.so (its GPU check). Each run streams into [live], is written to a log
 * file, is classified, and a crash or kernel panic is kept by [CrashStore].
 */
class Engine(private val context: Context, private val crashes: CrashStore) {
    private val libDir = File(context.applicationInfo.nativeLibraryDir)
    val xnuhost = File(libDir, "libxnuhost.so")
    val gpuctl = File(libDir, "libgpuctl.so")
    /** OneiOS's oneios-tool for Android: AEA decryption, and later the image set and the prelink, on the tablet. */
    val oneiosTool = File(libDir, "liboneiostool.so")
    private val work = File(context.filesDir, "engine").apply { mkdirs() }
    private val logs = File(work, "logs").apply { mkdirs() }
    private val resultsFile = File(work, "results.json")

    val live = LiveLog()
    private val runningFlow = MutableStateFlow<String?>(null)
    val running: StateFlow<String?> = runningFlow
    private val resultsFlow = MutableStateFlow(loadResults())
    /** The last result of each kind of run ("selftest", "boot-test", "gpu", "host-info", "session"). */
    val results: StateFlow<Map<String, EngineRun>> = resultsFlow
    @Volatile private var current: Process? = null

    val info: EngineInfo by lazy {
        val o = runCatching { JSONObject(context.assets.open("engine/engine.json").bufferedReader().use { it.readText() }) }.getOrNull()
        val f = o?.optJSONObject("files")?.optJSONObject("libxnuhost.so")
        EngineInfo(
            bundled = xnuhost.exists(),
            oneios = o?.optString("oneios"), virgl = o?.optString("virglrenderer"), drm2kgsl = o?.optBoolean("drm2kgsl") == true,
            ndk = o?.optString("ndk"), builtAt = o?.optString("builtAt"), xnuhostSha = f?.optString("sha256"),
            xnuhostBytes = f?.optLong("bytes") ?: 0,
        )
    }

    /** SHA-256 of the extracted engine against the one CI recorded: a mismatch means a broken install. */
    fun verifyEngine(): Boolean? {
        if (!xnuhost.exists()) return null
        val want = info.xnuhostSha ?: return null
        val md = MessageDigest.getInstance("SHA-256")
        xnuhost.inputStream().use { ins ->
            val b = ByteArray(1 shl 20)
            while (true) { val r = ins.read(b); if (r < 0) break; md.update(b, 0, r) }
        }
        return md.digest().joinToString("") { "%02x".format(it) } == want
    }

    fun stop() {
        current?.destroy()
    }

    // ---- the runs ------------------------------------------------------------------------------------------------

    /** xnuhost --selftest: the trap layer, PAC and memory checks of this host, without a kernel. */
    suspend fun selfTest(): EngineRun = run("selftest", xnuhost, listOf("--selftest"), 90) { lines, code ->
        val fails = lines.filter { it.contains("FAIL", true) }
        when {
            code == 0 && fails.isEmpty() -> Status.VERIFIED to (lines.lastOrNull { it.isNotBlank() } ?: "selesai")
            code == 0 -> Status.PARTIAL to fails.first()
            else -> Status.FAILED to (fails.firstOrNull() ?: describeExit(code))
        }
    }

    /** One oneios-tool step (decode, prelink...): VERIFIED when it exits 0. */
    suspend fun tool(kind: String, args: List<String>, timeoutSec: Long, env: Map<String, String> = emptyMap()): EngineRun =
        run(kind, oneiosTool, args, timeoutSec, withContext(Dispatchers.IO) { NetEnv.of(context) } + env) { lines, code ->
        if (code == 0) Status.VERIFIED to (lines.lastOrNull { it.isNotBlank() } ?: "selesai")
        else Status.FAILED to (lines.lastOrNull { it.contains("FAIL") || it.contains("error", true) } ?: lines.lastOrNull { it.isNotBlank() } ?: describeExit(code))
    }

    /** oneios-tool starts in the app sandbox and knows its AEA, image and prelink commands. */
    suspend fun toolCheck(): EngineRun = run("tool", oneiosTool, listOf("--help"), 30) { lines, code ->
        val needs = listOf("image", "prelink")
        val missing = needs.filter { n -> lines.none { it.trimStart().startsWith(n) } }
        when {
            code == 0 && missing.isEmpty() -> Status.VERIFIED to "oneios-tool berjalan; perintah image dan prelink tersedia"
            code == 0 -> Status.PARTIAL to "perintah tidak ada: ${missing.joinToString()}"
            else -> Status.FAILED to describeExit(code)
        }
    }

    /** xnuhost --host-info: this device's row of the engine's host table. */
    suspend fun hostInfo(): EngineRun = run("host-info", xnuhost, listOf("--host-info", "--host-device", "auto"), 30) { lines, code ->
        if (code == 0) Status.VERIFIED to (lines.lastOrNull { it.isNotBlank() } ?: "") else Status.FAILED to describeExit(code)
    }

    /**
     * Boots xnuhost's test kernel: the engine's machine (vCPUs, traps, the host-call ABI, memory, tasks) running on this
     * kernel inside the app's sandbox. The same boot CI runs on an arm64 Linux runner; "TESTKERNEL: all passed" or not.
     */
    suspend fun bootTest(): EngineRun {
        val image = stageTestImage()
        val data = File(work, "testdata").apply { deleteRecursively(); mkdirs() }
        val args = listOf(
            "--mode", "bench", "--image", image.absolutePath, "--data", data.absolutePath, "--display", "none",
            "--no-input", "--width", "64", "--height", "64", "--cpus", "3", "--ram", "256M", "--set", "ram-giveback=1",
        )
        return run("boot-test", xnuhost, args, 120) { lines, code ->
            val passed = lines.any { it.contains("TESTKERNEL: all passed") }
            val fail = lines.firstOrNull { it.contains("TESTKERNEL: FAIL") || it.contains("xnuhost !!") }
            when {
                passed -> Status.VERIFIED to "TESTKERNEL: all passed"
                fail != null -> Status.FAILED to fail
                else -> Status.FAILED to describeExit(code)
            }
        }
    }

    /** gpuctl: KGSL through drm2kgsl on this device (nodes, routes, probe, a submit of CP_NOPs, large buffers). */
    suspend fun gpuCheck(): EngineRun = run("gpu", gpuctl, emptyList(), 120) { lines, code ->
        val last = lines.lastOrNull { it.isNotBlank() } ?: ""
        when {
            code == 0 && last.trim() == "ok" && lines.any { it.contains("KGSL SVM") && it.contains("renderer") } ->
                Status.VERIFIED to "gpuctl: ok lewat renderer KGSL SVM (perintah GPU dijalankan Adreno, fence selesai, ${lines.count { it.startsWith("submit:") && it.contains("GPU faults 0") }} submit tanpa GPU fault)"
            code == 0 && last.trim() == "ok" -> Status.VERIFIED to "gpuctl: ok (perintah GPU dijalankan Adreno, fence selesai)"
            code == 0 -> Status.PARTIAL to last
            else -> Status.FAILED to (lines.lastOrNull { it.contains("FAIL") } ?: last.ifEmpty { describeExit(code) })
        }
    }

    /**
     * Decrypts one AEA image of an installed IPSW with oneios-tool. The archive key comes from Apple's key service, the
     * address the archive itself names (com.apple.wkms.fcs-key-url), as Apple's own tools get it; it is kept only in
     * [keyCache]. Resumable: an interrupted run goes on from OUT.part.
     */
    suspend fun aeaDecrypt(input: File, output: File, keyCache: File, sha256: String? = null): EngineRun {
        keyCache.mkdirs()
        val args = buildList {
            addAll(listOf("image", "aea-decrypt", "--key-cache", keyCache.absolutePath, "--resume", "-j", "4"))
            if (sha256 != null) addAll(listOf("--sha256", sha256))
            add(input.absolutePath)
            add(output.absolutePath)
        }
        return run("aea", oneiosTool, args, 0) { lines, code ->
            if (code == 0 && output.isFile) Status.VERIFIED to "${output.name}: didekripsi (${output.length() / 1_048_576} MiB)"
            else Status.FAILED to (lines.lastOrNull { it.isNotBlank() } ?: describeExit(code))
        }
    }

    /**
     * A real session: xnuhost with an installed system's image set. Runs until it exits; [onLine] sees every line.
     * Crash recovery restarts it up to [maxRestarts] times after an abnormal end (each end is kept by CrashStore).
     */
    suspend fun session(args: List<String>, maxRestarts: Int, env: Map<String, String> = emptyMap(), onEnd: (EngineRun, Int) -> Unit): EngineRun {
        var attempt = 0
        while (true) {
            val r = run("session", xnuhost, args, 0, env) { lines, code ->
                when (code) {
                    0 -> Status.VERIFIED to "sesi berakhir normal"
                    else -> Status.FAILED to (lines.lastOrNull { it.contains("panic", true) || it.contains("xnuhost !!") } ?: describeExit(code))
                }
            }
            onEnd(r, attempt)
            if (r.status != Status.FAILED || attempt >= maxRestarts || r.exitCode == null || r.exitCode == 143) return r
            attempt++
            live.add("iPadOS6: pemulihan otomatis, start ulang ke-$attempt dari $maxRestarts")
            kotlinx.coroutines.delay(2000L * attempt)
        }
    }

    private suspend fun run(
        kind: String,
        exe: File,
        args: List<String>,
        timeoutSec: Long,
        env: Map<String, String> = emptyMap(),
        classify: (List<String>, Int?) -> Pair<Status, String>,
    ): EngineRun = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val logFile = File(logs, "$kind-$started.log")
        if (!exe.exists()) {
            logFile.writeText("${exe.name} tidak ada di APK ini.\n")
            return@withContext save(EngineRun(kind, args, started, 0, null, false, Status.FAILED, "${exe.name} tidak dibundel", logFile))
        }
        if (runningFlow.value != null) {
            return@withContext EngineRun(kind, args, started, 0, null, false, Status.UNTESTED, "Engine sedang menjalankan ${runningFlow.value}", logFile)
        }
        runningFlow.value = kind
        live.clear()
        val header = "\$ ${exe.name} ${args.joinToString(" ")}"
        live.add(header)
        val tail = ArrayDeque<String>()
        var code: Int? = null
        var timedOut = false
        try {
            val pb = ProcessBuilder(listOf(exe.absolutePath) + args)
                .directory(work)
                .redirectErrorStream(true)
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            pb.environment()["HOME"] = work.absolutePath
            pb.environment().putAll(env)
            val p = pb.start()
            current = p
            logFile.bufferedWriter().use { w ->
                w.write(header); w.newLine()
                val reader = Thread {
                    runCatching {
                        p.inputStream.bufferedReader().forEachLine { line ->
                            live.add(line)
                            synchronized(tail) { tail.addLast(line); while (tail.size > 20_000) tail.removeFirst() }
                            synchronized(w) { w.write(line); w.newLine() }
                        }
                    }
                }.apply { name = "engine-log"; start() }
                if (timeoutSec > 0) {
                    if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                        timedOut = true
                        p.destroy()
                        if (!p.waitFor(3, TimeUnit.SECONDS)) p.destroyForcibly()
                    }
                }
                code = p.waitFor()
                reader.join(3000)
                synchronized(w) { w.write("[iPadOS6] exit ${code}${if (timedOut) " (batas waktu)" else ""}"); w.newLine() }
            }
        } catch (e: Throwable) {
            live.add("iPadOS6: tidak bisa menjalankan ${exe.name}: ${e.message}")
            logFile.appendText("start failed: $e\n")
        } finally {
            current = null
            live.flush()
            runningFlow.value = null
        }
        val lines = synchronized(tail) { tail.toList() }
        var (status, summary) = classify(lines, code)
        if (timedOut) { status = Status.FAILED; summary = "Batas waktu ${timeoutSec} s terlampaui. $summary" }
        val run = EngineRun(kind, args, started, System.currentTimeMillis() - started, code, timedOut, status, summary, logFile)
        crashes.inspect(run, lines)
        save(run)
    }

    private fun save(r: EngineRun): EngineRun {
        val m = resultsFlow.value.toMutableMap()
        m[r.kind] = r
        resultsFlow.value = m
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v.toJson()) }
        runCatching { resultsFile.writeText(o.toString()) }
        // Keep the last 30 logs.
        logs.listFiles()?.sortedByDescending { it.lastModified() }?.drop(30)?.forEach { it.delete() }
        return r
    }

    private fun loadResults(): Map<String, EngineRun> = runCatching {
        val o = JSONObject(resultsFile.readText())
        o.keys().asSequence().associateWith { EngineRun.fromJson(o.getJSONObject(it), logs) }
    }.getOrDefault(emptyMap())

    /** The test kernel's image set from the APK's assets into files/engine/testimage (copied again after an update). */
    private fun stageTestImage(): File {
        val dir = File(work, "testimage").apply { mkdirs() }
        val stamp = File(dir, ".stamp")
        val want = (info.builtAt ?: "") + (info.xnuhostSha ?: "")
        if (stamp.exists() && stamp.readText() == want && File(dir, "kernel.kc").exists()) return dir
        for (name in listOf("kernel.kc", "os.img")) {
            context.assets.open("engine/testimage/$name").use { ins -> File(dir, name).outputStream().use { ins.copyTo(it) } }
        }
        stamp.writeText(want)
        return dir
    }

    companion object {
        fun describeExit(code: Int?): String = when {
            code == null -> "tidak berjalan"
            code == 0 -> "keluar normal"
            code == 159 -> "dihentikan SIGSYS: filter seccomp Android menolak sebuah system call"
            code == 139 -> "SIGSEGV (crash memori)"
            code == 132 -> "SIGILL: instruksi tidak didukung CPU ini"
            code == 134 -> "SIGABRT"
            code == 137 -> "SIGKILL (dihentikan Android, mungkin karena memori)"
            code == 143 -> "SIGTERM (dihentikan)"
            code > 128 -> "mati karena sinyal ${code - 128}"
            else -> "keluar dengan kode $code"
        }
    }
}
