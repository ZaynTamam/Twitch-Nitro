# Changelog

All notable changes to **Twitch NITRO** are documented in this file.

## [1.0.1]

### Changed
- Enabled **AMOLED Pure Black (`#000000`)** by default on fresh installs and settings resets, including the cold-start splash screen and system window backgrounds.
- Set **Live Preview** default mode to **Always** on fresh installs and settings resets.

### Fixed
- Prevented stale Coil disk caching on live stream thumbnails.
- Captured the exact Coil `memoryCacheKey` for flicker-free live thumbnail refreshes.

## [1.0.0] — Local-First Release

First stable local-first Android release built on `twitch-core` (Rust) + UniFFI + Kotlin Jetpack Compose + AndroidX Media3.

### Added
- **Core & Architecture:**
  - Platform-agnostic Rust core (`/core/twitch-core`) with public GQL directory/search/channel/VOD/clip queries, modular `StreamResolver` + M3U8 parser, Tokio WebSocket IRC chat with bounded `400`-message ring buffer, and Twitch/7TV/BTTV/FFZ emote catalog.
  - 16KB ELF page-aligned (`0x4000`) `arm64-v8a` UniFFI native library (`libtwitch_ffi.so`).
  - Headless Rust CLI (`twitch-cli`) for terminal verification.
- **Player & Ad-Break UX:**
  - Persistent draggable player sheet (`Expanded <-> MiniPlayerBar`), predictive back gesture, Picture-in-Picture (PiP), and background audio via `MediaSessionService`.
  - In-app **Live**, **VOD**, and **Clip** playback (with `24h` / `7d` / `30d` / `All` clip period filters), quality selection (separate Wi-Fi / cellular defaults + Audio Only), playback speed (`0.5x`–`2.0x`), aspect modes, brightness/volume gestures, screen lock, and sleep timer.
  - Strict HLS `#EXT-X-DATERANGE` SSAI ad detection with internal volume auto-ducking (`15%` / `Mute` / `Full`), interactive 2-layer animated cat overlay (with hidden long-press badge dismiss and Reduce Motion support), and ad-aware feed preview fallback.
- **Discovery, Search & Channels:**
  - **Home** (`Following` / `Live`, local following without login, category chips) and **Smart Live Preview** (`Off` / `Long-press` / `Wi-Fi only` / `Always`).
  - **Browse** (`Categories` & `Live Channels`) with sort/language/tag filters, **Local Category Follows** shelf, and full 3-tab **Category Detail** screen (`Live`, `Videos`, `Clips`).
  - **Search** with instant autocomplete, direct `Go to <login>` jump, and local **Recent Searches**.
  - **Channel Profile** with 5 tabs (`Home`, `About`, `Clips`, `Videos`, `Schedule`).
- **Visual Polish & Local-First Utilities:**
  - 120Hz *Liquid Glass* floating navigation bar, true **AMOLED `#000000`** theme toggle, shimmer loading states, and offline auto-reconnect banner.
  - Local **Backup & Restore JSON** via Android SAF, **Image Cache Manager**, local **Crash Log Exporter**, and channel **Deep Links** (`https://twitch.tv/<login>`).

### Known Limitations (`v1.0.0`)
- Read-only live chat in guest mode (no emote picker, `@` autocomplete, threaded replies, or `CLEARCHAT`/`CLEARMSG` yet; planned for `v1.1.0`).
- No VOD chat replay or VOD resume position yet (planned for `v1.2.0`).
- Subscriber-only VODs/streams redirect cleanly to an external browser.
- Follows, followed categories, and search history are stored locally on-device (portable via JSON Backup/Restore).
