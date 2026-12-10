package com.bxiidn.ipados6.core.engine

import com.bxiidn.ipados6.core.Status
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A kept crash: a kernel panic, an engine fault, or an abnormal exit, with the log lines before it. */
data class CrashRecord(val file: File, val time: Long, val kind: String, val title: String)

/**
 * The kernel panic and crash logger. Every engine run is inspected; a panic line of XNU, a fatal signal line of
 * xnuhost, or an abnormal exit is written to files/crashes with the last lines of the log, so it survives the restart
 * that crash recovery makes.
 */
class CrashStore(private val dir: File) {
    private val flow = MutableStateFlow(scan())
    val records: StateFlow<List<CrashRecord>> = flow

    init { dir.mkdirs() }

    private fun scan(): List<CrashRecord> = (dir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".txt") }.map { f ->
        val first = runCatching { f.bufferedReader().use { it.readLine() } }.getOrNull() ?: ""
        val kind = f.name.substringAfter('-').substringBefore('.').substringAfter('-')
        CrashRecord(f, f.lastModified(), kind, first.removePrefix("# "))
    }.sortedByDescending { it.time }

    fun inspect(run: EngineRun, lines: List<String>) {
        val panicIdx = lines.indexOfFirst { PANIC.containsMatchIn(it) }
        val fatalIdx = lines.indexOfFirst { it.startsWith("xnuhost !!") }
        val abnormal = run.exitCode != null && run.exitCode != 0 && run.exitCode != 143 && run.kind != "host-info" && run.status == Status.FAILED
        val (kind, title) = when {
            panicIdx >= 0 -> "panic" to lines[panicIdx].trim()
            fatalIdx >= 0 -> "fatal" to lines[fatalIdx].trim()
            abnormal -> "exit" to "${run.kind}: ${Engine.describeExit(run.exitCode)}"
            else -> return
        }
        val at = maxOf(panicIdx, fatalIdx).let { if (it < 0) lines.size else it }
        val from = maxOf(0, at - 400)
        val body = buildString {
            appendLine("# $title")
            appendLine("waktu: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(run.startedAt))}")
            appendLine("jenis: $kind · run: ${run.kind} · exit: ${run.exitCode} (${Engine.describeExit(run.exitCode)}) · ${run.millis} ms")
            appendLine("argumen: ${run.args.joinToString(" ")}")
            appendLine("log lengkap: ${run.logFile.absolutePath}")
            appendLine()
            lines.subList(from, lines.size).forEach { appendLine(it) }
        }
        val f = File(dir, "${run.startedAt}-$kind.txt")
        f.writeText(body)
        (dir.listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }.drop(50).forEach { it.delete() }
        flow.value = scan()
    }

    fun delete(r: CrashRecord) {
        r.file.delete()
        flow.value = scan()
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
        flow.value = scan()
    }

    companion object {
        /** XNU's panic line ("panic(cpu 0 caller 0x...)"), its debugger entry, and the hosted kernel's own panic marker. */
        val PANIC = Regex("""panic\(cpu|Kernel panic|Debugger called: <panic>|KERNEL PANIC|panicked""", RegexOption.IGNORE_CASE)
    }
}
