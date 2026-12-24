# Twitch Official UI Parity — Gap Report (`feat/ui-twitch-parity`)

Laporan ini mencatat selisih data dan fitur antara aplikasi resmi **Twitch Android** (`tv.twitch.android.app`, direkam pada perangkat Xiaomi Android 16 / HyperOS di `tmp-qa/twitch-ref/`) dengan **`Twitch NITRO`** (`com.twitchnitro.app`). Seluruh item di bawah **sengaja tidak dipalsukan** di UI agar tidak ada tombol mati, tab kosong, atau data dummy.

## A. Kekurangan Data / API Kecil (Mudah Ditambah di `twitch-core` / UniFFI)
1. **Avatar Broadcaster (`profile_image_url`) pada Top Live & Search:**
   - Field `avatarUrl` sudah ada di `FfiLiveChannel`, namun endpoint publik/GQL saat ini belum selalu mengisi URL avatar untuk semua baris `Top live` maupun `SearchResultUi`. Saat kosong, UI menampilkan avatar bulat inisial netral (`#26262C`).
2. **Status Verified Partner (`broadcaster_type` / `is_verified`):**
   - Belum diekspos di `FfiLiveChannel` dan `FfiChannelSearchItem`. UI tidak menampilkan ikon centang ungu palsu (`#A172F7`).
3. **Stream Tags & Bahasa (`tags`, `language`):**
   - Kartu `Live Channels` di Browse dan header Player Twitch resmi menampilkan pill tag (mis. `日本語`, `English`). Belum diekspos di `FfiLiveChannel`.
4. **Waktu Mulai Stream (`started_at`) untuk Uptime Live (`09:16:46`):**
   - HUD Player Twitch resmi menampilkan timer durasi live (`09:16:46`) di sebelah titik merah. Saat ini `PlayerScreenUiState` belum membawa `startedAt`, sehingga HUD menampilkan badge `"LIVE"` yang akurat.
5. **IRC `ROOMSTATE` Mode Chat (`Followers-Only`, `Slow Mode`, `Sub-Only`):**
   - Banner tipis `"Followers-Only Chat"` di atas composer chat Twitch resmi belum diekspos dari `irc.rs` ke `FfiChatEvent`.
6. **Nama Tampilan Lokal (`DisplayName (login)`):**
   - Twitch resmi menampilkan `ありけんです (arikendebu)` jika nama tampilan non-Latin berbeda dari `login`. Saat ini `FfiLiveChannel` sudah punya `broadcasterLogin` & `broadcasterName` sehingga sebagian bisa diformat di UI, sementara `ChatMessageUi` baru menyimpan `displayName`.

## B. Fitur Inti Penonton yang Belum Ada
1. **Browse -> Tab `Categories` (Grid 3 Kolom + Box Art + Drill-down Kategori):**
   - Membutuhkan endpoint `get_top_games` / kategori publik beserta jumlah penonton, tag kategori, dan halaman daftar stream per kategori.
2. **Browse -> `Filter and Sort` (Urutkan & Filter Bahasa/Tag):**
   - Membutuhkan parameter sort/language di `twitch-core` serta bottom sheet filter.
3. **Home -> Chip Filter Sub-feed Kategori (`All`, `Grand Theft Auto V`, `Just Chatting`, dll.):**
   - Endpoint `get_public_top_streams(limit)` saat ini belum mendukung filter `game_id` / kurasi sub-feed.
4. **Autoplay Video Preview di Feed Home + Tombol `Unmute`:**
   - Kartu Home 16:9 di Twitch NITRO menampilkan thumbnail 16:9 penuh tanpa menjalankan multi-instance ExoPlayer autoplay di feed agar hemat baterai/RAM.
5. **Tombol `Follow` / `Unfollow` di Kartu Home & Header Player:**
   - Twitch Helix telah menonaktifkan endpoint write follow pihak ketiga; belum ada mutasi follow di `twitch-core`.
6. **Tab `Clips` (Feed Klip Vertikal) & `Videos` (VOD / Broadcast Lalu):**
   - Sengaja ditunda ke V2 sesuai roadmap proyek.
7. **Menu 3 Titik (`⋮` More Options) di Kartu Stream & Pengaturan Chat (`⋮`):**
   - Aksi seperti `Not Interested`, `Report`, `Share` (bisa ditambah via Android `ACTION_SEND`), serta `Chat Settings` (timestamps, font size, emote picker, autocomplete `@`).
8. **Tombol `Cast` (Chromecast) & `Clip` di HUD Player:**
   - Membutuhkan Google Cast SDK dan endpoint Create Clip terautentikasi.
9. **Inline Channel Points & Emote Picker di Composer Chat:**
   - Ikon Channel Points (`0`) di kiri input chat dan tombol pemilih emote di kanan input chat ditunda ke V2.

## C. Fitur Sosial, Notifikasi & Kreator
1. **Tab `Activity` (Notifikasi & `Whispers`):** Tidak ada API/UI notifikasi atau DM.
2. **Rak `Stories` di Atas Feed Home:** Fitur sosial kreator Twitch.
3. **Tombol Tengah `+` (`Create` / Go Live) di Bottom Navigation Bar:** Fitur kreator untuk mulai siaran.
4. **Halaman `Profile` Lengkap Kreator (`Stream Manager`, `Analytics`, `Edit Profile`, `About`, `Schedule`, `Clips I've Made`):**
   - Tab `Profile` di `Twitch NITRO` hanya menampilkan aksi nyata: status akun login, tombol **Sign in with Twitch** (OAuth PKCE), input Client ID, dan **Sign out**.
5. **Tombol `Subscribe` & Gift Subs di Header Player:** Fitur monetisasi berbayar Twitch.

## D. Elemen Promosi yang Sengaja Tidak Ditiru
1. **Pill `2026 Recap` di Top Bar Home** — banner promosi tahunan milik Twitch.
2. **Banner `Bonus Round / Unlock rewards — Gift Subs to level up`** di atas daftar chat Player.
3. **Tombol `Try Ad-Free` (Twitch Turbo)** di halaman Profile.
4. **Kartu Kosong Promosi `Stories from creators you follow will appear here!`** di atas Home.
