# Merilis Dempo Home

Panduan ini untuk pemilik repositori. Isinya dua bagian: membuat kunci tanda tangan sekali seumur aplikasi, lalu
merilis versi baru setiap kali siap.

## Kenapa kunci sendiri

Android hanya mau memasang versi baru di atas versi lama kalau keduanya ditandatangani **kunci yang sama**. APK uji
dari CI memakai kunci uji yang disimpan sementara di cache GitHub; kunci itu bisa hilang dan diganti, dan pengguna
lalu harus menghapus aplikasi (beserta semua pengaturannya) sebelum bisa memasang versi baru. Kunci rilis milik
Anda sendiri tidak pernah berganti.

**Aturan kunci:**

- Kunci dan kata sandinya dibuat di perangkat Anda sendiri, dan tidak pernah masuk repositori, log, atau chat.
- **Simpan cadangannya di dua tempat terpisah**, misalnya flashdisk dan penyimpanan cloud pribadi. Kunci yang
  hilang tidak bisa dibuat ulang: aplikasi yang sudah terpasang di TV orang tidak akan bisa diperbarui lagi.
- Kalau kunci bocor, siapa pun bisa membuat "pembaruan" palsu. Jangan pernah membagikannya.

## Bagian 1: membuat kunci (sekali saja)

Bisa dari HP Android dengan Termux, atau dari komputer yang punya Java.

### Dari HP Android (Termux)

1. Pasang **Termux** dari F-Droid (versi Play Store sudah usang).
2. Di Termux, pasang Java dan GitHub CLI:

   ```
   pkg update
   pkg install openjdk-17 gh
   ```

3. Buat kunci. Ganti `dempo` di `-alias` kalau mau nama lain, dan ingat namanya:

   ```
   keytool -genkeypair -v -keystore dempo-release.keystore -storetype PKCS12 \
     -keyalg RSA -keysize 4096 -validity 10000 -alias dempo
   ```

   Keytool menanyakan kata sandi (ketik dua kali) dan beberapa data nama. Data nama boleh diisi seperlunya;
   kata sandinya yang penting. Dengan PKCS12, kata sandi kunci sama dengan kata sandi berkas.

4. Ubah berkas kunci menjadi teks base64 untuk GitHub:

   ```
   base64 -w 0 dempo-release.keystore > dempo-release.b64
   ```

5. Simpan cadangan `dempo-release.keystore` dan kata sandinya di dua tempat sekarang juga, sebelum lanjut.

### Dari komputer

Langkahnya sama dengan Termux mulai langkah 3, di terminal yang sudah ada Java 17 (`keytool`). Di macOS, langkah 4
memakai `base64 -i dempo-release.keystore -o dempo-release.b64`.

## Bagian 2: memasukkan kunci ke GitHub (sekali saja)

GitHub menyimpannya sebagai **Secret** yang terenkripsi. Workflow bisa memakainya, tapi tidak ada orang (termasuk
Anda) yang bisa membacanya kembali.

**Cara termudah, dari Termux:**

```
gh auth login
gh secret set DEMPO_KEYSTORE_BASE64 --repo Frangga11/glass-tv-home < dempo-release.b64
gh secret set DEMPO_KEYSTORE_PASSWORD --repo Frangga11/glass-tv-home
gh secret set DEMPO_KEY_ALIAS --repo Frangga11/glass-tv-home
gh secret set DEMPO_KEY_PASSWORD --repo Frangga11/glass-tv-home
```

Tiga perintah terakhir menanyakan nilainya: kata sandi, alias (`dempo`), dan kata sandi lagi.

**Atau lewat situs GitHub:** buka repositori → **Settings** → **Secrets and variables** → **Actions** →
**New repository secret**, lalu buat empat secret dengan nama di atas. Isi `DEMPO_KEYSTORE_BASE64` adalah seluruh
isi berkas `dempo-release.b64`.

Setelah itu, hapus `dempo-release.b64` dari HP (cadangan `.keystore` tetap disimpan):

```
rm dempo-release.b64
```

## Bagian 3: merilis versi baru

1. Pastikan versinya sudah diuji di TV dan sudah masuk `main`.
2. Naikkan versi di `launcher/app/build.gradle`: `versionName` (misalnya `0.5.0` ke `0.5.1`) dan `versionCode`
   (selalu bertambah, misalnya `1` ke `2`). Tanpa ini, workflow berhenti karena versi itu sudah pernah dirilis.
3. Di GitHub: **Actions** → **Release** → **Run workflow** → pilih branch `main`, tulis catatan perubahan, lalu jalankan.
4. Workflow menjalankan semua tes, membangun APK, menandatanganinya dengan kunci Anda, memastikan tanda tangannya
   bukan kunci uji, lalu membuat Release `v0.5.1` berisi:
   - `Dempo-Home-0.5.1.apk`, berkas APK langsung (bukan ZIP);
   - `version.json`, untuk pemeriksaan pembaruan di aplikasi;
   - SHA-256 APK dan sidik jari sertifikat di catatan rilis.

Sidik jari sertifikat di rilis pertama sebaiknya Anda catat. Semua rilis berikutnya harus menunjukkan sidik jari
yang sama.

## Yang belum dinyalakan

- **Pemeriksaan pembaruan di aplikasi** (`AppUpdateManager`) masih dimatikan (`UPDATE_CHANNEL_ENABLED = false`) dan
  masih membaca `release/version.json` di cabang `main`. Setelah rilis pertama ada, alamatnya perlu diarahkan ke
  `version.json` milik rilis, dan aplikasi sebaiknya memeriksa SHA-256 APK sebelum memasangnya.
- **Folder `release/`** masih berisi APK dan `version.json` milik Glass TV Home (proyek asal, `versionCode` 40).
  Folder ini harus dikosongkan atau dihapus sebelum pemeriksaan pembaruan dinyalakan; kalau tidak, aplikasi akan
  menawarkan APK proyek asal sebagai "pembaruan".
