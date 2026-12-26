//! Platform-agnostic core library for Twitch NITRO.
//! Contains OAuth Device Code auth, Twitch Helix + public directory, modular `StreamResolver`,
//! bounded-memory Tokio IRC chat, and Twitch/7TV/BTTV/FFZ emote tokenization.

pub mod auth;
pub mod config;
pub mod emotes;
pub mod error;
pub mod helix;
pub mod http;
pub mod irc;
pub mod models;
pub mod ring_buffer;
pub mod resolver;

use crate::emotes::{fetch_global_emotes, EmoteCatalog};
use crate::error::CoreError;
use crate::irc::{ChatAuth, ChatSessionHandle};
use crate::models::{
    AuthSession, AuthUser, CategoryClip, CategoryDetail, CategoryInfo, CategoryVideo, ChannelClip,
    ChannelProfile, ChannelScheduleSegment, ChannelSearchItem, ChannelVideo, ClipPeriod,
    DeviceCodeChallenge, DirectoryStreamItem, LiveChannel, PkceAuthRequest, ResolvedClip,
    ResolvedStream, ResolvedVod, SearchSuggestions, StreamSortOrder,
};
use crate::resolver::{FallbackStreamResolver, StreamResolver};
use crate::ring_buffer::DEFAULT_CHAT_CAPACITY;
use serde::{Deserialize, Deserializer};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use tokio::sync::RwLock;

/// Deserializes either a missing key OR explicit JSON `null` as `T::default()`.
pub(crate) fn deserialize_null_default<'de, D, T>(deserializer: D) -> Result<T, D::Error>
where
    T: Default + Deserialize<'de>,
    D: Deserializer<'de>,
{
    let opt = Option::<T>::deserialize(deserializer)?;
    Ok(opt.unwrap_or_default())
}

pub fn core_ping(caller: &str) -> String {
    format!(
        "pong from twitch-core v{} (caller: {})",
        env!("CARGO_PKG_VERSION"),
        caller
    )
}

/// High-level facade combining HTTP client, auth, directory, stream resolver, and IRC chat.
pub struct TwitchCore {
    http: reqwest::Client,
    resolver: Arc<dyn StreamResolver>,
    global_emotes: Arc<RwLock<EmoteCatalog>>,
    global_prefetch_started: Arc<AtomicBool>,
}

impl TwitchCore {
    pub fn new() -> Result<Self, CoreError> {
        let http = http::build_http_client()?;
        let resolver: Arc<dyn StreamResolver> =
            Arc::new(FallbackStreamResolver::default_chain(http.clone()));
        Ok(Self {
            http,
            resolver,
            global_emotes: Arc::new(RwLock::new(EmoteCatalog::new())),
            global_prefetch_started: Arc::new(AtomicBool::new(false)),
        })
    }

    pub fn with_resolver(resolver: Arc<dyn StreamResolver>) -> Result<Self, CoreError> {
        let http = http::build_http_client()?;
        Ok(Self {
            http,
            resolver,
            global_emotes: Arc::new(RwLock::new(EmoteCatalog::new())),
            global_prefetch_started: Arc::new(AtomicBool::new(false)),
        })
    }

    /// Triggers a one-time non-blocking background prefetch of global 7TV/BTTV/FFZ emotes.
    pub fn ensure_global_emotes_prefetched(&self) {
        if self
            .global_prefetch_started
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
            .is_err()
        {
            return;
        }
        let http = self.http.clone();
        let cache = Arc::clone(&self.global_emotes);
        if let Ok(handle) = tokio::runtime::Handle::try_current() {
            handle.spawn(async move {
                let loaded = fetch_global_emotes(&http).await;
                if !loaded.is_empty() {
                    tracing::info!(emotes = loaded.len(), "prefetched global third-party emotes");
                    *cache.write().await = loaded;
                }
            });
        } else {
            self.global_prefetch_started.store(false, Ordering::SeqCst);
        }
    }

    pub fn http(&self) -> &reqwest::Client {
        &self.http
    }

