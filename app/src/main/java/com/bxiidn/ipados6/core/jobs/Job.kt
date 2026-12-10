package com.bxiidn.ipados6.core.jobs

import com.bxiidn.ipados6.core.catalog.Firmware
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class JobKind {
    /** The whole IPSW from Apple's server into downloads/, resumable. */
    DOWNLOAD,
    /** Firmware members into systems/<id>/firmware, from Apple's server (Range) or a local IPSW. */
    INSTALL,
}

enum class JobState { QUEUED, RUNNING, PAUSED, VERIFYING, DONE, FAILED, CANCELED;
    val active: Boolean get() = this == QUEUED || this == RUNNING || this == VERIFYING
    val finished: Boolean get() = this == DONE || this == FAILED || this == CANCELED
}

data class Job(
    val id: String,
    val kind: JobKind,
    val title: String,
    val firmware: Firmware?,
    /** URL (remote) or absolute path of a local IPSW. */
    val source: String,
    /** Download: target file. Install: system id. */
    val target: String,
    val state: JobState = JobState.QUEUED,
    val done: Long = 0,
    val total: Long = 0,
    val bytesPerSecond: Long = 0,
    val message: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    val fraction: Float get() = if (total > 0) (done.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f
    val isRemote: Boolean get() = source.startsWith("https://")

    fun toJson(): JSONObject = JSONObject().put("id", id).put("kind", kind.name).put("title", title)
        .put("firmware", firmware?.toJson()).put("source", source).put("target", target).put("state", state.name)
        .put("done", done).put("total", total).put("message", message).put("createdAt", createdAt)

    companion object {
        fun fromJson(o: JSONObject) = Job(
            id = o.getString("id"),
            kind = JobKind.valueOf(o.getString("kind")),
            title = o.getString("title"),
            firmware = o.optJSONObject("firmware")?.let { Firmware.fromJson(it) },
            source = o.getString("source"),
            target = o.getString("target"),
            // A job that was running when the app was killed continues as paused: the user resumes it.
            state = JobState.valueOf(o.getString("state")).let { if (it.active) JobState.PAUSED else it },
            done = o.optLong("done"),
            total = o.optLong("total"),
            message = o.optString("message"),
            createdAt = o.optLong("createdAt"),
        )
    }
}

/** The job list, kept in files/state/jobs.json so downloads and installs survive the app being closed. */
class JobStore(private val file: File) {
    private val flow = MutableStateFlow(load())
    val jobs: StateFlow<List<Job>> = flow
    private var lastSave = 0L

    private fun load(): List<Job> = runCatching {
        val a = JSONArray(file.readText())
        List(a.length()) { Job.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun put(job: Job, persist: Boolean = true) {
        val l = flow.value.toMutableList()
        val i = l.indexOfFirst { it.id == job.id }
        if (i >= 0) l[i] = job else l.add(0, job)
        flow.value = l
        val now = System.currentTimeMillis()
        if (persist || now - lastSave > 3000) {
            lastSave = now
            save(l)
        }
    }

    @Synchronized
    fun update(id: String, persist: Boolean = true, f: (Job) -> Job): Job? {
        val j = get(id) ?: return null
        val n = f(j)
        put(n, persist)
        return n
    }

    fun get(id: String): Job? = flow.value.firstOrNull { it.id == id }

    @Synchronized
    fun remove(id: String) {
        val l = flow.value.filterNot { it.id == id }
        flow.value = l
        save(l)
    }

    private fun save(l: List<Job>) {
        val a = JSONArray()
        l.forEach { a.put(it.toJson()) }
        val tmp = File(file.path + ".tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(file)
    }
}
