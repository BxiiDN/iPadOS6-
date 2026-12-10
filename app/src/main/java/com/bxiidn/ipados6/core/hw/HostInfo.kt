package com.bxiidn.ipados6.core.hw

import org.json.JSONObject

/** JNI entry points (app/src/main/cpp). Each returns JSON text. */
object NativeProbes {
    val loaded: Boolean = runCatching { System.loadLibrary("ipados6native") }.isSuccess

    @JvmStatic external fun cpuJson(): String
    @JvmStatic external fun kernelJson(): String
    @JvmStatic external fun kgslJson(): String
    @JvmStatic external fun vulkanJson(): String
}

data class CpuCore(val index: Int, val midr: String, val maxKhz: Long?) {
    /** Implementer/part from MIDR_EL1, for example "Qualcomm 0x804" (Kryo Gold) or "ARM Cortex-A77". */
    val label: String
        get() {
            val v = midr.removePrefix("0x").toLongOrNull(16) ?: return "?"
            val impl = (v shr 24) and 0xff
            val part = (v shr 4) and 0xfff
            val name = when (impl to part) {
                0x41L to 0xd05L -> "Cortex-A55"
                0x41L to 0xd0bL -> "Cortex-A76"
                0x41L to 0xd0dL -> "Cortex-A77"
                0x41L to 0xd41L -> "Cortex-A78"
                0x41L to 0xd44L -> "Cortex-X1"
                0x51L to 0x804L -> "Kryo 4xx/5xx Gold"
                0x51L to 0x805L -> "Kryo 4xx/5xx Silver"
                else -> String.format("impl 0x%02x part 0x%03x", impl, part)
            }
            return name
        }
}

data class CpuInfo(val features: Set<String>, val cores: List<CpuCore>, val pageSize: Int) {
    val hasPac get() = "paca" in features && "pacg" in features
    val hasLse get() = "atomics" in features
    val hasRcpc get() = "lrcpc" in features
    val hasFp16 get() = "fphp" in features && "asimdhp" in features
    val hasDot get() = "asimddp" in features
    val hasRdm get() = "asimdrdm" in features
    val hasDcCvap get() = "dcpop" in features

    /** The cores the reference engine needs for native execution of iOS userland (README "How it works"). */
    val missingForNativeEl0: List<String>
        get() = buildList {
            if (!hasLse) add("LSE atomics")
            if (!hasRdm) add("RDM")
            if (!hasDot) add("dot product")
            if (!hasFp16) add("FP16")
            if (!hasRcpc) add("RCpc")
            if (!hasDcCvap) add("DC CVAP")
        }

    val isa: String get() = when {
        hasPac -> "ARMv8.3+ (PAC ada)"
        hasLse && hasRcpc && hasDot -> "ARMv8.2 (tanpa PAC)"
        hasLse -> "ARMv8.1"
        else -> "ARMv8.0"
    }

    companion object {
        fun parse(text: String): CpuInfo {
            val o = JSONObject(text)
            val f = o.getJSONArray("features")
            val c = o.getJSONArray("cores")
            return CpuInfo(
                features = (0 until f.length()).map { f.getString(it) }.toSet(),
                cores = (0 until c.length()).map {
                    val x = c.getJSONObject(it)
                    CpuCore(x.getInt("index"), x.optString("midr"), x.optString("maxKhz").toLongOrNull())
                },
                pageSize = o.optInt("pageSize", 4096),
            )
        }
    }
}

data class KernelInfo(
    val release: String,
    val version: String,
    val memfd: String,
    val udmabuf: String,
    val maxMapCount: String,
    val nprocLimit: Long?,
) {
    /** {major, minor} of the release, for example 4.19.157-perf -> (4, 19). */
    val majorMinor: Pair<Int, Int>?
        get() = Regex("^(\\d+)\\.(\\d+)").find(release)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }

    fun atLeast(major: Int, minor: Int): Boolean? = majorMinor?.let { (a, b) -> a > major || (a == major && b >= minor) }

    companion object {
        fun parse(text: String): KernelInfo {
            val o = JSONObject(text)
            return KernelInfo(
                release = o.optString("release"),
                version = o.optString("version"),
                memfd = o.optString("memfd"),
                udmabuf = o.optString("udmabuf"),
                maxMapCount = o.optString("maxMapCount"),
                nprocLimit = o.optJSONObject("rlimitNproc")?.optLong("cur"),
            )
        }
    }
}

