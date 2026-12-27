<div align="center">

<img src="assets/logo.png" width="96" height="96" alt="Twitch NITRO logo" />

# Twitch NITRO

**Just streams and chat. None of the extra noise.**

**English** · [Bahasa Indonesia](README.id.md)

<br />

<a href="https://github.com/ZaynTamam/twitch-nitro/releases/latest/download/twitch-nitro-arm64.apk">
  <img src="https://img.shields.io/badge/Download_APK-v1.0.1-9146FF?style=for-the-badge&logo=android&logoColor=white" height="44" alt="Download APK" />
</a>

<sub>7.42 MiB (7.78 MB) · Android 8.0+ (arm64-v8a) · <a href="https://github.com/ZaynTamam/twitch-nitro/releases">All releases</a></sub>

</div>

<br />

If you just want to open Twitch on Android, watch a stream, and read chat without fighting a heavy app, Twitch NITRO is built for that — rebuilt from the ground up with a **100% Rust core** and a **native Kotlin UI**.

## What makes it different

### 1. No clutter getting in the way
Open the app and you are straight into live streams. There are no Stories, no creator studio tabs, no TikTok-style vertical clip feed, and no promo banners asking you to upgrade or look at a yearly recap.

### 2. Built to stay fast and light
Twitch NITRO is rebuilt from scratch with a **100% Rust engine** (handling networking, stream resolution, live IRC chat, and emotes) paired with a **native Kotlin (Jetpack Compose) UI**. That architecture is directly why it stays fast and lightweight:

- **No heavy runtime bloat:** No WebViews, no JavaScript bridge, and no oversized SDK layers — keeping the entire app at **7.42 MiB** and cold startup at **211 ms**.
- **Low RAM, zero GC stutters in the core:** Rust manages memory natively without JVM garbage-collection spikes, holding Home feed memory at **122 MiB** (4x less RAM) even as live streams and chat run continuously.
- **Smooth 120Hz UI thread:** Because Rust offloads all parsing, networking, and high-speed chat buffering off the UI thread, Kotlin focuses purely on drawing frames — staying at **7 ms p95** (comfortably inside the 8.3 ms 120Hz frame budget).

Here is how it actually stacked up side by side against the official Twitch Android app on the exact same phone:

| | Twitch NITRO (`v1.0.0`) | Official Twitch (`v32.5.0`) |
| :--- | :--- | :--- |
| **Installed APK size** | **7.42 MiB** (`arm64-v8a`) | **190.18 MiB** *(25x larger)* |
| **Cold start (first frame)** | **211 ms** median *(209-304 ms)* | **564 ms** median *(513-690 ms)* |
| **Home feed RAM (`PSS`)** | **122 MiB** | **495 MiB** *(4x more RAM)* |
| **120Hz Home scroll (`p95`)** | **7 ms** *(p50: 5 ms, p99: 13 ms)* | **16 ms** *(p50: 11 ms, p99: 23 ms)* |
| **Minimum Android** | Android 8.0+ | Android 12L+ |
| **Extra tabs & promos** | None (no Stories, creator tabs, vertical clip feed, or promo banners) | Included |
| **Watch without logging in** | Full local-first mode (local follows, categories, recent searches, JSON backup) | Limited without an account |
| **7TV / BTTV / FFZ emotes** | Built in (static and animated) | Not supported |
| **True AMOLED black (`#000000`)** | Yes | Dark gray |
| **Stream break UX** | Softens break audio + cozy animated cat screen | Standard break screen & full volume |

<sub>*Measured read-only on the same Xiaomi Poco X8 Pro (Android 16 / HyperOS, 120Hz): 3x cold launches per app (`Displayed`), idle Home feed `dumpsys meminfo` (`TOTAL PSS`), and 3x Home feed scrolls (`dumpsys gfxinfo`: `1,052` frames on Twitch NITRO, `946` frames on official Twitch). Twitch NITRO also reaches a ready live feed (`Fully drawn`) in **654 ms** median (`596-853 ms`).*</sub>

