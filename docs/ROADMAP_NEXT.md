# Twitch NITRO — Roadmap Fitur Optimal (Gabungan, Pasca-v1.0.0)

Dokumen ini adalah hasil penggabungan roadmap final untuk membawa **`Twitch NITRO`** setara (bahkan melampaui) pengalaman menonton aplikasi resmi Twitch Android, sambil mempertahankan keunggulan inti: ringan (`<= 9,5 MiB` untuk seri `v1.x`), mulus di 120Hz (`p95 <= 8.3ms`), *local-first*, bebas *bloat*, dan arsitektur bersih **`twitch-core` (Rust) + UniFFI + Kotlin Jetpack Compose + Media3**.

Baseline kode: `master@9ea9f1d` (Fase 0–3, P1, M1a/M1b, S1, E1a/E1b, E2, E3, dan S2 v2 selesai).

---

## 1. Prinsip Seleksi & Batas Arsitektur

Setiap fitur baru wajib lolos 4 kriteria ini:

1. **Dampak Harian Penonton Tinggi:** Berguna langsung saat menonton live, membaca/berinteraksi di chat, atau menikmati VOD/Clip.
2. **Hemat Ukuran & Baterai:** Hindari SDK raksasa/tracker pihak ketiga. Target total `app-release.apk` tetap **`<= 9,5 MiB`** untuk seluruh seri `v1.x`.
3. **Batas *Local-First* & Rust/Kotlin (*Coarse-Grained*):**
   * Semua fitur inti wajib tetap berjalan penuh **tanpa login**. Fitur tulis/interaksi yang membutuhkan OAuth (kirim *reply*, *emote picker* untuk composer, *Create Clip*) ditandai jelas sebagai **`[Auth Opsional]`** dan dipisahkan dari jalur *read-only*.
   * Pekerjaan berat/bervolume tinggi (GQL, *parsing* besar, *filtering* ribuan pesan chat, serialisasi JSON) dijalankan di **Rust `/core`**. *Formatter* ringan, *debounce*, animasi, dan UI tetap di Kotlin agar bebas *overhead* jembatan UniFFI/JNI.
4. **Kunci Performa 120Hz:** Nol blokir UI thread (`StrictMode = 0`), nol kebocoran RAM (*bounded buffer*), dan `gfxinfo p95 <= 8.3ms`.

---

## 2. Peta Implementasi Optimal (Urutan Prioritas)

*(Nama paket `CH1` dan `CH2` digunakan agar tidak bentrok dengan paket lama `C1` Smart Live Preview dan `C2` Pengaturan Player.)*

| Paket | Fokus Utama | Dampak Penonton | Kompleksitas | Estimasi Tambahan APK | Target Versi |
| :--- | :--- | :---: | :---: | :---: | :---: |
| **Paket CH1** | Chat Core Power-Up (`CLEAR*`, Replies, Badges, User Card, **Rust Filter**) | Sangat Tinggi | Sedang | \~40–70 KB | `v1.1.0` |
| **Paket S3** | Deep Links Lengkap (VOD/Clip/Kategori) & Backup JSON v2 (`serde_json`) | Tinggi | Rendah–Sedang | \~15–30 KB | `v1.1.0` |
| **Paket CH2** | Katalog Emote 7TV/BTTV/FFZ, Emote Picker & Inline Autocomplete | Sangat Tinggi | Sedang | \~30–50 KB | `v1.1.0` |
| **Paket V1** | VOD Chat Replay, Resume Posisi VOD, Watch History, Sort/Pagination `Videos` | Tinggi | Sedang–Tinggi | \~45–70 KB | `v1.2.0` |
| **Paket P2** | Subtitle (CC), Stats for Nerds, Menu `⋮` `Home` + Hide Channel, Offline Chat, Polish Mikro | Sedang–Tinggi | Rendah–Sedang | \~25–40 KB | `v1.2.0` |
| **Paket N1** | Notifikasi Live Lokal Hemat Baterai (`WorkManager` + Lonceng 🔔) | Tinggi | Sedang | *Verifikasi saat build* | `v1.3.0` |
| **Paket V2** | Low-Latency `<2s` (IVS / LL-HLS), Chromecast, Create Clip, EventSub | Opsional | Tinggi | +2–8 MB (jika SDK) | `v2.0.0` |

---

## 3. Rincian Teknis Setiap Paket

### Paket CH1 — Chat Core Power-Up (`v1.1.0`)

Menutup kesenjangan terbesar pada pengalaman chat di sisi baca, moderasi, identitas visual, dan efisiensi CPU.

