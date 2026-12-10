package com.bxiidn.ipados6.core.runtime

import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.catalog.VersionProfile
import com.bxiidn.ipados6.core.hw.HostReport
import com.bxiidn.ipados6.core.system.InstalledSystem

data class GateCheck(val id: String, val title: String, val status: Status, val detail: String) {
    val blocks: Boolean get() = status == Status.FAILED
}

/** What the hosted runtime needs from this device and this system, every item measured or read from files. */
data class GateInput(
    val host: HostReport?,
    val engineBundled: Boolean,
    val profile: VersionProfile,
    val system: InstalledSystem?,
    val totalRamMb: Long,
    val childProcessLimitLifted: Boolean?,
    /** Last xnuhost --selftest on this device. */
    val engineSelfTest: Status = Status.UNTESTED,
    /** Last boot of the engine's test kernel on this device. */
    val engineBootTest: Status = Status.UNTESTED,
    /** The installed system has a hosted kernel collection (kernel/kernel.kc or imageset/kernel.kc) built for its board. */
    val kernelCollection: Boolean = false,
    /** The installed system has an image set oneios-tool built and verified (imageset/manifest.json). */
    val imageSet: Boolean = false,
    /** The image set carries the guest GPU plug-in's boot addon (kernel.kc.gpuaddon). */
    val gpuPlugin: Boolean = false,
    /** Last gpuctl run on this device (status, summary). */
    val gpuStatus: Status = Status.UNTESTED,
    val gpuSummary: String = "",
)

object RuntimeGate {

