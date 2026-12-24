# Rust + UniFFI + Android Conventions (`twitch-nitro`)

- **Core Purity**: `core/twitch-core` MUST stay 100% platform-agnostic (zero JNI/Android dependencies) so it can be reused directly by a future desktop client (e.g., Tauri v2).
- **Error Safety**: `.unwrap()` and `.expect()` are forbidden in runtime/production code paths across `twitch-core` and `twitch-ffi`. Use structured `thiserror` error enums and return `Result<T, E>`. Tests (`#[cfg(test)]`) may use `.expect(...)`.
- **UniFFI Bridge Discipline**:
  - Use `uniffi` proc-macros (`uniffi::setup_scaffolding!()`, `#[derive(uniffi::Record)]`, `#[derive(uniffi::Enum)]`, `#[derive(uniffi::Object)]`, `#[uniffi::export]`).
  - Avoid chatty FFI calls (never cross FFI per character or per single raw IRC byte). Drain or emit bounded batches / structured events (`ChatEvent`, `ChatBatch`).
  - Keep CLI bindgen behind an opt-in Cargo feature (`bindgen-cli`) so `libtwitch_ffi.so` stays lean.
- **NDK & ABI Targets**:
  - NDK: `28.2.13676358` (r28 LTS).
  - Primary device ABI: `arm64-v8a` (`aarch64-linux-android`); emulator ABI: `x86_64` (`x86_64-linux-android`).
  - Android minSdk `26` (`--platform 26` in `cargo ndk`).
  - Build script: `scripts/build-android-rust.ps1`.
- **Clippy Gate**: `cargo clippy --workspace --all-targets -- -D warnings` must pass before moving to the next phase.
