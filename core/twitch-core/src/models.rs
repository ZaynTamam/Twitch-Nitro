use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct PkceAuthRequest {
    pub authorize_url: String,
    pub code_verifier: String,
    pub code_challenge: String,
    pub state: String,
    pub redirect_uri: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct DeviceCodeChallenge {
    pub device_code: String,
    pub user_code: String,
    pub verification_uri: String,
    pub expires_in_secs: u64,
    pub interval_secs: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AuthSession {
    pub access_token: String,
    pub refresh_token: Option<String>,
    pub expires_in_secs: u64,
    pub scopes: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AuthUser {
    pub id: String,
    pub login: String,
    pub display_name: String,
    pub profile_image_url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct LiveChannel {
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

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelSearchItem {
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

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
pub enum SearchSuggestionKind {
    LiveChannel,
    OfflineChannel,
    Category,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SearchSuggestionItem {
    pub kind: SearchSuggestionKind,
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

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct SearchSuggestions {
    pub text_suggestions: Vec<String>,
    pub items: Vec<SearchSuggestionItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CategoryInfo {
    pub id: String,
    pub name: String,
    pub box_art_url: String,
    pub viewers_count: u64,
    pub tags: Vec<String>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
pub enum StreamSortOrder {
    Recommended,
    ViewersDesc,
    ViewersAsc,
    RecentlyStarted,
}

impl StreamSortOrder {
    pub fn as_gql_enum(self) -> &'static str {
        match self {
            Self::Recommended => "RELEVANCE",
            Self::ViewersDesc => "VIEWER_COUNT",
            Self::ViewersAsc => "VIEWER_COUNT_ASC",
            Self::RecentlyStarted => "RECENT",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct DirectoryStreamItem {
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

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CategoryDetail {
    pub id: String,
    pub slug: String,
    pub name: String,
    pub display_name: String,
    pub box_art_url: String,
    pub viewer_count: u64,
    pub follower_count: Option<u64>,
    pub tags: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CategoryVideo {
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

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CategoryClip {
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

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelPanel {
    pub title: String,
    pub description: String,
    pub image_url: Option<String>,
    pub link_url: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelProfile {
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
    pub live_stream: Option<LiveChannel>,
    pub panels: Vec<ChannelPanel>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelVideo {
    pub id: String,
    pub title: String,
    pub thumbnail_url: String,
    pub length_seconds: u64,
    pub view_count: u64,
    pub created_at: String,
    pub game_name: Option<String>,
    pub url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelClip {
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

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelScheduleSegment {
    pub id: String,
    pub title: String,
    pub start_time: String,
    pub end_time: Option<String>,
    pub category_name: Option<String>,
    pub is_cancelled: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct StreamVariant {
    pub name: String,
    pub bandwidth: u64,
    pub width: u32,
    pub height: u32,
    pub fps: f32,
    pub url: String,
    pub is_audio_only: bool,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
pub enum ClipPeriod {
    LastDay,
    LastWeek,
    LastMonth,
    AllTime,
}

impl ClipPeriod {
    pub fn as_gql_enum(self) -> &'static str {
        match self {
            Self::LastDay => "LAST_DAY",
            Self::LastWeek => "LAST_WEEK",
            Self::LastMonth => "LAST_MONTH",
            Self::AllTime => "ALL_TIME",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ResolvedStream {
    pub channel_login: String,
    pub master_playlist_url: String,
    pub variants: Vec<StreamVariant>,
    pub resolver_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ResolvedVod {
    pub video_id: String,
    pub master_playlist_url: String,
    pub variants: Vec<StreamVariant>,
    pub resolver_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ClipQuality {
    pub quality: String,
    pub frame_rate: u32,
    pub url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ResolvedClip {
    pub slug: String,
    pub qualities: Vec<ClipQuality>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
pub enum EmoteProvider {
    Twitch,
    SevenTv,
    Bttv,
    Ffz,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct EmoteInfo {
    pub id: String,
    pub code: String,
    pub provider: EmoteProvider,
    pub url_1x: String,
    pub url_2x: String,
    pub url_3x: String,
    pub static_url_2x: Option<String>,
    pub aspect_ratio: f32,
    pub is_animated: bool,
    pub zero_width: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChatBadge {
    pub set_id: String,
    pub version: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub enum ChatSegment {
    Text {
        text: String,
    },
    Emote {
        code: String,
        url: String,
        static_url: Option<String>,
        aspect_ratio: f32,
        is_animated: bool,
        provider: EmoteProvider,
    },
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ChatMessage {
    pub id: String,
    pub channel: String,
    pub user_id: String,
    pub login: String,
    pub display_name: String,
    pub color_hex: Option<String>,
    pub badges: Vec<ChatBadge>,
    pub segments: Vec<ChatSegment>,
    pub raw_text: String,
    pub timestamp_ms: u64,
    pub is_action: bool,
    pub is_system: bool,
}

#[derive(Debug, Clone, Copy, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChatRoomState {
    pub slow_mode_secs: u32,
    pub followers_only_mins: Option<u32>,
    pub subs_only: bool,
    pub emote_only: bool,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum ChatConnectionState {
    Connecting,
    Connected,
    Reconnecting,
    Disconnected,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub enum ChatEvent {
    Message(Box<ChatMessage>),
    HistoryRefresh(Vec<ChatMessage>),
    StateChanged(ChatConnectionState),
    RoomStateChanged(ChatRoomState),
    Notice(String),
}
