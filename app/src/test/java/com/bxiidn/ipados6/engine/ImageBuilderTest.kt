package com.bxiidn.ipados6.engine

import com.bxiidn.ipados6.core.engine.ImageBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ImageBuilderTest {
    /** The profile the APK carries (copied from profiles/ by engine/build.sh). */
    private val profile = File("../profiles/ipados-27.0.1-iPad17,3.toml").readText()

    @Test fun profileMembers() {
        val m = ImageBuilder.profileMembers(profile)
        assertEquals("043-68950-668.dmg.aea" to "9c6d76c3", m["os"])
        assertEquals("Firmware/all_flash/DeviceTree.j820ap.im4p", m["devicetree"]!!.first)
        assertTrue(listOf("os", "systemos", "app", "trust-static", "trust-system", "trust-app", "roothash-os", "roothash-system", "roothash-app", "kernelcache").all { it in m })
    }

    @Test fun profileHasImageAndData() {
        assertTrue(profile.contains("[image]") && profile.contains("[data]") && !profile.contains("TO PIN"))
        assertTrue(profile.contains("device = \"iPad17,3\"") && profile.contains("board = \"j820ap\""))
    }
}
