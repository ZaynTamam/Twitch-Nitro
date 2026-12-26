//! Thin UniFFI 0.33 bridge exposing `twitch-core` to Kotlin/Android.

use std::sync::Arc;
use std::time::Duration;
use twitch_core::error::CoreError;
use twitch_core::irc::{ChatAuth, ChatSessionHandle};
use twitch_core::models::{
    AuthSession, AuthUser, CategoryClip, CategoryDetail, CategoryInfo, CategoryVideo, ChannelClip,
    ChannelPanel, ChannelProfile, ChannelScheduleSegment, ChannelSearchItem, ChannelVideo,
    ChatBadge, ChatConnectionState, ChatEvent, ChatMessage, ChatRoomState, ChatSegment, ClipPeriod,
    ClipQuality, DeviceCodeChallenge, DirectoryStreamItem, EmoteProvider, LiveChannel,
    PkceAuthRequest, ResolvedClip, ResolvedStream, ResolvedVod, SearchSuggestionItem,
    SearchSuggestionKind, SearchSuggestions, StreamSortOrder, StreamVariant,
};
use twitch_core::TwitchCore;

uniffi::setup_scaffolding!();

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum FfiError {
    #[error("Network error: {msg}")]
    Network { msg: String },
    #[error("HTTP {status}: {msg}")]
    HttpStatus { status: u16, msg: String },
    #[error("Decode error: {msg}")]
    Decode { msg: String },
    #[error("Authorization pending")]
    AuthPending,
    #[error("Polling too fast")]
    AuthSlowDown,
    #[error("Device code expired")]
    AuthExpired,
    #[error("Authorization denied")]
    AuthDenied,
    #[error("Authentication required: {msg}")]
    Unauthorized { msg: String },
    #[error("Channel '{channel}' is offline")]
    ChannelOffline { channel: String },
    #[error("Stream unavailable: {msg}")]
    StreamUnavailable { msg: String },
    #[error("Subscriber-only content: {msg}")]
    SubscriberOnly { msg: String },
    #[error("Chat error: {msg}")]
    Irc { msg: String },
    #[error("Invalid input: {msg}")]
    InvalidInput { msg: String },
}

