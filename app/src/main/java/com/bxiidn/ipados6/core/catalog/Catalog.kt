package com.bxiidn.ipados6.core.catalog

import org.json.JSONArray
import org.json.JSONObject

/** One signed or unsigned IPSW for one iPad model, as the catalog index lists it. The file itself is on Apple's server. */
data class Firmware(
    val identifier: String,
    val modelName: String,
    val version: String,
    val build: String,
    val url: String,
    val bytes: Long,
    val sha1: String?,
    val sha256: String?,
    val md5: String?,
    val releaseDate: String?,
    val signed: Boolean,
) {
    val major: Int get() = version.substringBefore('.').toIntOrNull() ?: 0
    val fileName: String get() = url.substringAfterLast('/')
    /** Only Apple's own hosts are accepted as download sources. */
    val isAppleHost: Boolean
        get() = Regex("^https://([a-z0-9-]+\\.)*(apple\\.com|cdn-apple\\.com)/").containsMatchIn(url)

    fun toJson(): JSONObject = JSONObject()
        .put("identifier", identifier).put("modelName", modelName).put("version", version).put("build", build)
        .put("url", url).put("bytes", bytes).put("sha1", sha1).put("sha256", sha256).put("md5", md5)
        .put("releaseDate", releaseDate).put("signed", signed)

    companion object {
        fun fromJson(o: JSONObject) = Firmware(
            identifier = o.getString("identifier"),
            modelName = o.optString("modelName"),
            version = o.getString("version"),
            build = o.getString("build"),
            url = o.getString("url"),
            bytes = o.optLong("bytes"),
            sha1 = o.optStringOrNull("sha1"),
            sha256 = o.optStringOrNull("sha256"),
            md5 = o.optStringOrNull("md5"),
            releaseDate = o.optStringOrNull("releaseDate"),
            signed = o.optBoolean("signed"),
        )
    }
}

fun JSONObject.optStringOrNull(k: String): String? =
    if (!has(k) || isNull(k)) null else optString(k).takeIf { it.isNotBlank() && it != "null" }

/** Parses the ipsw.me v4 answer for one device: {"name":..., "identifier":..., "firmwares":[...]}. */
object IpswMeParser {
    fun parseDevice(text: String): List<Firmware> {
        val o = JSONObject(text)
        val name = o.optString("name")
        val id = o.optString("identifier")
        val arr = o.optJSONArray("firmwares") ?: JSONArray()
        val out = ArrayList<Firmware>(arr.length())
        for (i in 0 until arr.length()) {
            val f = arr.getJSONObject(i)
            val url = f.optString("url")
            if (url.isBlank() || !url.endsWith(".ipsw")) continue
            out += Firmware(
                identifier = f.optString("identifier", id),
                modelName = name,
                version = f.optString("version"),
                build = f.optString("buildid"),
                url = url,
                bytes = f.optLong("filesize"),
                sha1 = f.optStringOrNull("sha1sum"),
                sha256 = f.optStringOrNull("sha256sum"),
                md5 = f.optStringOrNull("md5sum"),
                releaseDate = f.optStringOrNull("releasedate"),
                signed = f.optBoolean("signed"),
            )
        }
        return out
    }
}

/** The versions the catalog shows: iPadOS 16, 17, 18, 26, 27 and every later major. */
object CatalogFilter {
    val listedMajors = setOf(16, 17, 18, 26, 27)
    fun isListed(major: Int) = major in listedMajors || major > 27

    fun group(all: List<Firmware>): Map<Int, List<Firmware>> =
        all.filter { isListed(it.major) && it.isAppleHost }
            .distinctBy { it.identifier + "|" + it.build }
            .groupBy { it.major }
            .toSortedMap(compareByDescending { it })
            .mapValues { (_, l) -> l.sortedWith(compareByDescending<Firmware> { versionKey(it.version) }.thenBy { it.identifier }) }

    /** "17.7.10" -> comparable key. */
    fun versionKey(v: String): Long {
        val p = v.split('.').map { it.toIntOrNull() ?: 0 } + listOf(0, 0, 0)
        return p[0] * 1_000_000L + p[1] * 1_000L + p[2]
    }
}
