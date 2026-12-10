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
    /** The installed system has a hosted kernel collection (imageset/kernel.kc) built for its board. */
    val kernelCollection: Boolean = false,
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
                if (i.kernelCollection) "imageset/kernel.kc ada untuk sistem ini."
                else "Belum ada kernel XNU hosted yang di-prelink untuk ${i.system?.board?.ifEmpty { null } ?: i.profile.board ?: "board ini"}. Kit kernel iPad belum dibangun.",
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
                    "CPU ini ${cpu.isa}. Userland arm64e Apple memakai instruksi PAC; tanpa PAC perlu emulasi non-pac-emu di engine (lebih lambat, belum diuji di SM8250).",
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

        val kgsl = i.host?.kgsl
        val memfdImport = kgsl?.importMemfd
        add(
            when {
                kgsl == null -> GateCheck("kgsl-hostptr", "GPU memakai RAM guest (KGSL host pointer)", Status.UNTESTED, "Belum diukur.")
                !kgsl.open -> GateCheck("kgsl-hostptr", "GPU memakai RAM guest (KGSL host pointer)", Status.FAILED, "/dev/kgsl-3d0 tidak bisa dibuka: ${kgsl.error}")
                memfdImport?.ok == true -> GateCheck(
                    "kgsl-hostptr", "GPU memakai RAM guest (KGSL host pointer)", Status.VERIFIED,
                    "KGSL menerima pointer ke memfd yang deskriptornya masih terbuka (kernel ${kernel?.release}).",
                )
                memfdImport != null -> GateCheck(
                    "kgsl-hostptr", "GPU memakai RAM guest (KGSL host pointer)", Status.FAILED,
                    "KGSL menolak memfd: ${memfdImport.error}" +
                        (if (kgsl.importAnon?.ok == true) " (memori anonim diterima)." else ".") +
                        " Jalur langsung butuh kernel 5.10+; alternatifnya renderer KGSL SVM OneiOS (salinan, lebih lambat).",
                )
                else -> GateCheck("kgsl-hostptr", "GPU memakai RAM guest (KGSL host pointer)", Status.UNTESTED, "Uji impor tidak berjalan.")
            }
        )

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
        if (sys != null && sys.encryptedMembers.isNotEmpty()) {
            add(
                GateCheck(
                    "aea", "Image OS terenkripsi (AEA)", Status.FAILED,
                    "${sys.encryptedMembers.size} image masih terenkripsi AEA. Kuncinya diambil dari server Apple; dekripsi belum diimplementasikan di build ini.",
                )
            )
        }
    }

    fun canStart(checks: List<GateCheck>) = checks.none { it.blocks }
}