    fun evaluate(i: GateInput): List<GateCheck> = buildList {
        add(
            GateCheck(
                "engine", "Engine XNU hosted (xnuhost)",
                if (i.engineBundled) Status.VERIFIED else Status.FAILED,
                if (i.engineBundled) "libxnuhost.so (OneiOS xnuhost) ada di APK." else "Build ini belum membawa engine. Tidak ada yang bisa di-boot.",
            )
        )
        if (i.engineBundled) {
            add(
                GateCheck(
                    "engine-selftest", "Uji mandiri engine di tablet ini", i.engineSelfTest,
                    when (i.engineSelfTest) {
                        Status.VERIFIED -> "xnuhost --selftest lulus di perangkat ini."
                        Status.UNTESTED -> "Belum dijalankan. Buka Engine & Boot Log > Uji mandiri."
                        else -> "xnuhost --selftest tidak lulus di perangkat ini; lihat log."
                    },
                )
            )
            add(
                GateCheck(
                    "engine-boot", "Boot test kernel di tablet ini", i.engineBootTest,
                    when (i.engineBootTest) {
                        Status.VERIFIED -> "Mesin XNU hosted (vCPU, trap, host call, memori) berjalan di kernel Android ini tanpa root."
                        Status.UNTESTED -> "Belum dijalankan. Buka Engine & Boot Log > Boot test kernel."
                        else -> "Test kernel tidak lulus di perangkat ini; lihat log dan catatan crash."
                    },
                )
            )
        }
        add(
            GateCheck(
                "kernel-collection", "Kernel collection hosted (kernel.kc)",
                if (i.kernelCollection) Status.VERIFIED else Status.FAILED,
                if (i.kernelCollection) "kernel.kc sudah dibuat untuk sistem ini (prelink di tablet)."
                else if (i.system == null) "Pasang firmware dulu; kernel.kc dibuat di tablet dari kit kernel rilis dan kernelcache firmware."
                else "Belum dibuat untuk ${i.system.board.ifEmpty { "board ini" }}: Installed Systems > Siapkan kernel (prelink).",
            )
        )

        val k = i.profile.kernel
        add(
            GateCheck(
                "kernel-profile", "Profil kernel ${i.profile.title}",
                if (k.status == Status.VERIFIED || k.status == Status.PARTIAL) k.status else Status.FAILED,
                "${k.name}. ${k.detail}",
            )
        )

        val cpu = i.host?.cpu
        add(
            when {
                cpu == null -> GateCheck("cpu-pac", "Pointer authentication (PAC)", Status.UNTESTED, "Belum diukur.")
                cpu.hasPac -> GateCheck("cpu-pac", "Pointer authentication (PAC)", Status.VERIFIED, "CPU ini punya PAC (${cpu.isa}).")
                else -> GateCheck(
                    "cpu-pac", "Pointer authentication (PAC)", Status.PARTIAL,
                    "CPU ini ${cpu.isa}. Kernel dan userland arm64e jalan lewat non-pac-emu=1 (emulasi SIGILL + penulisan ulang 1:1 ke ARMv8.0); uji mandiri engine di tablet ini " +
                        (if (i.engineSelfTest == Status.VERIFIED) "lulus." else "belum lulus.") + " Lebih lambat dari PAC asli.",
                )
            }
        )
        if (cpu != null) {
            val miss = cpu.missingForNativeEl0
            add(
                GateCheck(
                    "cpu-el0", "Eksekusi native kode arm64 iOS",
                    if (miss.isEmpty()) Status.VERIFIED else Status.FAILED,
                    if (miss.isEmpty()) "LSE, RDM, dot product, FP16, RCpc dan DC CVAP tersedia di semua core."
                    else "Fitur yang hilang: ${miss.joinToString()}.",
                )
            )
        }

        val kernel = i.host?.kernel
        add(
            when {
                kernel == null -> GateCheck("memfd", "memfd untuk RAM guest", Status.UNTESTED, "Belum diukur.")
                kernel.memfd == "ok" -> GateCheck("memfd", "memfd untuk RAM guest", Status.VERIFIED, "memfd_create dan ftruncate berhasil.")
                else -> GateCheck("memfd", "memfd untuk RAM guest", Status.FAILED, "memfd_create: ${kernel.memfd}")
            }
        )

        // The GPU: on 4.19 KGSL refuses memfd pages (no udmabuf, no dma_heap, no VBO), so xnuhost's renderer is KGSL SVM
        // (the GPU's buffers in host memory mapped at the same address for CPU and GPU, USE_CPU_MAP). gpuctl proves that
        // route on this device; a GPU that fails never blocks a start (the guest then composites on the CPU).
        add(
            when {
                i.gpuStatus == Status.VERIFIED -> GateCheck("gpu", "Renderer GPU (Adreno lewat KGSL)", Status.VERIFIED, i.gpuSummary)
                i.gpuStatus == Status.UNTESTED -> GateCheck("gpu", "Renderer GPU (Adreno lewat KGSL)", Status.UNTESTED, "Belum diuji: Engine & Boot Log > Cek GPU.")
                else -> GateCheck("gpu", "Renderer GPU (Adreno lewat KGSL)", Status.PARTIAL, "gpuctl: ${i.gpuSummary}. iPadOS tetap bisa jalan dengan komposisi CPU.")
            }
        )
        if (i.imageSet) add(
            GateCheck(
                "metal-plugin", "Plug-in GPU iPadOS (Metal → Vulkan → Turnip a650)",
                Status.PARTIAL,
                if (i.gpuPlugin) "Terpasang di image set (kernel.kc.gpuaddon); dipakai iPadOS bila renderer KGSL SVM jalan. Belum terbukti di tablet."
                else "Belum terpasang: iPadOS menyusun layar dengan CPU dan poster wallpaper crash. Installed Systems > Pasang plug-in GPU.",
            )
        )
        val kgsl = i.host?.kgsl
        if (kgsl?.importMemfd != null && kgsl.importMemfd.ok != true) {
            add(
                GateCheck(
                    "kgsl-hostptr", "KGSL host pointer ke RAM guest (memfd)", Status.PARTIAL,
                    "Ditolak kernel ${kernel?.release ?: ""} (${kgsl.importMemfd.error}); tidak dipakai: renderer KGSL SVM tidak membutuhkannya.",
                )
            )
        }
        kernel?.maxMapCount?.let { mm ->
            val n = mm.trim().toLongOrNull()
            add(
                GateCheck(
                    "max-map-count", "vm.max_map_count", if (n != null && n >= 1_048_576) Status.VERIFIED else Status.PARTIAL,
                    if (n != null && n >= 1_048_576) "$n." else "${mm.ifBlank { "tidak terbaca" }}: tidak bisa dinaikkan tanpa root. xnuhost menunda dan memangkas mapping tugas (map-defer, task-trim) agar tidak habis.",
                )
            )
        }

        val vk = i.host?.vulkan
        add(
            when {
                vk == null -> GateCheck("vulkan", "Vulkan", Status.UNTESTED, "Belum diukur.")
                vk.devices.isEmpty() -> GateCheck("vulkan", "Vulkan", Status.FAILED, vk.error ?: "Tidak ada perangkat Vulkan.")
                else -> GateCheck("vulkan", "Vulkan", Status.VERIFIED, "${vk.devices[0].name}, Vulkan ${vk.devices[0].api}.")
            }
        )

        val needMb = i.profile.minRamMb + 3072L
        add(
            GateCheck(
                "ram", "Memori",
                when {
                    i.totalRamMb <= 0 -> Status.UNTESTED
                    i.totalRamMb >= needMb -> Status.VERIFIED
                    i.totalRamMb >= i.profile.minRamMb + 1536 -> Status.PARTIAL
                    else -> Status.FAILED
                },
                "Total ${i.totalRamMb} MB; ${i.profile.title} butuh ${i.profile.minRamMb} MB untuk guest plus ruang untuk Android.",
            )
        )

        add(
            GateCheck(
                "child-procs", "Batas proses anak Android",
                when (i.childProcessLimitLifted) { true -> Status.VERIFIED; false -> Status.PARTIAL; null -> Status.UNTESTED },
                when (i.childProcessLimitLifted) {
                    true -> "Pembatasan proses anak sudah dimatikan."
                    false -> "Setiap tugas iPadOS adalah satu proses aplikasi; Android 12+ menghentikan proses anak di atas 32. Matikan di Opsi pengembang > \"Disable child process restrictions\"."
                    null -> "Setelan tidak bisa dibaca dari aplikasi."
                },
            )
        )

        val sys = i.system
        add(
            when {
                sys == null -> GateCheck("firmware", "Firmware terpasang", Status.FAILED, "Belum ada sistem terpasang.")
                !sys.allCrcOk -> GateCheck("firmware", "Firmware terpasang", Status.FAILED, "Ada komponen dengan CRC-32 yang tidak cocok. Instal ulang.")
                sys.anyDigestMismatch -> GateCheck("firmware", "Firmware terpasang", Status.PARTIAL, "CRC-32 cocok, tetapi ada digest Apple yang berbeda.")
                else -> GateCheck("firmware", "Firmware terpasang", Status.VERIFIED, "${sys.members.size} komponen terverifikasi.")
            }
        )
        add(
            when {
                sys == null -> GateCheck("image-set", "Image set (oneios-tool)", Status.FAILED, "Belum ada sistem terpasang.")
                i.imageSet -> GateCheck("image-set", "Image set (oneios-tool)", Status.VERIFIED, "imageset/manifest.json ada; dibuat dan diverifikasi oneios-tool di tablet ini.")
                else -> GateCheck(
                    "image-set", "Image set (oneios-tool)", Status.FAILED,
                    "Belum dibuat: Installed Systems > Buat image set (dekripsi AEA, volume APFS, seed Data, verifikasi)." +
                        if (sys.encryptedMembers.isNotEmpty()) " ${sys.encryptedMembers.size} image AEA didekripsi di langkah itu." else "",
                )
            }
        )
    }

    fun canStart(checks: List<GateCheck>) = checks.none { it.blocks }
}
