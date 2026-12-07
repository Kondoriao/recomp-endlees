# Curious Tales of Yaezujima (pemutar Android)

Aplikasi Android khusus untuk menjalankan game RPG Maker MV ini. Nama dan icon aplikasi
mengikuti game. File game tidak ada di dalam APK, kamu install sendiri dari ZIP atau folder.

## Cara pakai
1. Pasang APK, lalu buka aplikasinya.
2. Tekan **Install dari ZIP** (ZIP game) atau **Install dari folder** (folder game, boleh
   folder induk yang berisi `www`). Game disalin ke penyimpanan aplikasi, tidak perlu izin
   akses semua file.
3. Tekan **Mainkan**.

## Kontrol
- Analog kiri = tombol panah (4 arah)
- A = Enter (OK), B = Escape (batal/menu), Dash = Shift, Q/W = PageUp/PageDown
- Tombol **UI** di pojok kanan atas menyembunyikan/menampilkan kontrol layar
- Sentuh layar tetap bisa dipakai seperti biasa
- Tombol Back = Escape, tahan Back = keluar dari game

## Build
Push ke GitHub, buka tab Actions, jalankan **Build Player APK**, lalu unduh `app-debug.apk`
dari Artifacts. Lokal: `gradle assembleDebug` (JDK 17, Gradle 8.7+).

## Catatan
- Save game disimpan di penyimpanan WebView (per aplikasi), bukan di folder game.
- Game yang bergantung pada NW.js (`require`, `fs`, `nw.gui`) tidak jalan.