* **1. Moderasi Realtime IRC (`CLEARCHAT` & `CLEARMSG`):**
  * **Rust (`core/twitch-core/src/irc.rs`):** Parse `CLEARMSG` (`target-msg-id`) dan `CLEARCHAT` (`target-user-id` / login) lalu kirim event terstruktur via `FfiChatEvent`.
  * **Android (`PlayerViewModel.kt`, `ChatPanel.kt`):** Hapus atau samarkan (*"<message deleted>"*, opsi di Chat Settings) secara instan tanpa *layout jump*.
* **2. Threaded Replies (Balas Pesan):**
  * **Rust (`irc.rs`):** Ekstrak tag `reply-parent-msg-id`, `reply-parent-display-name`, dan `reply-parent-msg-body`. *(Jalur kirim `@reply-parent-msg-id=<id> PRIVMSG` berstatus **`[Auth Opsional]`**).*
  * **Android (`ChatPanel.kt`):** Tampilkan baris kutipan tipis di atas pesan balasan. Bila pengguna login, ketuk/*swipe* ringan membuka chip *"Replying to @user"* di atas composer.
* **3. Ikon Chat Badges Resmi Twitch:**
  * **Rust (`core/twitch-core/src/emotes.rs` / `badges.rs`):** Fetch & cache katalog badge global + per-kanal (Subscriber, Prime, Partner, Bits, Broadcaster, Moderator, VIP, Founder) dan petakan `(set_id, version) -> image_url`.
  * **Android (`ChatPanel.kt`):** Render ikon badge asli via Coil `InlineTextContent` (fallback aman ke pill teks `HOST`/`MOD`/`VIP` bila gambar gagal muat).
* **4. User Card & Filter Lokal di Rust:**
  * **Rust (`irc.rs`):** Saring *username* yang diblokir (*local mute*) dan daftar kata terlarang (*local keyword mute*) **sebelum** pesan dikirim melewati UniFFI ke Kotlin (hemat CPU, memori, dan GC saat chat kanal besar sedang ramai).
  * **Android (`ChatPanel.kt`, `ChatSettingsStore.kt`):** Ketuk pesan/username membuka *Bottom Sheet User Card*: buka profil kanal, salin teks, **Mute/Hide User lokal**, serta **`[Auth Opsional]`** `@mention` ke composer. Mendukung sorot lembut untuk kata kunci manual atau `@username` login.

---

### Paket S3 — Deep Links Lengkap & Backup JSON v2 (`v1.1.0`)

Melengkapi fondasi *local-first* agar semua tautan Twitch dan seluruh data lokal aman saat ganti perangkat.

* **1. Deep Links Lengkap (`DeepLinkParser.kt`):**
  * Perluas dukungan dari hanya `twitch.tv/<login>` menjadi:
    * VOD: `twitch.tv/videos/<id>` $\rightarrow$ buka `PlayerScreen` mode `Vod`.
    * Clip: `clips.twitch.tv/<slug>` dan `twitch.tv/<login>/clip/<slug>` $\rightarrow$ buka `PlayerScreen` mode `Clip`.
    * Kategori: `twitch.tv/directory/category/<slug>` $\rightarrow$ buka `CategoryDetailScreen`.
* **2. Backup & Restore JSON v2 (`serde_json` di Rust):**
  * Sertakan seluruh *store* lokal yang belum masuk di `v1.0.0`: `SearchHistoryStore`, `LocalCategoryFollowStore`, `AdAudioMode`, serta `LocalBlocklist` / *keyword mute* dari Paket CH1 (tetap *backward-compatible* dengan file backup `v1.0.0`).
  * Pindahkan serialisasi/validasi JSON dari `MiniJsonParser` manual di Kotlin ke `serde_json` di Rust `/core` (plus fungsi redaksi `CrashLogManager`) agar lebih aman terhadap *edge case* dan siap lintas platform.

---

### Paket CH2 — Emote 7TV/BTTV/FFZ, Emote Picker & Autocomplete (`v1.1.0`)

Memaksimalkan dukungan emote pihak ketiga yang sangat dicari penonton Twitch.

* **1. Katalog Emote Pihak Ketiga & Emote Picker:**
  * **Rust (`emotes.rs` & `twitch-ffi`):** Ambil katalog emote global + kanal (7TV, BTTV, FFZ, Twitch) dalam 1 panggilan batch saat masuk kanal. Render di chat bekerja penuh **tanpa login** (hormat *Reduce Motion* dengan opsi menonaktifkan animasi GIF/WebP).
  * **Android (`ChatPanel.kt`) `[Auth Opsional]`:** Bila composer aktif, tombol ikon emote membuka *bottom sheet* dengan tab **Recent**, **Channel**, **7TV**, **BTTV**, **FFZ**, **Twitch** + kolom cari cepat. Gunakan `LazyVerticalGrid` berukuran sel tetap dan *cache* memori Coil (simpan hingga 24 *Recent Emotes* lokal).
* **2. Inline Autocomplete (`@user` & Emote) `[Auth Opsional]`:**
  * Saat mengetik `@...`, tampilkan maks. 6 saran dari daftar *chatter* terakhir di *ring buffer* (0 request jaringan).
  * Saat mengetik `:kode` (prefiks $\ge 3$ huruf), tampilkan strip saran emote bergambar untuk *tap-to-insert* cepat.

---

### Paket V1 — VOD Experience Upgrade (`v1.2.0`)

Menjadikan pengalaman menonton VOD setara kualitas pemutar utama.

* **1. VOD Resume Position (*Continue Watching*) & Watch History:**
  * **Android (`WatchHistoryStore.kt`):** Simpan posisi VOD (`videoId -> positionMs, durationMs, updatedAt`) tiap \~10 detik dan saat *pause*/keluar (bukan setiap detik agar hemat I/O); otomatis hapus status *resume* jika sudah ditonton `>= 95%`.
  * Simpan riwayat tontonan lokal (maks. 50 item Live/VOD/Clip) dengan akses cepat di `Profile`/`Home` dan tombol *Clear Watch History*. Tampilkan indikator progres tipis di kartu VOD pada `ChannelScreen` dan `CategoryDetailScreen`.
