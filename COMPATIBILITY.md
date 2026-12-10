# Compatibility matrix

Status: **VERIFIED** diukur berfungsi · **PARTIAL** berfungsi dengan batasan · **UNTESTED** belum diukur · **FAILED** diukur dan gagal.

Bukti terakhir: Diagnostics Xiaomi Pad 6 (0.3.0-native, 2026-12-10) dan boot iPadOS di runner arm64 GitHub Actions (0.4.0-native, 2026-12-10). **iPadOS belum di-boot di Xiaomi Pad 6 fisik.** Aplikasi mengisi matriks yang sama di halaman Hardware Compatibility secara langsung.

## Versi iPadOS

| Versi | Kernel hosted | Image set | Boot | GPU |
|---|---|---|---|---|
| iPadOS 27.0.1 (24A446) iPad17,3 / j820ap | VERIFIED (CI dan tablet): prelink di tablet = kit | VERIFIED (CI, dua runner) | **PARTIAL**: runner arm64 sampai SpringBoard dan frame pertama; Xiaomi Pad 6 UNTESTED | plug-in Metal iPad dibangun (0.5.0); di tablet UNTESTED |
| iPadOS 26.x, 18.x, 17.x, 16.x | tidak ada | tidak ada | UNTESTED | tidak ada |

## Boot iPadOS 27.0.1 iPad17,3 di runner arm64 (Linux, 4 vCPU, RAM guest 4 GiB, tanpa layar)

`ipad-image.yml`; image set dibuat dengan langkah yang sama dengan tablet; xnuhost = biner statis Android yang sama dengan di APK.

| Tahap | `non-pac-emu=auto` (PAC asli runner) | Jalur Pad 6: `non-pac-emu=1` + userland tanpa PAC (`oneios-user-pac=0`) |
|---|---|---|
| Kernel XNU iPad | VERIFIED | VERIFIED |
| Root filesystem (OS, SystemOS, App cryptex) | VERIFIED | VERIFIED |
| Volume Data (newfs_apfs dari iPadOS, seed) | VERIFIED | VERIFIED |
| launchd | VERIFIED | VERIFIED |
| backboardd (membuka framebuffer) | VERIFIED | VERIFIED |
| SpringBoard | VERIFIED (pid 32) | VERIFIED (pid 32) |
| Frame pertama berisi konten | VERIFIED (±70 s setelah kernel) | VERIFIED (±90 s setelah kernel) |
| Stabil tanpa panic | 90 s diuji | 600 s diuji |
| Setup Assistant | UNTESTED (tidak terlihat di log) | UNTESTED |
| Home Screen terlihat | UNTESTED (runner tanpa layar) | UNTESTED |
| Rendering Metal di GPU | FAILED: tidak ada plug-in Metal untuk iPad; poster wallpaper (Kaleidoscope, Aegir) crash, komposisi CPU | sama |
| Data persisten setelah restart | UNTESTED | UNTESTED |

Catatan: runner punya PAC. Jalur Pad 6 menulis ulang instruksi PAC ke ARMv8.0 dan menjalankan userland tanpa tanda tangan pointer, seperti di Pad 6 (alamat user 39 bit, tanpa kunci PAC). Kecepatan, kernel 4.19, KGSL SVM, layar, sentuh dan memori 8 GB **belum diuji di tablet**.

## Engine (xnuhost OneiOS) di Xiaomi Pad 6 (laporan Diagnostics 2026-12-10)

| Uji | Status | Bukti |
|---|---|---|
| `xnuhost --selftest` | VERIFIED | "this host can run xnuhost"; seccomp trapping ya; memfd executable ya; PAC tidak ada → emulasi SIGILL aktif |
| Boot test kernel | VERIFIED | `TESTKERNEL: all passed` (vCPU, GIC, virtio-blk, task, JIT, cache) |
| gpuctl Adreno 650 | VERIFIED | KGSL SVM (USE_CPU_MAP): perintah GPU dijalankan, buffer 96 MiB, 0 GPU fault, 0 async error; udmabuf, dma_heap dan VBO tidak ada di 4.19 |
| vm.max_map_count | PARTIAL | tidak terbaca dan tidak bisa dinaikkan tanpa root; xnuhost menunda dan memangkas mapping tugas |
| Profil host | VERIFIED | 0.4.0 di tablet: `device=xiaomi-pad-6` (cocok lewat ro.product.model 23043RP34C) |

## Kernel XNU hosted dan profil iPad (CI)

