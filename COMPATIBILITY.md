# Compatibility matrix

Status: **VERIFIED** diukur berfungsi · **PARTIAL** berfungsi dengan batasan · **UNTESTED** belum diukur · **FAILED** diukur dan gagal.

Belum ada laporan dari Xiaomi Pad 6 fisik untuk build ini. Semua kolom di bawah UNTESTED sampai laporan Diagnostics (Export JSON) dari tablet masuk. Aplikasi mengisi matriks yang sama di halaman Hardware Compatibility secara langsung.

## Versi iPadOS

| Versi | Profil kernel hosted | Runtime | GPU | Status |
|---|---|---|---|---|
| iPadOS 27.x | Referensi UniXNU/Droid-VM 27.0.1 (j820ap); belum ada seri hosted untuk iPad | xnuhost dibundel, belum diuji di tablet | metal2vulkan-rt + Turnip (belum dibangun untuk a650) | UNTESTED |
| iPadOS 26.x | tidak ada | xnuhost dibundel | tidak ada | UNTESTED |
| iPadOS 18.x | tidak ada | xnuhost dibundel | tidak ada | UNTESTED |
| iPadOS 17.x | tidak ada (UniXNU-pipa memakai boot langsung, dikecualikan) | xnuhost dibundel | tidak ada | UNTESTED |
| iPadOS 16.x | tidak ada | xnuhost dibundel | tidak ada | UNTESTED |

Akselerasi GPU: **tidak ada versi yang punya akselerasi GPU di build ini.**

## Engine (xnuhost OneiOS)

| Uji | GitHub arm64 runner (Linux, CPU dengan PAC) | Xiaomi Pad 6 |
|---|---|---|
| `xnuhost --selftest` | VERIFIED (2026-12-10: "this host can run xnuhost") | UNTESTED |
| Boot test kernel (3 vCPU, 256 MiB) | VERIFIED (`TESTKERNEL: all passed`) | UNTESTED |
| Restart di tempat (9 start, exit 3) | VERIFIED | UNTESTED |
| `gpuctl` (KGSL lewat drm2kgsl) | tidak berlaku (tidak ada Adreno) | UNTESTED |
| Emulasi non-PAC | tidak terpakai (runner punya PAC) | UNTESTED |

## Fungsi aplikasi (di Android)

| Fungsi | Status build | Catatan |
|---|---|---|
| Katalog firmware | Unit test | Parser ipsw.me dan filter host Apple diuji; pengambilan langsung di tablet UNTESTED |
| Pembaca IPSW (ZIP/ZIP64, Range) | Unit test | ZIP biasa, stored/deflate, resume, deteksi kerusakan; ZIP64 dan Range di tablet UNTESTED |
| BuildManifest dan pemilihan komponen | Unit test | |
| Unduhan resumable + verifikasi hash | UNTESTED | |
| Instalasi per versi, disk sparse, snapshot, ekspor/impor | Unit test (salin sparse, ekspor/impor) | Alur UI UNTESTED |
| Gerbang runtime | Unit test | Kasus mirip pipa: engine FAILED, KGSL memfd FAILED, PAC PARTIAL |
| Probe native (HWCAP, KGSL, Vulkan) | Dikompilasi | Hasil di tablet UNTESTED |

## Komponen perangkat keras (jembatan ke iPadOS)

CPU, multicore, GPU/Metal, RAM, penyimpanan, sentuh dan gestur, Wi-Fi, Bluetooth, speaker, mikrofon, kamera, sensor rotasi/accelerometer/gyroscope, kecerahan, tombol volume dan daya, baterai, pengisian, USB, keyboard, mouse/trackpad, Xiaomi Smart Pen, clipboard, transfer file, orientasi, sleep/wake, suhu, notifikasi: **UNTESTED** (butuh engine). Sisi Android diukur oleh Diagnostics.

## Fitur iPadOS

SpringBoard, Settings, Control Center, Safari, Files, Photos, App Library, Widgets, Dock, Multitasking, Split View, Slide Over, Stage Manager: **UNTESTED**.

Apple Account, App Store, iCloud, FaceTime, iMessage, AirDrop: **tidak didukung**. Butuh atestasi perangkat keras Apple; aplikasi ini tidak memalsukan identitas atau autentikasi.