### 3. Comfortable watching, right away
- **No account required:** Follow channels and categories locally, search with instant suggestions, browse channels with 5 tabs (`Home`, `About`, `Clips`, `Videos`, `Schedule`), and play live streams, VODs, and clips right inside the app.
- **Calmer stream breaks:** When a live stream hits a commercial break, Twitch NITRO lowers the break audio automatically (`15%`, `Mute`, or `Full`) and shows a cozy animated cat you can tap while waiting. Live previews in your feed also fall back cleanly to thumbnails when a pre-roll break shows up, so you do not get hit with flashing purple screens while scrolling.
- **Everyday comfort:** Picture-in-Picture, background audio, swipe for brightness and volume, sleep timer, screen lock, separate Wi-Fi and cellular quality defaults, and a draggable mini player.

## How to install

1. Tap **Download APK** at the top of this page to get `twitch-nitro-arm64.apk`.
2. Open the downloaded file on your Android phone (Android 8.0 or newer, 64-bit ARM).
3. Allow installing from your browser or file manager if Android asks, then tap **Install**.

You can export or restore your local follows and settings anytime from **Profile > Backup & Restore** as a plain JSON file.

## Honest limitations (`v1.0.0`)

A few things to know upfront so there are no surprises:

- **Read-only chat without an account:** In local-first mode you can read live chat with Twitch, 7TV, BTTV, and FFZ emotes, but you cannot send messages. Emote picker, `@` autocomplete, threaded replies, and official badge icons are planned for `v1.1.0`.
- **Follows and history stay on your phone:** Local follows, followed categories, and recent searches do not sync back to Twitch servers (use JSON backup if you switch phones).
- **VOD chat replay and resume position are not here yet:** VODs currently play from the start without synced chat replay. Both are planned for `v1.2.0`.
- **Subscriber-only VODs open in your browser:** Paid subscriptions and billing are not handled inside the app.
- **Commercial breaks are not skipped or removed:** The cat overlay only covers commercial breaks and lowers their volume for viewing comfort while they play; it does not block, skip, or remove Twitch ads. (Long-press the `Ad` timer badge if you ever need to hide the overlay.)

## Disclaimer

**Twitch NITRO** is an **unofficial, independent third-party client** and is **not affiliated with, endorsed by, sponsored by, or associated with Twitch Interactive, Inc.** or Amazon.com, Inc.

"Twitch", the Twitch logo, and all related names, logos, product and service names, designs, and slogans are trademarks of **Twitch Interactive, Inc.** or its affiliates. All content, streams, broadcasts, and emotes belong to their respective creators and rights holders.

## License

Released under the MIT License — see [LICENSE](LICENSE).

---

<details>
<summary><strong>For developers</strong></summary>

<br />

### Architecture

- **`/core/twitch-core`** (Pure Rust, zero Android/JNI dependencies): public GQL directory/search/channel/VOD/clip queries, modular `StreamResolver` + RFC 8216 M3U8 parser, async Tokio WebSocket IRC client with a bounded 400-message ring buffer, and Twitch/7TV/BTTV/FFZ emote catalog.
- **`/core/twitch-ffi`**: thin UniFFI bridge built for `arm64-v8a` with 16KB ELF `PT_LOAD` alignment (`0x4000`).
- **`/core/twitch-cli`**: headless terminal runner for testing directory, stream resolution, and live IRC chat without Android UI.
- **`/android`**: native Kotlin + Jetpack Compose + Navigation 3 + AndroidX Media3 (`VideoPlayerEngine` abstraction, `MediaSessionService`, isolated `HlsPlaylistParserFactory` for `#EXT-X-DATERANGE` SSAI detection), Coil 3, and Jetpack DataStore (AES-256-GCM encrypted token vault for optional OAuth 2.0 PKCE).

### Build & verify

```powershell
# Rust core tests & lint
cd core
cargo test --workspace
cargo clippy --workspace --all-targets -- -D warnings

# Build Android native library (arm64-v8a, 16KB aligned) & Kotlin bindings
cd ..
.\scripts\build-android-rust.ps1 -Release -Targets @("arm64-v8a")

# Android unit tests & release APK
cd android
.\gradlew.bat testDebugUnitTest assembleRelease
```

### Project docs

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- [docs/ROADMAP_NEXT.md](docs/ROADMAP_NEXT.md)
- [CHANGELOG.md](CHANGELOG.md)

</details>
