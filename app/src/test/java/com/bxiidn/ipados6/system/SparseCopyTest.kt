package com.bxiidn.ipados6.system

import com.bxiidn.ipados6.core.system.SparseIo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

class SparseCopyTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun copyKeepsContentAndSize() {
        val src = File(tmp.root, "disk.img")
        SparseIo.createOrGrow(src, 64L shl 20)
        RandomAccessFile(src, "rw").use { r ->
            r.seek(5L shl 20); r.write("hello".toByteArray())
            r.seek((64L shl 20) - 3); r.write(byteArrayOf(1, 2, 3))
        }
        val dst = File(tmp.root, "snap/disk.img")
        SparseIo.copy(src, dst)
        assertEquals(src.length(), dst.length())
        assertArrayEquals(src.readBytes(), dst.readBytes())
    }

    @Test fun neverShrinks() {
        val f = File(tmp.root, "d.img")
        SparseIo.createOrGrow(f, 10L shl 20)
        SparseIo.createOrGrow(f, 5L shl 20)
        assertEquals(10L shl 20, f.length())
    }

    @Test fun exportImportRoundTrip() {
        val src = File(tmp.root, "a.img")
        SparseIo.createOrGrow(src, 3L shl 20)
        RandomAccessFile(src, "rw").use { it.seek(1234567); it.write(42) }
        val bos = ByteArrayOutputStream()
        SparseIo.writeTo(src, bos)
        val back = File(tmp.root, "b.img")
        SparseIo.readFrom(bos.toByteArray().inputStream(), back)
        assertArrayEquals(src.readBytes(), back.readBytes())
    }
}
