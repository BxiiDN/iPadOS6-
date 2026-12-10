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

    private val hostFlow = MutableStateFlow<HostReport?>(null)
    val host: StateFlow<HostReport?> = hostFlow

    private val diagFlow = MutableStateFlow<DiagReport?>(null)
    val diag: StateFlow<DiagReport?> = diagFlow
    private val diagRunning = MutableStateFlow(false)
    val diagBusy: StateFlow<Boolean> = diagRunning

    init {
        scope.launch { measureHost() }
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
        )
    )

    /** Start iPadOS: the gate, then xnuhost with the system's image set, with crash recovery from the settings. */
    suspend fun startSystem(system: InstalledSystem): StartResult {
        val s = settings.state.value
        val checks = gate(system)
        val ram = if (system.config.ramMb > 0) system.config.ramMb else s.guestRamMb
        val args = runtime.sessionArgs(system, systems.dir(system.id), ram, 6, s.refreshHz, s.renderScalePercent)
        return runtime.start(checks, args, if (s.autoRestart) s.maxRestarts else 0)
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
