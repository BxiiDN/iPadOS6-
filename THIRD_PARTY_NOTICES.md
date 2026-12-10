# Third-party notices

## Dibundel di APK

| Komponen | Lisensi | Sumber |
|---|---|---|
| AndroidX (core, activity, lifecycle), Jetpack Compose | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| kotlinx.coroutines | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| Kotlin standard library | Apache-2.0 | https://github.com/JetBrains/kotlin |
| Vulkan headers (dari Android NDK, dipakai saat kompilasi probe) | Apache-2.0 OR MIT | https://github.com/KhronosGroup/Vulkan-Headers |

Struktur ioctl KGSL di `app/src/main/cpp/kgsl_probe.cpp` ditulis ulang dari ABI publik header UAPI `msm_kgsl.h` Qualcomm (GPL-2.0 WITH Linux-syscall-note, yang mengizinkan program ruang pengguna memakai antarmuka itu).

## Referensi (tidak ada kode yang disalin ke build ini)

| Proyek | Lisensi | Yang dipakai |
|---|---|---|
| ASoftware iOS for Android, alpersamur3/asoft-ios-android | MIT, Copyright (c) 2026 ASoftware | Arsitektur: firmware dari server Apple, pemilihan komponen IPSW untuk mode hosted, temuan KGSL kernel 5.10 |
| OneiOS, akshaynexus/OneiOS | MIT, Copyright (c) 2026 akshaynexus and OneiOS contributors | Arsitektur xnuhost, non-pac-emu, KGSL SVM (rencana integrasi engine) |
| UniXNU/UniXNU, Droid-VM/UniXNU-droidvm | BSD-2-Clause-Patent | Profil iPadOS 27.0.1 j820ap (data profil) |
| Mesa (Turnip) | MIT | Rencana driver Vulkan Adreno |

Saat engine dan driver ini dibundel, teks lisensi lengkap masing-masing ditambahkan ke `licenses/` dan halaman About.

## Layanan

- api.ipsw.me: indeks firmware publik. Hanya daftar; file diunduh dari server Apple.
- Server Apple (updates.cdn-apple.com dan host apple.com lain): file firmware, diunduh di perangkat pengguna. Tidak ada file Apple di repositori atau APK.