impl From<CoreError> for FfiError {
    fn from(err: CoreError) -> Self {
        match err {
            CoreError::Network(msg) => Self::Network { msg },
            CoreError::HttpStatus { status, message } => Self::HttpStatus {
                status,
                msg: message,
            },
            CoreError::Decode(msg) => Self::Decode { msg },
            CoreError::AuthPending => Self::AuthPending,
            CoreError::AuthSlowDown => Self::AuthSlowDown,
            CoreError::AuthExpired => Self::AuthExpired,
            CoreError::AuthDenied => Self::AuthDenied,
            CoreError::Unauthorized(msg) => Self::Unauthorized { msg },
            CoreError::ChannelOffline(channel) => Self::ChannelOffline { channel },
            CoreError::StreamUnavailable(msg) => Self::StreamUnavailable { msg },
            CoreError::SubscriberOnly(msg) => Self::SubscriberOnly { msg },
            CoreError::Irc(msg) => Self::Irc { msg },
            CoreError::InvalidInput(msg) => Self::InvalidInput { msg },
        }
    }
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct CoreHealth {
    pub message: String,
    pub core_version: String,
    pub bridge_ready: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiPkceAuthRequest {
    pub authorize_url: String,
    pub code_verifier: String,
    pub code_challenge: String,
    pub state: String,
    pub redirect_uri: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiDeviceCodeChallenge {
    pub device_code: String,
    pub user_code: String,
    pub verification_uri: String,
    pub expires_in_secs: u64,
    pub interval_secs: u64,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiAuthSession {
    pub access_token: String,
    pub refresh_token: Option<String>,
    pub expires_in_secs: u64,
    pub scopes: Vec<String>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiAuthUser {
    pub id: String,
    pub login: String,
    pub display_name: String,
    pub profile_image_url: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiLiveChannel {
    pub broadcaster_id: String,
    pub broadcaster_login: String,
    pub broadcaster_name: String,
    pub title: String,
    pub game_name: String,
    pub viewer_count: u64,
    pub thumbnail_url: String,
    pub avatar_url: String,
    pub started_at: String,
    pub is_mature: bool,
    pub is_partner: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChannelSearchItem {
    pub broadcaster_id: String,
    pub broadcaster_login: String,
    pub broadcaster_name: String,
    pub game_name: String,
    pub title: String,
    pub is_live: bool,
    pub thumbnail_url: String,
    pub avatar_url: String,
    pub viewer_count: u64,
    pub is_partner: bool,
}

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum FfiSearchSuggestionKind {
    LiveChannel,
    OfflineChannel,
    Category,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiSearchSuggestionItem {
    pub kind: FfiSearchSuggestionKind,
    pub id: String,
    pub title: String,
    pub login: Option<String>,
    pub subtitle: Option<String>,
    pub stream_title: Option<String>,
    pub image_url: String,
    pub is_partner: bool,
    pub viewer_count: Option<u64>,
    pub follower_count: Option<u64>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiSearchSuggestions {
    pub text_suggestions: Vec<String>,
    pub items: Vec<FfiSearchSuggestionItem>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiCategory {
    pub id: String,
    pub name: String,
    pub box_art_url: String,
    pub viewers_count: u64,
    pub tags: Vec<String>,
}

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum FfiStreamSortOrder {
    Recommended,
    ViewersDesc,
    ViewersAsc,
    RecentlyStarted,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiDirectoryStreamItem {
    pub broadcaster_id: String,
    pub broadcaster_login: String,
    pub broadcaster_name: String,
    pub title: String,
    pub game_name: String,
    pub viewer_count: u64,
    pub thumbnail_url: String,
    pub avatar_url: String,
    pub started_at: String,
    pub is_mature: bool,
    pub is_partner: bool,
    pub language: Option<String>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiCategoryDetail {
    pub id: String,
    pub slug: String,
    pub name: String,
    pub display_name: String,
    pub box_art_url: String,
    pub viewer_count: u64,
    pub follower_count: Option<u64>,
    pub tags: Vec<String>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiCategoryVideo {
    pub id: String,
    pub title: String,
    pub thumbnail_url: String,
    pub length_seconds: u64,
    pub view_count: u64,
    pub created_at: String,
    pub game_name: Option<String>,
    pub url: String,
    pub channel_login: String,
    pub channel_display_name: String,
    pub channel_avatar_url: String,
    pub channel_is_partner: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiCategoryClip {
    pub slug: String,
    pub title: String,
    pub thumbnail_url: String,
    pub duration_seconds: u32,
    pub view_count: u64,
    pub created_at: String,
    pub game_name: Option<String>,
    pub curator_name: Option<String>,
    pub url: String,
    pub channel_login: String,
    pub channel_display_name: String,
    pub channel_avatar_url: String,
    pub channel_is_partner: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChannelPanel {
    pub title: String,
    pub description: String,
    pub image_url: Option<String>,
    pub link_url: Option<String>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChannelProfile {
    pub broadcaster_id: String,
    pub login: String,
    pub display_name: String,
    pub avatar_url: String,
    pub banner_url: Option<String>,
    pub primary_color_hex: Option<String>,
    pub description: String,
    pub is_partner: bool,
    pub follower_count: u64,
    pub is_live: bool,
    pub live_stream: Option<FfiLiveChannel>,
    pub panels: Vec<FfiChannelPanel>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChannelVideo {
    pub id: String,
    pub title: String,
    pub thumbnail_url: String,
    pub length_seconds: u64,
    pub view_count: u64,
    pub created_at: String,
    pub game_name: Option<String>,
    pub url: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChannelClip {
    pub slug: String,
    pub title: String,
    pub thumbnail_url: String,
    pub duration_seconds: u32,
    pub view_count: u64,
    pub created_at: String,
    pub game_name: Option<String>,
    pub curator_name: Option<String>,
    pub url: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChannelScheduleSegment {
    pub id: String,
    pub title: String,
    pub start_time: String,
    pub end_time: Option<String>,
    pub category_name: Option<String>,
    pub is_cancelled: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiStreamVariant {
    pub name: String,
    pub bandwidth: u64,
    pub width: u32,
    pub height: u32,
    pub fps: f32,
    pub url: String,
    pub is_audio_only: bool,
}

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum FfiClipPeriod {
    LastDay,
    LastWeek,
    LastMonth,
    AllTime,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiResolvedStream {
    pub channel_login: String,
    pub master_playlist_url: String,
    pub variants: Vec<FfiStreamVariant>,
    pub resolver_name: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiResolvedVod {
    pub video_id: String,
    pub master_playlist_url: String,
    pub variants: Vec<FfiStreamVariant>,
    pub resolver_name: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiClipQuality {
    pub quality: String,
    pub frame_rate: u32,
    pub url: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiResolvedClip {
    pub slug: String,
    pub qualities: Vec<FfiClipQuality>,
}

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum FfiEmoteProvider {
    Twitch,
    SevenTv,
    Bttv,
    Ffz,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChatBadge {
    pub set_id: String,
    pub version: String,
}

#[derive(Debug, Clone, uniffi::Enum)]
pub enum FfiChatSegment {
    Text {
        text: String,
    },
    Emote {
        code: String,
        url: String,
        static_url: Option<String>,
        aspect_ratio: f32,
        is_animated: bool,
        provider: FfiEmoteProvider,
    },
}

#[derive(Debug, Clone, Copy, uniffi::Record)]
pub struct FfiChatRoomState {
    pub slow_mode_secs: u32,
    pub followers_only_mins: Option<u32>,
    pub subs_only: bool,
    pub emote_only: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiChatMessage {
    pub id: String,
    pub channel: String,
    pub user_id: String,
    pub login: String,
    pub display_name: String,
    pub color_hex: Option<String>,
    pub badges: Vec<FfiChatBadge>,
    pub segments: Vec<FfiChatSegment>,
    pub raw_text: String,
    pub timestamp_ms: u64,
    pub is_action: bool,
    pub is_system: bool,
}

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum FfiChatConnectionState {
    Connecting,
    Connected,
    Reconnecting,
    Disconnected,
}

#[allow(clippy::large_enum_variant)]
#[derive(Debug, Clone, uniffi::Enum)]
pub enum FfiChatEvent {
    Message { message: FfiChatMessage },
    HistoryRefresh { messages: Vec<FfiChatMessage> },
    StateChanged { state: FfiChatConnectionState },
    RoomStateChanged { room_state: FfiChatRoomState },
    Notice { text: String },
}

#[uniffi::export]
pub fn ping_core(caller: String) -> CoreHealth {
    CoreHealth {
        message: twitch_core::core_ping(&caller),
        core_version: env!("CARGO_PKG_VERSION").to_string(),
        bridge_ready: true,
    }
}

#[derive(uniffi::Object)]
pub struct NitroClient {
    core: TwitchCore,
}

#[uniffi::export(async_runtime = "tokio")]
impl NitroClient {
    #[uniffi::constructor]
    pub fn new() -> Result<Arc<Self>, FfiError> {
        let core = TwitchCore::new()?;
        Ok(Arc::new(Self { core }))
    }

    pub fn create_pkce_auth_request(
        &self,
        client_id: String,
        redirect_uri: String,
    ) -> Result<FfiPkceAuthRequest, FfiError> {
        Ok(self
            .core
            .create_pkce_auth_request(&client_id, &redirect_uri)?
            .into())
    }

    pub async fn exchange_pkce_code(
        &self,
        client_id: String,
        code: String,
        code_verifier: String,
        redirect_uri: String,
    ) -> Result<FfiAuthSession, FfiError> {
        Ok(self
            .core
            .exchange_pkce_code(&client_id, &code, &code_verifier, &redirect_uri)
            .await?
            .into())
    }

    pub async fn start_device_login(
        &self,
        client_id: String,
    ) -> Result<FfiDeviceCodeChallenge, FfiError> {
        Ok(self.core.start_device_login(&client_id).await?.into())
    }

    pub async fn poll_device_login(
        &self,
        client_id: String,
        device_code: String,
    ) -> Result<FfiAuthSession, FfiError> {
        Ok(self
            .core
            .poll_device_login(&client_id, &device_code)
            .await?
            .into())
    }

    pub async fn refresh_session(
        &self,
        client_id: String,
        refresh_token: String,
    ) -> Result<FfiAuthSession, FfiError> {
        Ok(self
            .core
            .refresh_session(&client_id, &refresh_token)
            .await?
            .into())
    }

    pub async fn get_current_user(
        &self,
        client_id: String,
        access_token: String,
    ) -> Result<FfiAuthUser, FfiError> {
        Ok(self
            .core
            .get_current_user(&client_id, &access_token)
            .await?
            .into())
    }

    pub async fn get_followed_live(
        &self,
        client_id: String,
        access_token: String,
        user_id: String,
    ) -> Result<Vec<FfiLiveChannel>, FfiError> {
        let list = self
            .core
            .get_followed_live(&client_id, &access_token, &user_id)
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn get_public_top_streams(
        &self,
        limit: u32,
        language: Option<String>,
    ) -> Result<Vec<FfiLiveChannel>, FfiError> {
        let list = self
            .core
            .get_public_top_streams(limit, language.as_deref())
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn get_top_categories(&self, limit: u32) -> Result<Vec<FfiCategory>, FfiError> {
        let list = self.core.get_top_categories(limit).await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn get_live_streams_by_category(
        &self,
        category_name: String,
        limit: u32,
        language: Option<String>,
    ) -> Result<Vec<FfiLiveChannel>, FfiError> {
        let list = self
            .core
            .get_live_streams_by_category(&category_name, limit, language.as_deref())
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn get_live_streams_by_logins(
        &self,
        logins: Vec<String>,
    ) -> Result<Vec<FfiLiveChannel>, FfiError> {
        let list = self.core.get_live_streams_by_logins(&logins).await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_channel_profile(
        &self,
        login: String,
    ) -> Result<FfiChannelProfile, FfiError> {
        Ok(self.core.fetch_channel_profile(&login).await?.into())
    }

    pub async fn fetch_channel_videos(
        &self,
        login: String,
        limit: u32,
    ) -> Result<Vec<FfiChannelVideo>, FfiError> {
        let list = self.core.fetch_channel_videos(&login, limit).await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_channel_clips(
        &self,
        login: String,
        limit: u32,
    ) -> Result<Vec<FfiChannelClip>, FfiError> {
        let list = self.core.fetch_channel_clips(&login, limit).await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_channel_clips_by_period(
        &self,
        login: String,
        period: FfiClipPeriod,
        limit: u32,
    ) -> Result<Vec<FfiChannelClip>, FfiError> {
        let list = self
            .core
            .fetch_channel_clips_by_period(&login, period.into(), limit)
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_channel_schedule(
        &self,
        login: String,
        limit: u32,
    ) -> Result<Vec<FfiChannelScheduleSegment>, FfiError> {
        let list = self.core.fetch_channel_schedule(&login, limit).await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn search_channels(
        &self,
        query: String,
        client_id: Option<String>,
        access_token: Option<String>,
        live_only: bool,
    ) -> Result<Vec<FfiChannelSearchItem>, FfiError> {
        let list = self
            .core
            .search_channels(
                &query,
                client_id.as_deref(),
                access_token.as_deref(),
                live_only,
            )
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_search_suggestions(
        &self,
        query: String,
        limit: u32,
    ) -> Result<FfiSearchSuggestions, FfiError> {
        Ok(self.core.fetch_search_suggestions(&query, limit).await?.into())
    }

    pub async fn fetch_public_top_streams_filtered(
        &self,
        sort: FfiStreamSortOrder,
        languages: Vec<String>,
        tag: Option<String>,
        limit: u32,
    ) -> Result<Vec<FfiDirectoryStreamItem>, FfiError> {
        let list = self
            .core
            .fetch_public_top_streams_filtered(sort.into(), &languages, tag.as_deref(), limit)
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_category_detail(
        &self,
        category_name: String,
    ) -> Result<FfiCategoryDetail, FfiError> {
        Ok(self.core.fetch_category_detail(&category_name).await?.into())
    }

    pub async fn fetch_category_streams_filtered(
        &self,
        category_name: String,
        sort: FfiStreamSortOrder,
        languages: Vec<String>,
        tag: Option<String>,
        limit: u32,
    ) -> Result<Vec<FfiDirectoryStreamItem>, FfiError> {
        let list = self
            .core
            .fetch_category_streams_filtered(
                &category_name,
                sort.into(),
                &languages,
                tag.as_deref(),
                limit,
            )
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_category_videos(
        &self,
        category_name: String,
        limit: u32,
    ) -> Result<Vec<FfiCategoryVideo>, FfiError> {
        let list = self.core.fetch_category_videos(&category_name, limit).await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn fetch_category_clips(
        &self,
        category_name: String,
        period: FfiClipPeriod,
        limit: u32,
    ) -> Result<Vec<FfiCategoryClip>, FfiError> {
        let list = self
            .core
            .fetch_category_clips(&category_name, period.into(), limit)
            .await?;
        Ok(list.into_iter().map(Into::into).collect())
    }

    pub async fn resolve_stream(
        &self,
        channel_login: String,
        oauth_token: Option<String>,
    ) -> Result<FfiResolvedStream, FfiError> {
        Ok(self
            .core
            .resolve_stream(&channel_login, oauth_token.as_deref())
            .await?
            .into())
    }

    pub async fn resolve_preview_stream(
        &self,
        login: String,
    ) -> Result<FfiResolvedStream, FfiError> {
        Ok(self.core.resolve_preview_stream(&login).await?.into())
    }

    pub async fn resolve_vod_stream(&self, video_id: String) -> Result<FfiResolvedVod, FfiError> {
        Ok(self.core.resolve_vod_stream(&video_id).await?.into())
    }

    pub async fn resolve_clip_stream(&self, slug: String) -> Result<FfiResolvedClip, FfiError> {
        Ok(self.core.resolve_clip_stream(&slug).await?.into())
    }

    pub async fn join_chat(
        &self,
        channel_login: String,
        broadcaster_id: Option<String>,
        login: Option<String>,
        access_token: Option<String>,
    ) -> Arc<FfiChatSession> {
        let auth = match (login, access_token) {
            (Some(l), Some(t)) if !l.trim().is_empty() && !t.trim().is_empty() => {
                Some(ChatAuth {
                    login: l,
                    access_token: t,
                })
            }
            _ => None,
        };
        let handle = self.core.join_chat(channel_login, broadcaster_id, auth);
        Arc::new(FfiChatSession { handle })
    }
}

#[derive(uniffi::Object)]
pub struct FfiChatSession {
    handle: ChatSessionHandle,
}

#[uniffi::export(async_runtime = "tokio")]
impl FfiChatSession {
    pub fn channel(&self) -> String {
        self.handle.channel().to_string()
    }

    pub fn can_send(&self) -> bool {
        self.handle.can_send()
    }

    pub async fn next_batch(&self, max_wait_ms: u32, max_items: u32) -> Vec<FfiChatEvent> {
        let events = self
            .handle
            .next_batch(
                Duration::from_millis(u64::from(max_wait_ms.clamp(25, 2000))),
                max_items as usize,
            )
            .await;
        events.into_iter().map(Into::into).collect()
    }

    pub async fn history_snapshot(&self) -> Vec<FfiChatMessage> {
        self.handle
            .history_snapshot()
            .await
            .into_iter()
            .map(Into::into)
            .collect()
    }

    pub async fn send_message(&self, text: String) -> Result<(), FfiError> {
        self.handle.send_message(&text).await?;
        Ok(())
    }

    pub async fn disconnect(&self) {
        self.handle.close().await;
    }
}

// --- Conversions ---

impl From<PkceAuthRequest> for FfiPkceAuthRequest {
    fn from(v: PkceAuthRequest) -> Self {
        Self {
            authorize_url: v.authorize_url,
            code_verifier: v.code_verifier,
            code_challenge: v.code_challenge,
            state: v.state,
            redirect_uri: v.redirect_uri,
        }
    }
}

impl From<DeviceCodeChallenge> for FfiDeviceCodeChallenge {
    fn from(v: DeviceCodeChallenge) -> Self {
        Self {
            device_code: v.device_code,
            user_code: v.user_code,
            verification_uri: v.verification_uri,
            expires_in_secs: v.expires_in_secs,
            interval_secs: v.interval_secs,
        }
    }
}

impl From<AuthSession> for FfiAuthSession {
    fn from(v: AuthSession) -> Self {
        Self {
            access_token: v.access_token,
            refresh_token: v.refresh_token,
            expires_in_secs: v.expires_in_secs,
            scopes: v.scopes,
        }
    }
}

impl From<AuthUser> for FfiAuthUser {
    fn from(v: AuthUser) -> Self {
        Self {
            id: v.id,
            login: v.login,
            display_name: v.display_name,
            profile_image_url: v.profile_image_url,
        }
    }
}

impl From<LiveChannel> for FfiLiveChannel {
    fn from(v: LiveChannel) -> Self {
        Self {
            broadcaster_id: v.broadcaster_id,
            broadcaster_login: v.broadcaster_login,
            broadcaster_name: v.broadcaster_name,
            title: v.title,
            game_name: v.game_name,
            viewer_count: v.viewer_count,
            thumbnail_url: v.thumbnail_url,
            avatar_url: v.avatar_url,
            started_at: v.started_at,
            is_mature: v.is_mature,
            is_partner: v.is_partner,
        }
    }
}

impl From<ChannelSearchItem> for FfiChannelSearchItem {
    fn from(v: ChannelSearchItem) -> Self {
        Self {
            broadcaster_id: v.broadcaster_id,
            broadcaster_login: v.broadcaster_login,
            broadcaster_name: v.broadcaster_name,
            game_name: v.game_name,
            title: v.title,
            is_live: v.is_live,
            thumbnail_url: v.thumbnail_url,
            avatar_url: v.avatar_url,
            viewer_count: v.viewer_count,
            is_partner: v.is_partner,
        }
    }
}

impl From<SearchSuggestionKind> for FfiSearchSuggestionKind {
    fn from(v: SearchSuggestionKind) -> Self {
        match v {
            SearchSuggestionKind::LiveChannel => Self::LiveChannel,
            SearchSuggestionKind::OfflineChannel => Self::OfflineChannel,
            SearchSuggestionKind::Category => Self::Category,
        }
    }
}

impl From<SearchSuggestionItem> for FfiSearchSuggestionItem {
    fn from(v: SearchSuggestionItem) -> Self {
        Self {
            kind: v.kind.into(),
            id: v.id,
            title: v.title,
            login: v.login,
            subtitle: v.subtitle,
            stream_title: v.stream_title,
            image_url: v.image_url,
            is_partner: v.is_partner,
            viewer_count: v.viewer_count,
            follower_count: v.follower_count,
        }
    }
}

impl From<SearchSuggestions> for FfiSearchSuggestions {
    fn from(v: SearchSuggestions) -> Self {
        Self {
            text_suggestions: v.text_suggestions,
            items: v.items.into_iter().map(Into::into).collect(),
        }
    }
}

impl From<CategoryInfo> for FfiCategory {
    fn from(v: CategoryInfo) -> Self {
        Self {
            id: v.id,
            name: v.name,
            box_art_url: v.box_art_url,
            viewers_count: v.viewers_count,
            tags: v.tags,
        }
    }
}

impl From<FfiStreamSortOrder> for StreamSortOrder {
    fn from(v: FfiStreamSortOrder) -> Self {
        match v {
            FfiStreamSortOrder::Recommended => Self::Recommended,
            FfiStreamSortOrder::ViewersDesc => Self::ViewersDesc,
            FfiStreamSortOrder::ViewersAsc => Self::ViewersAsc,
            FfiStreamSortOrder::RecentlyStarted => Self::RecentlyStarted,
        }
    }
}

impl From<DirectoryStreamItem> for FfiDirectoryStreamItem {
    fn from(v: DirectoryStreamItem) -> Self {
        Self {
            broadcaster_id: v.broadcaster_id,
            broadcaster_login: v.broadcaster_login,
            broadcaster_name: v.broadcaster_name,
            title: v.title,
            game_name: v.game_name,
            viewer_count: v.viewer_count,
            thumbnail_url: v.thumbnail_url,
            avatar_url: v.avatar_url,
            started_at: v.started_at,
            is_mature: v.is_mature,
            is_partner: v.is_partner,
            language: v.language,
        }
    }
}

impl From<CategoryDetail> for FfiCategoryDetail {
    fn from(v: CategoryDetail) -> Self {
        Self {
            id: v.id,
            slug: v.slug,
            name: v.name,
            display_name: v.display_name,
            box_art_url: v.box_art_url,
            viewer_count: v.viewer_count,
            follower_count: v.follower_count,
            tags: v.tags,
        }
    }
}

impl From<CategoryVideo> for FfiCategoryVideo {
    fn from(v: CategoryVideo) -> Self {
        Self {
            id: v.id,
            title: v.title,
            thumbnail_url: v.thumbnail_url,
            length_seconds: v.length_seconds,
            view_count: v.view_count,
            created_at: v.created_at,
            game_name: v.game_name,
            url: v.url,
            channel_login: v.channel_login,
            channel_display_name: v.channel_display_name,
            channel_avatar_url: v.channel_avatar_url,
            channel_is_partner: v.channel_is_partner,
        }
    }
}

impl From<CategoryClip> for FfiCategoryClip {
    fn from(v: CategoryClip) -> Self {
        Self {
            slug: v.slug,
            title: v.title,
            thumbnail_url: v.thumbnail_url,
            duration_seconds: v.duration_seconds,
            view_count: v.view_count,
            created_at: v.created_at,
            game_name: v.game_name,
            curator_name: v.curator_name,
            url: v.url,
            channel_login: v.channel_login,
            channel_display_name: v.channel_display_name,
            channel_avatar_url: v.channel_avatar_url,
            channel_is_partner: v.channel_is_partner,
        }
    }
}

impl From<ChannelPanel> for FfiChannelPanel {
    fn from(v: ChannelPanel) -> Self {
        Self {
            title: v.title,
            description: v.description,
            image_url: v.image_url,
            link_url: v.link_url,
        }
    }
}

impl From<ChannelProfile> for FfiChannelProfile {
    fn from(v: ChannelProfile) -> Self {
        Self {
            broadcaster_id: v.broadcaster_id,
            login: v.login,
            display_name: v.display_name,
            avatar_url: v.avatar_url,
            banner_url: v.banner_url,
            primary_color_hex: v.primary_color_hex,
            description: v.description,
            is_partner: v.is_partner,
            follower_count: v.follower_count,
            is_live: v.is_live,
            live_stream: v.live_stream.map(Into::into),
            panels: v.panels.into_iter().map(Into::into).collect(),
        }
    }
}

impl From<ChannelVideo> for FfiChannelVideo {
    fn from(v: ChannelVideo) -> Self {
        Self {
            id: v.id,
            title: v.title,
            thumbnail_url: v.thumbnail_url,
            length_seconds: v.length_seconds,
            view_count: v.view_count,
            created_at: v.created_at,
            game_name: v.game_name,
            url: v.url,
        }
    }
}

impl From<ChannelClip> for FfiChannelClip {
    fn from(v: ChannelClip) -> Self {
        Self {
            slug: v.slug,
            title: v.title,
            thumbnail_url: v.thumbnail_url,
            duration_seconds: v.duration_seconds,
            view_count: v.view_count,
            created_at: v.created_at,
            game_name: v.game_name,
            curator_name: v.curator_name,
            url: v.url,
        }
    }
}

impl From<ChannelScheduleSegment> for FfiChannelScheduleSegment {
    fn from(v: ChannelScheduleSegment) -> Self {
        Self {
            id: v.id,
            title: v.title,
            start_time: v.start_time,
            end_time: v.end_time,
            category_name: v.category_name,
            is_cancelled: v.is_cancelled,
        }
    }
}

impl From<StreamVariant> for FfiStreamVariant {
    fn from(v: StreamVariant) -> Self {
        Self {
            name: v.name,
            bandwidth: v.bandwidth,
            width: v.width,
            height: v.height,
            fps: v.fps,
            url: v.url,
            is_audio_only: v.is_audio_only,
        }
    }
}

impl From<FfiClipPeriod> for ClipPeriod {
    fn from(v: FfiClipPeriod) -> Self {
        match v {
            FfiClipPeriod::LastDay => Self::LastDay,
            FfiClipPeriod::LastWeek => Self::LastWeek,
            FfiClipPeriod::LastMonth => Self::LastMonth,
            FfiClipPeriod::AllTime => Self::AllTime,
        }
    }
}

impl From<ResolvedStream> for FfiResolvedStream {
    fn from(v: ResolvedStream) -> Self {
        Self {
            channel_login: v.channel_login,
            master_playlist_url: v.master_playlist_url,
            variants: v.variants.into_iter().map(Into::into).collect(),
            resolver_name: v.resolver_name,
        }
    }
}

impl From<ResolvedVod> for FfiResolvedVod {
    fn from(v: ResolvedVod) -> Self {
        Self {
            video_id: v.video_id,
            master_playlist_url: v.master_playlist_url,
            variants: v.variants.into_iter().map(Into::into).collect(),
            resolver_name: v.resolver_name,
        }
    }
}

impl From<ClipQuality> for FfiClipQuality {
    fn from(v: ClipQuality) -> Self {
        Self {
            quality: v.quality,
            frame_rate: v.frame_rate,
            url: v.url,
        }
    }
}

impl From<ResolvedClip> for FfiResolvedClip {
    fn from(v: ResolvedClip) -> Self {
        Self {
            slug: v.slug,
            qualities: v.qualities.into_iter().map(Into::into).collect(),
        }
    }
}

impl From<EmoteProvider> for FfiEmoteProvider {
    fn from(v: EmoteProvider) -> Self {
        match v {
            EmoteProvider::Twitch => Self::Twitch,
            EmoteProvider::SevenTv => Self::SevenTv,
            EmoteProvider::Bttv => Self::Bttv,
            EmoteProvider::Ffz => Self::Ffz,
        }
    }
}

impl From<ChatBadge> for FfiChatBadge {
    fn from(v: ChatBadge) -> Self {
        Self {
            set_id: v.set_id,
            version: v.version,
        }
    }
}

impl From<ChatSegment> for FfiChatSegment {
    fn from(v: ChatSegment) -> Self {
        match v {
            ChatSegment::Text { text } => Self::Text { text },
            ChatSegment::Emote {
                code,
                url,
                static_url,
                aspect_ratio,
                is_animated,
                provider,
            } => Self::Emote {
                code,
                url,
                static_url,
                aspect_ratio,
                is_animated,
                provider: provider.into(),
            },
        }
    }
}

impl From<ChatMessage> for FfiChatMessage {
    fn from(v: ChatMessage) -> Self {
        Self {
            id: v.id,
            channel: v.channel,
            user_id: v.user_id,
            login: v.login,
            display_name: v.display_name,
            color_hex: v.color_hex,
            badges: v.badges.into_iter().map(Into::into).collect(),
            segments: v.segments.into_iter().map(Into::into).collect(),
            raw_text: v.raw_text,
            timestamp_ms: v.timestamp_ms,
            is_action: v.is_action,
            is_system: v.is_system,
        }
    }
}

impl From<ChatConnectionState> for FfiChatConnectionState {
    fn from(v: ChatConnectionState) -> Self {
        match v {
            ChatConnectionState::Connecting => Self::Connecting,
            ChatConnectionState::Connected => Self::Connected,
            ChatConnectionState::Reconnecting => Self::Reconnecting,
            ChatConnectionState::Disconnected => Self::Disconnected,
        }
    }
}

impl From<ChatRoomState> for FfiChatRoomState {
    fn from(v: ChatRoomState) -> Self {
        Self {
            slow_mode_secs: v.slow_mode_secs,
            followers_only_mins: v.followers_only_mins,
            subs_only: v.subs_only,
            emote_only: v.emote_only,
        }
    }
}

impl From<ChatEvent> for FfiChatEvent {
    fn from(v: ChatEvent) -> Self {
        match v {
            ChatEvent::Message(message) => Self::Message {
                message: (*message).into(),
            },
            ChatEvent::HistoryRefresh(messages) => Self::HistoryRefresh {
                messages: messages.into_iter().map(Into::into).collect(),
            },
            ChatEvent::StateChanged(state) => Self::StateChanged {
                state: state.into(),
            },
            ChatEvent::RoomStateChanged(room_state) => Self::RoomStateChanged {
                room_state: room_state.into(),
            },
            ChatEvent::Notice(text) => Self::Notice { text },
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ping_core_returns_ready_health() {
        let health = ping_core("unit-test".to_string());
        assert!(health.bridge_ready);
        assert!(health.message.contains("unit-test"));
    }

    #[test]
    fn nitro_client_constructs_cleanly() {
        let client = NitroClient::new();
        assert!(client.is_ok());
    }
}
