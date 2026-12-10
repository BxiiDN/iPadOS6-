package com.bxiidn.ipados6.core.zip

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/** Bytes that can be read at any offset: a local IPSW file, or an IPSW on Apple's server read with HTTP Range. */
interface RandomSource : Closeable {
    val size: Long
    val description: String

    /** Reads exactly [len] bytes at [pos]. */
    fun readFully(pos: Long, len: Int): ByteArray

    /** A stream of [len] bytes starting at [pos]. */
    fun open(pos: Long, len: Long): InputStream
}

class FileSource(private val file: File) : RandomSource {
    private val raf = RandomAccessFile(file, "r")
    override val size: Long = raf.length()
    override val description: String = file.name

    override fun readFully(pos: Long, len: Int): ByteArray {
        val b = ByteArray(len)
        synchronized(raf) {
            raf.seek(pos)
            raf.readFully(b)
        }
        return b
    }

    override fun open(pos: Long, len: Long): InputStream = object : InputStream() {
        private val f = RandomAccessFile(file, "r").also { it.seek(pos) }
        private var left = len
        override fun read(): Int {
            if (left <= 0) return -1
            val v = f.read()
            if (v >= 0) left--
            return v
        }
        override fun read(b: ByteArray, off: Int, n: Int): Int {
            if (left <= 0) return -1
            val r = f.read(b, off, minOf(n.toLong(), left).toInt())
            if (r > 0) left -= r
            return r
        }
        override fun close() = f.close()
    }

    override fun close() = raf.close()
}

/**
 * An HTTP resource read with Range requests. Apple's CDN (updates.cdn-apple.com) answers ranges, so the app can take
 * only the members of an IPSW it needs instead of the whole file.
 */
class HttpRangeSource(private val url: String, private val userAgent: String) : RandomSource {
    override val description: String = url.substringAfterLast('/')
    override val size: Long = probeSize()

    private fun connect(range: String?): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", userAgent)
        c.setRequestProperty("Accept-Encoding", "identity")
        if (range != null) c.setRequestProperty("Range", range)
        return c
    }

    private fun probeSize(): Long {
        val c = connect("bytes=0-0")
        try {
            val code = c.responseCode
            if (code == 206) {
                val cr = c.getHeaderField("Content-Range") ?: throw IOException("no Content-Range from $description")
                return cr.substringAfterLast('/').trim().toLong()
            }
            if (code == 200) throw IOException("server ignores Range requests ($description)")
            throw IOException("HTTP $code for $description")
        } finally {
            c.disconnect()
        }
    }

    override fun readFully(pos: Long, len: Int): ByteArray {
        open(pos, len.toLong()).use { s ->
            val b = ByteArray(len)
            var o = 0
            while (o < len) {
                val r = s.read(b, o, len - o)
                if (r < 0) throw IOException("short read at $pos from $description")
                o += r
            }
            return b
        }
    }

    override fun open(pos: Long, len: Long): InputStream {
        require(len > 0)
        val c = connect("bytes=$pos-${pos + len - 1}")
        val code = c.responseCode
        if (code != 206) {
            c.disconnect()
            throw IOException("HTTP $code for a range of $description")
        }
        return object : java.io.FilterInputStream(c.inputStream) {
            override fun close() {
                try { super.close() } finally { c.disconnect() }
            }
        }
    }

    override fun close() {}
}
