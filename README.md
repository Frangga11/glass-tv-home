# Dempo Home Launcher

**Layar utama untuk Android TV dan Google TV: aplikasi, cuaca, jadwal salat, azan, dan ayat pilihan dalam
satu tampilan kaca yang tenang. Dibuat di Pagar Alam, di kaki Gunung Dempo.**

| | |
|---|---|
| Nama di TV | Dempo Home |
| ID aplikasi | `id.dempo.home` |
| Versi | 0.5.0 (masih pengembangan, belum dirilis) |
| Kebutuhan | Android TV atau Google TV, Android 8.0 atau lebih baru |
| Bahasa | Indonesia dan Inggris |

**Belum ada APK resmi Dempo Home.** Tautan unduhan resmi akan dipasang di sini saat rilis pertama terbit.
APK uji dari GitHub Actions hanya untuk pengujian.

## Isinya

- **Beranda kaca.** Dock dan baris aplikasi yang bisa diatur sendiri: urutan, sembunyikan, dan hapus aplikasi
  langsung dari Pengaturan. Kursor kaca mengikuti tombol arah remote.
- **Cuaca dan kualitas udara (AQI)** untuk lokasi Anda, ditambah ketinggian tempat.
- **Jadwal salat dan azan.** Untuk Kota Pagar Alam memakai jadwal resmi Kemenag RI yang sudah diverifikasi;
  kota lain memakai perhitungan di perangkat. Ada tanggal Hijriah dan ayat pilihan harian.
- **Profil keluarga** dengan foto, PIN, dan mode anak.
- **Batas waktu menonton.** Hitung mundur per sesi, batas harian, dan jam tidur. Saat waktu habis, TV tidak
  mati sendiri: layar meminta pilihan Matikan TV atau Lanjutkan menonton (dengan PIN).
- **Layar siaga** dengan empat bentuk widget (Ringkas, Linear, Kolom, Bentang) dalam kaca bening, foto
  sendiri lewat QR dari HP, dan mode malam yang redup.
- **Pengaturan cepat** dari bilah atas: wallpaper, sumber masukan (HDMI), Wi-Fi, bahasa, mulai ulang, matikan
  TV, dan bersihkan cache dengan laporan rinci.
- **Spesifikasi TV**: RAM, prosesor, layar, HDR, format video dan audio, penyimpanan, dan jaringan.
- **Ringan**: tidak ada layanan latar baru, satu wallpaper di memori, dan tidak bekerja saat aplikasi lain
  sedang dibuka.

## Memasang di TV

Yang dibutuhkan: TV atau box Android TV / Google TV (Android 8 ke atas), dan HP Android dengan aplikasi ADB
(misalnya aplikasi yang bisa memasang APK lewat jaringan).

1. **Aktifkan opsi pengembang di TV.** Biasanya di Setelan → Preferensi Perangkat → Tentang → tekan OK pada
   **Build** tujuh kali. Letaknya bisa berbeda di tiap merek; cari "opsi pengembang" untuk model TV Anda.
2. **Nyalakan debugging.** Di Opsi pengembang, aktifkan **USB debugging** dan, kalau ada,
   **debugging jaringan** atau **ADB jaringan**.
3. **Sambungkan HP ke TV** lewat aplikasi ADB memakai alamat IP TV (Setelan → Jaringan → nama Wi-Fi).
   Saat TV bertanya "Izinkan debugging?", centang **Selalu izinkan**, lalu OK.
4. **Pasang APK Dempo Home** dari aplikasi ADB di HP.
5. **Jadikan layar utama** dengan perintah ini di shell ADB:

   ```
   cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity
   ```

   Nama paket Java di dalam kode tetap `com.gathin.tvhome`, jadi nama kelasnya ditulis lengkap.
6. **Aktifkan layanan tombol Home** saat Dempo Home memintanya (Pengaturan → Perangkat). Layanan ini membuat
   tombol Home remote selalu kembali ke Dempo Home, dan dibutuhkan untuk Mulai ulang, Matikan TV, serta layar
   waktu habis. Dempo Home bisa mengaktifkannya otomatis lewat ADB; kalau tidak bisa, tersedia perintahnya.

Untuk membersihkan TV dari aplikasi bawaan yang tidak terpakai (debloat), ikuti panduan lengkap di
[AGENTS.md](AGENTS.md). Jangan menonaktifkan aplikasi sistem tanpa tahu fungsinya.

**Bersama Glass TV Home.** Dempo Home terpasang sebagai aplikasi sendiri dan bisa berdampingan dengan Glass TV
Home. Kalau keduanya terpasang, matikan azan di salah satunya supaya tidak berbunyi dua kali.

## TV yang didukung

Android TV dan Google TV dengan Android 8 atau lebih baru: Xiaomi, Sony, TCL, Philips, sebagian Hisense,
Chromecast with Google TV, Mi Box, NVIDIA Shield, dan proyektor Android. Daftar model yang sudah diuji ada di
[docs/DEVICES.md](docs/DEVICES.md).

Tidak bisa: Samsung (Tizen), LG (webOS) sebagai layar utama, Roku, VIDAA, dan Apple TV. Untuk TV seperti ini,
pasang box Android TV di port HDMI-nya.

## Untuk pengembang

- Tes: `python3 -m unittest discover -s tests`, lalu `cd launcher && ./gradlew testReleaseUnitTest assembleRelease`.
- Aturan kerja repositori ada di [AGENTS.md](AGENTS.md).
- Dokumentasi asli Glass TV Home tetap tersedia di [docs/GLASS-TV-HOME-README.md](docs/GLASS-TV-HOME-README.md).

## Asal dan kredit

Dempo Home dikembangkan dari [Glass TV Home](https://github.com/aqmangge/glass-tv-home) karya aqmangge
(@imsomangge), yang berasal dari [Clean Your TV](https://github.com/Gathin23/cleanyourtv) karya Gathin. Sebagian
tampilan dan navigasinya diadaptasi dari [TV Home Universal](https://github.com/destradess/tv-home-universal)
karya Mihir Gupta. Semuanya berlisensi MIT; lihat [LICENSE](LICENSE) dan
[THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES.md).

- Huruf Inter dan Amiri Quran berlisensi SIL Open Font License; pemberitahuannya ada di
  `launcher/FONT-LICENSE-OFL.txt`.
- Gambar tempat beserta keterangannya adalah gambar harian Bing (Microsoft), diambil langsung oleh TV Anda.
  Koleksi wallpaper memakai foto dari Unsplash dan Pexels.
- Cuaca dan kualitas udara dari Open-Meteo. Jadwal salat Kota Pagar Alam dari Kemenag RI.