    pub fn create_pkce_auth_request(
        &self,
        client_id: &str,
        redirect_uri: &str,
    ) -> Result<PkceAuthRequest, CoreError> {
        auth::create_pkce_auth_request(client_id, redirect_uri, auth::DEFAULT_SCOPES)
    }

    pub async fn exchange_pkce_code(
        &self,
        client_id: &str,
        code: &str,
        code_verifier: &str,
        redirect_uri: &str,
    ) -> Result<AuthSession, CoreError> {
        auth::exchange_pkce_code(&self.http, client_id, code, code_verifier, redirect_uri).await
    }

    pub async fn start_device_login(
        &self,
        client_id: &str,
    ) -> Result<DeviceCodeChallenge, CoreError> {
        auth::start_device_flow(&self.http, client_id, auth::DEFAULT_SCOPES).await
    }

    pub async fn poll_device_login(
        &self,
        client_id: &str,
        device_code: &str,
    ) -> Result<AuthSession, CoreError> {
        auth::poll_device_token(&self.http, client_id, device_code).await
    }

    pub async fn refresh_session(
        &self,
        client_id: &str,
        refresh_token: &str,
    ) -> Result<AuthSession, CoreError> {
        auth::refresh_access_token(&self.http, client_id, refresh_token).await
    }

    pub async fn get_current_user(
        &self,
        client_id: &str,
        access_token: &str,
    ) -> Result<AuthUser, CoreError> {
        helix::get_current_user(&self.http, client_id, access_token).await
    }

    pub async fn get_followed_live(
        &self,
        client_id: &str,
        access_token: &str,
        user_id: &str,
    ) -> Result<Vec<LiveChannel>, CoreError> {
        self.ensure_global_emotes_prefetched();
        helix::get_followed_live_streams(&self.http, client_id, access_token, user_id).await
    }

    pub async fn get_public_top_streams(
        &self,
        limit: u32,
        language: Option<&str>,
    ) -> Result<Vec<LiveChannel>, CoreError> {
        self.ensure_global_emotes_prefetched();
        helix::get_public_top_streams(&self.http, limit, language).await
    }

    pub async fn get_top_categories(&self, limit: u32) -> Result<Vec<CategoryInfo>, CoreError> {
        helix::get_public_top_categories(&self.http, limit).await
    }

    pub async fn get_live_streams_by_category(
        &self,
        category_name: &str,
        limit: u32,
        language: Option<&str>,
    ) -> Result<Vec<LiveChannel>, CoreError> {
        self.ensure_global_emotes_prefetched();
        helix::get_public_live_streams_by_category(&self.http, category_name, limit, language).await
    }

    pub async fn get_live_streams_by_logins(
        &self,
        logins: &[String],
    ) -> Result<Vec<LiveChannel>, CoreError> {
        self.ensure_global_emotes_prefetched();
        helix::get_public_live_streams_by_logins(&self.http, logins).await
    }

    pub async fn fetch_channel_profile(&self, login: &str) -> Result<ChannelProfile, CoreError> {
        helix::get_channel_profile(&self.http, login).await
    }

    pub async fn fetch_channel_videos(
        &self,
        login: &str,
        limit: u32,
    ) -> Result<Vec<ChannelVideo>, CoreError> {
        helix::get_channel_videos(&self.http, login, limit).await
    }

    pub async fn fetch_channel_clips(
        &self,
        login: &str,
        limit: u32,
    ) -> Result<Vec<ChannelClip>, CoreError> {
        helix::get_channel_clips(&self.http, login, limit).await
    }

    pub async fn fetch_channel_clips_by_period(
        &self,
        login: &str,
        period: ClipPeriod,
        limit: u32,
    ) -> Result<Vec<ChannelClip>, CoreError> {
        helix::get_channel_clips_by_period(&self.http, login, period, limit).await
    }

    pub async fn fetch_channel_schedule(
        &self,
        login: &str,
        limit: u32,
    ) -> Result<Vec<ChannelScheduleSegment>, CoreError> {
        helix::get_channel_schedule(&self.http, login, limit).await
    }

