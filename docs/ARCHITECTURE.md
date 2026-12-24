# Twitch NITRO — Architecture & Engineering Blueprint

## 1. Monorepo Structure

```text
twitch-nitro/
├── core/                       # Pure Rust workspace (100% platform-agnostic)
│   ├── Cargo.toml
│   ├── twitch-core/            # Auth, Helix API, StreamResolver, IRC chat, emote cache
│   ├── twitch-ffi/             # Thin UniFFI 0.33 cdylib bridge + opt-in bindgen CLI
│   └── twitch-cli/             # Headless terminal verification runner
├── android/                    # Native Android client (Kotlin + Jetpack Compose + Media3)
│   ├── gradle/libs.versions.toml
│   └── app/
│       └── src/main/
│           ├── java/com/twitchnitro/app/
│           ├── java/uniffi/    # Generated Kotlin bindings (gitignored)
│           └── jniLibs/        # Compiled arm64-v8a / x86_64 .so (gitignored)
├── docs/
│   ├── ARCHITECTURE.md
│   └── rules/
│       ├── rust-uniffi-android.md
│       └── compose-anti-slop.md
└── scripts/
    └── build-android-rust.ps1
```

## 2. Verified Dependencies

### Rust Workspace (`core/Cargo.toml`)
- `uniffi = "0.33.0"` (proc-macro scaffolding, Kotlin bindings)
- `tokio = "1.55.0"` (async runtime, channels, timers)
- `reqwest = "0.13.5"` (rustls HTTP client, no OpenSSL dependency for Android cross-compile)
- `tokio-tungstenite = "0.30.0"` (`rustls-tls-webpki-roots` for `wss://irc-ws.chat.twitch.tv:443`)
- `serde = "1.0.230"` / `serde_json = "1.0.145"`
- `thiserror = "2.0.24"` (structured error hierarchy; zero `.unwrap()` in runtime code)
- `cargo-ndk = "4.1.2"` (NDK `28.2.13676358`, `--platform 26`, targets `arm64-v8a` & `x86_64`)

### Android App (`android/gradle/libs.versions.toml`)
- AGP `9.5.3` (built-in Kotlin support) + Gradle `9.6.0` + Kotlin `2.5.0` (`org.jetbrains.kotlin.plugin.compose`), `compileSdk 37.2`
- Compose BOM `2026.11.01` (`material3`, `ui`, `material-icons-extended`)
- Navigation 3 `1.2.2` (`navigation3-runtime`, `navigation3-ui` `NavDisplay`)
- AndroidX Media3 `1.11.2` (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-ui-compose`, `media3-ui-compose-material3`, `media3-session`)
- Jetpack DataStore `1.3.0` + Android Keystore AES-256-GCM (replaces deprecated `EncryptedSharedPreferences`)
- Chrome Custom Tabs (`androidx.browser:browser:1.10.0`) + deep link `twitchnitro://auth/callback` for OAuth 2.0 PKCE
- Coil 3 `3.7.0` (`coil-compose`, `coil-network-okhttp`, `coil-gif` for animated WebP/GIF 7TV/BTTV/FFZ emotes)
- JNA `5.19.1@aar` (`net.java.dev.jna:jna` for UniFFI Kotlin bindings)

## 3. Core Contracts & Tokio -> Compose Chat Pipeline

### Core Data Contracts (`twitch-core`)
- `DeviceCodeChallenge`, `AuthSession`, `AuthUser`: OAuth 2.0 Device Code Flow (RFC 8628) against `https://id.twitch.tv/oauth2/device` and `/oauth2/token`. Tokens are never persisted to disk by Rust; Android stores them encrypted using Android Keystore AES-256-GCM.
- `LiveChannel`, `ChannelSearchResult`: Normalized Helix metadata (login, display name, title, game/category, viewer count, thumbnail template, avatar, started_at).
- `StreamVariant`, `ResolvedStream`, `StreamQuality`: Parsed HLS master playlist variants (Auto + discrete renditions like `1080p60`, `720p60`, `480p`, `360p`, `160p`, `Audio Only`).
- `StreamResolver` trait:
  ```rust
  #[async_trait] // or RPITIT / boxed future
  pub trait StreamResolver: Send + Sync {
      async fn resolve_live_stream(
          &self,
          channel_login: &str,
          auth_token: Option<&str>,
      ) -> Result<ResolvedStream, CoreError>;
  }
  ```
  Default implementation (`TwitchGqlStreamResolver`) requests a playback access token via Twitch's public web playback endpoint and fetches/parses the Usher HLS master playlist (`https://usher.ttvnw.net/api/channel/hls/{channel}.m3u8`), with a clean `FallbackStreamResolver` chain so alternative resolvers can be swapped in without touching callers or UI.
- `ChatMessage`, `ChatSegment` (`Text` | `Emote`), `ChatBadge`, `ChatEvent`: Pre-parsed in Rust so Compose renders immutable spans without regex work on the UI thread.
- `RingBuffer<T>`: Bounded `VecDeque` capped at `400` messages per channel so memory stays constant even in 100k-viewer chats.

### Backpressure-Safe Tokio -> Compose Chat Flow
1. Tokio WebSocket task connects to `wss://irc-ws.chat.twitch.tv:443` (anonymous `justinfan` read-only or authenticated `oauth:` token for sending).
2. Incoming `PRIVMSG` lines are parsed off-thread in Rust, matched against the channel's cached Twitch/7TV/BTTV/FFZ emote dictionary into `Vec<ChatSegment>`, and pushed into an internal bounded `RingBuffer` (`cap = 400`) + coalescing batch queue.
3. Instead of firing an FFI callback per message (which would stall 120Hz scrolling in fast chats), `twitch-ffi` exposes a `ChatSession` UniFFI object with an `async` `next_batch(max_wait_ms: u32, max_items: u32)` / buffered listener delivering batches every ~50–80ms (or immediately when quiet).
4. Kotlin `PlayerViewModel` collects batches on `Dispatchers.Default`, trims an immutable `List<ChatMessageUi>` to 400 items, and emits a single `StateFlow` update to Compose `LazyColumn` with stable `key = { it.id }`.

## 4. Top 3 Technical Risks & Mitigations

1. **Twitch HLS Playback Endpoint Changes (GQL Client-ID / Usher restrictions)**
   - *Mitigation*: Strictly isolate playback resolution behind `trait StreamResolver`. Parse M3U8 variants cleanly, surface actionable `CoreError::StreamUnavailable` / `CoreError::ChannelOffline` errors (never silently mock), and support ordered fallback resolvers.
2. **Rust-to-Android Cross-Compilation & TLS/UniFFI Packaging**
   - *Mitigation*: Use `rustls` exclusively (`reqwest` `default-features = false, features = ["rustls", ...]`, `tokio-tungstenite` `rustls-tls-webpki-roots`) to eliminate OpenSSL NDK pain. Pin NDK `28.2.13676358`, keep `uniffi-bindgen` behind an opt-in Cargo feature, and verify `cargo ndk` + `./gradlew assembleDebug` in Phase 0 before writing feature code.
3. **120Hz Chat Jank & Animated Emote Memory Pressure**
   - *Mitigation*: Bounded 400-message ring buffer in Rust, pre-tokenized `ChatSegment` spans, batched FFI delivery (~15 batches/sec max), `@Immutable` Compose models with stable keys, Coil 3 memory-capped image loader with animated WebP/GIF decoder, and auto-scroll pause with an explicit "Scroll to bottom" pill when reading history.
