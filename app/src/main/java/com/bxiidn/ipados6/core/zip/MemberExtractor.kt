package com.bxiidn.ipados6.core.zip

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.CRC32

/** What came out of one member: its CRC-32 against the directory's, and the digests the caller asked for. */
data class ExtractResult(val crcOk: Boolean, val crc: Long, val digests: Map<String, String>)

/**
 * Copies one member to a file, computing CRC-32 (always) and the given message digests on the way.
 * A stored member continues where a partial file left off (its bytes are hashed again first); a deflated one restarts.
 */
object MemberExtractor {

    fun interface Progress {
        /** Called with bytes written so far; return false to stop (the partial file stays for a later resume). */
        fun onBytes(done: Long, total: Long): Boolean
    }

    class Stopped : IOException("stopped")

    fun extract(
        dir: ZipDirectory,
        member: ZipMember,
        out: File,
        digestAlgorithms: List<String> = emptyList(),
        progress: Progress = Progress { _, _ -> true },
    ): ExtractResult {
        val crc = CRC32()
        val mds = digestAlgorithms.associateWith { MessageDigest.getInstance(it) }
        val buf = ByteArray(1 shl 20)
        out.parentFile?.mkdirs()

        var have = if (member.method == 0 && out.exists() && out.length() <= member.size) out.length() else 0L
        if (have > 0) {
            FileInputStream(out).use { ins ->
                var left = have
                while (left > 0) {
                    val r = ins.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (r < 0) break
                    crc.update(buf, 0, r)
                    mds.values.forEach { it.update(buf, 0, r) }
                    left -= r
                }
            }
        } else if (out.exists()) {
            out.delete()
            have = 0
        }

        dir.openMember(member, have).use { ins ->
            FileOutputStream(out, have > 0).use { os ->
                var done = have
                var lastReport = 0L
                while (true) {
                    val r = ins.read(buf)
                    if (r < 0) break
                    os.write(buf, 0, r)
                    crc.update(buf, 0, r)
                    mds.values.forEach { it.update(buf, 0, r) }
                    done += r
                    if (done - lastReport >= (1 shl 20) || done == member.size) {
                        lastReport = done
                        if (!progress.onBytes(done, member.size)) throw Stopped()
                    }
                }
                if (done != member.size) throw IOException("${member.name}: got $done of ${member.size} bytes")
            }
        }
        val digests = mds.mapValues { (_, md) -> md.digest().toHex() }
        return ExtractResult(crc.value == member.crc32, crc.value, digests)
    }
}

fun ByteArray.toHex(): String {
    val hex = "0123456789abcdef"
    val sb = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xff
        sb.append(hex[v ushr 4]).append(hex[v and 0xf])
    }
    return sb.toString()
}
