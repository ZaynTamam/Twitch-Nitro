//! Centralized Twitch API endpoints and public web playback client configuration.

pub const TWITCH_HELIX_BASE: &str = "https://api.twitch.tv/helix";
pub const TWITCH_GQL_URL: &str = "https://gql.twitch.tv/gql";
pub const TWITCH_USHER_HLS_BASE: &str = "https://usher.ttvnw.net/api/channel/hls";
pub const TWITCH_USHER_VOD_BASE: &str = "https://usher.ttvnw.net/vod";
pub const TWITCH_IRC_WS_URL: &str = "wss://irc-ws.chat.twitch.tv:443";

/// Public Twitch web Client-ID isolated in a single location for read-only GQL
/// directory lookups and HLS playback access token requests.
pub const TWITCH_WEB_CLIENT_ID: &str = "kimne78kx3ncx6brgo4mv6wki5h1ko";
