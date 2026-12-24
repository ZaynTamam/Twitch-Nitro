<img src="assets/icon.svg" width="64" height="64" alt="">

# Twitch NITRO

Lightweight, native Android Twitch client built with a platform-agnostic Rust core (`twitch-core`), UniFFI `0.33.0`, Kotlin `2.5.0` / Jetpack Compose, Navigation 3, and AndroidX Media3 (`1.11.2`).

## Architecture

- **`/core/twitch-core`** — Pure Rust (zero Android/JNI dependencies, reusable for future desktop Tauri v2):
  - OAuth 2.0 Authorization Code Grant with PKCE (S256, Public client — no `client_secret`)
  - Twitch Helix API (profile, live following, search) + read-only public live directory
  - Modular `StreamResolver` trait + `TwitchGqlStreamResolver` + `FallbackStreamResolver` + RFC 8216 M3U8 parser
  - Async Tokio WebSocket IRC chat (`wss://irc-ws.chat.twitch.tv:443`) with bounded `RingBuffer` (`400` messages/channel) and coalesced event batching
  - Emote tokenizer & async catalog for Twitch native, 7TV v3, BTTV v3, and FFZ v1
- **`/core/twitch-ffi`** — Thin UniFFI `0.33.0` bridge (`arm64-v8a`, 16KB page-size aligned, `trim-paths = "object"`)
- **`/core/twitch-cli`** — Headless terminal runner for verifying directory, stream resolver, and live IRC chat without Android UI
- **`/android`** — Native Jetpack Compose Android client (`AGP 9.5.3`, `compileSdk 37.2`, `minSdk 26`, `targetSdk 36`):
  - Encrypted token vault via Jetpack DataStore (`1.3.0`) + Android Keystore AES-256-GCM
  - Chrome Custom Tabs PKCE sign-in (`twitchnitro://auth/callback`)
  - Navigation 3 (`1.2.2` `NavDisplay`) + in-app `MiniPlayerBar`
  - Media3 (`1.11.2`) behind `VideoPlayerEngine` interface using pure Compose `ContentFrame` + `MediaSessionService` background audio + Picture-in-Picture (PiP)
  - 120Hz `LazyColumn` chat with inline static & animated emotes via Coil 3 (`3.7.0`) and smart auto-scroll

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

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for detailed contracts and risk mitigations.
