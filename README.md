# Presensi Balai (Android)

Aplikasi Android untuk mengotomatiskan **Absen Masuk** di Balai Bahasa Provinsi Jawa Timur saat Anda tiba di area kantor pada jam pagi (`06:00 - 07:30`, Senin - Jumat) tanpa harus membuka browser atau mengetuk layar secara manual.

## Cara Kerja
1. **Geofence & Pemantauan Pagi**: Menggabungkan Google Play Services Geofencing dan *Foreground Location Service* pada jam jadwal (`06:00 - 07:30`) agar tidak dimatikan oleh sistem penghemat daya Xiaomi.
2. **Eksekusi Langsung di WebView**: Saat GPS mendeteksi Anda berada di dalam radius balai, aplikasi memuat halaman Google Apps Script di WebView internal menggunakan GPS asli HP dan cookie/localStorage asli perangkat Anda, memilih nama `Marcello Ilham`, lalu menekan tombol `Absen Masuk`.
3. **Notifikasi Hasil**: Menampilkan notifikasi hasil (`Presensi Berhasil!`, `Sudah Absen Masuk!`, atau peringatan jika butuh tindakan).

## Cara Build Menjadi File `.apk` Lewat GitHub (Tanpa Android Studio)
1. Buat repository baru di GitHub (boleh **Private**).
2. Upload seluruh isi folder proyek ini (termasuk folder `.github/workflows/build-apk.yml`) ke branch `main`.
3. Buka tab **Actions** di repository GitHub Anda, lalu tunggu workflow **Build Debug APK** selesai (sekitar 2-4 menit).
4. Buka hasil run yang sudah hijau, lalu unduh artifact **`presensi-balai-debug-apk`**.
5. Ekstrak file `.zip` tersebut untuk mendapatkan `app-debug.apk`, kirim ke HP Xiaomi Redmi Note 12 Pro Anda, lalu pasang.

## Setup Awal di Xiaomi Redmi Note 12 Pro (Sekali Saja)
Buka aplikasi **Presensi Balai**, lalu lengkapi daftar izin di layar utama:
1. **Lokasi Akurat** -> pilih *Saat aplikasi digunakan*.
2. **Lokasi Sepanjang Waktu** -> ubah ke **Izinkan sepanjang waktu** (*Allow all the time*).
3. **Notifikasi Hasil** -> **Izinkan**.
4. **Penghemat Baterai** -> ubah ke **Tidak ada pembatasan**.
5. Tekan tombol **Autostart MIUI** -> aktifkan sakelar untuk **Presensi Balai**.
6. Kunci aplikasi di *Recent Apps* (tahan kartu aplikasi -> ketuk ikon gembok) agar tidak dibersihkan RAM.
7. Tekan tombol **Tes Kering** terlebih dahulu untuk memastikan nama `Marcello Ilham` berhasil ditemukan tanpa mengirim absen sungguhan.
