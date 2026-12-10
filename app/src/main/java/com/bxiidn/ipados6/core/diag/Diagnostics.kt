package com.bxiidn.ipados6.core.diag

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.view.Display
import android.view.InputDevice
import com.bxiidn.ipados6.BuildConfig
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.engine.EngineInfo
import com.bxiidn.ipados6.core.engine.EngineRun
import com.bxiidn.ipados6.core.hw.HostReport
import com.bxiidn.ipados6.core.runtime.GateCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.sqrt

/**
 * One diagnostic row. [host] is what Android and the hardware do, measured now. [bridge] is whether iPadOS can use it
 * through the hosted runtime: UNTESTED until an engine runs, FAILED only when a measured blocker makes it impossible.
 */
data class DiagItem(
    val group: String,
    val id: String,
    val name: String,
    val host: Status,
    val bridge: Status,
    val detail: String,
)

data class DiagReport(
    val takenAt: Long,
    val device: Map<String, String>,
    val items: List<DiagItem>,
    val gate: List<GateCheck>,
    val raw: Map<String, String>,
    /** The last lines of each engine run's log, so an exported report carries what the engine printed on this tablet. */
    val engineLogs: Map<String, String> = emptyMap(),
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("app", "iPadOS6 ${BuildConfig.VERSION_NAME}")
        o.put("takenAt", iso(takenAt))
        o.put("device", JSONObject(device as Map<*, *>))
        o.put("items", JSONArray().also { a ->
            items.forEach {
                a.put(JSONObject().put("group", it.group).put("id", it.id).put("name", it.name)
                    .put("host", it.host.name).put("ipados", it.bridge.name).put("detail", it.detail))
            }
        })
        o.put("runtimeGate", JSONArray().also { a ->
            gate.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title).put("status", it.status.name).put("detail", it.detail)) }
        })
        o.put("rawProbes", JSONObject().also { r -> raw.forEach { (k, v) -> r.put(k, runCatching { JSONObject(v) }.getOrElse { v }) } })
        o.put("engineLogs", JSONObject(engineLogs as Map<*, *>))
        return o
    }

    fun toText(): String = buildString {
        appendLine("iPadOS6 ${BuildConfig.VERSION_NAME} — laporan diagnostik")
        appendLine("Waktu: ${iso(takenAt)}")
        device.forEach { (k, v) -> appendLine("$k: $v") }
        appendLine()
        appendLine("Status: VERIFIED = diukur berfungsi, PARTIAL = berfungsi dengan batasan, UNTESTED = belum diukur, FAILED = diukur dan gagal.")
        appendLine("Kolom host = Android/perangkat keras; kolom iPadOS = jembatan ke iPadOS.")
        items.groupBy { it.group }.forEach { (g, l) ->
            appendLine()
            appendLine("== $g ==")
            l.forEach { appendLine("[host ${it.host.name.padEnd(8)} | iPadOS ${it.bridge.name.padEnd(8)}] ${it.name}: ${it.detail}") }
        }
        appendLine()
        appendLine("== Kesiapan runtime ==")
        gate.forEach { appendLine("[${it.status.name.padEnd(8)}] ${it.title}: ${it.detail}") }
        engineLogs.forEach { (k, v) ->
            appendLine()
            appendLine("== Log engine: $k ==")
            appendLine(v)
        }
    }

    companion object {
        fun iso(t: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date(t))
    }
}

/** Runs every hardware test the app can do without ADB or a computer. Nothing here changes the system. */
class DiagnosticsRunner(private val context: Context, private val storageDir: File) {

