# Third-party notices

## Dibundel di APK

| Komponen | Lisensi | Sumber |
|---|---|---|
| AndroidX (core, activity, lifecycle), Jetpack Compose | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| kotlinx.coroutines | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| Kotlin standard library | Apache-2.0 | https://github.com/JetBrains/kotlin |
| Vulkan headers (dari Android NDK, dipakai saat kompilasi probe) | Apache-2.0 OR MIT | https://github.com/KhronosGroup/Vulkan-Headers |
| **OneiOS** runtime: `libxnuhost.so` (xnuhost), `libgpuctl.so`, test kernel (`assets/engine/testimage`), dibangun dari commit di `engine/pins.env` | MIT, Copyright (c) 2026 akshaynexus and OneiOS contributors; `runtime/loader/src/{macho,machine,boot}.rs` BSD-2-Clause-Patent | https://github.com/akshaynexus/OneiOS · `licenses/OneiOS-MIT.txt`, `licenses/BSD-2-Clause-Patent.txt` |
| **virglrenderer** (fork Droid-VM, drm2kgsl), dikompilasi ke dalam xnuhost: hanya file MIT | MIT | https://github.com/Droid-VM/virglrenderer · `licenses/virglrenderer-MIT.txt` |
| Crate Rust dari `Cargo.lock` OneiOS (libc dan lainnya) | lisensi masing-masing (MIT/Apache-2.0) | crates.io |

Struktur ioctl KGSL di `app/src/main/cpp/kgsl_probe.cpp` ditulis ulang dari ABI publik header UAPI `msm_kgsl.h` Qualcomm (GPL-2.0 WITH Linux-syscall-note, yang mengizinkan program ruang pengguna memakai antarmuka itu).

## Referensi (tidak ada kode yang disalin ke build ini)

| Proyek | Lisensi | Yang dipakai |
|---|---|---|
| ASoftware iOS for Android, alpersamur3/asoft-ios-android | MIT, Copyright (c) 2026 ASoftware | Arsitektur: firmware dari server Apple, pemilihan komponen IPSW untuk mode hosted, temuan KGSL kernel 5.10 |
| asoft-hosted, alpersamur3/asoft-hosted | MIT; patch kernel APSL-2.0 | Engine C dan perbaikan KGSL untuk kernel lama (referensi audit GPU) |
| OneiOS kernel (kernel/), dibangun oleh workflow riset `kernel.yml` | APSL-2.0 (XNU) dan MIT | Artefak CI saja, tidak masuk APK |
| UniXNU/UniXNU, Droid-VM/UniXNU-droidvm | BSD-2-Clause-Patent | Profil iPadOS 27.0.1 j820ap (data profil) |
| Mesa (Turnip) | MIT | Rencana driver Vulkan Adreno |

Teks lisensi komponen yang dibundel ada di `licenses/` dan di APK (`assets/licenses`).

## Layanan

- api.ipsw.me: indeks firmware publik. Hanya daftar; file diunduh dari server Apple.
- Server Apple (updates.cdn-apple.com dan host apple.com lain): file firmware, diunduh di perangkat pengguna. Tidak ada file Apple di repositori atau APK.
