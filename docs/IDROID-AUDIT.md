# Audit: tiann/iDroid (GPL-3.0), dibaca pada commit 1266b873 (2026-12-10)

**Apa itu.** iDroid menjalankan userland iOS asli (launchd, sekitar 200 daemon, backboardd, SpringBoard) di Android tanpa root, tanpa emulasi CPU, dan tanpa hypervisor. `ikernel` adalah program C++ (NDK) yang **menggantikan** XNU: setiap `svc #0x80` dari guest ditangkap filter seccomp dan dijawab oleh ikernel (syscall BSD, Mach trap, Mach IPC, kqueue, workqueue, IOKit). Setiap proses iOS adalah proses Linux hasil `fork`.

## Yang relevan untuk Xiaomi Pad 6

| Hambatan iPadOS6 | Jawaban iDroid | Catatan untuk Pad 6 |
|---|---|---|
| CPU tanpa PAC (Kryo 585) | Shared cache disiapkan sekali (`fwprep cache`): branch dan load yang diautentikasi ditulis ulang menjadi instruksi biasa, LDAPR menjadi LDAR, sisanya ditangani ikernel saat trap. Syarat PAC dihapus sejak #68. | Ini titik terkuat iDroid untuk SM8250. |
| Kernel Linux | Butuh 5.10 untuk CPU tanpa PAC (pidfd_getfd 5.6 punya fallback). "Not tried below 6.1." | Pad 6 kemungkinan 4.19: **di bawah syarat**. Diagnostics mengukur versi aslinya. |
| AEA dan APFS | `fwprep` (Go) membaca APFS langsung dari arsip AEA (kunci dari URL Apple di arsip itu) dan membangun registry IOKit dari device tree. | Sama mekanismenya dengan `oneios-tool image aea-decrypt` yang sudah ada di APK. |
| GPU | Metal → reims-vgpu → Vulkan; diuji di Adreno 840; Adreno lain "mostly supported". | Adreno 650 belum dilaporkan. |
| Firmware | iOS 27.2.1 (24B156) iPhone14,7 saja. | **Bukan iPadOS.** Port ke identitas iPad belum ada. |
| Bagian di dalam iOS (audio driver, installer) | Butuh Mac dengan Xcode. | Tidak bisa dibangun di runner Linux. |

## Lisensi

GPL-3.0-or-later. iPadOS6 berlisensi MIT. `ikernel` dan `fwprep` adalah program terpisah yang dijalankan sebagai proses (agregasi), jadi bisa ikut APK asalkan: teks GPL-3.0 disertakan, Corresponding Source pada commit yang sama ikut diterbitkan (tarball sumber sebagai aset rilis), dan tidak ada kode iDroid yang disalin ke kode MIT iPadOS6. Merek "iDroid" tidak dipakai (TRADEMARKS.md).

## Keputusan

Sesuai arahan: **XNU hosted (OneiOS xnuhost) tetap engine utama.** iDroid dibangun di CI (`idroid.yml`) untuk membuktikan bahwa ikernel dan fwprep bisa dikompilasi dari sumber. Keduanya dibundel sebagai engine pembanding hanya setelah ada uji di tablet yang bisa dibandingkan (perlu identitas iPad atau firmware iPhone14,7). Ide yang bisa langsung dipakai untuk engine utama: penulisan ulang instruksi PAC dan LDAPR di shared cache saat persiapan, sebagai pelengkap `non-pac-emu` OneiOS yang menanganinya lewat trap SIGILL.