* **2. VOD Chat Replay:**
  * **Rust (`core/twitch-core/src/vod_chat.rs`):** Query GQL komentar VOD publik berdasarkan `videoId` dan `contentOffsetSeconds` / `cursor` (mengembalikan batch pesan dengan `offset_seconds`, warna, badge, dan segmen emote).
  * **Android (`PlayerViewModel.kt`, `ChatPanel.kt`):** Buffer terbatas (*bounded*, mis. jendela 200 pesan). Saat pengguna *seek* (`seekTo` / `-10s` / `+10s`) atau mengganti kecepatan (`0.5x`–`2.0x`), kursor chat otomatis ikut menyesuaikan timestamp VOD dan membatalkan *request* lama.
* **3. Pagination & Sort Tab `Videos`:**
  * Tambahkan *infinite scroll* berbasis *cursor* GQL serta pilihan urutan `Popular` (`VIEWS`) vs `Newest` (`TIME`) dan tipe `Past Broadcasts` (`ARCHIVE`) vs `Highlights` pada tab `Videos` di `ChannelScreen` dan `CategoryDetailScreen`.

---

### Paket P2 — Diagnostics, Subtitle & UX Polish (`v1.2.0`)

Sentuhan *power-user* yang sangat ringan dengan biaya ukuran APK minimal.

* **1. Closed Captions / Subtitle (CC):**
  * Gunakan kapabilitas bawaan Media3 (`DefaultTrackSelector` + `Player.Listener.onCues` + Compose subtitle overlay minimalis di atas video). **0 dependensi baru.**
* **2. Stats for Nerds:**
  * Toggle di pengaturan player: overlay semi-transparan kecil berisi resolusi aktual, codec, estimasi bitrate, *frame drop*, durasi buffer, dan estimasi latensi dari *live edge* (dari `ExoPlayer.videoFormat`, `AnalyticsListener`, dan `currentLiveOffset`).
* **3. Lengkapi Menu `⋮` & Opsi Hide Channel:**
  * Karena `Browse` dan `Category Detail` sudah memiliki menu `⋮` sejak E3, tambahkan menu `⋮` yang sama ke kartu stream di **`Home`**, lalu sisipkan aksi **Hide channel / Not interested (lokal)** di ketiga layar (tersimpan di DataStore + dapat di-reset di Settings).
* **4. Offline Chat di Halaman Channel:**
  * Opsi *"Open Offline Chat"* pada `ChannelScreen` saat kanal sedang offline, memakai koneksi IRC Tokio yang sudah ada tanpa menyalakan `ExoPlayer`.
* **5. Poles Mikro Performa & Tampilan:**
  * Pindahkan `imePadding()` di layar Search dari *container* luar ke `contentPadding` `LazyColumn` agar `$p_{95}$` tetap `$\le 8.3\text{ ms}$` saat animasi keyboard turun.
  * Samarkan batas tipis antara area player (`#09090B`) dan *display cutout* (`#000000`) pada mode *landscape* non-AMOLED.

---

