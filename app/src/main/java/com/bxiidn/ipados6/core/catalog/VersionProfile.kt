package com.bxiidn.ipados6.core.catalog

import com.bxiidn.ipados6.core.Status
import org.json.JSONObject

/**
 * What this app knows about running one iPadOS major release on the hosted XNU path: the kernel, runtime and GPU
 * profile, the iPad identity to install, and its status. One file per major in assets/profiles. No version is
 * assumed compatible because it is arm64: a major without a hosted kernel profile says so.
 */
data class VersionProfile(
    val major: Int,
    val title: String,
    val status: Status,
    val kernel: Layer,
    val runtime: Layer,
    val gpu: Layer,
    val preferredModels: List<String>,
    val board: String?,
    val encryptedOs: Boolean,
    val minRamMb: Int,
    val installGb: Int,
    val dataDiskGb: Int,
    val blockers: List<String>,
    val notes: String,
) {
    data class Layer(val name: String, val status: Status, val detail: String)

    companion object {
        fun parse(text: String): VersionProfile {
            val o = JSONObject(text)
            fun layer(k: String): Layer {
                val l = o.getJSONObject(k)
                return Layer(l.getString("name"), Status.parse(l.getString("status")), l.optString("detail"))
            }
            val models = o.optJSONArray("preferredModels")
            val blockers = o.optJSONArray("blockers")
            return VersionProfile(
                major = o.getInt("major"),
                title = o.getString("title"),
                status = Status.parse(o.getString("status")),
                kernel = layer("kernel"),
                runtime = layer("runtime"),
                gpu = layer("gpu"),
                preferredModels = List(models?.length() ?: 0) { models!!.getString(it) },
                board = o.optStringOrNull("board"),
                encryptedOs = o.optBoolean("encryptedOs"),
                minRamMb = o.optInt("minRamMb", 4096),
                installGb = o.optInt("installGb", 20),
                dataDiskGb = o.optInt("dataDiskGb", 32),
                blockers = List(blockers?.length() ?: 0) { blockers!!.getString(it) },
                notes = o.optString("notes"),
            )
        }

        /** A major this build has no file for (a later iPadOS): listed, never claimed to work. */
        fun unknown(major: Int) = VersionProfile(
            major = major,
            title = "iPadOS $major",
            status = Status.UNTESTED,
            kernel = Layer("Tidak ada profil kernel", Status.UNTESTED, "Belum ada profil XNU hosted untuk versi ini."),
            runtime = Layer("Tidak ada runtime", Status.UNTESTED, "Engine hosted belum dibundel."),
            gpu = Layer("Tidak ada jalur GPU", Status.UNTESTED, "Belum ada plug-in Metal untuk versi ini."),
            preferredModels = emptyList(),
            board = null,
            encryptedOs = true,
            minRamMb = 4096,
            installGb = 30,
            dataDiskGb = 32,
            blockers = listOf("Versi ini lebih baru dari profil yang dikenal aplikasi."),
            notes = "Muncul otomatis dari katalog. Profil dibuat setelah ada kernel yang teruji.",
        )
    }
}
