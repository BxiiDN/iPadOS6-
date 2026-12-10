# Changelog

## 0.1.0-alpha — 2026-12-10

Rilis pertama. Eksperimental: **iPadOS belum bisa boot** (engine XNU hosted belum dibundel). Tombol Start menampilkan penghalang yang terukur.

Baru:
- Katalog firmware iPad asli (iPadOS 16, 17, 18, 26, 27 dan berikutnya) dari ipsw.me, file dari server Apple; profil per versi dengan status kernel/runtime/GPU dan penghalang.
- Instalasi langsung dari server Apple dengan HTTP Range: hanya komponen untuk XNU hosted, diverifikasi CRC-32 dan digest BuildManifest.
- Download Manager: pause, resume, cancel, verifikasi SHA-256/SHA-1, jeda tanpa Wi-Fi atau saat panas, bertahan setelah aplikasi ditutup.
- Impor IPSW dari penyimpanan, dibaca di tempat.
- Installed Systems: data terpisah per versi, disk sparse, RAM guest adaptif, snapshot, reset, ekspor/impor data, hapus instalasi.
- Diagnostics dengan status VERIFIED/PARTIAL/UNTESTED/FAILED, Export JSON dan TXT, uji tombol volume dan mikrofon.
- Probe native: fitur CPU (PAC, LSE, RCpc…), kernel, memfd, udmabuf, KGSL (chip id, uji host pointer memfd), Vulkan.
- Performance Monitor dengan data asli.
- Antarmuka tablet Jetpack Compose, mode gelap dan terang, ikon dan logo original.
- GitHub Actions: unit test, APK rilis, penerbitan ke Releases.
