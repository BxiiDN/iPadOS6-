package com.bxiidn.ipados6.ipsw

import com.bxiidn.ipados6.core.ipsw.BuildManifest
import com.bxiidn.ipados6.core.ipsw.HostedSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BuildManifestTest {
    private fun sample() = javaClass.classLoader!!.getResourceAsStream("BuildManifest-sample.plist").use { BuildManifest.parse(it) }

    @Test fun parsesIdentity() {
        val bm = sample()
        assertEquals("27.0.1", bm.productVersion)
        assertEquals("24A446", bm.productBuildVersion)
        assertEquals(listOf("iPad17,1", "iPad17,3"), bm.supportedProductTypes)
        val id = bm.eraseIdentity("j820ap")!!
        assertEquals("Erase", id.restoreBehavior)
        assertEquals(0x8142L, id.chipId)
        assertEquals(12L, id.boardId)
    }

    @Test fun digestAlgorithmFromLength() {
        val k = sample().eraseIdentity("j820ap")!!.components["KernelCache"]!!
        assertEquals("SHA-384", k.digestAlgorithm)
        assertEquals("abcdef0123456789", k.digestHex!!.take(16))
        assertNull(sample().eraseIdentity("j820ap")!!.components["DeviceTree"]!!.digestAlgorithm)
    }

    @Test fun picksHostedMembersOnly() {
        val picks = HostedSelection.pick(sample().eraseIdentity("j820ap")!!)
        assertEquals(listOf("os", "kernelcache", "devicetree"), picks.map { it.role })
        assertEquals("090-00000-000.dmg.aea", picks.first().component.path)
    }
}
