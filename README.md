![Kunci Anak: video jalan terus, jari kecil bebas menekan](docs/gambar/banner.png)

# Kunci Anak

Aplikasi Android untuk mengunci layar saat anak menonton video. Videonya tetap jalan, tetapi sentuhan, tombol navigasi, dan tombol volume tidak berfungsi sampai orang tua membukanya.

Android 8.0 ke atas · Tanpa iklan · Tanpa izin internet · [English](README.en.md)

## Tampilan

| Layar terkunci | Geser untuk membuka | PIN (opsional) |
|---|---|---|
| ![Panduan membuka kunci tampil di atas video](docs/gambar/terkunci.png) | ![Slider gembok di kanan bawah](docs/gambar/geser-buka.png) | ![Papan angka untuk memasukkan PIN](docs/gambar/pin.png) |

<details>
<summary>Layar pengaturan, mode terang dan gelap</summary>

| Terang | Gelap |
|---|---|
| ![Layar pengaturan mode terang](docs/gambar/layar-utama.png) | ![Layar pengaturan mode gelap](docs/gambar/layar-utama-gelap.png) |

</details>

*Gambar di atas adalah pratinjau yang dirender dari layout dan teks aplikasi, bukan tangkapan layar perangkat. Tampilan asli bisa sedikit berbeda di tiap merek. Adegan videonya hanya ilustrasi.*

## Fitur

- **Kunci dari Pengaturan Cepat.** Satu ketukan saat video sedang diputar.
- **Buka dengan dua langkah.** Tahan gembok, lalu geser ke atas. Lama menahan dan posisi gembok bisa diatur.
- **PIN opsional**, 3–8 digit. Salah lima kali, papan angka terkunci 30 detik.
- **Kembali otomatis** ke aplikasi yang dikunci jika anak berhasil keluar.
- **Kunci tombol volume**, dan opsi menyalakan layar lagi jika tombol power tertekan.
- **Panduan membuka kunci** tampil 5 detik setelah layar dikunci.
- **Bahasa Indonesia dan Inggris.**

## Pasang

1. Unduh APK dari halaman [Releases](../../releases), lalu buka di perangkat Android.
2. Buka Kunci Anak dan ketuk **Aktifkan Layanan**, lalu nyalakan layanan aksesibilitasnya.
3. Ketuk **Tambah** untuk memasang tombol di Pengaturan Cepat.

**Muncul pesan "Setelan terbatas"?** Android 13 ke atas membatasi izin aksesibilitas untuk aplikasi dari luar toko. Buka Info aplikasi Kunci Anak → ⋮ → **Izinkan setelan terbatas**, lalu ulangi langkah 2.

**Pemasangan ditolak karena developer belum terverifikasi?** Lihat [panduan resmi Google](https://support.google.com/android/answer/17588095) atau pasang lewat `adb install`.

## Pakai

**Mengunci:** putar video, buka Pengaturan Cepat, lalu ketuk **Kunci Anak**.

**Membuka:** tahan 🔒 selama 1 detik sampai slider muncul, angkat jari, lalu geser 🔒 ke atas sampai 🔓 dalam 5 detik.

**Terjebak?** Restart perangkat. Kunci tidak aktif lagi setelah restart.

## Batasan

- Tombol power tidak bisa diblokir sepenuhnya.
- Gestur Home bisa lolos di sebagian perangkat. Fitur kembali otomatis akan membuka lagi aplikasinya, tetapi video mungkin terjeda atau mulai dari awal.
- Aplikasi ini mencegah sentuhan tidak sengaja. Ini bukan pengganti kontrol orang tua atau pengawasan.

## Privasi

Kunci Anak memakai `AccessibilityService`, izin yang kuat, jadi berikut persisnya yang diakses:

| Yang dipakai | Untuk apa |
|---|---|
| Lapisan di atas layar dan tombol fisik | Memblokir sentuhan dan tombol selama terkunci |
| Nama paket dan kelas aplikasi yang tampil | Kembali ke aplikasi yang dikunci. Hanya di memori, tidak disimpan |
| Status audio sedang berputar atau tidak | Melanjutkan video yang terjeda saat layar dikunci |

Isi layar tidak bisa dibaca (`canRetrieveWindowContent="false"`) dan aplikasi tidak meminta izin `INTERNET`. PIN disimpan sebagai hash SHA-256 dengan salt. Ini cukup untuk menahan anak, tetapi jangan pakai PIN yang sama dengan PIN penting lainnya.

## Build

Butuh JDK 17 dan Android SDK 36.

```bash
./gradlew testDebugUnitTest assembleDebug
```

APK ada di `app/build/outputs/apk/debug/`. Untuk rilis bertanda tangan, buat `keystore.properties` di root proyek, lalu jalankan `./gradlew assembleRelease`:

```properties
RELEASE_STORE_FILE=../release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

`keystore.properties` dan `*.jks` sudah masuk `.gitignore`. Jangan pernah meng-commit keduanya.

## Kredit dan lisensi

Kunci Anak adalah fork dari [Baby Touch Lock](https://github.com/dmici/baby-touch-lock) karya Davide Micieli. Daftar perbedaannya ada di [PERUBAHAN.md](PERUBAHAN.md).

Dilisensikan di bawah [GPL-3.0-or-later](LICENSE). Jika Anda membagikan versi yang diubah, kode sumbernya harus ikut tersedia dengan lisensi yang sama.
