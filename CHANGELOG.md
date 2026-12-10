# Changelog

## 0.5.1-native — 2026-12-11

- **Perbaikan: "Buat image set" gagal di langkah /private/var** (`imagework/build/data/db/timezone/localtime: Permission denied`). Laporan Xiaomi Pad 6 (0.5.0) menunjukkan pengambilan komponen dan dekripsi AEA sudah berhasil. Yang gagal adalah salinan /private/var: isinya punya symbolic link, dan folder file eksternal (FUSE) menolak symlink. Folder kerja image build sekarang selalu di penyimpanan internal aplikasi; image set dan komponen tetap di tempatnya.
- Baris "Dekripsi AEA terakhir" di Engine & Boot Log ditandai sebagai hasil lama bila ada image build sesudahnya (image build mendekripsi sendiri).

## 0.5.0-native — 2026-12-10

Alpha eksperimental. **iPadOS belum di-boot di Xiaomi Pad 6 fisik.** Kernel.kc yang Anda buat di tablet tetap dipakai, tidak dibangun ulang.

- **Image set di tablet, dengan atau tanpa jaringan untuk oneios-tool**: bila `image fetch` oneios-tool gagal, aplikasi mengambil sendiri komponen yang kurang dari IPSW Apple dengan pembaca Kotlin-nya (resume, CRC-32). Untuk sistem dari IPSW yang diimpor, semuanya diambil dari file itu (mode offline). Komponen yang sudah ada tidak dibaca ulang. Dekripsi AEA tetap butuh kunci dari layanan Apple, sekali saja.
- **Rotasi tanpa root**: accelerometer dan gyroscope Android (SensorManager) diteruskan ke perangkat motion guest. iOS (CoreMotion) yang menggabungkan keduanya, seperti di iPad. Di runner, iOS menerima ±1165 frame per menit, termasuk laporan orientasi.
- **Uji input dari dalam iPadOS (runner)**: tap lewat jalur input aplikasi tercatat iOS sebagai satu sentuhan di tengah layar, dan perangkat pena (Digitizer/Stylus, Built-In) terdaftar di iOS.
- **Plug-in GPU iPadOS (Metal → metal2vulkan-rt → Turnip a650)**: dibangun di runner macOS `xcode-27` GitHub (Xcode 27.1, iPhoneOS SDK 27.1) dengan stub iOS 27 dari shared cache iPad17,3 sendiri. Peta alamat QuartzCore iPad memakai nilai upstream, yang memang milik cache iPad17,3 24A446; pemeriksaan instruksi saat runtime tetap aktif. Aplikasi memasangnya sebagai `kernel.kc.gpuaddon` di image set (SHA-256 diperiksa). Turnip dan bridge metal2vulkan-rt untuk arm64e iOS 27 sudah terbukti terbangun; status bundle akhir ada di catatan rilis.
- Kode sumber plug-in (metal2vulkan GPL, Mesa, NativeMetal) dilampirkan bersama binernya.

## 0.4.1-native — 2026-12-10

- **Perbaikan: oneios-tool bisa me-resolve nama di tablet.** Di 0.4.0, "Buat image set" menunggu 30 menit lalu gagal (`Dns Failed: ... No address associated with hostname`): oneios-tool adalah biner statis, dan libc statis Android tidak punya klien netd. Sekarang aplikasi memberi alamat host Apple yang di-resolve Android dan server DNS jaringan aktif. Resolver oneios-tool memakai keduanya bila getaddrinfo gagal (query A lewat UDP; diuji dengan unit test).
- Laporan Xiaomi Pad 6 (0.4.0): prelink kernel.kc di tablet **berhasil** (audit 0 kegagalan, SHA-256 sama dengan kit), dan profil host `xiaomi-pad-6` dikenali.

## 0.4.0-native — 2026-12-10

Alpha eksperimental. iPadOS 27.0.1 iPad17,3 asli **boot sampai launchd, backboardd, SpringBoard dan frame pertama di runner arm64 GitHub Actions** (CPU dengan PAC, dan juga lewat jalur tanpa PAC yang dipakai Xiaomi Pad 6). **Belum di-boot di Xiaomi Pad 6 fisik.**

- **Image set iPadOS di tablet**: tombol "Siapkan iPadOS (kernel + image set)". oneios-tool memeriksa setiap komponen terhadap IPSW Apple, mengambil yang kurang (root hash volume), mendekripsi image AEA, menyalin /private/var dengan pembaca APFS-nya sendiri, menjalankan tweak dengan profil perangkat iPad17,3, membuat seed Data, menulis manifest dan memverifikasi semuanya. identity.adt (DeviceTree j820ap) memberi iPadOS identitas iPad-nya sendiri.
- **Profil image iPad dipatok**: sha256 dan plain_sha256 image OS dan SystemOS dari dua fetch dan dua dekripsi di dua runner.
- **Profil perangkat iPad17,3 untuk oneios-tool** (iPad, J820, 1800×2880 @2x, 120 Hz) dan **baris host Xiaomi Pad 6** di xnuhost (23043RP34C, pipa, kona, SM8250): renderer KGSL SVM, setelan RAM untuk 8 GB, hanya mode hosted (tanpa root).
- **Prelink di tablet sama dengan CI**: oneios-tool di APK kini memakai daftar kext iPad yang sama dengan kit; di CI, jalur prelink tablet menghasilkan kernel.kc yang identik byte demi byte dengan kit (`1dc46982…`).
- **Layar sesi**: klien protokol tampilan shm xnuhost (JNI) menggambar frame iPadOS ke SurfaceView layar penuh.
- **Input tanpa root**: sentuh, multitouch, Xiaomi Smart Pen (tekanan, hover, tombol), mouse dan tombol volume dikirim dari tampilan aplikasi lewat FIFO ke xnuhost (langkah `follow` baru pada skrip input xnuhost).
- **CPU tanpa PAC**: sesi memakai `non-pac-emu=1` di CPU tanpa PAC (dengan `auto`, xnuhost menolak kernel arm64e di sana).
- **Pemeriksaan GPU**: hasil gpuctl KGSL SVM yang menentukan; penolakan memfd oleh kernel 4.19 hanya dicatat, tidak lagi menghalangi.
- Data besar dan folder sesi pindah ke penyimpanan internal aplikasi (hard link, unix socket dan FIFO bekerja di sana); instalasi lama di penyimpanan eksternal tetap dipakai.
- Foreground service menjaga sesi, image build, prelink dan dekripsi saat aplikasi di latar belakang.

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