| Langkah | Status | Bukti |
|---|---|---|
| Build kernel hosted OneiOS (xnu-12377.121.6, profil OS 24A446), corecrypto asli saja | VERIFIED (build) | `kernel.yml`, `ipad-kernel.yml` |
| Profil image iPadOS 27.0.1 iPad17,3 | VERIFIED | `profiles/ipados-27.0.1-iPad17,3.toml`: anggota IPSW, CRC-32, digest BuildManifest; sha256 dan plain_sha256 image OS (`8a12cdad…`) dan SystemOS (`d5b4873d…`) dari dua runner |
| Input board iPad (class, AES, GPU, HID, net, display) | VERIFIED (build) | port 194.896/194.906 fungsi; display dari fixture iPad Droid-VM |
| Prelink `kernel.kc` | VERIFIED (CI) | audit 2708 pasangan, 0 kegagalan; kit rilis v0.3.0-native: `1dc4698250599d48…` |
| Prelink dengan langkah tablet (oneios-tool + kit) | VERIFIED (CI) | kernel.kc identik dengan kit, di x86-64 dan arm64 |
| Dekripsi AEA (kunci dari layanan Apple) | VERIFIED (CI) | hasil sama dengan pin |
| Image set dengan tweak iPad17,3 | VERIFIED (CI) | identitas iPad17,3 (j820ap) kelas iPad, 1800×2880 @2x 120 Hz; 27 job launchd dimatikan |
| Prelink kernel.kc di Xiaomi Pad 6 | **VERIFIED** (tablet, 2026-12-10) | audit 2708 pasangan, 0 kegagalan; kernel.kc 98.648.064 byte, SHA-256 `1dc4698250599d48…` = kit |
| Pemeriksaan komponen dan image set di tablet | FAILED di 0.4.0 → diperbaiki 0.4.1; 0.5.0 menambah fallback Kotlin dan mode offline (IPSW impor) | 0.4.0: oneios-tool (biner statis) tidak bisa me-resolve nama di Android (`Dns Failed`); 0.4.1 memberi alamat dan server DNS dari Android |

## Fungsi aplikasi (di Android)

| Fungsi | Status build | Catatan |
|---|---|---|
| Katalog firmware | Unit test | Parser ipsw.me dan filter host Apple diuji; pengambilan langsung di tablet UNTESTED |
| Pembaca IPSW (ZIP/ZIP64, Range) | Unit test | ZIP biasa, stored/deflate, resume, deteksi kerusakan; ZIP64 dan Range di tablet UNTESTED |
| BuildManifest dan pemilihan komponen | Unit test | |
| Unduhan resumable + verifikasi hash | UNTESTED | |
| Instalasi per versi, disk sparse, snapshot, ekspor/impor | Unit test (salin sparse, ekspor/impor) | Alur UI UNTESTED |
| Gerbang runtime | Unit test | Data Pad 6 asli: memfd ditolak hanya dicatat; dengan engine, kernel, image set dan GPU SVM tidak ada yang menghalangi |
| Layar sesi (shm → SurfaceView) dan input live (sentuh, pena, mouse, volume) | Dikompilasi | UNTESTED di tablet |
| Probe native (HWCAP, KGSL, Vulkan) | Dikompilasi | Hasil di tablet UNTESTED |

## Komponen perangkat keras (jembatan ke iPadOS)

Diuji dari dalam iPadOS di Xiaomi Pad 6: **belum ada** (butuh boot di tablet). Status jalurnya di 0.4.0:

| Komponen | Jalur | Status |
|---|---|---|
| CPU, multicore | xnuhost vCPU, `--cpus 6` | runner: VERIFIED; tablet UNTESTED |
| Layar 1800×2880 @2x (2880×1800 saat diputar) | display shm → SurfaceView | UNTESTED di tablet |
| Sentuh, multitouch | MotionEvent → FIFO → virtio-input | **VERIFIED di runner** (0.5.0): tap lewat FIFO tercatat iOS sebagai 1 kontak di 50%/50%, 2 laporan HID ke klien; tablet UNTESTED |
| Xiaomi Smart Pen | MotionEvent stylus → perangkat pena guest | PARTIAL (runner): perangkat Digitizer/Stylus Built-In terdaftar dan IOHIDEventDriver terpasang di iOS; goresan belum diuji |
| Mouse | sebagai sentuh | UNTESTED |
| Keyboard eksternal | belum ada jalur (filter layar sentuh hanya meneruskan tombol samping) | FAILED (belum diimplementasikan) |
| Tombol volume | `ev 1 115/114` | UNTESTED |
| Tombol daya | tidak bisa ditangkap aplikasi | FAILED (Android tidak meneruskannya) |
| Rotasi / accelerometer / gyroscope | 0.5.0: SensorManager Android → FIFO → perangkat motion guest (oneios-motion=7); fusi oleh CoreMotion iOS | **VERIFIED di runner**: ±1165 frame/menit diterima iOS, laporan accelerometer, gyroscope dan orientasi; tablet UNTESTED |
| Wi-Fi, Bluetooth, kamera, speaker, mikrofon, baterai, kecerahan | bridge Treble xnuhost; tanpa root kemungkinan ditolak SELinux | UNTESTED |
| GPU / Metal | KGSL SVM di host (VERIFIED di tablet); plug-in Metal iPad17,3 (NativeAdrenoMetal + Turnip a650 + metal2vulkan-rt) dibangun di runner xcode-27 | **PARTIAL**: dibangun dan lulus macho-check terhadap stub iOS 27 iPad (CI, 0.5.0); dipakai iPadOS di tablet: UNTESTED |

Sisi Android diukur oleh Diagnostics.

## Fitur iPadOS

SpringBoard: berjalan di runner (lihat atas). Settings, Control Center, Safari, Files, Photos, App Library, Widgets, Dock, Multitasking, Split View, Slide Over, Stage Manager: **UNTESTED**.

Apple Account, App Store, iCloud, FaceTime, iMessage, AirDrop: **tidak didukung**. Butuh atestasi perangkat keras Apple; aplikasi ini tidak memalsukan identitas atau autentikasi.
