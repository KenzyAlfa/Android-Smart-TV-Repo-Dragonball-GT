# CleanYourTV — Android TV (tema Dragon Ball GT)

Aplikasi Android TV untuk memantau dan menjeda pemblokir iklan DNS
(Pi-hole v6 / v5 dan AdGuard Home) dari sofa, plus pemilih wallpaper
tema Dragon Ball GT.

## Fitur

- Dashboard: jumlah query hari ini, jumlah yang diblokir, persen blokir,
  dan status blocking (aktif / dijeda).
- Jeda blocking 5 menit, lalu lanjutkan lagi.
- Pengaturan server: jenis (Pi-hole / AdGuard Home), URL, user, password.
  Tersimpan di SharedPreferences. Bisa juga diimpor sekali dari
  `config.json` yang diletakkan di folder file eksternal aplikasi
  (`{"kind": "pihole"|"adguard", "url", "user", "password"}`) — file
  dihapus setelah diimpor.
- Wallpaper: 5 gambar tema (Goku Super Saiya 2/3/4, Super Vegeta,
  Vegeta Super Saiya 4). Dipilih lewat grid di layar Wallpaper,
  tersimpan, dan langsung jadi background aplikasi. Aplikasi juga
  mencoba `WallpaperManager.setBitmap` untuk wallpaper perangkat;
  kalau TV memblokirnya, aplikasi tetap memakai wallpaper sebagai
  background dan memberi tahu pengguna.

## Wallpaper: kenapa base64?

File gambar asli (`.webp`) tidak bisa dikirim lewat GitHub connector
yang hanya menerima file teks UTF-8. Karena itu kelima gambar disimpan
sebagai teks base64 di `app/src/main/assets/wallpapers_base64.txt`
(satu file JSON: nama -> base64). Saat pertama kali dibutuhkan,
aplikasi mendekode gambar itu ke penyimpanan internal
(`getFilesDir()/wallpapers/`) dan memakainya dari sana. Isi hasil
dekode identik dengan file `.webp` aslinya.

## Build

Butuh JDK 17, Gradle 8.7, dan Android SDK (platform android-34,
build-tools 34.0.0, platform-tools). Tanpa dependensi eksternal lain.

```sh
export JAVA_HOME=/path/ke/jdk-17
export ANDROID_HOME=/path/ke/android-sdk
gradle assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

### Build manual (tanpa Gradle)

Gradle daemon tidak bisa jalan di VM Linux ini (setiap build gagal
dengan `Could not receive a message from the daemon`, bahkan untuk
proyek Gradle kosong). Karena itu ada skrip build manual yang memakai
tool Android SDK langsung dan menghasilkan APK yang sama:

```sh
bash build-manual.sh
# APK: build/CleanYourTV-debug.apk
```

Langkahnya: aapt2 compile/link (resource + `R.java`) → javac →
d8 (dex) → tambah classes.dex → zipalign → apksigner (keystore debug
dibuat sekali di `debug.keystore`, jangan di-commit).

## Catatan

- Aplikasi ini ditulis dari nol berdasarkan dokumentasi API publik
  Pi-hole (https://docs.pi-hole.net/api/) dan AdGuard Home
  (https://github.com/AdguardTeam/AdGuardHome/tree/master/openapi).
- Gambar tema dibuat dengan generator gambar (bukan aset resmi),
  untuk pemakaian pribadi.
