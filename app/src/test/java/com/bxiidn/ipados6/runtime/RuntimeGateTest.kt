package com.bxiidn.ipados6.runtime

import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.catalog.VersionProfile
import com.bxiidn.ipados6.core.hw.CpuInfo
import com.bxiidn.ipados6.core.hw.HostReport
import com.bxiidn.ipados6.core.hw.KernelInfo
import com.bxiidn.ipados6.core.hw.KgslInfo
import com.bxiidn.ipados6.core.hw.VulkanInfo
import com.bxiidn.ipados6.core.runtime.GateInput
import com.bxiidn.ipados6.core.runtime.RuntimeGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class RuntimeGateTest {
    private val profile = VersionProfile.parse(File("src/main/assets/profiles/ipados-27.json").readText())

    /** What a Snapdragon 870 on a 4.19 kernel looks like to the probes. */
    private fun pipaLike(memfdOk: Boolean): HostReport {
        val cpu = CpuInfo.parse("""{"features":["fp","asimd","atomics","fphp","asimdhp","asimdrdm","lrcpc","dcpop","asimddp"],
            "cores":[{"index":0,"midr":"0x00000000411fd050","maxKhz":"1804800"},{"index":7,"midr":"0x00000000411fd0d0","maxKhz":"3187200"}],"pageSize":4096}""")
        val kernel = KernelInfo.parse("""{"release":"4.19.157-perf-g1234","memfd":"ok","udmabuf":"No such file or directory","maxMapCount":"65530","rlimitNproc":{"cur":31283,"max":31283}}""")
        val kgsl = KgslInfo.parse("""{"open":true,"chipId":"0x06050001","gmemBytes":1048576,"importAnon":{"ok":true,"id":1,"freed":true},
            "importMemfd":${if (memfdOk) """{"ok":true,"id":2,"freed":true}""" else """{"ok":false,"errno":22,"error":"Invalid argument"}"""}}""")
        val vk = VulkanInfo.parse("""{"loaded":true,"instance":true,"instanceVersion":"1.1.128","devices":[{"name":"Adreno (TM) 650","api":"1.1.128","driverVersion":2149842944,"ids":"0x5143:0x06050001","heaps":[{"bytes":3000000000,"deviceLocal":true}],"extensionCount":80,"keyExtensions":{"VK_KHR_external_memory_fd":true}}]}""")
        return HostReport(cpu, kernel, kgsl, vk, emptyMap(), 0, true)
    }

    @Test fun pipaCannotStartWithoutEngine() {
        val checks = RuntimeGate.evaluate(GateInput(pipaLike(false), false, profile, null, 7600, null))
        val by = checks.associateBy { it.id }
        assertEquals(Status.FAILED, by["engine"]!!.status)
        assertEquals(Status.FAILED, by["kernel-profile"]!!.status)
        assertEquals(Status.PARTIAL, by["cpu-pac"]!!.status)
        assertEquals(Status.VERIFIED, by["cpu-el0"]!!.status)
        assertEquals(Status.FAILED, by["kgsl-hostptr"]!!.status)
        assertEquals(Status.VERIFIED, by["vulkan"]!!.status)
        assertEquals(Status.UNTESTED, by["child-procs"]!!.status)
        assertFalse(RuntimeGate.canStart(checks))
    }

    @Test fun memfdImportMeasuredOk() {
        val checks = RuntimeGate.evaluate(GateInput(pipaLike(true), false, profile, null, 7600, true))
        assertEquals(Status.VERIFIED, checks.first { it.id == "kgsl-hostptr" }.status)
        assertFalse(RuntimeGate.canStart(checks)) // still no engine and no kernel profile
    }

    @Test fun hostParsing() {
        val h = pipaLike(false)
        assertEquals("ARMv8.2 (tanpa PAC)", h.cpu!!.isa)
        assertEquals("Cortex-A55", h.cpu!!.cores[0].label)
        assertEquals("Cortex-A77", h.cpu!!.cores[1].label)
        assertEquals(false, h.kernel!!.atLeast(5, 10))
        assertEquals("Adreno 650", h.kgsl!!.adrenoName)
    }
}
