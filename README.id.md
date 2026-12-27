<div align="center">

<img src="assets/logo.png" width="96" height="96" alt="Logo Twitch NITRO" />

# Twitch NITRO

**Cuma stream dan chat. Tanpa ribet yang nggak perlu.**

[English](README.md) · **Bahasa Indonesia**

<br />

<a href="https://github.com/ZaynTamam/twitch-nitro/releases/latest/download/twitch-nitro-arm64.apk">
  <img src="https://img.shields.io/badge/Download_APK-v1.0.1-9146FF?style=for-the-badge&logo=android&logoColor=white" height="44" alt="Download APK" />
</a>

<sub>7.42 MiB (7.78 MB) · Android 8.0+ (arm64-v8a) · <a href="https://github.com/ZaynTamam/twitch-nitro/releases">Semua versi</a></sub>

</div>

<br />

Kalau kamu cuma pengin buka Twitch di HP Android, langsung nonton stream, dan baca chat tanpa terasa berat, Twitch NITRO dibuat untuk itu — dibangun ulang dari nol dengan **core 100% Rust** dan **UI native Kotlin**.

## Kenapa beda dari yang biasa

### 1. Tanpa bloat yang nggak penting
Begitu dibuka, langsung masuk ke daftar stream live. Tidak ada Stories, tidak ada tab kreator, tidak ada feed klip vertikal ala TikTok, dan tidak ada banner promo yang mengganggu layar.

### 2. Fokus kencang dan ringan
Twitch NITRO dibangun ulang dari nol dengan **engine 100% Rust** (menangani jaringan, resolusi stream, chat IRC live, dan emote) yang dipadukan dengan **UI native Kotlin (Jetpack Compose)**. Arsitektur inilah yang langsung menghasilkan keunggulan performanya:

- **Bebas beban runtime berat:** Tanpa WebView, tanpa jembatan JavaScript, dan tanpa tumpukan SDK besar — membuat ukuran APK tetap ringkas di **7.42 MiB** dengan cold start **211 ms**.
- **RAM irit tanpa jeda GC di core:** Rust mengelola memori secara native tanpa lonjakan *garbage collection* JVM, menjaga pemakaian RAM di halaman Home tetap di **122 MiB** (4x lebih irit) walau stream dan chat berjalan terus-menerus.
- **UI thread mulus di 120Hz:** Karena seluruh kerja berat jaringan, parsing, dan buffer chat ditangani Rust di belakang layar, Kotlin bisa fokus penuh menggambar antarmuka — menjaga scroll tetap di **7 ms p95** (nyaman di dalam batas 8.3 ms layar 120Hz).

Ini perbandingan nyata keduanya saat diukur langsung di HP yang sama:

| | Twitch NITRO (`v1.0.0`) | Twitch resmi (`v32.5.0`) |
| :--- | :--- | :--- |
| **Ukuran APK terpasang** | **7.42 MiB** (`arm64-v8a`) | **190.18 MiB** *(25x lebih besar)* |
| **Cold start (frame pertama)** | **211 ms** median *(209-304 ms)* | **564 ms** median *(513-690 ms)* |
| **RAM di halaman Home (`PSS`)** | **122 MiB** | **495 MiB** *(4x lebih boros RAM)* |
| **Scroll Home 120Hz (`p95`)** | **7 ms** *(p50: 5 ms, p99: 13 ms)* | **16 ms** *(p50: 11 ms, p99: 23 ms)* |
| **Android minimum** | Android 8.0+ | Android 12L+ |
| **Tab tambahan & promo** | Tidak ada (bebas Stories, tab kreator, feed klip vertikal, promo) | Ada |
| **Nonton tanpa login** | Penuh secara lokal (follow lokal, kategori, riwayat cari, backup JSON) | Terbatas tanpa akun |
| **Emote 7TV / BTTV / FFZ** | Bawaan (statis & animasi) | Tidak didukung |
| **Hitam AMOLED asli (`#000000`)** | Ada | Abu-abu gelap |
| **Kenyamanan jeda stream** | Suara jeda dikecilkan otomatis + animasi kucing santai | Layar jeda biasa & volume penuh |

<sub>*Diukur secara read-only di HP yang sama, Xiaomi Poco X8 Pro (Android 16 / HyperOS, 120Hz): 3x cold launch per aplikasi (`Displayed`), `dumpsys meminfo` (`TOTAL PSS`) saat idle di Home, dan 3x scroll Home (`dumpsys gfxinfo`: `1,052` frame di Twitch NITRO, `946` frame di Twitch resmi). Twitch NITRO juga memuat feed live siap tonton (`Fully drawn`) dalam median **654 ms** (`596-853 ms`).*</sub>