data class ImportResult(val ok: Boolean, val error: String?) {
    companion object {
        fun parse(o: JSONObject?): ImportResult? = o?.let { ImportResult(it.optBoolean("ok"), it.optString("error").takeIf { e -> e.isNotBlank() }) }
    }
}

data class KgslInfo(
    val open: Boolean,
    val error: String?,
    val chipId: String?,
    val gmemBytes: Long?,
    val importAnon: ImportResult?,
    val importMemfd: ImportResult?,
) {
    /** Adreno generation from the chip id 0xMMmmpp..: (6, 5) for an Adreno 650. */
    val adreno: Pair<Int, Int>?
        get() = chipId?.removePrefix("0x")?.toLongOrNull(16)?.let { ((it shr 24) and 0xff).toInt() to ((it shr 16) and 0xff).toInt() }

    val adrenoName: String? get() = adreno?.let { (a, b) -> "Adreno ${a}${b}0" }

    companion object {
        fun parse(text: String): KgslInfo {
            val o = JSONObject(text)
            return KgslInfo(
                open = o.optBoolean("open"),
                error = o.optString("error").takeIf { it.isNotBlank() },
                chipId = o.optString("chipId").takeIf { it.isNotBlank() },
                gmemBytes = if (o.has("gmemBytes")) o.optLong("gmemBytes") else null,
                importAnon = ImportResult.parse(o.optJSONObject("importAnon")),
                importMemfd = ImportResult.parse(o.optJSONObject("importMemfd")),
            )
        }
    }
}

data class VulkanDevice(
    val name: String,
    val api: String,
    val driverVersion: Long,
    val ids: String,
    val heaps: List<Pair<Long, Boolean>>,
    val extensionCount: Int,
    val keyExtensions: Map<String, Boolean>,
)

data class VulkanInfo(val loaded: Boolean, val instanceVersion: String?, val devices: List<VulkanDevice>, val error: String?) {
    companion object {
        fun parse(text: String): VulkanInfo {
            val o = JSONObject(text)
            val arr = o.optJSONArray("devices")
            val devs = (0 until (arr?.length() ?: 0)).map { i ->
                val d = arr!!.getJSONObject(i)
                val h = d.optJSONArray("heaps")
                val k = d.optJSONObject("keyExtensions")
                VulkanDevice(
                    name = d.optString("name"), api = d.optString("api"), driverVersion = d.optLong("driverVersion"),
                    ids = d.optString("ids"),
                    heaps = (0 until (h?.length() ?: 0)).map { h!!.getJSONObject(it).let { x -> x.optLong("bytes") to x.optBoolean("deviceLocal") } },
                    extensionCount = d.optInt("extensionCount"),
                    keyExtensions = k?.keys()?.asSequence()?.associateWith { k.optBoolean(it) } ?: emptyMap(),
                )
            }
            val err = o.optString("error").takeIf { it.isNotBlank() } ?: if (o.has("result")) "vkCreateInstance: ${o.optInt("result")}" else null
            return VulkanInfo(o.optBoolean("loaded"), o.optString("instanceVersion").takeIf { it.isNotBlank() }, devs, err)
        }
    }
}

/** All native measurements of the host, taken once and kept until the next run. */
data class HostReport(
    val cpu: CpuInfo?,
    val kernel: KernelInfo?,
    val kgsl: KgslInfo?,
    val vulkan: VulkanInfo?,
    val raw: Map<String, String>,
    val takenAt: Long,
    val nativeLoaded: Boolean,
) {
    companion object {
        fun measure(): HostReport {
            if (!NativeProbes.loaded) return HostReport(null, null, null, null, emptyMap(), System.currentTimeMillis(), false)
            val raw = LinkedHashMap<String, String>()
            fun <T> take(k: String, call: () -> String, parse: (String) -> T): T? = runCatching {
                val s = call()
                raw[k] = s
                parse(s)
            }.getOrNull()
            val cpu = take("cpu", NativeProbes::cpuJson, CpuInfo::parse)
            val kernel = take("kernel", NativeProbes::kernelJson, KernelInfo::parse)
            val kgsl = take("kgsl", NativeProbes::kgslJson, KgslInfo::parse)
            val vk = take("vulkan", NativeProbes::vulkanJson, VulkanInfo::parse)
            return HostReport(cpu, kernel, kgsl, vk, raw, System.currentTimeMillis(), true)
        }
    }
}
