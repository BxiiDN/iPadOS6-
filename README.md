# iPadOS6

Aplikasi Android untuk menjalankan **iPadOS asli** di **Xiaomi Pad 6 (pipa)** lewat XNU hosted di atas kernel Linux Android, dengan CPU dan GPU fisik tablet. Gratis, sumber terbuka (MIT), tanpa akun, tanpa iklan, tanpa telemetry.

> **Status jujur (v0.2.0-native):** APK membawa engine XNU hosted asli (**xnuhost OneiOS**, dibangun dengan NDK di GitHub Actions). Engine lulus boot test kernel di runner arm64 Linux CI; **di Xiaomi Pad 6 belum diuji**. iPadOS **belum bisa boot**: kernel collection hosted untuk identitas iPad (j820ap) belum ada. Halaman **Engine & Boot Log** menjalankan uji engine langsung di tablet. Lihat [docs/AUDIT.md](docs/AUDIT.md) dan [COMPATIBILITY.md](COMPATIBILITY.md).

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
| Engine & Boot Log | `libxnuhost.so` (OneiOS xnuhost) dan `libgpuctl.so` di APK: uji mandiri host, boot test kernel XNU hosted, cek GPU KGSL/drm2kgsl, info host, log langsung, pencatat kernel panic dan crash, pemulihan crash otomatis. |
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
