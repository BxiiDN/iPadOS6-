# Changelog

## 0.3.0-native — 2026-12-10

Alpha eksperimental. **iPadOS belum boot**: image set (os.img, systemos.img, seed data) belum dibuat di tablet, dan engine belum diuji di Xiaomi Pad 6.

- **Kunci tanda tangan permanen**: dibuat ulang di setiap build dari secret `IPADOS6_SIGNING_SEED` (`ci/signing_key.py`), sertifikat `CN=iPadOS6, O=BxiiDN, C=ID`, SHA-256 `dd41a9843e4f545bab8948758657e66263ae0c11c12f9a265706611a0e7bcc73`. Mulai versi ini pembaruan terpasang di atas versi sebelumnya tanpa uninstall.
- **Cadangan dan pemulihan** seluruh data aplikasi (Storage Manager), untuk pindah dari APK lama yang sertifikatnya berbeda.
- **Kernel iPad (iPad17,3 / j820ap, 24A446)**: catatan prelink OneiOS diport dari kernelcache v54 ke ipad17 (194.896 dari 194.906 fungsi berpasangan), class/HID/net dibaca ulang dari kernelcache iPad, display dari fixture iPad Droid-VM, kext khusus perangkat keras iPad dikeluarkan dari collection. Dibangun dan di-prelink di CI (`ipad-kernel.yml`).
- **Siapkan kernel di tablet**: kit kernel (xnu.macho + catatan alamat + fixture XnuPrelink) dari rilis ini, kernelcache dari firmware yang sudah dipasang, `oneios-tool prelink build` di tablet, hasilnya dibandingkan byte demi byte dengan kernel.kc buatan CI.
- **Dekripsi AEA di tablet** dengan oneios-tool (kunci dari layanan Apple yang alamatnya tertulis di arsip).
- **oneios-tool untuk Android** dibundel (`liboneiostool.so`) dan diuji di runner arm64.
- Audit iDroid (GPL-3.0) dan build check ikernel/fwprep di CI; XNU hosted tetap engine utama (`docs/IDROID-AUDIT.md`).
- Masalah 403 rilis: tag dibuat oleh workflow `release-tag.yml` dengan `GITHUB_TOKEN` (`contents: write` saja).

## 0.2.0-native — 2026-12-10

Alpha eksperimental. Engine XNU hosted dibundel dan bisa diuji di tablet. **iPadOS belum boot** (kernel collection hosted untuk iPad belum ada).

- Engine: OneiOS xnuhost (Rust) dan gpuctl dibangun dengan NDK 28.2 di CI dari commit yang dipin (`engine/pins.env`), dimasukkan ke APK sebagai `libxnuhost.so` dan `libgpuctl.so`, plus image test kernel.
- CI: job `engine-arm64` mem-boot test kernel di runner arm64 asli (selftest, boot, restart loop).
- Halaman Engine & Boot Log: uji mandiri, boot test kernel, cek GPU, info host, log langsung, verifikasi SHA-256.
- Pencatat kernel panic/crash dan pemulihan crash otomatis.
- Start iPadOS menjalankan xnuhost dengan image set sistem bila semua pemeriksaan lulus (termasuk kernel.kc).
- Data store memakai `data.img` milik engine (dibuat dan di-seed oleh engine saat start pertama).
- Workflow riset `kernel.yml`: kernel XNU hosted OneiOS (24A446) **berhasil dibangun** di GitHub Actions dengan clang 23 dan corecrypto asli saja (454 s, artefak CI, tidak masuk APK).
- `profiles/ipados-27.0.1-24A446-iPad17,3.draft.toml`: profil image iPad17,3 / j820ap yang dibaca dari IPSW Apple lewat HTTP Range (`ipad-profile.yml`).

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
