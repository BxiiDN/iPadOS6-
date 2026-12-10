# Audit teknis: iPadOS native di Xiaomi Pad 6

Ditulis 2026-12-10 dari sumber yang dibaca di sesi ini. Tanda: **[F]** fakta dari sumber tertaut, **[M]** diukur oleh aplikasi di tablet (lihat Diagnostics), **[I]** inferensi.

## 1. Repositori referensi

- **ASoftware iOS for Android** (`alpersamur3/asoft-ios-android`, MIT) [F]
  - iOS 16, iOS 26 dan watchOS berjalan di **QEMU** (dikecualikan oleh brief).
  - iOS 27.0.1 (24A446, **iPhone18,2**) berjalan native tanpa QEMU lewat `xnuhost` dari OneiOS: kernel XNU berjalan sebagai program di kernel Linux Android, setiap tugas iOS adalah proses aplikasi. Baru dijalankan di Galaxy S25 Ultra.
  - Engine (`libxnuhost.so`), kit kernel, dan kit helper **tidak ada di git**; dibangun di mesin pemilik dan dipin dengan SHA-256 (`app/src/main/assets/hosted/runtime.json`, `setup/hosted27.json`).
  - Syarat mode tanpa root: GPU Adreno di **kernel 5.10+** (KGSL msm-5.4 dan lebih lama menolak host pointer ke memfd yang deskriptornya terbuka; `HostedGate.java`), dan CPU dengan **PAC** (`HostedSelftest.java`: "iOS 27 needs it").
  - Tidak ada profil iPadOS.
- **OneiOS** (`akshaynexus/OneiOS`, MIT) [F]
  - `xnuhost` kini Rust. Punya `non-pac-emu` (emulasi PAC/LSE/RCpc lewat SIGILL) dan renderer **KGSL SVM** untuk kernel lama tanpa `/dev/udmabuf`. Keduanya dibuktikan di Xiaomi Mi A3 (SM6125, kernel 4.14, ARMv8.0) sampai lock screen iOS 27.2.1, **dengan root** (mode Treble).
  - Profil kernel hosted hanya untuk **iPhone18,2** (24A446, 24B156).
- **UniXNU / Droid-VM** (BSD-2-Clause-Patent) [F]
  - Satu-satunya profil iPadOS publik untuk XNU di Snapdragon: **iPadOS 27.0.1 24A446, iPad17,3, board j820ap**.
  - Droid-VM sampai home screen di SM8650 lewat **crosvm di hypervisor Gunyah**, bukan mode hosted.

## 2. Xiaomi Pad 6 (pipa)

| | Nilai | Akibat |
|---|---|---|
| CPU | Kryo 585: Cortex-A77 + Cortex-A55, ARMv8.2 [F] | **Tidak ada PAC**, JSCVT, FCMA. Userland arm64e Apple memakai PAC; perlu `non-pac-emu`. LSE, RCpc, dot product, FP16, RDM, DC CVAP ada [I, diukur oleh Diagnostics]. |
| Kernel | Kernel vendor SM8250 adalah keluarga **4.19** [I] | Jalur KGSL host pointer ASoftware butuh 5.10+. Diagnostics mengukur langsung: impor 2 MiB memfd lewat `IOCTL_KGSL_GPUOBJ_IMPORT`. |
| GPU | Adreno 650 (chip 6.5.x) [F] | Turnip mendukung a650 [I]. Belum ada build plug-in Metal untuk perangkat ini. |
| Hypervisor | Tidak ada Gunyah untuk VM pihak ketiga di SM8250 [I] | Jalur Droid-VM tidak berlaku. |
| RAM | 8 GB | ASoftware menjalankan iOS 27 dengan 12 GB; di bawah itu guest 3 GB. |

## 3. Yang harus ada sebelum iPadOS bisa boot di build ini

1. ~~**Engine**~~ **Selesai di 0.2.0**: `xnuhost` OneiOS (Rust) dibangun untuk Android arm64 dengan NDK 28.2 di GitHub Actions dari commit yang dipin, dengan `non-pac-emu` (otomatis aktif di CPU tanpa PAC) dan drm2kgsl. Boot test kernel lulus di runner arm64 CI. Di tablet: Engine & Boot Log.
2. **Kernel hosted untuk identitas iPad.** Kemajuan 0.2.0: `kernel.yml` membangun kernel hosted OneiOS 24A446 di GitHub Actions (clang 23, corecrypto asli saja, 454 s), dan profil image iPad17,3/j820ap dibuat dari IPSW Apple (`profiles/`). Yang tersisa: seri hosted OneiOS (`kernel/patches/oneios-hosted`) di atas profil iPadOS 27.0.1 UniXNU/Droid-VM untuk j820ap. Input board yang ditinjau (`legacy-display`, `hid-device`) dibuat ulang dari kernelcache iPad (diunduh dari Apple di runner atau di tablet).
3. **Prelink `kernel.kc`** di tablet dari kernelcache IPSW (file Apple tidak pernah masuk repo).
4. **Dekripsi AEA** untuk image OS iPadOS 18+: kunci diambil dari server Apple saat instalasi.
5. **Plug-in Metal** (metal2vulkan-rt + Turnip untuk a650), dibangun untuk build iPadOS yang dipasang.
6. **Uji di tablet**: semua status di atas UNTESTED sampai laporan Diagnostics dari Xiaomi Pad 6 menunjukkan sebaliknya.

Tanpa root, Android 12+ membatasi proses anak (iOS berjalan sebagai ±250 proses); pengguna harus mematikan pembatasan di Opsi pengembang. Diagnostics membaca setelan itu.

## 4. Yang sengaja tidak dilakukan

- Tidak memakai QEMU sebagai runtime, tidak memakai iOS yang dimodifikasi agar mirip iPadOS, tidak membuat launcher/simulasi.
- Tidak menandai apa pun VERIFIED tanpa pengukuran di perangkat. Profil versi tidak boleh VERIFIED (dijaga unit test `CatalogTest`).
- Tidak memalsukan identitas perangkat atau autentikasi layanan Apple (Apple Account, iCloud, iMessage, FaceTime, App Store). Layanan itu butuh atestasi perangkat keras Apple dan berstatus UNTESTED/tidak didukung.
- Tidak menyertakan firmware Apple di APK atau repositori.
