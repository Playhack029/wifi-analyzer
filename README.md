# WiFi Analyzer (Android • Siap Build di GitHub)

Proyek aplikasi **WiFi Analyzer** berbasis Kotlin & Android Views (tanpa pustaka berat sehingga proses *build* di GitHub Actions sangat cepat dan stabil).

## Fitur Utama
- **Koneksi Aktif & Dead Zone Meter:** Menampilkan kekuatan sinyal (dBm) secara langsung, grafik riwayat sinyal, frekuensi/kanal, link speed, standar Wi-Fi, keamanan, IP/Gateway, opsi nada indikator, dan tes *ping* ke router lokal.
- **Pemindai Sekitar & Pemeriksa Keamanan:** Daftar Wi-Fi sekitar lengkap dengan filter pita (`2.4 / 5 / 6 GHz`), lebar kanal, dan label keamanan (`Terbuka`, `WEP/TKIP`, `WPA2`, `WPA3`, `OWE`, `EAP`).
- **Grafik Kepadatan Kanal:** Visualisasi lengkungan kanal yang tumpang tindih serta rekomendasi kanal paling sepi.
- **Panduan & Cek Izin:** Ringkasan status izin Lokasi/GPS dan cara membaca angka dBm.

## Cara Build APK dari HP lewat GitHub Actions

1. **Buat repository baru** di GitHub (misalnya bernama `wifi-analyzer`), pilih branch utama `main`.
2. **Ekstrak file ZIP** ini di HP (atau komputer).
3. **Upload seluruh file & folder** ke repository tersebut.
   > **Penting (khusus pengguna browser HP):** Banyak pengelola file HP menyembunyikan folder yang berawalan titik (`.github`). Pastikan file **`.github/workflows/build.yml`** ikut terunggah! Kalau tidak terlihat saat upload, buat manual lewat GitHub:
   > - Ketuk **Add file → Create new file**
   > - Ketik nama file persis: `.github/workflows/build.yml`
   > - Salin isi file `build.yml` lalu **Commit changes**.
4. **Jalankan Build:**
   - Setiap kali ada *push* ke branch `main`/`master`, tab **Actions** otomatis mulai mengompilasi APK.
   - Bisa juga dijalankan manual: buka tab **Actions → Build Android APK → Run workflow**.
5. **Unduh & Pasang APK:**
   - Setelah muncul centang hijau, buka hasil *workflow* tersebut.
   - Unduh artifact **`WifiAnalyzer-Debug-APK`** (berbentuk `.zip`).
   - Ekstrak file `.zip` tersebut untuk mendapatkan `app-debug.apk`, lalu pasang di HP Android.

## Catatan Penting Android
- Saat pertama dibuka, izinkan **Lokasi** (dan **Perangkat di sekitar** pada Android 13+) serta nyalakan **GPS/Lokasi** supaya nama Wi-Fi (SSID) dan daftar jaringan sekitar terbaca.
- Android membatasi pemindaian ulang Wi-Fi (~4 kali tiap 2 menit) untuk menghemat baterai.
- Aplikasi ini murni bekerja untuk diagnostik lokal dan tidak mengirim data apa pun ke server luar.
