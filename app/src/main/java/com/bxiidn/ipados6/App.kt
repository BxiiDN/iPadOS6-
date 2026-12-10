package com.bxiidn.ipados6

import android.app.Application
import android.content.Context
import com.bxiidn.ipados6.core.Paths
import com.bxiidn.ipados6.core.SettingsStore
import com.bxiidn.ipados6.core.catalog.CatalogRepository
import com.bxiidn.ipados6.core.diag.DiagReport
import com.bxiidn.ipados6.core.diag.DiagnosticsRunner
import com.bxiidn.ipados6.core.diag.KeyTest
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.engine.CrashStore
import com.bxiidn.ipados6.core.engine.Engine
import com.bxiidn.ipados6.core.engine.EngineRun
import com.bxiidn.ipados6.core.runtime.StartResult
import com.bxiidn.ipados6.core.hw.HostReport
import com.bxiidn.ipados6.core.jobs.JobEngine
import com.bxiidn.ipados6.core.jobs.JobStore
import com.bxiidn.ipados6.core.jobs.WorkService
import com.bxiidn.ipados6.core.perf.PerfSampler
import com.bxiidn.ipados6.core.runtime.GateCheck
import com.bxiidn.ipados6.core.runtime.GateInput
import com.bxiidn.ipados6.core.runtime.HostedRuntime
import com.bxiidn.ipados6.core.runtime.RuntimeGate
import com.bxiidn.ipados6.core.system.BackupManager
import com.bxiidn.ipados6.core.system.InstalledSystem
import com.bxiidn.ipados6.core.system.SystemStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class App : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        WorkService.createChannel(this)
        graph = AppGraph(this)
    }
}

