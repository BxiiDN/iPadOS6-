package com.bxiidn.ipados6.core.system

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Disk images are sparse files: a 32 GB disk takes only the space iPadOS has written. Copies keep them sparse by
 * skipping blocks that are all zero instead of writing them.
 */
object SparseIo {
    private const val BLOCK = 1 shl 20

    /** Makes (or grows) a sparse file of [bytes]. Never shrinks: shrinking would cut the file system inside. */
    fun createOrGrow(file: File, bytes: Long) {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { raf ->
            if (raf.length() < bytes) raf.setLength(bytes)
        }
    }

    /** Bytes the file really occupies on the storage (allocated blocks), or -1 when unknown. */
    fun allocated(file: File): Long = runCatching {
        val st = android.system.Os.stat(file.absolutePath)
        st.st_blocks * 512L
    }.getOrDefault(-1L)

    fun copy(src: File, dst: File, progress: (Long, Long) -> Unit = { _, _ -> }) {
        dst.parentFile?.mkdirs()
        val tmp = File(dst.path + ".part")
        tmp.delete()
        RandomAccessFile(src, "r").use { input ->
            RandomAccessFile(tmp, "rw").use { out ->
                val total = input.length()
                val inCh = input.channel
                val outCh = out.channel
                val buf = ByteBuffer.allocateDirect(BLOCK)
                var pos = 0L
                while (pos < total) {
                    buf.clear()
                    val n = inCh.read(buf, pos)
                    if (n <= 0) break
                    buf.flip()
                    if (!isZero(buf, n)) {
                        buf.position(0)
                        buf.limit(n)
                        var w = 0
                        while (w < n) w += outCh.write(buf, pos + w)
                    }
                    pos += n
                    progress(pos, total)
                }
                out.setLength(total)
                outCh.force(true)
            }
        }
        if (!tmp.renameTo(dst)) {
            dst.delete()
            if (!tmp.renameTo(dst)) throw java.io.IOException("cannot replace ${dst.name}")
        }
    }

    /** Writes [src] into a stream (for export), and reads it back sparsely (for import). */
    fun writeTo(src: File, out: OutputStream, progress: (Long, Long) -> Unit = { _, _ -> }) {
        src.inputStream().use { ins ->
            val b = ByteArray(BLOCK)
            var done = 0L
            val total = src.length()
            while (true) {
                val r = ins.read(b)
                if (r < 0) break
                out.write(b, 0, r)
                done += r
                progress(done, total)
            }
        }
    }

    fun readFrom(ins: InputStream, dst: File) {
        dst.parentFile?.mkdirs()
        RandomAccessFile(dst, "rw").use { out ->
            out.setLength(0)
            val b = ByteArray(BLOCK)
            var pos = 0L
            while (true) {
                var r = 0
                while (r < b.size) {
                    val n = ins.read(b, r, b.size - r)
                    if (n < 0) break
                    r += n
                }
                if (r == 0) break
                if (!b.isZero(r)) {
                    out.seek(pos)
                    out.write(b, 0, r)
                }
                pos += r
                if (r < b.size) break
            }
            out.setLength(pos)
        }
    }

    private fun isZero(buf: ByteBuffer, n: Int): Boolean {
        var i = 0
        while (i + 8 <= n) {
            if (buf.getLong(i) != 0L) return false
            i += 8
        }
        while (i < n) {
            if (buf.get(i) != 0.toByte()) return false
            i++
        }
        return true
    }

    private fun ByteArray.isZero(n: Int): Boolean {
        for (i in 0 until n) if (this[i] != 0.toByte()) return false
        return true
    }
}
