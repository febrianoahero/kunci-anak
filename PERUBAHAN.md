# Perubahan dari Baby Touch Lock

Fork dari [Baby Touch Lock](https://github.com/dmici/baby-touch-lock) karya Davide Micieli,
commit `6f272753d9d8271d274c0fcd3549e097ec2b506c`. Lisensi tetap GPL-3.0-or-later. Diubah Januari 2027.

- **Buka kunci dua langkah:** tahan gembok (0,5, 1, atau 2 detik; bawaan 1 detik), angkat jari, lalu geser penuh ke atas dalam 5 detik (`UnlockGate.kt`).
- **Kembali otomatis:** aplikasi yang tampil saat dikunci dibuka lagi jika anak keluar, maksimal 10 kali per menit (`ReturnGuard.kt`).
- **Pengaturan Cepat:** kunci baru aktif setelah panel tertutup, dengan cara cadangan jika sistem tidak menutupnya.
- **Video tetap berjalan:** panel ditutup tanpa membuka activity; jika video tetap terjeda, perintah putar media dikirim.
- **Posisi gembok** dapat dipilih di empat sudut.
- **Panduan membuka kunci** tampil 5 detik setelah mengunci dan dapat dimatikan.
- **Bahasa:** Indonesia, Inggris, atau ikuti sistem. Terjemahan lain dihapus karena panduannya sudah tidak sesuai.
- UI memakai widget bawaan Android. AndroidX dan Material dihapus.
- `applicationId` menjadi `id.kuncianak.app`, jadi dapat dipasang berdampingan dengan aplikasi asli.

## Privasi

Layanan aksesibilitas kini menerima event `typeWindowStateChanged` dan memakai nama paket serta nama kelas
aplikasi yang tampil. Data itu hanya ada di memori. `canRetrieveWindowContent` tetap `false` dan tidak ada izin `INTERNET`.

## Build

Buka folder ini di Android Studio, atau jalankan `./gradlew test assembleRelease`.
Untuk rilis bertanda tangan, lihat bagian "Build" di README.