/** Everything the screens use, created once per process. */
class AppGraph(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val paths = Paths(context)
    val settings = SettingsStore(context)
    val catalog = CatalogRepository(context, File(paths.state, "catalog.json"))
    val systems = SystemStore(paths)
    val jobStore = JobStore(File(paths.state, "jobs.json"))
    val jobs = JobEngine(context, jobStore, paths, systems, catalog, settings)
    val crashes = CrashStore(File(context.filesDir, "crashes"))
    val engine = Engine(context, crashes)
    val runtime = HostedRuntime(context, engine)
    val perf = PerfSampler(context, paths.root)
    val backup = BackupManager(context, paths, systems)
    val kernelPrep = com.bxiidn.ipados6.core.engine.KernelPrep(engine, File(paths.root, "kernel").apply { mkdirs() })

    val imageBuilder = com.bxiidn.ipados6.core.engine.ImageBuilder(context, engine, systems)
    val gpuPlugin = com.bxiidn.ipados6.core.engine.GpuPlugin(java.io.File(context.filesDir, "gpu"))

    /** The guest GPU plug-in's boot addon into the system's image set (GpuPlugin). */
    suspend fun installGpuPlugin(system: InstalledSystem): String = withContext(Dispatchers.IO) {
        val (st, msg) = gpuPlugin.install(runtime.imageSet(systems.dir(system.id))) { engine.live.add("iPadOS6: $it") }
        engine.live.add("iPadOS6: plug-in GPU ${st.name}: $msg")
        engine.live.flush()
        msg
    }

    /** The image set for an installed system, made on this tablet with oneios-tool (ImageBuilder). */
    suspend fun buildImage(system: InstalledSystem): String = withContext(Dispatchers.IO) {
        val (st, msg) = runCatching { imageBuilder.build(system) { engine.live.add("iPadOS6: $it") } }
            .getOrElse { Status.FAILED to (it.message ?: it.javaClass.simpleName) }
        engine.live.add("iPadOS6: image set ${st.name}: $msg")
        val gpu = if (st == Status.VERIFIED) gpuPlugin.install(runtime.imageSet(systems.dir(system.id))) { engine.live.add("iPadOS6: $it") } else null
        gpu?.let { engine.live.add("iPadOS6: plug-in GPU ${it.first.name}: ${it.second}") }
        engine.live.flush()
        "Image set: $msg" + (gpu?.let { " Plug-in GPU: ${it.second}" } ?: "")
    }

    /** kernel.kc for an installed system, made on this tablet (KernelPrep). */
    suspend fun prepareKernel(system: InstalledSystem): String = withContext(Dispatchers.IO) {
        val (st, msg) = runCatching { kernelPrep.prepare(system, systems.dir(system.id)) { engine.live.add("iPadOS6: $it") } }
            .getOrElse { Status.FAILED to (it.message ?: it.javaClass.simpleName) }
        engine.live.add("iPadOS6: kernel ${st.name}: $msg")
        engine.live.flush()
        "Kernel: $msg"
    }

    private val hostFlow = MutableStateFlow<HostReport?>(null)
    val host: StateFlow<HostReport?> = hostFlow

    private val diagFlow = MutableStateFlow<DiagReport?>(null)
    val diag: StateFlow<DiagReport?> = diagFlow
    private val diagRunning = MutableStateFlow(false)
    val diagBusy: StateFlow<Boolean> = diagRunning

    init {
        scope.launch { measureHost() }
        // every engine run under the foreground service (WorkService), so Android does not end the process under it
        scope.launch {
            engine.running.collect { kind ->
                if (kind in setOf("session", "image-build", "image-fetch", "prelink", "aea")) runCatching {
                    context.startForegroundService(android.content.Intent(context, com.bxiidn.ipados6.core.jobs.WorkService::class.java))
                }
            }
        }
    }

    suspend fun measureHost(): HostReport {
        val r = withContext(Dispatchers.IO) { HostReport.measure() }
        hostFlow.value = r
        return r
    }

    fun gate(system: InstalledSystem?, major: Int = system?.major ?: 27): List<GateCheck> = RuntimeGate.evaluate(
        GateInput(
            host = host.value,
            engineBundled = runtime.engineBundled,
            profile = catalog.profile(major),
            system = system,
            totalRamMb = runtime.totalRamMb(),
            childProcessLimitLifted = runtime.childProcessLimitLifted(),
            engineSelfTest = engine.results.value["selftest"]?.status ?: Status.UNTESTED,
            engineBootTest = engine.results.value["boot-test"]?.status ?: Status.UNTESTED,
            kernelCollection = system != null && runtime.hasKernelCollection(systems.dir(system.id)),
            imageSet = system != null && runtime.hasImageSet(systems.dir(system.id)),
            gpuPlugin = system != null && gpuPlugin.installed(runtime.imageSet(systems.dir(system.id))),
            gpuStatus = engine.results.value["gpu"]?.status ?: Status.UNTESTED,
            gpuSummary = engine.results.value["gpu"]?.summary ?: "",
        )
    )

    /** Start iPadOS: the gate, then xnuhost with the system's image set, with crash recovery from the settings. */
    suspend fun startSystem(system: InstalledSystem): StartResult {
        val s = settings.state.value
        val checks = gate(system)
        val ram = if (system.config.ramMb > 0) system.config.ramMb else s.guestRamMb
        val pac = host.value?.cpu?.hasPac ?: false
        val args = runtime.sessionArgs(system, systems.dir(system.id), ram, 6, s.refreshHz, s.renderScalePercent, pac)
        return runtime.start(checks, args, if (s.autoRestart) s.maxRestarts else 0, runtime.sessionEnv(system))
    }

    /**
     * Decrypts the system's AEA images one by one with oneios-tool, records each decrypted file in system.json and
     * removes the encrypted original after success (it is 10+ GB and can be fetched from Apple again).
     */
    suspend fun decryptSystem(system: InstalledSystem): String = withContext(Dispatchers.IO) {
        val dir = systems.dir(system.id)
        var current = system
        for (m in system.members.filter { it.encrypted }) {
            val input = File(dir, m.file)
            if (!input.isFile) return@withContext "Berkas ${m.file} tidak ada: instal ulang firmware."
            val free = android.os.StatFs(dir.absolutePath).availableBytes
            if (free < m.bytes + (1L shl 30)) return@withContext "Ruang kurang untuk mendekripsi ${input.name}: perlu sekitar ${m.bytes / 1_000_000_000 + 1} GB."
            val out = File(input.parentFile, input.name.removeSuffix(".aea"))
            val r = engine.aeaDecrypt(input, out, File(paths.state, "aea-keys"))
            if (r.status != Status.VERIFIED) return@withContext "Dekripsi ${input.name} gagal: ${r.summary}"
            val rel = out.relativeTo(dir).path
            current = current.copy(members = current.members.map { if (it.role == m.role) it.copy(plainFile = rel) else it })
            systems.save(current)
            input.delete()
        }
        "Semua image AEA ${system.title} sudah didekripsi."
    }

    /** Shutdown, wait for the engine to end, start again. */
    fun restartSystem(system: InstalledSystem) {
        scope.launch {
            runtime.stop()
            var n = 0
            while (engine.running.value != null && n++ < 300) kotlinx.coroutines.delay(100)
            startSystem(system)
        }
    }

    /** One engine run from the Engine page, kept off the UI thread. */
    fun engineRun(block: suspend Engine.() -> EngineRun) {
        if (engine.running.value != null) return
        scope.launch { engine.block() }
    }

    fun runDiagnostics() {
        if (diagRunning.value) return
        diagRunning.value = true
        scope.launch {
            try {
                val h = measureHost()
                val sys = systems.systems.value.firstOrNull()
                if (runtime.engineBundled && engine.running.value == null) {
                    engine.selfTest()
                    engine.bootTest()
                    engine.gpuCheck()
                    engine.hostInfo()
                    if (engine.oneiosTool.exists()) engine.toolCheck()
                }
                val report = DiagnosticsRunner(context, paths.root).run(h, gate(sys), KeyTest.result(), engine.results.value, engine.info)
                diagFlow.value = report
                withContext(Dispatchers.IO) {
                    File(paths.reports, "last.json").writeText(report.toJson().toString(1))
                }
            } finally {
                diagRunning.value = false
            }
        }
    }
}
