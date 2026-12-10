package com.bxiidn.ipados6.zip

import com.bxiidn.ipados6.core.zip.FileSource
import com.bxiidn.ipados6.core.zip.MemberExtractor
import com.bxiidn.ipados6.core.zip.ZipDirectory
import com.bxiidn.ipados6.core.zip.toHex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class ZipDirectoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val stored = Random(1).nextBytes(3 * 1024 * 1024 + 17)
    private val deflated = ByteArray(2 * 1024 * 1024) { (it % 251).toByte() }

    private fun makeZip(): File {
        val f = tmp.newFile("test.ipsw")
        ZipOutputStream(f.outputStream()).use { z ->
            val e = ZipEntry("043-00000-000.dmg")
            e.method = ZipEntry.STORED
            e.size = stored.size.toLong()
            e.compressedSize = stored.size.toLong()
            e.crc = CRC32().also { it.update(stored) }.value
            z.putNextEntry(e); z.write(stored); z.closeEntry()
            z.putNextEntry(ZipEntry("Firmware/all_flash/DeviceTree.j820ap.im4p")); z.write(deflated); z.closeEntry()
            z.putNextEntry(ZipEntry("BuildManifest.plist")); z.write("<plist/>".toByteArray()); z.closeEntry()
        }
        return f
    }

    @Test fun readsDirectory() {
        FileSource(makeZip()).use { src ->
            val dir = ZipDirectory.read(src)
            assertEquals(3, dir.members.size)
            val s = dir["043-00000-000.dmg"]!!
            assertEquals(0, s.method)
            assertEquals(stored.size.toLong(), s.size)
            val d = dir["Firmware/all_flash/DeviceTree.j820ap.im4p"]!!
            assertEquals(8, d.method)
            assertEquals(deflated.size.toLong(), d.size)
            assertTrue(d.compressedSize < d.size)
        }
    }

    @Test fun extractsWithCrcAndDigest() {
        FileSource(makeZip()).use { src ->
            val dir = ZipDirectory.read(src)
            val out = File(tmp.root, "dt.im4p")
            val r = MemberExtractor.extract(dir, dir["Firmware/all_flash/DeviceTree.j820ap.im4p"]!!, out, listOf("SHA-384"))
            assertTrue(r.crcOk)
            assertArrayEquals(deflated, out.readBytes())
            assertEquals(MessageDigest.getInstance("SHA-384").digest(deflated).toHex(), r.digests["SHA-384"])
        }
    }

    @Test fun resumesStoredMember() {
        FileSource(makeZip()).use { src ->
            val dir = ZipDirectory.read(src)
            val m = dir["043-00000-000.dmg"]!!
            val out = File(tmp.root, "os.dmg")
            // A partial file from an earlier, interrupted run.
            out.writeBytes(stored.copyOf(1_000_003))
            val r = MemberExtractor.extract(dir, m, out, listOf("SHA-256"))
            assertTrue(r.crcOk)
            assertArrayEquals(stored, out.readBytes())
            assertEquals(MessageDigest.getInstance("SHA-256").digest(stored).toHex(), r.digests["SHA-256"])
        }
    }

    @Test fun stopKeepsPartialFile() {
        FileSource(makeZip()).use { src ->
            val dir = ZipDirectory.read(src)
            val m = dir["043-00000-000.dmg"]!!
            val out = File(tmp.root, "os2.dmg")
            try {
                MemberExtractor.extract(dir, m, out) { done, _ -> done < 2_000_000 }
            } catch (e: MemberExtractor.Stopped) { }
            assertTrue(out.length() in 1..m.size - 1)
            assertTrue(MemberExtractor.extract(dir, m, out).crcOk)
            assertArrayEquals(stored, out.readBytes())
        }
    }

    @Test fun detectsCorruption() {
        val f = makeZip()
        val dir0 = FileSource(f).use { ZipDirectory.read(it) }
        val m = dir0["043-00000-000.dmg"]!!
        val start = FileSource(f).use { ZipDirectory.read(it).dataOffset(m) }
        RandomAccessFile(f, "rw").use { it.seek(start + 1000); it.write(stored[1000].toInt() xor 0xff) }
        FileSource(f).use { src ->
            val dir = ZipDirectory.read(src)
            val r = MemberExtractor.extract(dir, dir["043-00000-000.dmg"]!!, File(tmp.root, "bad.dmg"))
            assertFalse(r.crcOk)
        }
    }

    @Test fun rejectsNonZip() {
        val f = tmp.newFile("x.bin").apply { writeBytes(ByteArray(4096)) }
        val e = runCatching { FileSource(f).use { ZipDirectory.read(it) } }.exceptionOrNull()
        assertNotNull(e)
    }
}
