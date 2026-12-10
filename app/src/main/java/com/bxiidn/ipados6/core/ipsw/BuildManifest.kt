package com.bxiidn.ipados6.core.ipsw

import com.bxiidn.ipados6.core.zip.toHex
import java.io.InputStream

/** One component of a build identity: where it is in the IPSW and the digest Apple signs for it. */
data class Component(val name: String, val path: String, val digest: ByteArray?) {
    /** The digest's algorithm by its length: SHA-1 (20), SHA-256 (32) or SHA-384 (48). */
    val digestAlgorithm: String?
        get() = when (digest?.size) {
            20 -> "SHA-1"
            32 -> "SHA-256"
            48 -> "SHA-384"
            else -> null
        }
    val digestHex: String? get() = digest?.toHex()

    override fun equals(other: Any?) = other is Component && other.name == name && other.path == path
    override fun hashCode() = name.hashCode() * 31 + path.hashCode()
}

data class BuildIdentity(
    val deviceClass: String,
    val restoreBehavior: String,
    val variant: String,
    val chipId: Long?,
    val boardId: Long?,
    val components: Map<String, Component>,
)

/** BuildManifest.plist of an IPSW. */
class BuildManifest(
    val productVersion: String,
    val productBuildVersion: String,
    val supportedProductTypes: List<String>,
    val identities: List<BuildIdentity>,
) {
    /** The erase-install identity for a board (for example "j820ap"), or the first erase identity. */
    fun eraseIdentity(deviceClass: String? = null): BuildIdentity? {
        val erase = identities.filter { it.restoreBehavior.equals("Erase", true) && !it.variant.contains("Research", true) }
        return erase.firstOrNull { deviceClass != null && it.deviceClass.equals(deviceClass, true) } ?: erase.firstOrNull()
    }

    val deviceClasses: List<String> get() = identities.map { it.deviceClass }.filter { it.isNotEmpty() }.distinct()

    companion object {
        fun parse(input: InputStream): BuildManifest {
            val root = Plist.parse(input).asMap()
            val ids = root["BuildIdentities"].asList().map { idAny ->
                val id = idAny.asMap()
                val info = id["Info"].asMap()
                val manifest = id["Manifest"].asMap()
                val comps = LinkedHashMap<String, Component>()
                for ((name, cAny) in manifest) {
                    val c = cAny.asMap()
                    val path = c["Info"].asMap()["Path"] as? String ?: continue
                    comps[name] = Component(name, path, c["Digest"] as? ByteArray)
                }
                BuildIdentity(
                    deviceClass = info["DeviceClass"] as? String ?: "",
                    restoreBehavior = info["RestoreBehavior"] as? String ?: "",
                    variant = info["Variant"] as? String ?: "",
                    chipId = parseHexOrLong(id["ApChipID"]),
                    boardId = parseHexOrLong(id["ApBoardID"]),
                    components = comps,
                )
            }
            return BuildManifest(
                productVersion = root["ProductVersion"] as? String ?: "",
                productBuildVersion = root["ProductBuildVersion"] as? String ?: "",
                supportedProductTypes = root["SupportedProductTypes"].asList().filterIsInstance<String>(),
                identities = ids,
            )
        }

        private fun parseHexOrLong(v: Any?): Long? = when (v) {
            is Long -> v
            is String -> if (v.startsWith("0x", true)) v.substring(2).toLongOrNull(16) else v.toLongOrNull()
            else -> null
        }
    }
}

/**
 * Which members a hosted kernel setup takes from an IPSW, by BuildManifest component name. The same selection the
 * reference project's iOS 27 profile makes (its setup/hosted27.json): the OS volume, the cryptexes, their trust caches,
 * the kernelcache and the device tree. The restore ramdisks, baseband and SEP firmware are not needed.
 */
object HostedSelection {
    val components = listOf(
        "OS" to "os",
        "Cryptex1,SystemOS" to "systemos",
        "Cryptex1,AppOS" to "app",
        "StaticTrustCache" to "trust-static",
        "Cryptex1,SystemTrustCache" to "trust-system",
        "Cryptex1,AppTrustCache" to "trust-app",
        "KernelCache" to "kernelcache",
        "DeviceTree" to "devicetree",
        // the sealed volumes' root hashes: the image set carries them (OneiOS image format 1, trust/*.root_hash)
        "SystemVolume" to "roothash-os",
        "Cryptex1,SystemVolume" to "roothash-system",
        "Cryptex1,AppVolume" to "roothash-app",
    )

    data class Pick(val role: String, val component: Component)

    fun pick(identity: BuildIdentity): List<Pick> =
        components.mapNotNull { (name, role) -> identity.components[name]?.let { Pick(role, it) } }
            .distinctBy { it.component.path }
}
