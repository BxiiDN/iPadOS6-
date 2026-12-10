package com.bxiidn.ipados6.engine

import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.engine.CrashStore
import com.bxiidn.ipados6.core.engine.Engine
import com.bxiidn.ipados6.core.engine.EngineRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CrashStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun run(code: Int?, status: Status, kind: String = "session") =
        EngineRun(kind, listOf("--image", "x"), 1_700_000_000_000, 1234, code, false, status, "", File(tmp.root, "a.log"))

    @Test fun keepsKernelPanicWithContext() {
        val store = CrashStore(File(tmp.root, "crashes"))
        val lines = (1..1000).map { "line $it" } + "panic(cpu 2 caller 0xfffffff007abc): \"zone_require failed\"" + "more"
        store.inspect(run(3, Status.FAILED), lines)
        val r = store.records.value.single()
        assertEquals("panic", r.kind)
        assertTrue(r.title.startsWith("panic(cpu 2"))
        val text = r.file.readText()
        assertTrue(text.contains("line 1000"))
        assertTrue(!text.contains("line 500\n"))
    }

    @Test fun keepsSeccompDeath() {
        val store = CrashStore(File(tmp.root, "c2"))
        store.inspect(run(159, Status.FAILED, "boot-test"), listOf("xnuhost: starting"))
        val r = store.records.value.single()
        assertEquals("exit", r.kind)
        assertTrue(r.title.contains("SIGSYS"))
    }

    @Test fun ignoresCleanRuns() {
        val store = CrashStore(File(tmp.root, "c3"))
        store.inspect(run(0, Status.VERIFIED, "boot-test"), listOf("TESTKERNEL: all passed"))
        assertTrue(store.records.value.isEmpty())
        assertEquals("keluar normal", Engine.describeExit(0))
        assertTrue(Engine.describeExit(132).contains("SIGILL"))
    }
}