    suspend fun run(
        host: HostReport,
        gate: List<GateCheck>,
        keyTest: KeyTestResult,
        engineRuns: Map<String, EngineRun> = emptyMap(),
        engineInfo: EngineInfo? = null,
    ): DiagReport = withContext(Dispatchers.IO) {
        val items = ArrayList<DiagItem>()
        val engineMissing = gate.firstOrNull { it.id == "engine" }?.blocks == true
        val noEngine = if (engineMissing) "Engine hosted belum dibundel; jembatan iPadOS belum bisa diuji." else "Butuh sesi iPadOS yang berjalan; belum ada boot iPadOS di tablet ini."

        fun add(group: String, id: String, name: String, host: Status, bridge: Status = Status.UNTESTED, detail: String) {
            items += DiagItem(group, id, name, host, bridge, detail)
        }

        // ---- Engine (xnuhost, run in the app's sandbox on this kernel) ----
        if (engineInfo != null) {
            add("Engine", "engine", "xnuhost di APK", if (engineInfo.bundled) Status.VERIFIED else Status.FAILED, Status.UNTESTED,
                if (engineInfo.bundled) "OneiOS ${engineInfo.oneios?.take(10)}, drm2kgsl ${if (engineInfo.drm2kgsl) "ada" else "tidak"}, NDK ${engineInfo.ndk}."
                else "Tidak dibundel.")
        }
        for ((kind, name) in listOf("selftest" to "xnuhost --selftest (trap, PAC, memori)", "boot-test" to "Boot test kernel XNU hosted", "gpu" to "gpuctl: KGSL lewat drm2kgsl", "tool" to "oneios-tool (AEA, image set, prelink)")) {
            val r = engineRuns[kind]
            if (r == null) add("Engine", kind, name, Status.UNTESTED, Status.UNTESTED, "Belum dijalankan.")
            else add("Engine", kind, name, r.status, Status.UNTESTED, "${r.summary} (${r.millis} ms, exit ${r.exitCode})")
        }

        // ---- CPU ----
        val cpu = host.cpu
        if (cpu == null) {
            add("CPU", "cpu", "Fitur CPU", Status.FAILED, Status.UNTESTED, "Probe native tidak termuat.")
        } else {
            add("CPU", "cpu-isa", "Arsitektur", Status.VERIFIED, if (cpu.hasPac) Status.UNTESTED else Status.PARTIAL,
                "${cpu.isa}; ${cpu.cores.size} core: ${cpu.cores.groupBy { it.label }.map { (k, v) -> "${v.size}× $k" }.joinToString()}. Fitur: ${cpu.features.sorted().joinToString(" ")}")
            val miss = cpu.missingForNativeEl0
            add("CPU", "cpu-el0", "Instruksi untuk kode iOS native", if (miss.isEmpty()) Status.VERIFIED else Status.PARTIAL,
                if (miss.isEmpty()) Status.UNTESTED else Status.FAILED,
                if (miss.isEmpty()) "LSE, RDM, dot product, FP16, RCpc, DC CVAP ada. $noEngine" else "Hilang: ${miss.joinToString()}")
        }
        add("CPU", "multicore", "Multicore", Status.VERIFIED, Status.UNTESTED, multicoreBench() + " $noEngine")

        // ---- Kernel ----
        host.kernel?.let { k ->
            val ok510 = k.atLeast(5, 10)
            add("Kernel", "kernel", "Kernel Linux", Status.VERIFIED, if (ok510 == true) Status.UNTESTED else Status.PARTIAL,
                "${k.release}. " + if (ok510 == true) "5.10 atau lebih baru." else "Lebih lama dari 5.10: KGSL lama menolak RAM guest berbasis memfd.")
            add("Kernel", "memfd", "memfd", if (k.memfd == "ok") Status.VERIFIED else Status.FAILED, Status.UNTESTED, "memfd_create: ${k.memfd}")
            add("Kernel", "udmabuf", "/dev/udmabuf", if (k.udmabuf == "ok") Status.VERIFIED else Status.PARTIAL, Status.UNTESTED,
                if (k.udmabuf == "ok") "Tersedia." else "Tidak tersedia (${k.udmabuf}); jalur GPU memakai salinan.")
            add("Kernel", "limits", "Batas proses dan mapping", Status.VERIFIED, Status.UNTESTED,
                "RLIMIT_NPROC ${k.nprocLimit ?: "?"}, vm.max_map_count ${k.maxMapCount.removePrefix("!")}")
        }

        // ---- Memory and storage ----
        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        add("Memori", "ram", "RAM", Status.VERIFIED, Status.UNTESTED,
            "Total ${mi.totalMem shr 20} MB, tersedia ${mi.availMem shr 20} MB, ambang low-memory ${mi.threshold shr 20} MB.")
        add("Penyimpanan", "storage", "Penyimpanan internal", Status.VERIFIED, Status.UNTESTED, storageBench())

        // ---- GPU ----
        val vk = host.vulkan
        if (vk == null || vk.devices.isEmpty()) {
            add("GPU", "vulkan", "Vulkan", Status.FAILED, Status.FAILED, vk?.error ?: "Probe Vulkan tidak berjalan.")
        } else {
            val d = vk.devices[0]
            add("GPU", "vulkan", "Vulkan", Status.VERIFIED, Status.UNTESTED,
                "${d.name}, Vulkan ${d.api}, ${d.extensionCount} ekstensi. Driver sistem (Qualcomm); Turnip belum dibundel.")
            val missing = d.keyExtensions.filterValues { !it }.keys
            add("GPU", "vulkan-ext", "Ekstensi untuk Metal→Vulkan", if (missing.isEmpty()) Status.VERIFIED else Status.PARTIAL, Status.UNTESTED,
                if (missing.isEmpty()) "Semua ekstensi kunci ada." else "Tidak ada: ${missing.joinToString()}")
        }
        val kg = host.kgsl
        when {
            kg == null -> add("GPU", "kgsl", "KGSL", Status.UNTESTED, Status.UNTESTED, "Probe tidak berjalan.")
            !kg.open -> add("GPU", "kgsl", "KGSL (/dev/kgsl-3d0)", Status.FAILED, Status.FAILED, "Tidak bisa dibuka: ${kg.error}")
            else -> {
                add("GPU", "kgsl", "KGSL (/dev/kgsl-3d0)", Status.VERIFIED, Status.UNTESTED,
                    "${kg.adrenoName ?: "GPU"} chip ${kg.chipId}, GMEM ${(kg.gmemBytes ?: 0) shr 10} KiB.")
                val anon = kg.importAnon
                val memfd = kg.importMemfd
                add("GPU", "kgsl-import", "KGSL host pointer (RAM guest)",
                    when { memfd?.ok == true -> Status.VERIFIED; anon?.ok == true -> Status.PARTIAL; else -> Status.FAILED },
                    if (memfd?.ok == true) Status.UNTESTED else Status.PARTIAL,
                    "Memori anonim: ${anon?.let { if (it.ok) "diterima" else "ditolak (${it.error})" } ?: "-"}; memfd terbuka: ${memfd?.let { if (it.ok) "diterima" else "ditolak (${it.error})" } ?: "-"}." +
                        if (memfd?.ok != true) " Tidak dipakai: renderer KGSL SVM memetakan buffer GPU di memori host (USE_CPU_MAP)." else "")
                engineRuns["gpu"]?.let { g ->
                    add("GPU", "kgsl-svm", "Renderer KGSL SVM (gpuctl)", g.status, Status.UNTESTED, g.summary)
                }
            }
        }
        add("GPU", "metal", "Metal di iPadOS", Status.UNTESTED, Status.UNTESTED, "Butuh plug-in Metal (metal2vulkan) di dalam iPadOS. $noEngine")

        // ---- Display and input ----
        val dm = context.getSystemService(DisplayManager::class.java)
        val disp = dm.getDisplay(Display.DEFAULT_DISPLAY)
        val modes = disp?.supportedModes.orEmpty()
        val rates = modes.map { it.refreshRate.toInt() }.distinct().sorted()
        val maxMode = modes.maxByOrNull { it.physicalWidth * it.physicalHeight }
        add("Layar", "display", "Layar", Status.VERIFIED, Status.UNTESTED,
            "${maxMode?.physicalWidth}×${maxMode?.physicalHeight}, refresh ${rates.joinToString("/")} Hz.")
        val brightness = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
        add("Layar", "brightness", "Kecerahan", if (brightness != null) Status.VERIFIED else Status.PARTIAL, Status.UNTESTED,
            if (brightness != null) "Nilai sistem $brightness; kecerahan jendela bisa diatur aplikasi." else "Nilai sistem tidak terbaca.")
        val pm = context.packageManager
        add("Input", "touch", "Layar sentuh multitouch",
            if (pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND)) Status.VERIFIED else Status.PARTIAL, Status.UNTESTED,
            if (pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND)) "5+ titik sentuh dilaporkan sistem." else "Kurang dari 5 titik.")
        val inputs = inputDevices()
        add("Input", "keyboard", "Keyboard eksternal", if (inputs.keyboard) Status.VERIFIED else Status.UNTESTED, Status.UNTESTED,
            if (inputs.keyboard) "Terhubung: ${inputs.keyboardNames}" else "Tidak ada yang terhubung saat diuji.")
        add("Input", "pointer", "Mouse / trackpad", if (inputs.mouse) Status.VERIFIED else Status.UNTESTED, Status.UNTESTED,
            if (inputs.mouse) "Terhubung: ${inputs.mouseNames}" else "Tidak ada yang terhubung saat diuji.")
        add("Input", "stylus", "Xiaomi Smart Pen", if (inputs.stylus) Status.VERIFIED else Status.UNTESTED, Status.UNTESTED,
            if (inputs.stylus) "Stylus terdeteksi: ${inputs.stylusNames}" else "Pena tidak terdeteksi (pasang dan sentuhkan ke layar, lalu uji lagi).")
        add("Input", "keys", "Tombol volume", keyTest.status, Status.UNTESTED, keyTest.detail)
        add("Input", "power", "Tombol daya / sleep-wake", Status.UNTESTED, Status.UNTESTED, "Tidak bisa diuji dari aplikasi tanpa root.")

        // ---- Sensors ----
        val sm = context.getSystemService(SensorManager::class.java)
        for ((type, label) in listOf(
            Sensor.TYPE_ACCELEROMETER to "Accelerometer", Sensor.TYPE_GYROSCOPE to "Gyroscope",
            Sensor.TYPE_ROTATION_VECTOR to "Sensor rotasi", Sensor.TYPE_LIGHT to "Sensor cahaya",
        )) {
            val s = sm.getDefaultSensor(type)
            if (s == null) {
                add("Sensor", "sensor-$type", label, Status.FAILED, Status.FAILED, "Tidak ada.")
            } else {
                val ev = readSensor(sm, s)
                add("Sensor", "sensor-$type", label, if (ev != null) Status.VERIFIED else Status.FAILED, Status.UNTESTED,
                    if (ev != null) "${s.name}: ${ev.joinToString { String.format(Locale.US, "%.2f", it) }}" else "${s.name}: tidak ada data dalam 1,5 detik.")
            }
        }

        // ---- Audio, camera ----
        val audio = context.getSystemService(AudioManager::class.java)
        val outs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val speaker = outs.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        add("Audio", "speaker", "Speaker", if (speaker) Status.VERIFIED else Status.FAILED, Status.UNTESTED,
            "Output: ${outs.map { typeName(it.type) }.distinct().joinToString()}. $noEngine")
        val mic = micTest()
        add("Audio", "mic", "Mikrofon", mic.first, Status.UNTESTED, mic.second)
        val cams = cameras()
        add("Kamera", "camera", "Kamera depan dan belakang",
            if (cams.first && cams.second) Status.VERIFIED else if (cams.first || cams.second) Status.PARTIAL else Status.FAILED, Status.UNTESTED,
            "Belakang: ${if (cams.second) "ada" else "tidak"}, depan: ${if (cams.first) "ada" else "tidak"} (dari Camera2). $noEngine")

        // ---- Connectivity ----
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        add("Jaringan", "network", "Wi-Fi lewat Android", if (wifi && validated) Status.VERIFIED else if (caps != null) Status.PARTIAL else Status.FAILED, Status.UNTESTED,
            when { wifi && validated -> "Wi-Fi tersambung dan internet tervalidasi."; caps != null -> "Tersambung, bukan Wi-Fi atau belum tervalidasi."; else -> "Tidak ada jaringan aktif." })
        val bt = context.getSystemService(BluetoothManager::class.java)?.adapter
        add("Jaringan", "bluetooth", "Bluetooth", if (bt != null) Status.VERIFIED else Status.FAILED, Status.UNTESTED,
            if (bt == null) "Tidak ada adaptor." else "Adaptor ada" + (runCatching { if (bt.isEnabled) ", aktif." else ", nonaktif." }.getOrDefault(".")))
        add("Jaringan", "usb", "USB host", if (pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) Status.VERIFIED else Status.FAILED, Status.UNTESTED,
            "USB host ${if (pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) "didukung" else "tidak didukung"}.")

        // ---- Power ----
        val batt = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batt?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / maxOf(1, it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)) }
        val plugged = batt?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val temp = batt?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.div(10.0)
        add("Daya", "battery", "Baterai dan pengisian", if (batt != null) Status.VERIFIED else Status.FAILED, Status.UNTESTED,
            "Baterai $level%, ${if (plugged != 0) "sedang diisi" else "tidak diisi"}, suhu baterai ${temp ?: "?"} °C.")
        val power = context.getSystemService(PowerManager::class.java)
        val headroom = runCatching { power.getThermalHeadroom(10) }.getOrDefault(Float.NaN)
        add("Daya", "thermal", "Manajemen suhu", Status.VERIFIED, Status.UNTESTED,
            "Status termal Android: ${thermalName(power.currentThermalStatus)}; headroom 10 s: ${if (headroom.isNaN()) "tidak dilaporkan" else String.format(Locale.US, "%.2f", headroom)}.")

        // ---- System services ----
        add("Sistem", "clipboard", "Clipboard", if (context.getSystemService(ClipboardManager::class.java) != null) Status.VERIFIED else Status.FAILED, Status.UNTESTED,
            "Layanan clipboard Android tersedia (isi tidak dibaca).")
        val notif = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        add("Sistem", "notifications", "Notifikasi", if (notif) Status.VERIFIED else Status.PARTIAL, Status.UNTESTED,
            if (notif) "Diizinkan." else "Dimatikan untuk aplikasi ini.")

        // ---- iPadOS stages (only an engine can test these) ----
        val bootBlock = gate.filter { it.blocks }.joinToString("; ") { it.title }
        for ((id, name) in listOf(
            "xnu-boot" to "Boot XNU", "launchd" to "launchd", "backboard" to "BackBoard", "springboard" to "SpringBoard",
            "metal-render" to "Rendering Metal", "gpu-accel" to "Akselerasi GPU Adreno", "persist" to "Penyimpanan persisten",
            "crash-recovery" to "Pemulihan crash (sesi iPadOS)",
        )) {
            add("iPadOS", id, name, Status.UNTESTED, Status.UNTESTED,
                if (bootBlock.isNotEmpty()) "Belum bisa diuji. Penghalang terukur: $bootBlock." else "Belum diuji.")
        }

        val device = linkedMapOf(
            "Perangkat" to "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Build" to Build.DISPLAY,
            "SoC" to "${if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL else Build.HARDWARE}",
            "Kernel" to (host.kernel?.release ?: "?"),
            "Engine" to (engineInfo?.let { if (it.bundled) "xnuhost OneiOS ${it.oneios?.take(10)}" else "tidak dibundel" } ?: "?"),
        )
        val logs = engineRuns.mapValues { (_, r) ->
            runCatching { r.logFile.readLines().takeLast(200).joinToString("\n") }.getOrDefault("(log tidak ada)")
        }
        DiagReport(System.currentTimeMillis(), device, items, gate, host.raw, logs)
    }

    private fun multicoreBench(): String {
        val n = Runtime.getRuntime().availableProcessors()
        fun work(): Long { var x = 0L; for (i in 0 until 30_000_000) x += (i xor (i shl 1)).toLong(); return x }
        val t1 = System.nanoTime(); work(); val single = System.nanoTime() - t1
        val threads = List(n) { Thread { work() } }
        val t2 = System.nanoTime()
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        val multi = System.nanoTime() - t2
        val speedup = single.toDouble() * n / multi
        return String.format(Locale.US, "%d core aktif; percepatan paralel %.1f× dari %d.", n, speedup, n)
    }

    private fun storageBench(): String {
        val f = File(storageDir, ".ipados6-bench")
        val size = 64 shl 20
        val buf = ByteArray(1 shl 20) { (it * 31).toByte() }
        return try {
            val t1 = System.nanoTime()
            RandomAccessFile(f, "rw").use { raf ->
                repeat(size / buf.size) { raf.write(buf) }
                raf.fd.sync()
            }
            val w = System.nanoTime() - t1
            val t2 = System.nanoTime()
            f.inputStream().use { ins -> while (ins.read(buf) > 0) Unit }
            val r = System.nanoTime() - t2
            val free = StatFs(storageDir.absolutePath).availableBytes
            String.format(Locale.US, "Tulis %.0f MB/s, baca %.0f MB/s (64 MB, cache halaman mempengaruhi baca). Kosong %.1f GB.",
                size / 1e6 / (w / 1e9), size / 1e6 / (r / 1e9), free / 1e9)
        } finally {
            f.delete()
        }
    }

    private suspend fun readSensor(sm: SensorManager, s: Sensor): FloatArray? = withTimeoutOrNull(1500) {
        suspendCancellableCoroutine { cont ->
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    sm.unregisterListener(this)
                    if (cont.isActive) cont.resume(e.values.copyOf(minOf(3, e.values.size)))
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sm.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME)
            cont.invokeOnCancellation { sm.unregisterListener(l) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun micTest(): Pair<Status, String> {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            return Status.UNTESTED to "Izin mikrofon belum diberikan (tombol \"Izinkan mikrofon\" di halaman ini)."
        val rate = 48000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching { AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate)) }.getOrNull()
            ?: return Status.FAILED to "AudioRecord tidak bisa dibuat."
        return try {
            if (rec.state != AudioRecord.STATE_INITIALIZED) return Status.FAILED to "AudioRecord tidak siap."
            rec.startRecording()
            val buf = ShortArray(rate / 2)
            var got = 0
            while (got < buf.size) {
                val r = rec.read(buf, got, buf.size - got)
                if (r <= 0) break
                got += r
            }
            rec.stop()
            var sum = 0.0
            for (i in 0 until got) sum += buf[i].toDouble() * buf[i]
            val rms = if (got > 0) sqrt(sum / got) else 0.0
            if (got > 0) Status.VERIFIED to String.format(Locale.US, "0,5 detik terekam, RMS %.0f.", rms)
            else Status.FAILED to "Tidak ada sampel."
        } finally {
            rec.release()
        }
    }

    private fun cameras(): Pair<Boolean, Boolean> = runCatching {
        val cm = context.getSystemService(CameraManager::class.java)
        var front = false
        var back = false
        for (id in cm.cameraIdList) {
            when (cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_FRONT -> front = true
                CameraCharacteristics.LENS_FACING_BACK -> back = true
            }
        }
        front to back
    }.getOrDefault(false to false)

    private data class Inputs(val keyboard: Boolean, val keyboardNames: String, val mouse: Boolean, val mouseNames: String, val stylus: Boolean, val stylusNames: String)

    private fun inputDevices(): Inputs {
        val im = context.getSystemService(InputManager::class.java)
        val devs = im.inputDeviceIds.toList().mapNotNull { im.getInputDevice(it) }
        val kb = devs.filter { it.isExternal && it.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC }
        val mouse = devs.filter { it.isExternal && (it.supportsSource(InputDevice.SOURCE_MOUSE) || it.supportsSource(InputDevice.SOURCE_TOUCHPAD)) }
        val stylus = devs.filter { it.supportsSource(InputDevice.SOURCE_STYLUS) || it.supportsSource(InputDevice.SOURCE_BLUETOOTH_STYLUS) }
        return Inputs(kb.isNotEmpty(), kb.joinToString { it.name }, mouse.isNotEmpty(), mouse.joinToString { it.name }, stylus.isNotEmpty(), stylus.joinToString { it.name })
    }

    private fun typeName(t: Int) = when (t) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "headphone"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB"
        AudioDeviceInfo.TYPE_TELEPHONY -> "telephony"
        else -> "type $t"
    }

    companion object {
        fun thermalName(s: Int) = when (s) {
            PowerManager.THERMAL_STATUS_NONE -> "normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "ringan"
            PowerManager.THERMAL_STATUS_MODERATE -> "sedang"
            PowerManager.THERMAL_STATUS_SEVERE -> "berat"
            PowerManager.THERMAL_STATUS_CRITICAL -> "kritis"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "darurat"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
            else -> "?"
        }
    }
}

/** Volume key presses seen while the key test was armed (MainActivity forwards them). */
data class KeyTestResult(val status: Status, val detail: String)

object KeyTest {
    @Volatile var armed = false
    @Volatile var up = 0
    @Volatile var down = 0

    fun arm() { armed = true; up = 0; down = 0 }
    fun record(keyCode: Int): Boolean {
        if (!armed) return false
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_VOLUME_UP -> up++
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> down++
            else -> return false
        }
        return true
    }

    fun result(): KeyTestResult = when {
        up > 0 && down > 0 -> KeyTestResult(Status.VERIFIED, "Volume naik ($up×) dan turun ($down×) diterima.")
        up > 0 || down > 0 -> KeyTestResult(Status.PARTIAL, "Hanya ${if (up > 0) "volume naik" else "volume turun"} yang ditekan.")
        else -> KeyTestResult(Status.UNTESTED, "Tekan \"Uji tombol\" lalu tekan volume naik dan turun.")
    }
}
