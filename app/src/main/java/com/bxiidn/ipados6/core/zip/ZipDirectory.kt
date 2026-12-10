package com.bxiidn.ipados6.core.zip

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** One member of a ZIP archive as its central directory describes it. */
data class ZipMember(
    val name: String,
    val method: Int,
    val crc32: Long,
    val compressedSize: Long,
    val size: Long,
    val localHeaderOffset: Long,
) {
    val isDirectory: Boolean get() = name.endsWith("/")
}

/**
 * Reads the central directory of a ZIP (with ZIP64, which every IPSW over 4 GiB uses) from a [RandomSource].
 * Only the directory and the members that are asked for are read, so this works the same over HTTP Range.
 */
class ZipDirectory private constructor(private val source: RandomSource, val members: List<ZipMember>) {

    private val byName = members.associateBy { it.name }

    operator fun get(name: String): ZipMember? = byName[name]

    /** Offset of the member's data, after its local header. */
    fun dataOffset(m: ZipMember): Long {
        val h = le(source.readFully(m.localHeaderOffset, 30))
        if (h.getInt(0) != LOCAL_SIG) throw IOException("bad local header for ${m.name}")
        val nameLen = h.getShort(26).toInt() and 0xffff
        val extraLen = h.getShort(28).toInt() and 0xffff
        return m.localHeaderOffset + 30 + nameLen + extraLen
    }

    /** The member's uncompressed bytes, starting at uncompressed offset [skip] (only for stored members). */
    fun openMember(m: ZipMember, skip: Long = 0): InputStream {
        val start = dataOffset(m)
        return when (m.method) {
            0 -> {
                require(skip in 0..m.size)
                if (m.size - skip == 0L) java.io.ByteArrayInputStream(ByteArray(0)) else source.open(start + skip, m.size - skip)
            }
            8 -> {
                require(skip == 0L) { "a deflated member is read from its start" }
                if (m.compressedSize == 0L) java.io.ByteArrayInputStream(ByteArray(0))
                else InflaterInputStream(source.open(start, m.compressedSize), Inflater(true), 1 shl 16)
            }
            else -> throw IOException("ZIP method ${m.method} of ${m.name} is not supported")
        }
    }

    companion object {
        private const val EOCD_SIG = 0x06054b50
        private const val ZIP64_LOCATOR_SIG = 0x07064b50
        private const val ZIP64_EOCD_SIG = 0x06064b50
        private const val CENTRAL_SIG = 0x02014b50
        private const val LOCAL_SIG = 0x04034b50

        private fun le(b: ByteArray): ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)

        fun read(source: RandomSource): ZipDirectory {
            val size = source.size
            val tailLen = minOf(size, 65_557L).toInt()
            val tailStart = size - tailLen
            val tail = source.readFully(tailStart, tailLen)
            val tb = le(tail)
            var eocd = -1
            for (i in tailLen - 22 downTo 0) {
                if (tb.getInt(i) == EOCD_SIG) { eocd = i; break }
            }
            if (eocd < 0) throw IOException("not a ZIP archive: no end of central directory in ${source.description}")

            var entries = (tb.getShort(eocd + 10).toInt() and 0xffff).toLong()
            var cdSize = tb.getInt(eocd + 12).toLong() and 0xffffffffL
            var cdOffset = tb.getInt(eocd + 16).toLong() and 0xffffffffL

            val locator = eocd - 20
            if (locator >= 0 && tb.getInt(locator) == ZIP64_LOCATOR_SIG) {
                val z64Offset = tb.getLong(locator + 8)
                val z = le(source.readFully(z64Offset, 56))
                if (z.getInt(0) != ZIP64_EOCD_SIG) throw IOException("bad ZIP64 end of central directory")
                entries = z.getLong(32)
                cdSize = z.getLong(40)
                cdOffset = z.getLong(48)
            }
            if (cdSize > 256L * 1024 * 1024) throw IOException("central directory too large")

            val cd = le(source.readFully(cdOffset, cdSize.toInt()))
            val list = ArrayList<ZipMember>(entries.toInt().coerceAtMost(100_000))
            var p = 0
            for (i in 0 until entries) {
                if (cd.getInt(p) != CENTRAL_SIG) throw IOException("bad central directory entry $i")
                val method = cd.getShort(p + 10).toInt() and 0xffff
                val crc = cd.getInt(p + 16).toLong() and 0xffffffffL
                var csize = cd.getInt(p + 20).toLong() and 0xffffffffL
                var usize = cd.getInt(p + 24).toLong() and 0xffffffffL
                val nameLen = cd.getShort(p + 28).toInt() and 0xffff
                val extraLen = cd.getShort(p + 30).toInt() and 0xffff
                val commentLen = cd.getShort(p + 32).toInt() and 0xffff
                var offset = cd.getInt(p + 42).toLong() and 0xffffffffL
                val nameBytes = ByteArray(nameLen)
                cd.position(p + 46)
                cd.get(nameBytes)
                val name = String(nameBytes, Charsets.UTF_8)

                // ZIP64 extended information: only the fields that are 0xFFFFFFFF in the fixed part, in this order.
                var e = p + 46 + nameLen
                val eEnd = e + extraLen
                while (e + 4 <= eEnd) {
                    val id = cd.getShort(e).toInt() and 0xffff
                    val len = cd.getShort(e + 2).toInt() and 0xffff
                    if (id == 0x0001) {
                        var q = e + 4
                        if (usize == 0xffffffffL) { usize = cd.getLong(q); q += 8 }
                        if (csize == 0xffffffffL) { csize = cd.getLong(q); q += 8 }
                        if (offset == 0xffffffffL) { offset = cd.getLong(q) }
                    }
                    e += 4 + len
                }
                list += ZipMember(name, method, crc, csize, usize, offset)
                p += 46 + nameLen + extraLen + commentLen
            }
            return ZipDirectory(source, list)
        }
    }
}
