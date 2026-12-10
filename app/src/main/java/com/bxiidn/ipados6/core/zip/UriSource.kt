package com.bxiidn.ipados6.core.zip

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** An IPSW the user picked with the system file picker, read in place (no copy of 10+ GB). */
class UriSource(resolver: ContentResolver, uri: Uri) : RandomSource {
    private val pfd: ParcelFileDescriptor = resolver.openFileDescriptor(uri, "r") ?: throw IOException("cannot open $uri")
    private val stream = FileInputStream(pfd.fileDescriptor)
    private val ch: FileChannel = stream.channel
    override val size: Long = pfd.statSize.takeIf { it > 0 } ?: ch.size()
    override val description: String = uri.lastPathSegment ?: "IPSW"

    override fun readFully(pos: Long, len: Int): ByteArray {
        val b = ByteBuffer.allocate(len)
        var p = pos
        while (b.hasRemaining()) {
            val r = ch.read(b, p)
            if (r < 0) throw IOException("short read at $pos")
            p += r
        }
        return b.array()
    }

    override fun open(pos: Long, len: Long): InputStream = object : InputStream() {
        private var p = pos
        private var left = len
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }
        override fun read(b: ByteArray, off: Int, n: Int): Int {
            if (left <= 0) return -1
            val r = ch.read(ByteBuffer.wrap(b, off, minOf(n.toLong(), left).toInt()), p)
            if (r <= 0) return -1
            p += r
            left -= r
            return r
        }
    }

    override fun close() {
        runCatching { stream.close() }
        runCatching { pfd.close() }
    }
}
