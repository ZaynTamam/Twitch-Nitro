use crate::error::CoreError;
use std::sync::Arc;
use std::time::Duration;

/// Builds a rustls ClientConfig backed by `ring` and embedded Mozilla `webpki-roots`.
/// Works identically across Windows, Linux, macOS, and Android NDK without OpenSSL or JNI init.
pub fn build_rustls_config() -> Result<rustls::ClientConfig, CoreError> {
    #[allow(deprecated)] // Deliberately using `ring` for clean Android NDK cross-compilation without CMake/aws-lc-sys.
    let provider = Arc::new(rustls::crypto::ring::default_provider());
    let mut root_store = rustls::RootCertStore::empty();
    root_store.extend(webpki_roots::TLS_SERVER_ROOTS.iter().cloned());

    rustls::ClientConfig::builder_with_provider(provider)
        .with_safe_default_protocol_versions()
        .map_err(|e| CoreError::Network(format!("tls protocol config failed: {e}")))?
        .with_root_certificates(root_store)
        .with_no_client_auth()
        .pipe(Ok)
}

/// Builds a shared `reqwest::Client` using our preconfigured `ring` + `webpki-roots` TLS stack.
pub fn build_http_client() -> Result<reqwest::Client, CoreError> {
    let tls = build_rustls_config()?;
    reqwest::Client::builder()
        .user_agent("TwitchNitro/0.1 (Android; Rust twitch-core)")
        .connect_timeout(Duration::from_secs(10))
        .timeout(Duration::from_secs(20))
        .tls_backend_preconfigured(tls)
        .build()
        .map_err(CoreError::from)
}

trait Pipe: Sized {
    fn pipe<R>(self, f: impl FnOnce(Self) -> R) -> R {
        f(self)
    }
}
impl<T> Pipe for T {}
