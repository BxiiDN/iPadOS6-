# iPadOS6

Aplikasi Android untuk menjalankan **iPadOS asli** di **Xiaomi Pad 6 (pipa)** lewat XNU hosted di atas kernel Linux Android, dengan CPU dan GPU fisik tablet. Gratis, sumber terbuka (MIT), tanpa akun, tanpa iklan, tanpa telemetry.

> **Status jujur (v0.4.0-native):** iPadOS 27.0.1 iPad17,3 asli, dengan kernel dan image set yang dibuat dengan langkah yang sama seperti di tablet, **boot sampai launchd, backboardd, SpringBoard dan frame pertama di runner arm64 GitHub Actions**, termasuk lewat jalur tanpa PAC yang dipakai Xiaomi Pad 6. **Di Xiaomi Pad 6 fisik iPadOS belum di-boot**: engine, boot test kernel dan GPU Adreno 650 (KGSL SVM) sudah lulus di tablet, tetapi firmware, kernel.kc dan image set harus dibuat dulu di tablet (Installed Systems > Siapkan iPadOS). Belum ada plug-in Metal untuk iPad, jadi layar disusun CPU. Lihat [COMPATIBILITY.md](COMPATIBILITY.md).

## Cara mencoba di Xiaomi Pad 6

1. iPadOS Catalog > iPadOS 27.0.1 (iPad17,3) > Instal langsung (sekitar 11 GB dari server Apple).
2. Installed Systems > **Siapkan iPadOS (kernel + image set)**: kit kernel dari rilis, prelink, dekripsi AEA, image set. Butuh 10-30 menit dan sekitar 30 GB kosong.
3. Opsi pengembang Android > matikan "child process restrictions".
4. **Start iPadOS**: layar penuh membuka; log boot ada di Engine & Boot Log.
5. Diagnostics > Export, lalu kirim JSON/TXT dan log sesi.

## Unduh

APK ada di [Releases](https://github.com/BxiiDN/iPadOS6-/releases). Pasang di Xiaomi Pad 6 (Android 12 atau lebih baru, arm64).

## Yang ada di build ini

| Bagian | Isi |
|---|---|
| iPadOS Catalog | Daftar IPSW iPad asli untuk iPadOS 16, 17, 18, 26, 27 dan versi berikutnya, diambil otomatis (indeks ipsw.me, file di server Apple). Nomor versi, build, ukuran, tanggal rilis, status signing, hash. Profil per versi: kernel, runtime, GPU, kebutuhan RAM dan penyimpanan, status, penghalang. |
| Instal langsung | Membaca direktori ZIP IPSW di server Apple dengan HTTP Range dan hanya mengambil komponen yang dibutuhkan XNU hosted (OS, cryptex, trust cache, kernelcache, device tree). Setiap komponen dicek CRC-32, dan digest Apple dari BuildManifest (SHA-384) dibandingkan bila komponen tidak terenkripsi. |
| Download Manager | Unduh IPSW utuh dengan pause, resume (HTTP Range), cancel, verifikasi SHA-256/SHA-1, jeda otomatis tanpa Wi-Fi atau saat tablet panas, lanjut setelah aplikasi ditutup. |
| Impor IPSW | Pilih file .ipsw di penyimpanan; dibaca di tempat (tanpa disalin) dan dipasang dengan pemeriksaan yang sama. Hanya firmware iPad yang diterima. |
| Installed Systems | Setiap versi terpisah: firmware, disk data sparse, snapshot. Start, pengaturan RAM guest (adaptif atau tetap), ukuran disk, snapshot dan pemulihan, reset, ekspor/impor data, hapus instalasi. |
| Layar sesi | Frame iPadOS dari xnuhost (display shm) di layar penuh; sentuh, multitouch, Xiaomi Smart Pen, mouse dan tombol volume dikirim ke iPadOS tanpa root. |
| Engine & Boot Log | `libxnuhost.so` (OneiOS xnuhost), `libgpuctl.so` dan `liboneiostool.so` di APK: uji mandiri host, boot test kernel XNU hosted, cek GPU KGSL/drm2kgsl, info host, log langsung, pencatat kernel panic dan crash, pemulihan crash otomatis. |
| Diagnostics | Uji CPU (HWCAP: PAC, LSE, RCpc…), kernel, memfd, udmabuf, KGSL (chip id dan uji host pointer memfd), Vulkan, RAM, penyimpanan, layar, sentuh, keyboard, mouse, pena, tombol volume, sensor, speaker, mikrofon, kamera, jaringan, Bluetooth, USB, baterai, suhu. Status VERIFIED / PARTIAL / UNTESTED / FAILED. Export JSON dan TXT. |
| Performance Monitor | CPU, frekuensi per core, RAM, GPU busy dan clock (KGSL), FPS, suhu, penyimpanan; nilai yang tidak boleh dibaca aplikasi ditandai, tidak ditebak. |
| GPU Settings | Info Vulkan dan KGSL terukur, ekstensi penting untuk Metal→Vulkan, refresh rate, skala render, resolusi dinamis. |

## Struktur

```
app/src/main/java/com/bxiidn/ipados6/
  core/zip       pembaca ZIP/ZIP64 dari file, URI, atau HTTP Range; ekstraksi dengan CRC dan digest
  core/ipsw      parser plist dan BuildManifest, pemilihan komponen hosted
  core/catalog   katalog, profil per versi (assets/profiles)
  core/jobs      unduhan dan instalasi yang bisa dijeda (foreground service)
  core/system    sistem terpasang, disk sparse, snapshot, ekspor/impor
  core/runtime   gerbang kesiapan runtime dan sesi
  core/hw        hasil probe native
  core/diag      diagnostik dan laporan
  core/perf      sampler performa
  ui/            Jetpack Compose, tablet-first
  core/engine     menjalankan engine, log langsung, catatan crash/panic
app/src/main/cpp probe native (HWCAP, kernel, KGSL, Vulkan)
engine/          build engine di CI (pins.env, build.sh) dan uji arm64 (check-arm64.sh)
kernel/          build riset kernel XNU hosted di CI
app/src/main/assets/profiles   profil iPadOS 16, 17, 18, 26, 27
app/src/main/assets/device     profil Xiaomi Pad 6
```

## Build

Semua build berjalan di GitHub Actions (`.github/workflows/build.yml`): engine (Rust + NDK), uji engine di runner arm64, unit test, lalu APK rilis arm64-v8a. `kernel.yml` membangun kernel XNU hosted (riset, artefak saja). Tag `v*` menerbitkan APK ke Releases. Tidak perlu Android Studio atau komputer lokal.

## Kebijakan

Gratis selamanya. Tanpa login, registrasi, iklan, langganan, fitur premium, pembelian, atau telemetry. Aplikasi hanya menghubungi `api.ipsw.me` (daftar firmware) dan server Apple (file firmware). Repositori dan APK tidak berisi file Apple.

Tidak berafiliasi dengan Apple atau Xiaomi. iPadOS adalah merek Apple Inc.