### 3. Nyaman dan langsung nonton
- **Langsung pakai tanpa akun:** Simpan daftar follow kanal & kategori secara lokal, cari kanal dengan saran otomatis, buka halaman channel lengkap 5 tab (`Home`, `About`, `Clips`, `Videos`, `Schedule`), dan putar live, VOD, maupun klip langsung di dalam aplikasi.
- **Jeda stream lebih adem:** Saat live stream masuk jeda komersial, Twitch NITRO otomatis mengecilkan suara jeda (`15%`, `Mute`, atau `Full`) dan menampilkan kucing animasi hangat yang bisa kamu ketuk sambil menunggu. Preview live di feed juga otomatis kembali ke thumbnail biasa saat terdeteksi jeda pre-roll, jadi bebas kilatan layar ungu saat scroll.
- **Enak dipakai harian:** Picture-in-Picture, audio latar belakang, gestur geser kecerahan & volume, sleep timer, kunci layar, pilihan kualitas default terpisah untuk Wi-Fi dan seluler, serta mini player yang bisa ditarik turun.

## Cara pasang

1. Ketuk tombol **Download APK** di paling atas untuk mengunduh `twitch-nitro-arm64.apk`.
2. Buka file APK yang sudah terunduh di HP Android kamu (Android 8.0 ke atas, 64-bit ARM).
3. Izinkan pemasangan dari browser atau file manager jika Android meminta izin, lalu ketuk **Install**.

Daftar follow lokal dan pengaturan bisa kamu ekspor atau pulihkan kapan saja lewat **Profile > Backup & Restore** dalam format file JSON.

## Batasan jujur (`v1.0.0`)

Supaya jelas dari awal sebelum kamu pasang:

- **Chat read-only tanpa akun:** Di mode lokal tanpa login, kamu bisa membaca chat live lengkap dengan emote Twitch, 7TV, BTTV, dan FFZ, tapi belum bisa mengirim pesan. Emote picker, autocomplete `@`, balasan berutas, dan ikon badge resmi masuk jadwal `v1.1.0`.
- **Follow dan riwayat tersimpan lokal di HP:** Follow kanal, kategori favorit, dan riwayat pencarian tidak disinkronkan ke server Twitch (gunakan fitur Backup JSON saat ganti HP).
- **VOD chat replay & lanjut tonton belum tersedia:** VOD saat ini diputar dari awal tanpa replay chat tersinkronisasi. Keduanya dijadwalkan untuk `v1.2.0`.
- **VOD khusus subscriber dibuka di browser:** Pembayaran langganan tidak ditangani di dalam aplikasi.
- **Jeda komersial tidak dilewati atau dihapus:** Overlay kucing hanya menemani dan mengecilkan volume demi kenyamanan selama jeda komersial berlangsung; fitur ini tidak memblokir, melewati, atau menghapus iklan Twitch. (Tekan tahan badge waktu `Ad` jika sewaktu-waktu perlu menyembunyikan overlay.)

## Disclaimer

**Twitch NITRO** adalah **klien pihak ketiga tidak resmi dan independen** yang **tidak berafiliasi dengan, tidak didukung oleh, tidak disponsori oleh, dan tidak terkait dengan Twitch Interactive, Inc.** maupun Amazon.com, Inc.

"Twitch", logo Twitch, serta seluruh nama, logo, produk, layanan, desain, dan slogan terkait merupakan merek dagang milik **Twitch Interactive, Inc.** atau afiliasinya. Seluruh konten, siaran, dan emote adalah hak milik kreator serta pemegang hak masing-masing.

## Lisensi

Dirilis di bawah lisensi MIT — lihat [LICENSE](LICENSE).

---

<details>
<summary><strong>For developers</strong></summary>

<br />

### Arsitektur

- **`/core/twitch-core`** (Pure Rust, nol dependensi Android/JNI): query GQL publik untuk direktori, pencarian, profil channel, VOD, dan klip; trait `StreamResolver` modular + parser M3U8 RFC 8216; klien chat IRC WebSocket Tokio asinkron dengan ring buffer terbatas 400 pesan; serta katalog emote Twitch/7TV/BTTV/FFZ.
- **`/core/twitch-ffi`**: jembatan tipis UniFFI untuk `arm64-v8a` dengan alignment 16KB ELF `PT_LOAD` (`0x4000`).
- **`/core/twitch-cli`**: runner terminal headless untuk menguji direktori, stream resolver, dan chat IRC tanpa UI Android.
- **`/android`**: aplikasi Android native berbasis Kotlin + Jetpack Compose + Navigation 3 + AndroidX Media3 (abstraksi `VideoPlayerEngine`, `MediaSessionService`, `HlsPlaylistParserFactory` terisolasi untuk deteksi `#EXT-X-DATERANGE` SSAI), Coil 3, dan Jetpack DataStore (vault token terenkripsi AES-256-GCM untuk login OAuth 2.0 PKCE opsional).

### Build & verifikasi

```powershell
# Tes & lint Rust core
cd core
cargo test --workspace
cargo clippy --workspace --all-targets -- -D warnings

# Build library native Android (arm64-v8a, 16KB aligned) & binding Kotlin
cd ..
.\scripts\build-android-rust.ps1 -Release -Targets @("arm64-v8a")

# Unit test Android & APK rilis
cd android
.\gradlew.bat testDebugUnitTest assembleRelease
```

### Dokumentasi proyek

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- [docs/ROADMAP_NEXT.md](docs/ROADMAP_NEXT.md)
- [CHANGELOG.md](CHANGELOG.md)

</details>
