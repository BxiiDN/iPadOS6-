package com.bxiidn.ipados6.core.catalog

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class CatalogState(
    val loading: Boolean = false,
    val byMajor: Map<Int, List<Firmware>> = emptyMap(),
    val fetchedAt: Long = 0,
    val error: String? = null,
    val failedModels: List<String> = emptyList(),
)

/**
 * The firmware catalog. The index of IPSWs comes from the public ipsw.me API (it lists Apple's own download URLs,
 * sizes, hashes and signing status); every file is then downloaded from Apple's server. The last answer is kept on
 * the device so the catalog opens offline.
 */
class CatalogRepository(private val context: Context, private val cacheFile: File) {

    /** iPad models queried. Their IPSWs together cover iPadOS 16 to the newest release. */
    val models = listOf("iPad17,3", "iPad17,1", "iPad16,3", "iPad16,5", "iPad14,3", "iPad13,4", "iPad13,16", "iPad8,1")

    private val flow = MutableStateFlow(loadCache())
    val state: StateFlow<CatalogState> = flow

    private val profiles = HashMap<Int, VersionProfile>()

    fun profile(major: Int): VersionProfile = profiles.getOrPut(major) {
        runCatching {
            context.assets.open("profiles/ipados-$major.json").bufferedReader().use { VersionProfile.parse(it.readText()) }
        }.getOrElse { VersionProfile.unknown(major) }
    }

    suspend fun refresh() {
        flow.value = flow.value.copy(loading = true, error = null)
        val failed = ArrayList<String>()
        val all = coroutineScope {
            models.map { id ->
                async(Dispatchers.IO) {
                    runCatching { IpswMeParser.parseDevice(get("https://api.ipsw.me/v4/device/$id?type=ipsw")) }
                        .onFailure { synchronized(failed) { failed += id } }
                        .getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
        if (all.isEmpty()) {
            flow.value = flow.value.copy(loading = false, error = "Katalog tidak bisa diambil. Periksa koneksi internet.", failedModels = failed)
            return
        }
        val grouped = CatalogFilter.group(all)
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) { saveCache(grouped.values.flatten(), now) }
        flow.value = CatalogState(false, grouped, now, null, failed)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", USER_AGENT)
        try {
            if (c.responseCode != 200) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun saveCache(list: List<Firmware>, at: Long) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        cacheFile.writeText(JSONObject().put("fetchedAt", at).put("firmwares", arr).toString())
    }

    private fun loadCache(): CatalogState = runCatching {
        val o = JSONObject(cacheFile.readText())
        val arr = o.getJSONArray("firmwares")
        val list = List(arr.length()) { Firmware.fromJson(arr.getJSONObject(it)) }
        CatalogState(false, CatalogFilter.group(list), o.optLong("fetchedAt"))
    }.getOrDefault(CatalogState())

    fun find(identifier: String, build: String): Firmware? =
        flow.value.byMajor.values.flatten().firstOrNull { it.identifier == identifier && it.build == build }

    companion object {
        const val USER_AGENT = "iPadOS6/0.1 (Android; open source; no telemetry)"
    }
}
