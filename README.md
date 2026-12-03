# RPG MV Player

Aplikasi Android sederhana untuk menjalankan game RPG Maker MV langsung dari folder di HP,
tanpa build ulang per game. Repo ini hanya berisi kode aplikasi, tidak ada aset game.

## Cara pakai
1. Salin folder game ke HP (misalnya `Games/Endless Summer`). Folder harus berisi
   `index.html`, atau punya subfolder `www/index.html`.
2. Buka aplikasi, beri izin "Akses semua file" (Android 11 ke atas).
3. Tekan **Tambah game**, pilih foldernya, lalu tekan nama game untuk bermain.

Kontrol: sentuh = klik, tahan = klik kanan/menu cheat, tombol Back = Escape (menu),
tahan Back = keluar dari game.

Catatan: Android tidak mengizinkan memilih root penyimpanan atau folder Download itu sendiri,
pilih subfolder di dalamnya.

## Build
Push ke GitHub, buka tab Actions, jalankan **Build Player APK**, lalu unduh
`app-debug.apk` dari Artifacts. Atau lokal dengan Android Studio / `gradle assembleDebug`
(JDK 17, Gradle 8.7+).

## Cara kerja
Game dimuat di WebView lewat `https://g<id>.rpgplayer.local/`. File dibaca langsung dari
folder game (dengan dukungan header Range untuk audio/video). Tiap game punya origin sendiri,
jadi save (localStorage) tidak tercampur antar game.

## Batasan
- Tidak ada tombol virtual (Shift, dan sebagainya). Game/plugin yang butuh keyboard tertentu
  tidak bisa dipakai penuh.
- Game yang bergantung pada fitur NW.js (`require`, `fs`, `nw.gui`) tidak jalan.
- Save PC (`*.rpgsave`) tidak otomatis dibaca; save di aplikasi ini disimpan di penyimpanan WebView.
