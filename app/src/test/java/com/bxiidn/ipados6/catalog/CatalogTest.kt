package com.bxiidn.ipados6.catalog

import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.catalog.CatalogFilter
import com.bxiidn.ipados6.core.catalog.IpswMeParser
import com.bxiidn.ipados6.core.catalog.VersionProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {
    private val json = """
    {"name":"iPad Pro 11-inch (M5)","identifier":"iPad17,3","firmwares":[
     {"identifier":"iPad17,3","version":"27.0.1","buildid":"24A446","sha1sum":"aa","sha256sum":"bb","filesize":12000000000,
      "url":"https://updates.cdn-apple.com/2026FallFCS/x/iPad17,1,iPad17,2,iPad17,3,iPad17,4_27.0.1_24A446_Restore.ipsw","releasedate":"2026-10-01T17:00:00Z","signed":true},
     {"identifier":"iPad17,3","version":"26.1","buildid":"23B85","sha1sum":"cc","filesize":11000000000,
      "url":"https://updates.cdn-apple.com/x/iPad_26.1_23B85_Restore.ipsw","releasedate":"2025-11-03","signed":false},
     {"identifier":"iPad17,3","version":"15.0","buildid":"19A346","filesize":1,
      "url":"https://updates.cdn-apple.com/x/old_Restore.ipsw","signed":false},
     {"identifier":"iPad17,3","version":"27.1","buildid":"24B1","filesize":1,
      "url":"https://evil.example.com/fake_Restore.ipsw","signed":true}
    ]}""".trimIndent()

    @Test fun parsesAndGroups() {
        val all = IpswMeParser.parseDevice(json)
        assertEquals(4, all.size)
        assertEquals("iPad Pro 11-inch (M5)", all[0].modelName)
        assertEquals("bb", all[0].sha256)
        assertEquals(null, all[1].sha256)
        val g = CatalogFilter.group(all)
        assertEquals(listOf(27, 26), g.keys.toList())
        assertEquals(1, g[27]!!.size) // the non-Apple URL is dropped
        assertFalse(all[3].isAppleHost)
        assertTrue(all[0].isAppleHost)
    }

    @Test fun laterMajorsAreListed() {
        assertTrue(CatalogFilter.isListed(28))
        assertFalse(CatalogFilter.isListed(15))
        assertTrue(CatalogFilter.versionKey("17.7.10") > CatalogFilter.versionKey("17.7.9"))
    }

    @Test fun everyShippedProfileParsesAndClaimsNothingUnproven() {
        val dir = File("src/main/assets/profiles")
        val files = dir.listFiles()!!.filter { it.name.endsWith(".json") }
        assertEquals(5, files.size)
        for (f in files) {
            val p = VersionProfile.parse(f.readText())
            assertTrue(p.major in CatalogFilter.listedMajors)
            // Nothing has been booted on a Xiaomi Pad 6: no profile may claim VERIFIED.
            assertTrue(f.name, p.status != Status.VERIFIED && p.gpu.status != Status.VERIFIED && p.kernel.status != Status.VERIFIED)
            assertTrue(p.blockers.isNotEmpty())
        }
        assertEquals("j820ap", VersionProfile.parse(File(dir, "ipados-27.json").readText()).board)
        assertEquals(Status.UNTESTED, VersionProfile.unknown(29).status)
    }
}
