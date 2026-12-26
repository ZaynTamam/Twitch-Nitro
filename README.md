<img src="assets/icon.svg" width="64" height="64" alt="">

# Twitch NITRO (`v1.0.0` — Local-First)

Lightweight, native Android Twitch viewer built with a platform-agnostic **Rust core (`twitch-core`)**, **UniFFI**, **Kotlin / Jetpack Compose**, and **AndroidX Media3 (ExoPlayer)** — engineered for 120Hz fluidity, small APK size, and full usability without requiring a Twitch account.

## Highlights (`v1.0.0` Local-First)

- **Hybrid Rust + Native Android Architecture:** Heavy networking, GQL queries, M3U8 parsing, async Tokio IRC chat with bounded ring buffer (`400` messages/channel), and 7TV/BTTV/FFZ/Twitch emote tokenization run in pure Rust (`/core`) bridged via UniFFI (`arm64-v8a`, 16KB ELF page-aligned).
- **Local-First Experience (No Login Required):** Watch live streams, VODs, and clips; follow channels and categories locally; browse directories; search with autocomplete; and back up or restore all local preferences and follows via JSON (Android Storage Access Framework). Optional OAuth 2.0 PKCE sign-in is supported with AES-256-GCM encrypted token storage.
- **120Hz Motion & Adaptive Dark UI:** Persistent draggable player sheet (`Expanded <-> MiniPlayerBar`), predictive back gestures, *Liquid Glass* floating navigation pill, true **AMOLED `#000000`** mode, shimmer skeletons, and offline auto-reconnect banner.
- **Native Media3 Video Player:** Live HLS, in-app **VOD** playback, and in-app **Clip** playback (with `24h` / `7d` / `30d` / `All` clip period filters), quality picker (separate Wi-Fi / cellular defaults + Audio Only), playback speed (`0.5x`–`2.0x` for VOD/Clip), aspect-ratio modes, brightness/volume gestures, screen lock, sleep timer, Picture-in-Picture (PiP), and background audio (`MediaSessionService`).
- **Ad-Break UX & Smart Live Preview:**
  - Strict HLS `#EXT-X-DATERANGE` SSAI ad detection with internal volume auto-ducking (`15%` / `Mute` / `Full`), an interactive 2-layer animated cat overlay (with hidden long-press badge dismiss and Reduce Motion support), and clean MiniPlayer/PiP handling.
  - **Smart Live Preview** in feeds (`Off` / `Long-press` / `Wi-Fi only` / `Always`) with automatic static-thumbnail fallback when a pre-roll ad is detected to avoid purple ad flashes.
- **Full Discovery & Channel Pages:**
  - **Home** (`Following` / `Live` + quick category filter chips).
  - **Browse** (`Categories` & `Live Channels` with sort/language/tag filters, **Local Category Follows** shelf, and full 3-tab **Category Detail** screen).
  - **Search** with instant autocomplete, direct `Go to <login>` jump, and local **Recent Searches**.
  - **5-Tab Channel Profile** (`Home`, `About`, `Clips`, `Videos`, `Schedule`).
- **Maintenance & Reliability Tools:** Local **Backup/Restore JSON** (SAF), **Image Cache Manager**, local **Crash Log Exporter**, and channel **Deep Links** (`https://twitch.tv/<login>`).

## Honest Limitations in `v1.0.0`

- **Chat:** Local-first guest mode provides read-only live chat (with Twitch + 7TV + BTTV + FFZ emotes, `ROOMSTATE` indicators, timestamps, and font size settings). Emote picker, `@` autocomplete, threaded replies, `CLEARCHAT`/`CLEARMSG`, and official image chat badges are planned for `v1.1.0` (basic message sending requires optional OAuth PKCE sign-in).
- **VOD Playback:** Synchronized **VOD Chat Replay** and **Resume Position (*Continue Watching*)** are not yet available in `v1.0.0` (planned for `v1.2.0`).
- **Subscriber-Only Content:** Subscriber-only VODs/streams cannot be unlocked inside the app and provide a direct `"Open in browser"` action.
- **Local-Only Lists:** Channel follows, category follows, and recent searches are stored locally on-device (portable via JSON Backup/Restore) and do not write back to Twitch servers.

## Architecture

- **`/core/twitch-core`** — Pure Rust, zero Android/JNI dependencies (reusable for future desktop clients)
- **`/core/twitch-ffi`** — Thin UniFFI bridge (`arm64-v8a`, 16KB aligned)
- **`/core/twitch-cli`** — Headless terminal runner for verifying directory, stream resolver, and IRC chat
- **`/android`** — Native Kotlin + Jetpack Compose + Media3 Android app (`minSdk 26`, `targetSdk 36`)

## Quick Commands

### Rust Core & CLI
```powershell
cd core
cargo test --workspace
cargo clippy --workspace --all-targets -- -D warnings
cargo run -p twitch-cli -- top 5
cargo run -p twitch-cli -- resolve <channel>
cargo run -p twitch-cli -- chat <channel> 8
```

### Android Native Build (`arm64-v8a`, 16KB aligned)
```powershell
.\scripts\build-android-rust.ps1 -Release -Targets @("arm64-v8a")
cd android
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```

## Documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Core data contracts, threading model, and technical decisions
- [docs/ROADMAP_NEXT.md](docs/ROADMAP_NEXT.md) — Unified post-`v1.0.0` roadmap (`v1.1.0`–`v2.0.0`)
- [CHANGELOG.md](CHANGELOG.md) — Release history