### Paket N1 — Notifikasi Live Lokal Hemat Baterai (`v1.3.0`)

Notifikasi *"Streamer X is now live!"* **tanpa server push backend berbayar**.

* Tombol lonceng (🔔) per kanal di `ChannelScreen` & daftar Following lokal (**default: OFF**).
* Gunakan `androidx.work:work-runtime-ktx` (`PeriodicWorkRequest` interval 15–30 menit, `NetworkType.CONNECTED`, opsi `BatteryNotLow` / *Wi-Fi only*). *(Catatan: ukuran APK tambahan wajib diverifikasi saat build karena WorkManager membawa komponen internal SQLite/Room.)*
* Worker memanggil **1 batch query GQL ringan** di `twitch-core`, membandingkan transisi *offline → live* dengan *cooldown* 2 jam agar tidak duplikat, lalu menampilkan notifikasi native yang membuka langsung `PlayerScreen`.

---

### Paket V2 — Upgrade Berat Opsional (`v2.0.0`, Evaluasi Terpisah)

1. **Ultra Low-Latency (`< 2s`):** Evaluasi **Amazon IVS Player SDK** di balik `VideoPlayerEngine` (audit kenaikan APK/SO \~4–8 MB dan 16KB *page size*) atau *tuning* **LL-HLS** murni di Media3.
2. **Chromecast / Google Cast:** Integrasi `play-services-cast-framework` (opsional di *build flavor* atau V2).
3. **Create Clip `[Auth Opsional]`:** Tombol `Clip` di HUD player via Helix `POST /helix/clips` (scope `clips:edit`).
4. **Interaksi Realtime EventSub:** WebSocket EventSub ringan (hanya aktif saat player *Expanded*) untuk banner *Poll*, *Prediction*, dan *countdown Raid*.
5. **Eksplorasi Tambahan:** Pengingat jadwal ke kalender (`ACTION_INSERT` `CalendarContract`), *scrubbing thumbnail preview* VOD (jika *storyboard* GQL tersedia), tata letak adaptif tablet/foldable, dan lokalisasi UI (EN / ID).

---

## 4. Fitur App Resmi yang Sengaja TIDAK Diimplementasikan

* **Monetisasi & Billing:** *Subscribe*, *Gift Subs*, *Bits*, *Twitch Turbo* (konten khusus subscriber tetap diarahkan bersih lewat `Open in browser`).
* **Fitur Kreator:** Tombol `+` *Go Live*, *Stream Manager*, *Analytics*, dan *Full Mod View*.
* **Bloat Sosial & Promosi:** *Stories*, *Recap*, *Bonus Round*, *Try Ad-Free*, dan *feed* klip vertikal ala TikTok.
* **Mutasi GQL Privat Tidak Resmi:** Tidak melakukan *write follow/unfollow* lewat endpoint privat agar aman dari pemblokiran akun; tetap gunakan *Local Follow* + *JSON Backup/Restore*.
* **Penghapusan / Melewati Paksa Jeda Komersial (SSAI):** Tetap gunakan pendekatan jujur kenyamanan jeda stream (*overlay* kucing 2-layer + *audio ducking* + *anti-flash preview*).
* **Whispers (DM), Drops Claiming, & Migrasi *Formatter* UI ke Rust:** Tidak sebanding dengan biaya kompleksitas dan *overhead* UniFFI.

---

## 5. Gerbang Kualitas Wajib untuk Setiap Paket

Sebelum di-merge ke `master`, setiap paket wajib lulus seluruh poin berikut:

1. **Branch Terpisah & Additive:** Kerjakan di branch `feat/<nama-paket>`, dilarang memecahkan kontrak FFI atau migrasi DataStore lama.
2. **Rust Safety:** `cargo test --workspace` hijau, `cargo clippy --workspace --all-targets -- -D warnings` 0 warning, 0 `.unwrap()`/`.expect()` di produksi, dan `libtwitch_ffi.so` selaras **16KB (`0x4000`)**.
3. **Android Quality:** `./gradlew testDebugUnitTest assembleDebug assembleRelease` 0 warning baru, catat delta ukuran `app-release.apk`.
4. **Verifikasi Perangkat Fisik (`Xiaomi Poco X8 Pro`):**
   * `dumpsys gfxinfo` (`> 1000` frame aktif): target **`p95 <= 8.3ms`** pada Release dan **`0%` jank**.
   * `StrictMode` (Debug): **0 pelanggaran** dari kode aplikasi.
   * `logcat` (Release): **0 crash/ANR/exception**.
   * Audit visual & rekaman layar MP4 sebelum merge ke `master`.