    pub async fn search_channels(
        &self,
        query: &str,
        client_id: Option<&str>,
        access_token: Option<&str>,
        live_only: bool,
    ) -> Result<Vec<ChannelSearchItem>, CoreError> {
        if let (Some(cid), Some(tok)) = (
            client_id.filter(|s| !s.trim().is_empty()),
            access_token.filter(|s| !s.trim().is_empty()),
        ) {
            return helix::search_channels_helix(&self.http, cid, tok, query, live_only).await;
        }
        let mut results = helix::search_public_channels(&self.http, query).await?;
        if live_only {
            results.retain(|c| c.is_live);
        }
        Ok(results)
    }

    pub async fn fetch_search_suggestions(
        &self,
        query: &str,
        limit: u32,
    ) -> Result<SearchSuggestions, CoreError> {
        helix::get_search_suggestions(&self.http, query, limit).await
    }

    pub async fn fetch_public_top_streams_filtered(
        &self,
        sort: StreamSortOrder,
        languages: &[String],
        tag: Option<&str>,
        limit: u32,
    ) -> Result<Vec<DirectoryStreamItem>, CoreError> {
        self.ensure_global_emotes_prefetched();
        helix::get_public_top_streams_filtered(&self.http, sort, languages, tag, limit).await
    }

    pub async fn fetch_category_detail(
        &self,
        category_name: &str,
    ) -> Result<CategoryDetail, CoreError> {
        helix::get_category_detail(&self.http, category_name).await
    }

    pub async fn fetch_category_streams_filtered(
        &self,
        category_name: &str,
        sort: StreamSortOrder,
        languages: &[String],
        tag: Option<&str>,
        limit: u32,
    ) -> Result<Vec<DirectoryStreamItem>, CoreError> {
        self.ensure_global_emotes_prefetched();
        helix::get_category_streams_filtered(&self.http, category_name, sort, languages, tag, limit)
            .await
    }

    pub async fn fetch_category_videos(
        &self,
        category_name: &str,
        limit: u32,
    ) -> Result<Vec<CategoryVideo>, CoreError> {
        helix::get_category_videos(&self.http, category_name, limit).await
    }

    pub async fn fetch_category_clips(
        &self,
        category_name: &str,
        period: ClipPeriod,
        limit: u32,
    ) -> Result<Vec<CategoryClip>, CoreError> {
        helix::get_category_clips(&self.http, category_name, period, limit).await
    }

    pub async fn resolve_stream(
        &self,
        channel_login: &str,
        oauth_token: Option<&str>,
    ) -> Result<ResolvedStream, CoreError> {
        self.resolver
            .resolve_live_stream(channel_login, oauth_token)
            .await
    }

    pub async fn resolve_preview_stream(
        &self,
        channel_login: &str,
    ) -> Result<ResolvedStream, CoreError> {
        resolver::resolve_preview_stream(&self.http, self.resolver.as_ref(), channel_login).await
    }

    pub async fn resolve_vod_stream(&self, video_id: &str) -> Result<ResolvedVod, CoreError> {
        resolver::resolve_vod_stream(&self.http, video_id).await
    }

    pub async fn resolve_clip_stream(&self, slug: &str) -> Result<ResolvedClip, CoreError> {
        resolver::resolve_clip_stream(&self.http, slug).await
    }

    pub fn join_chat(
        &self,
        channel_login: String,
        broadcaster_id: Option<String>,
        auth: Option<ChatAuth>,
    ) -> ChatSessionHandle {
        self.ensure_global_emotes_prefetched();
        irc::spawn_chat_session(
            self.http.clone(),
            Arc::clone(&self.global_emotes),
            channel_login,
            broadcaster_id,
            auth,
            DEFAULT_CHAT_CAPACITY,
        )
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ping_includes_caller_and_version() {
        let reply = core_ping("android-smoke");
        assert!(reply.contains("pong from twitch-core"));
        assert!(reply.contains("android-smoke"));
    }

    #[test]
    fn core_initializes_with_rustls_ring() {
        let core = TwitchCore::new();
        assert!(core.is_ok(), "TwitchCore::new failed: {:?}", core.err());
    }
}
