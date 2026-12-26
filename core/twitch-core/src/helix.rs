use crate::config::{TWITCH_GQL_URL as GQL_URL, TWITCH_HELIX_BASE as HELIX_BASE, TWITCH_WEB_CLIENT_ID};
use crate::deserialize_null_default;
use crate::error::CoreError;
use crate::models::{
    AuthUser, CategoryClip, CategoryDetail, CategoryInfo, CategoryVideo, ChannelClip, ChannelPanel,
    ChannelProfile, ChannelScheduleSegment, ChannelSearchItem, ChannelVideo, ClipPeriod,
    DirectoryStreamItem, LiveChannel, SearchSuggestionItem, SearchSuggestionKind,
    SearchSuggestions, StreamSortOrder,
};
use serde::Deserialize;
use serde_json::json;
use std::collections::HashSet;

const BATCH_USERS_CHUNK_SIZE: usize = 25;

/// Formats channel display name according to Twitch parity rules:
/// - If `display_name` only differs from `login` by ASCII casing (e.g. `Caedrel` vs `caedrel`),
///   returns `display_name`.
/// - If `display_name` uses distinct characters/scripts (e.g. Japanese/Korean/Cyrillic),
///   returns `"<display_name> (<login>)"`.
pub fn format_display_name(display_name: &str, login: &str) -> String {
    let d = display_name.trim();
    let l = login.trim();
    if d.is_empty() {
        return l.to_string();
    }
    if l.is_empty() || d.eq_ignore_ascii_case(l) {
        return d.to_string();
    }
    format!("{d} ({l})")
}

/// Normalizes an optional ISO language code (e.g. `"id"`, `"en"`, `"ja"`) into
/// Twitch GQL's uppercase `Language` enum value, returning `None` if empty or invalid.
pub fn normalize_gql_language(language: Option<&str>) -> Option<String> {
    let raw = language?.trim();
    if raw.is_empty() || raw.eq_ignore_ascii_case("all") {
        return None;
    }
    let upper = raw.to_ascii_uppercase();
    if (2..=3).contains(&upper.len()) && upper.bytes().all(|b| b.is_ascii_uppercase()) {
        Some(upper)
    } else {
        None
    }
}

#[derive(Deserialize)]
struct HelixList<T> {
    #[serde(default = "Vec::new")]
    data: Vec<T>,
}

#[derive(Deserialize)]
struct HelixUser {
    id: String,
    login: String,
    display_name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    profile_image_url: String,
}

#[derive(Deserialize)]
struct HelixStream {
    user_id: String,
    user_login: String,
    user_name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    game_name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    viewer_count: u64,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    thumbnail_url: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    started_at: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    is_mature: bool,
}

#[derive(Deserialize)]
struct HelixSearchChannel {
    id: String,
    broadcaster_login: String,
    display_name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    game_name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    is_live: bool,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    thumbnail_url: String,
}

pub fn format_thumbnail_url(template: &str, width: u32, height: u32) -> String {
    template
        .replace("{width}", &width.to_string())
        .replace("{height}", &height.to_string())
}

pub async fn get_current_user(
    http: &reqwest::Client,
    client_id: &str,
    access_token: &str,
) -> Result<AuthUser, CoreError> {
    let resp = http
        .get(format!("{HELIX_BASE}/users"))
        .header("Client-Id", client_id.trim())
        .header("Authorization", format!("Bearer {}", access_token.trim()))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if status.as_u16() == 401 {
        return Err(CoreError::Unauthorized("access token rejected by Helix".into()));
    }
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    let list: HelixList<HelixUser> = serde_json::from_str(&body)?;
    let user = list
        .data
        .into_iter()
        .next()
        .ok_or_else(|| CoreError::Decode("Helix /users returned empty list".into()))?;

    Ok(AuthUser {
        id: user.id,
        login: user.login,
        display_name: user.display_name,
        profile_image_url: user.profile_image_url,
    })
}

pub async fn get_followed_live_streams(
    http: &reqwest::Client,
    client_id: &str,
    access_token: &str,
    user_id: &str,
) -> Result<Vec<LiveChannel>, CoreError> {
    let resp = http
        .get(format!("{HELIX_BASE}/streams/followed"))
        .query(&[("user_id", user_id), ("first", "100")])
        .header("Client-Id", client_id.trim())
        .header("Authorization", format!("Bearer {}", access_token.trim()))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if status.as_u16() == 401 {
        return Err(CoreError::Unauthorized("access token expired or invalid".into()));
    }
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    let list: HelixList<HelixStream> = serde_json::from_str(&body)?;
    Ok(list
        .data
        .into_iter()
        .map(|s| LiveChannel {
            broadcaster_id: s.user_id,
            broadcaster_login: s.user_login,
            broadcaster_name: s.user_name,
            title: s.title,
            game_name: s.game_name,
            viewer_count: s.viewer_count,
            thumbnail_url: format_thumbnail_url(&s.thumbnail_url, 640, 360),
            avatar_url: String::new(),
            started_at: s.started_at,
            is_mature: s.is_mature,
            is_partner: false,
        })
        .collect())
}

pub async fn search_channels_helix(
    http: &reqwest::Client,
    client_id: &str,
    access_token: &str,
    query: &str,
    live_only: bool,
) -> Result<Vec<ChannelSearchItem>, CoreError> {
    let trimmed = query.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }

    let resp = http
        .get(format!("{HELIX_BASE}/search/channels"))
        .query(&[
            ("query", trimmed),
            ("live_only", if live_only { "true" } else { "false" }),
            ("first", "25"),
        ])
        .header("Client-Id", client_id.trim())
        .header("Authorization", format!("Bearer {}", access_token.trim()))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if status.as_u16() == 401 {
        return Err(CoreError::Unauthorized("access token expired or invalid".into()));
    }
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    let list: HelixList<HelixSearchChannel> = serde_json::from_str(&body)?;
    Ok(list
        .data
        .into_iter()
        .map(|c| ChannelSearchItem {
            broadcaster_id: c.id,
            broadcaster_login: c.broadcaster_login,
            broadcaster_name: c.display_name,
            game_name: c.game_name,
            title: c.title,
            is_live: c.is_live,
            thumbnail_url: c.thumbnail_url.clone(),
            avatar_url: c.thumbnail_url,
            viewer_count: 0,
            is_partner: false,
        })
        .collect())
}

// --- Public read-only GQL directory for unauthenticated browsing & search ---

pub async fn get_public_top_streams(
    http: &reqwest::Client,
    limit: u32,
    language: Option<&str>,
) -> Result<Vec<LiveChannel>, CoreError> {
    let first = limit.clamp(1, 50);
    let normalized_lang = normalize_gql_language(language);
    let payload = if let Some(lang) = normalized_lang {
        let query = r#"
            query TopLiveStreamsByLang($first: Int!, $opts: StreamOptions) {
                streams(first: $first, options: $opts) {
                    edges {
                        node {
                            title
                            viewersCount
                            createdAt
                            previewImageURL(width: 640, height: 360)
                            game { displayName }
                            broadcaster {
                                id
                                login
                                displayName
                                profileImageURL(width: 150)
                                roles { isPartner }
                            }
                        }
                    }
                }
            }
        "#;
        json!({
            "query": query,
            "variables": {
                "first": first,
                "opts": { "broadcasterLanguages": [lang] }
            }
        })
    } else {
        let query = r#"
            query TopLiveStreams($first: Int!) {
                streams(first: $first) {
                    edges {
                        node {
                            title
                            viewersCount
                            createdAt
                            previewImageURL(width: 640, height: 360)
                            game { displayName }
                            broadcaster {
                                id
                                login
                                displayName
                                profileImageURL(width: 150)
                                roles { isPartner }
                            }
                        }
                    }
                }
            }
        "#;
        json!({
            "query": query,
            "variables": { "first": first }
        })
    };

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&payload)
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_top_streams_payload(&body)
}

pub async fn search_public_channels(
    http: &reqwest::Client,
    query_text: &str,
) -> Result<Vec<ChannelSearchItem>, CoreError> {
    let trimmed = query_text.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }

    let gql = r#"
        query SearchChannels($query: String!) {
            searchUsers(userQuery: $query, first: 20) {
                edges {
                    node {
                        id
                        login
                        displayName
                        profileImageURL(width: 150)
                        roles { isPartner }
                        stream {
                            title
                            viewersCount
                            previewImageURL(width: 640, height: 360)
                            game { displayName }
                        }
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "query": trimmed }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    let parsed: serde_json::Value = serde_json::from_str(&body)?;
    let Some(edges) = parsed
        .pointer("/data/searchUsers/edges")
        .and_then(|v| v.as_array())
    else {
        return Ok(Vec::new());
    };

    let mut out = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.get("node") else {
            continue;
        };
        let login = node
            .get("login")
            .and_then(|v| v.as_str())
            .unwrap_or_default()
            .to_string();
        if login.is_empty() {
            continue;
        }
        let stream = node.get("stream").filter(|s| !s.is_null());
        let is_live = stream.is_some();
        let avatar_url = node
            .get("profileImageURL")
            .and_then(|v| v.as_str())
            .unwrap_or_default()
            .to_string();
        let thumbnail = stream
            .and_then(|s| s.get("previewImageURL"))
            .and_then(|v| v.as_str())
            .map(ToString::to_string)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| avatar_url.clone());
        let is_partner = node
            .pointer("/roles/isPartner")
            .and_then(|v| v.as_bool())
            .unwrap_or(false);
        out.push(ChannelSearchItem {
            broadcaster_id: node
                .get("id")
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            broadcaster_login: login.clone(),
            broadcaster_name: node
                .get("displayName")
                .and_then(|v| v.as_str())
                .unwrap_or(&login)
                .to_string(),
            game_name: stream
                .and_then(|s| s.pointer("/game/displayName"))
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            title: stream
                .and_then(|s| s.get("title"))
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            is_live,
            thumbnail_url: thumbnail,
            avatar_url,
            viewer_count: stream
                .and_then(|s| s.get("viewersCount"))
                .and_then(|v| v.as_u64())
                .unwrap_or(0),
            is_partner,
        });
    }

    // Show live results first, sorted by viewer count descending.
    out.sort_by(|a, b| {
        b.is_live
            .cmp(&a.is_live)
            .then_with(|| b.viewer_count.cmp(&a.viewer_count))
    });
    Ok(out)
}

pub async fn resolve_broadcaster_id(
    http: &reqwest::Client,
    channel_login: &str,
) -> Option<String> {
    let login = channel_login.trim().to_ascii_lowercase();
    if login.is_empty() {
        return None;
    }
    let gql = r#"
        query ResolveUser($login: String!) {
            user(login: $login) { id }
        }
    "#;
    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "login": login }
        }))
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let val: serde_json::Value = resp.json().await.ok()?;
    val.pointer("/data/user/id")
        .and_then(|v| v.as_str())
        .map(ToString::to_string)
}

#[derive(Deserialize)]
struct GqlGamesResponse {
    #[serde(default)]
    data: Option<GqlGamesData>,
}

#[derive(Deserialize)]
struct GqlGamesData {
    #[serde(default)]
    games: Option<GqlGamesConnection>,
}

#[derive(Deserialize)]
struct GqlGamesConnection {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    edges: Vec<GqlGameEdge>,
}

#[derive(Deserialize)]
struct GqlGameEdge {
    #[serde(default)]
    node: Option<GqlGameNode>,
}

#[derive(Deserialize)]
struct GqlGameTag {
    #[serde(
        default,
        rename = "localizedName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    localized_name: String,
}

#[derive(Deserialize)]
struct GqlGameNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    name: String,
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(
        default,
        rename = "boxArtURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    box_art_url: String,
    #[serde(
        default,
        rename = "viewersCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    viewers_count: u64,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    tags: Vec<Option<GqlGameTag>>,
}

#[derive(Deserialize)]
struct GqlCategoryStreamsResponse {
    #[serde(default)]
    data: Option<GqlCategoryStreamsData>,
}

#[derive(Deserialize)]
struct GqlCategoryStreamsData {
    #[serde(default)]
    game: Option<GqlGameWithStreams>,
}

#[derive(Deserialize)]
struct GqlGameWithStreams {
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(default)]
    streams: Option<GqlStreamsConnection>,
}

#[derive(Deserialize)]
struct GqlStreamsConnection {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    edges: Vec<GqlStreamEdge>,
}

#[derive(Deserialize)]
struct GqlStreamEdge {
    #[serde(default)]
    node: Option<GqlStreamNode>,
}

#[derive(Deserialize)]
struct GqlStreamNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(
        default,
        rename = "viewersCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    viewers_count: u64,
    #[serde(
        default,
        rename = "createdAt",
        deserialize_with = "crate::deserialize_null_default"
    )]
    created_at: String,
    #[serde(
        default,
        rename = "previewImageURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    preview_image_url: String,
    #[serde(default)]
    game: Option<GqlStreamGame>,
    #[serde(default)]
    broadcaster: Option<GqlBroadcasterNode>,
}

#[derive(Deserialize)]
struct GqlStreamGame {
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
}

#[derive(Deserialize)]
struct GqlTopStreamsResponse {
    #[serde(default)]
    data: Option<GqlTopStreamsData>,
}

#[derive(Deserialize)]
struct GqlTopStreamsData {
    #[serde(default)]
    streams: Option<GqlStreamsConnection>,
}

#[derive(Deserialize)]
struct GqlBroadcasterRoles {
    #[serde(
        default,
        rename = "isPartner",
        deserialize_with = "crate::deserialize_null_default"
    )]
    is_partner: bool,
}

#[derive(Deserialize)]
struct GqlBroadcasterNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    login: String,
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(
        default,
        rename = "profileImageURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    profile_image_url: String,
    #[serde(default)]
    roles: Option<GqlBroadcasterRoles>,
}

#[derive(Deserialize)]
struct GqlBatchUserResponse {
    #[serde(default)]
    data: Option<GqlBatchUserData>,
}

#[derive(Deserialize)]
struct GqlBatchUserData {
    #[serde(default)]
    user: Option<GqlBatchUserNode>,
}

#[derive(Deserialize)]
struct GqlBatchUserNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    login: String,
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(
        default,
        rename = "profileImageURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    profile_image_url: String,
    #[serde(default)]
    roles: Option<GqlBroadcasterRoles>,
    #[serde(default)]
    stream: Option<GqlUserStreamNode>,
}

#[derive(Deserialize)]
struct GqlUserStreamNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(
        default,
        rename = "viewersCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    viewers_count: u64,
    #[serde(
        default,
        rename = "createdAt",
        deserialize_with = "crate::deserialize_null_default"
    )]
    created_at: String,
    #[serde(
        default,
        rename = "previewImageURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    preview_image_url: String,
    #[serde(default)]
    game: Option<GqlStreamGame>,
}

fn map_stream_edges(edges: Vec<GqlStreamEdge>, fallback_game: &str) -> Vec<LiveChannel> {
    let mut channels = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.node else {
            continue;
        };
        let Some(broadcaster) = node.broadcaster else {
            continue;
        };
        if broadcaster.login.trim().is_empty() {
            continue;
        }
        let display_name = if !broadcaster.display_name.trim().is_empty() {
            broadcaster.display_name
        } else {
            broadcaster.login.clone()
        };
        let game_name = node
            .game
            .map(|g| g.display_name)
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| fallback_game.to_string());
        let is_partner = broadcaster.roles.map(|r| r.is_partner).unwrap_or(false);

        channels.push(LiveChannel {
            broadcaster_id: broadcaster.id,
            broadcaster_login: broadcaster.login,
            broadcaster_name: display_name,
            title: node.title,
            game_name,
            viewer_count: node.viewers_count,
            thumbnail_url: format_thumbnail_url(&node.preview_image_url, 640, 360),
            avatar_url: broadcaster.profile_image_url,
            started_at: node.created_at,
            is_mature: false,
            is_partner,
        });
    }
    channels
}

fn parse_top_streams_payload(body: &str) -> Result<Vec<LiveChannel>, CoreError> {
    let parsed: GqlTopStreamsResponse = serde_json::from_str(body)?;
    let edges = parsed
        .data
        .and_then(|d| d.streams)
        .map(|s| s.edges)
        .ok_or_else(|| CoreError::Decode("unexpected GQL streams payload".into()))?;
    Ok(map_stream_edges(edges, "Just Chatting"))
}

fn parse_batch_users_payload(body: &str) -> Result<Vec<LiveChannel>, CoreError> {
    let items: Vec<Option<GqlBatchUserResponse>> = serde_json::from_str(body)?;
    let mut channels = Vec::new();
    for item in items.into_iter().flatten() {
        let Some(user) = item.data.and_then(|d| d.user) else {
            continue;
        };
        let Some(stream) = user.stream else {
            continue;
        };
        if user.login.trim().is_empty() {
            continue;
        }
        let display_name = if !user.display_name.trim().is_empty() {
            user.display_name
        } else {
            user.login.clone()
        };
        let game_name = stream
            .game
            .map(|g| g.display_name)
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_default();
        let is_partner = user.roles.map(|r| r.is_partner).unwrap_or(false);

        channels.push(LiveChannel {
            broadcaster_id: user.id,
            broadcaster_login: user.login,
            broadcaster_name: display_name,
            title: stream.title,
            game_name,
            viewer_count: stream.viewers_count,
            thumbnail_url: format_thumbnail_url(&stream.preview_image_url, 640, 360),
            avatar_url: user.profile_image_url,
            started_at: stream.created_at,
            is_mature: false,
            is_partner,
        });
    }
    Ok(channels)
}

fn parse_top_categories_payload(body: &str) -> Result<Vec<CategoryInfo>, CoreError> {
    let parsed: GqlGamesResponse = serde_json::from_str(body)?;
    let edges = parsed
        .data
        .and_then(|d| d.games)
        .map(|g| g.edges)
        .ok_or_else(|| CoreError::Decode("unexpected GQL top categories payload".into()))?;

    let mut categories = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.node else {
            continue;
        };
        let canonical = if !node.name.trim().is_empty() {
            node.name.trim().to_string()
        } else {
            node.display_name.trim().to_string()
        };
        if canonical.is_empty() {
            continue;
        }
        let tags = node
            .tags
            .into_iter()
            .flatten()
            .map(|t| t.localized_name.trim().to_string())
            .filter(|t| !t.is_empty())
            .take(3)
            .collect();
        categories.push(CategoryInfo {
            id: node.id,
            name: canonical,
            box_art_url: format_thumbnail_url(&node.box_art_url, 285, 380),
            viewers_count: node.viewers_count,
            tags,
        });
    }
    Ok(categories)
}

fn parse_category_streams_payload(
    body: &str,
    fallback_category: &str,
) -> Result<Vec<LiveChannel>, CoreError> {
    let parsed: GqlCategoryStreamsResponse = serde_json::from_str(body)?;
    let Some(game) = parsed.data.and_then(|d| d.game) else {
        return Ok(Vec::new());
    };
    let category_display = if !game.display_name.trim().is_empty() {
        game.display_name
    } else {
        fallback_category.to_string()
    };
    let edges = game.streams.map(|s| s.edges).unwrap_or_default();
    Ok(map_stream_edges(edges, &category_display))
}

/// Fetches top live categories from public unauthenticated Twitch GQL (never sends user OAuth token).
pub async fn get_public_top_categories(
    http: &reqwest::Client,
    limit: u32,
) -> Result<Vec<CategoryInfo>, CoreError> {
    let first = limit.clamp(1, 50);
    let query = r#"
        query TopCategories($first: Int!) {
            games(first: $first) {
                edges {
                    node {
                        id
                        name
                        displayName
                        boxArtURL(width: 285, height: 380)
                        viewersCount
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": query,
            "variables": { "first": first }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_top_categories_payload(&body)
}

/// Fetches live streams for a specific category from public unauthenticated Twitch GQL,
/// optionally filtered by ISO language code (e.g. `"id"`, `"en"`, `"ja"`).
pub async fn get_public_live_streams_by_category(
    http: &reqwest::Client,
    category_name: &str,
    limit: u32,
    language: Option<&str>,
) -> Result<Vec<LiveChannel>, CoreError> {
    let trimmed = category_name.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }
    let first = limit.clamp(1, 50);
    let normalized_lang = normalize_gql_language(language);
    let payload = if let Some(lang) = normalized_lang {
        let query = r#"
            query CategoryStreamsByLang($name: String!, $first: Int!, $opts: GameStreamOptions) {
                game(name: $name) {
                    displayName
                    streams(first: $first, options: $opts) {
                        edges {
                            node {
                                title
                                viewersCount
                                createdAt
                                previewImageURL(width: 640, height: 360)
                                game { displayName }
                                broadcaster {
                                    id
                                    login
                                    displayName
                                    profileImageURL(width: 150)
                                    roles { isPartner }
                                }
                            }
                        }
                    }
                }
            }
        "#;
        json!({
            "query": query,
            "variables": {
                "name": trimmed,
                "first": first,
                "opts": { "broadcasterLanguages": [lang] }
            }
        })
    } else {
        let query = r#"
            query CategoryStreams($name: String!, $first: Int!) {
                game(name: $name) {
                    displayName
                    streams(first: $first) {
                        edges {
                            node {
                                title
                                viewersCount
                                createdAt
                                previewImageURL(width: 640, height: 360)
                                game { displayName }
                                broadcaster {
                                    id
                                    login
                                    displayName
                                    profileImageURL(width: 150)
                                    roles { isPartner }
                                }
                            }
                        }
                    }
                }
            }
        "#;
        json!({
            "query": query,
            "variables": { "name": trimmed, "first": first }
        })
    };

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&payload)
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_category_streams_payload(&body, trimmed)
}

/// Resolves which channels from `logins` are currently live using Twitch's public unauthenticated
/// GQL JSON-array batch endpoint (1 HTTP POST per chunk of up to 25 logins).
/// Returns an empty list without making any network request when `logins` is empty.
pub async fn get_public_live_streams_by_logins(
    http: &reqwest::Client,
    logins: &[String],
) -> Result<Vec<LiveChannel>, CoreError> {
    let mut seen = HashSet::new();
    let cleaned: Vec<String> = logins
        .iter()
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty() && seen.insert(s.clone()))
        .collect();

    if cleaned.is_empty() {
        return Ok(Vec::new());
    }

    let op_query = r#"
        query BatchUserLive($login: String!) {
            user(login: $login) {
                id
                login
                displayName
                profileImageURL(width: 150)
                roles { isPartner }
                stream {
                    title
                    viewersCount
                    createdAt
                    previewImageURL(width: 640, height: 360)
                    game { displayName }
                }
            }
        }
    "#;

    let mut all_live = Vec::new();
    let mut live_seen = HashSet::new();

    for chunk in cleaned.chunks(BATCH_USERS_CHUNK_SIZE) {
        let batch_ops: Vec<serde_json::Value> = chunk
            .iter()
            .map(|login| {
                json!({
                    "query": op_query,
                    "variables": { "login": login }
                })
            })
            .collect();

        let resp = http
            .post(GQL_URL)
            .header("Client-Id", TWITCH_WEB_CLIENT_ID)
            .json(&batch_ops)
            .send()
            .await?;

        let status = resp.status();
        let body = resp.text().await?;
        if !status.is_success() {
            return Err(CoreError::HttpStatus {
                status: status.as_u16(),
                message: body,
            });
        }

        let live_chunk = parse_batch_users_payload(&body)?;
        for ch in live_chunk {
            let key = ch.broadcaster_login.to_ascii_lowercase();
            if live_seen.insert(key) {
                all_live.push(ch);
            }
        }
    }

    all_live.sort_by(|a, b| {
        b.viewer_count
            .cmp(&a.viewer_count)
            .then_with(|| a.broadcaster_login.cmp(&b.broadcaster_login))
    });
    Ok(all_live)
}

// --- Public read-only Channel Profile, Videos, Clips, and Schedule (E1A) ---

#[derive(Deserialize)]
struct GqlChannelProfileResponse {
    #[serde(default)]
    data: Option<GqlChannelProfileData>,
}

#[derive(Deserialize)]
struct GqlChannelProfileData {
    #[serde(default)]
    user: Option<GqlChannelProfileUser>,
}

#[derive(Deserialize)]
struct GqlFollowersNode {
    #[serde(
        default,
        rename = "totalCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    total_count: u64,
}

#[derive(Deserialize)]
struct GqlDefaultPanelNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    description: String,
    #[serde(default, rename = "imageURL")]
    image_url: Option<String>,
    #[serde(default, rename = "linkURL")]
    link_url: Option<String>,
}

#[derive(Deserialize)]
struct GqlChannelProfileUser {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    login: String,
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    description: String,
    #[serde(
        default,
        rename = "profileImageURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    profile_image_url: String,
    #[serde(default, rename = "bannerImageURL")]
    banner_image_url: Option<String>,
    #[serde(default, rename = "primaryColorHex")]
    primary_color_hex: Option<String>,
    #[serde(default)]
    roles: Option<GqlBroadcasterRoles>,
    #[serde(default)]
    followers: Option<GqlFollowersNode>,
    #[serde(default)]
    stream: Option<GqlUserStreamNode>,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    panels: Vec<Option<GqlDefaultPanelNode>>,
}

#[derive(Deserialize)]
struct GqlChannelVideosResponse {
    #[serde(default)]
    data: Option<GqlChannelVideosData>,
}

#[derive(Deserialize)]
struct GqlChannelVideosData {
    #[serde(default)]
    user: Option<GqlChannelVideosUser>,
}

#[derive(Deserialize)]
struct GqlChannelVideosUser {
    #[serde(default)]
    videos: Option<GqlVideosConnection>,
}

#[derive(Deserialize)]
struct GqlVideosConnection {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    edges: Vec<GqlVideoEdge>,
}

#[derive(Deserialize)]
struct GqlVideoEdge {
    #[serde(default)]
    node: Option<GqlVideoNode>,
}

#[derive(Deserialize)]
struct GqlVideoNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(
        default,
        rename = "previewThumbnailURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    preview_thumbnail_url: String,
    #[serde(
        default,
        rename = "lengthSeconds",
        deserialize_with = "crate::deserialize_null_default"
    )]
    length_seconds: u64,
    #[serde(
        default,
        rename = "viewCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    view_count: u64,
    #[serde(
        default,
        rename = "createdAt",
        deserialize_with = "crate::deserialize_null_default"
    )]
    created_at: String,
    #[serde(default)]
    game: Option<GqlStreamGame>,
}

#[derive(Deserialize)]
struct GqlChannelClipsResponse {
    #[serde(default)]
    data: Option<GqlChannelClipsData>,
}

#[derive(Deserialize)]
struct GqlChannelClipsData {
    #[serde(default)]
    user: Option<GqlChannelClipsUser>,
}

#[derive(Deserialize)]
struct GqlChannelClipsUser {
    #[serde(default)]
    clips: Option<GqlClipsConnection>,
}

#[derive(Deserialize)]
struct GqlClipsConnection {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    edges: Vec<GqlClipEdge>,
}

#[derive(Deserialize)]
struct GqlClipEdge {
    #[serde(default)]
    node: Option<GqlClipNode>,
}

#[derive(Deserialize)]
struct GqlClipCurator {
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    login: String,
}

#[derive(Deserialize)]
struct GqlClipNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    slug: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(
        default,
        rename = "thumbnailURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    thumbnail_url: String,
    #[serde(
        default,
        rename = "durationSeconds",
        deserialize_with = "crate::deserialize_null_default"
    )]
    duration_seconds: u32,
    #[serde(
        default,
        rename = "viewCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    view_count: u64,
    #[serde(
        default,
        rename = "createdAt",
        deserialize_with = "crate::deserialize_null_default"
    )]
    created_at: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    url: String,
    #[serde(default)]
    game: Option<GqlStreamGame>,
    #[serde(default)]
    curator: Option<GqlClipCurator>,
}

#[derive(Deserialize)]
struct GqlChannelScheduleResponse {
    #[serde(default)]
    data: Option<GqlChannelScheduleData>,
}

#[derive(Deserialize)]
struct GqlChannelScheduleData {
    #[serde(default)]
    user: Option<GqlChannelScheduleUser>,
}

#[derive(Deserialize)]
struct GqlChannelScheduleUser {
    #[serde(default)]
    channel: Option<GqlChannelScheduleContainer>,
}

#[derive(Deserialize)]
struct GqlChannelScheduleContainer {
    #[serde(default)]
    schedule: Option<GqlScheduleNode>,
}

#[derive(Deserialize)]
struct GqlScheduleNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    segments: Vec<Option<GqlScheduleSegmentNode>>,
}

#[derive(Deserialize)]
struct GqlScheduleCategory {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    name: String,
}

#[derive(Deserialize)]
struct GqlScheduleSegmentNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(
        default,
        rename = "startAt",
        deserialize_with = "crate::deserialize_null_default"
    )]
    start_at: String,
    #[serde(default, rename = "endAt")]
    end_at: Option<String>,
    #[serde(
        default,
        rename = "isCancelled",
        deserialize_with = "crate::deserialize_null_default"
    )]
    is_cancelled: bool,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    categories: Vec<Option<GqlScheduleCategory>>,
}

fn non_empty_trimmed(opt: Option<String>) -> Option<String> {
    opt.map(|s| s.trim().to_string()).filter(|s| !s.is_empty())
}

fn parse_channel_profile_payload(body: &str, fallback_login: &str) -> Result<ChannelProfile, CoreError> {
    let parsed: GqlChannelProfileResponse = serde_json::from_str(body)?;
    let user = parsed
        .data
        .and_then(|d| d.user)
        .ok_or_else(|| CoreError::Decode(format!("channel '{fallback_login}' not found")))?;

    let login = if !user.login.trim().is_empty() {
        user.login.trim().to_ascii_lowercase()
    } else {
        fallback_login.trim().to_ascii_lowercase()
    };
    let display_name = if !user.display_name.trim().is_empty() {
        user.display_name.trim().to_string()
    } else {
        login.clone()
    };
    let is_partner = user.roles.map(|r| r.is_partner).unwrap_or(false);
    let follower_count = user.followers.map(|f| f.total_count).unwrap_or(0);
    let banner_url = non_empty_trimmed(user.banner_image_url);
    let primary_color_hex = non_empty_trimmed(user.primary_color_hex);

    let live_stream = user.stream.map(|s| {
        let game_name = s
            .game
            .map(|g| g.display_name)
            .filter(|g| !g.trim().is_empty())
            .unwrap_or_else(|| "Just Chatting".to_string());
        LiveChannel {
            broadcaster_id: user.id.clone(),
            broadcaster_login: login.clone(),
            broadcaster_name: display_name.clone(),
            title: s.title,
            game_name,
            viewer_count: s.viewers_count,
            thumbnail_url: format_thumbnail_url(&s.preview_image_url, 640, 360),
            avatar_url: user.profile_image_url.clone(),
            started_at: s.created_at,
            is_mature: false,
            is_partner,
        }
    });
    let is_live = live_stream.is_some();

    let mut panels = Vec::new();
    for panel in user.panels.into_iter().flatten() {
        let title = panel.title.trim().to_string();
        let description = panel.description.trim().to_string();
        let image_url = non_empty_trimmed(panel.image_url);
        let link_url = non_empty_trimmed(panel.link_url);
        if title.is_empty() && description.is_empty() && image_url.is_none() {
            continue;
        }
        panels.push(ChannelPanel {
            title,
            description,
            image_url,
            link_url,
        });
    }

    Ok(ChannelProfile {
        broadcaster_id: user.id,
        login,
        display_name,
        avatar_url: user.profile_image_url,
        banner_url,
        primary_color_hex,
        description: user.description.trim().to_string(),
        is_partner,
        follower_count,
        is_live,
        live_stream,
        panels,
    })
}

fn parse_channel_videos_payload(body: &str) -> Result<Vec<ChannelVideo>, CoreError> {
    let parsed: GqlChannelVideosResponse = serde_json::from_str(body)?;
    let edges = parsed
        .data
        .and_then(|d| d.user)
        .and_then(|u| u.videos)
        .map(|v| v.edges)
        .unwrap_or_default();

    let mut videos = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.node else {
            continue;
        };
        let id = node.id.trim().to_string();
        if id.is_empty() {
            continue;
        }
        let game_name = node
            .game
            .map(|g| g.display_name.trim().to_string())
            .filter(|g| !g.is_empty());
        let url = format!("https://www.twitch.tv/videos/{id}");
        videos.push(ChannelVideo {
            id,
            title: node.title.trim().to_string(),
            thumbnail_url: format_thumbnail_url(&node.preview_thumbnail_url, 640, 360),
            length_seconds: node.length_seconds,
            view_count: node.view_count,
            created_at: node.created_at,
            game_name,
            url,
        });
    }
    Ok(videos)
}

fn parse_channel_clips_payload(body: &str) -> Result<Vec<ChannelClip>, CoreError> {
    let parsed: GqlChannelClipsResponse = serde_json::from_str(body)?;
    let edges = parsed
        .data
        .and_then(|d| d.user)
        .and_then(|u| u.clips)
        .map(|c| c.edges)
        .unwrap_or_default();

    let mut clips = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.node else {
            continue;
        };
        let slug = node.slug.trim().to_string();
        if slug.is_empty() {
            continue;
        }
        let game_name = node
            .game
            .map(|g| g.display_name.trim().to_string())
            .filter(|g| !g.is_empty());
        let curator_name = node.curator.and_then(|c| {
            let d = c.display_name.trim();
            if !d.is_empty() {
                Some(d.to_string())
            } else {
                let l = c.login.trim();
                if !l.is_empty() {
                    Some(l.to_string())
                } else {
                    None
                }
            }
        });
        let url = if !node.url.trim().is_empty() {
            node.url.trim().to_string()
        } else {
            format!("https://clips.twitch.tv/{slug}")
        };
        clips.push(ChannelClip {
            slug,
            title: node.title.trim().to_string(),
            thumbnail_url: node.thumbnail_url,
            duration_seconds: node.duration_seconds,
            view_count: node.view_count,
            created_at: node.created_at,
            game_name,
            curator_name,
            url,
        });
    }
    Ok(clips)
}

fn parse_channel_schedule_payload(
    body: &str,
    limit: usize,
) -> Result<Vec<ChannelScheduleSegment>, CoreError> {
    let parsed: GqlChannelScheduleResponse = serde_json::from_str(body)?;
    let raw_segments = parsed
        .data
        .and_then(|d| d.user)
        .and_then(|u| u.channel)
        .and_then(|c| c.schedule)
        .map(|s| s.segments)
        .unwrap_or_default();

    let mut segments = Vec::with_capacity(raw_segments.len().min(limit));
    for seg in raw_segments.into_iter().flatten() {
        if segments.len() >= limit {
            break;
        }
        if seg.start_at.trim().is_empty() {
            continue;
        }
        let category_name = seg
            .categories
            .into_iter()
            .flatten()
            .map(|c| c.name.trim().to_string())
            .find(|name| !name.is_empty());
        let id = if !seg.id.trim().is_empty() {
            seg.id.trim().to_string()
        } else {
            seg.start_at.trim().to_string()
        };
        segments.push(ChannelScheduleSegment {
            id,
            title: seg.title.trim().to_string(),
            start_time: seg.start_at.trim().to_string(),
            end_time: non_empty_trimmed(seg.end_at),
            category_name,
            is_cancelled: seg.is_cancelled,
        });
    }
    Ok(segments)
}

#[derive(Deserialize)]
struct GqlAutocompleteResponse {
    #[serde(default)]
    data: Option<GqlAutocompleteData>,
}

#[derive(Deserialize)]
struct GqlAutocompleteData {
    #[serde(default, rename = "searchSuggestions")]
    search_suggestions: Option<GqlSearchSuggestionsConn>,
    #[serde(default, rename = "searchUsers")]
    search_users: Option<GqlAutocompleteUsersConn>,
    #[serde(default, rename = "searchCategories")]
    search_categories: Option<GqlAutocompleteCategoriesConn>,
}

#[derive(Deserialize)]
struct GqlSearchSuggestionsConn {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    edges: Vec<GqlSearchSuggestionEdge>,
}

#[derive(Deserialize)]
struct GqlSearchSuggestionEdge {
    #[serde(default)]
    node: Option<GqlSearchSuggestionNode>,
}

#[derive(Deserialize)]
struct GqlSearchSuggestionNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    text: String,
    #[serde(default)]
    content: Option<GqlSearchSuggestionContent>,
}

#[derive(Deserialize)]
struct GqlSearchSuggestionContent {
    #[serde(
        default,
        rename = "__typename",
        deserialize_with = "crate::deserialize_null_default"
    )]
    typename: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    login: String,
    #[serde(
        default,
        rename = "isLive",
        deserialize_with = "crate::deserialize_null_default"
    )]
    is_live: bool,
    #[serde(
        default,
        rename = "isVerified",
        deserialize_with = "crate::deserialize_null_default"
    )]
    is_verified: bool,
    #[serde(
        default,
        rename = "profileImageURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    profile_image_url: String,
    #[serde(
        default,
        rename = "boxArtURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    box_art_url: String,
    #[serde(default)]
    user: Option<GqlAutocompleteUserNode>,
    #[serde(default)]
    game: Option<GqlAutocompleteCategoryNode>,
}

#[derive(Deserialize)]
struct GqlAutocompleteUsersConn {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    edges: Vec<GqlAutocompleteUserEdge>,
}

#[derive(Deserialize)]
struct GqlAutocompleteUserEdge {
    #[serde(default)]
    node: Option<GqlAutocompleteUserNode>,
}

#[derive(Deserialize)]
struct GqlAutocompleteUserNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    login: String,
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(
        default,
        rename = "profileImageURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    profile_image_url: String,
    #[serde(default)]
    roles: Option<GqlBroadcasterRoles>,
    #[serde(default)]
    followers: Option<GqlFollowersNode>,
    #[serde(default)]
    stream: Option<GqlAutocompleteStreamNode>,
}

#[derive(Deserialize)]
struct GqlAutocompleteStreamNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    title: String,
    #[serde(
        default,
        rename = "viewersCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    viewers_count: u64,
    #[serde(default)]
    game: Option<GqlStreamGame>,
}

#[derive(Deserialize)]
struct GqlAutocompleteCategoriesConn {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    edges: Vec<GqlAutocompleteCategoryEdge>,
}

#[derive(Deserialize)]
struct GqlAutocompleteCategoryEdge {
    #[serde(default)]
    node: Option<GqlAutocompleteCategoryNode>,
}

#[derive(Deserialize)]
struct GqlAutocompleteCategoryNode {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    name: String,
    #[serde(
        default,
        rename = "displayName",
        deserialize_with = "crate::deserialize_null_default"
    )]
    display_name: String,
    #[serde(
        default,
        rename = "boxArtURL",
        deserialize_with = "crate::deserialize_null_default"
    )]
    box_art_url: String,
    #[serde(
        default,
        rename = "viewersCount",
        deserialize_with = "crate::deserialize_null_default"
    )]
    viewers_count: u64,
}

fn map_user_to_suggestion(
    user: &GqlAutocompleteUserNode,
    fallback_image: &str,
    fallback_verified: bool,
    force_live: bool,
) -> Option<SearchSuggestionItem> {
    let login = user.login.trim().to_ascii_lowercase();
    if login.is_empty() {
        return None;
    }
    let display_name = if !user.display_name.trim().is_empty() {
        user.display_name.trim().to_string()
    } else {
        login.clone()
    };
    let image_url = if !user.profile_image_url.trim().is_empty() {
        user.profile_image_url.trim().to_string()
    } else {
        fallback_image.trim().to_string()
    };
    let is_partner = user
        .roles
        .as_ref()
        .map(|r| r.is_partner)
        .unwrap_or(fallback_verified)
        || fallback_verified;
    let follower_count = user.followers.as_ref().map(|f| f.total_count);
    let is_live = force_live || user.stream.is_some();

    if is_live {
        let game_name = user
            .stream
            .as_ref()
            .and_then(|s| s.game.as_ref())
            .map(|g| g.display_name.trim().to_string())
            .filter(|g| !g.is_empty());
        let stream_title = user
            .stream
            .as_ref()
            .map(|s| s.title.trim().to_string())
            .filter(|t| !t.is_empty());
        let viewer_count = user.stream.as_ref().map(|s| s.viewers_count);
        Some(SearchSuggestionItem {
            kind: SearchSuggestionKind::LiveChannel,
            id: login.clone(),
            title: display_name,
            login: Some(login),
            subtitle: game_name,
            stream_title,
            image_url,
            is_partner,
            viewer_count,
            follower_count,
        })
    } else {
        Some(SearchSuggestionItem {
            kind: SearchSuggestionKind::OfflineChannel,
            id: login.clone(),
            title: display_name,
            login: Some(login),
            subtitle: None,
            stream_title: None,
            image_url,
            is_partner,
            viewer_count: None,
            follower_count,
        })
    }
}

fn map_category_to_suggestion(
    cat: &GqlAutocompleteCategoryNode,
    fallback_id: &str,
    fallback_name: &str,
    fallback_box_art: &str,
) -> Option<SearchSuggestionItem> {
    let title = if !cat.display_name.trim().is_empty() {
        cat.display_name.trim().to_string()
    } else if !cat.name.trim().is_empty() {
        cat.name.trim().to_string()
    } else {
        fallback_name.trim().to_string()
    };
    if title.is_empty() {
        return None;
    }
    let id = if !cat.id.trim().is_empty() {
        cat.id.trim().to_string()
    } else if !fallback_id.trim().is_empty() {
        fallback_id.trim().to_string()
    } else {
        title.to_ascii_lowercase()
    };
    let raw_art = if !cat.box_art_url.trim().is_empty() {
        cat.box_art_url.trim()
    } else {
        fallback_box_art.trim()
    };
    Some(SearchSuggestionItem {
        kind: SearchSuggestionKind::Category,
        id,
        title,
        login: None,
        subtitle: None,
        stream_title: None,
        image_url: format_thumbnail_url(raw_art, 144, 192),
        is_partner: false,
        viewer_count: Some(cat.viewers_count),
        follower_count: None,
    })
}

fn parse_search_suggestions_payload(
    body: &str,
    query: &str,
    limit: usize,
) -> Result<SearchSuggestions, CoreError> {
    let parsed: GqlAutocompleteResponse = serde_json::from_str(body)?;
    let Some(data) = parsed.data else {
        return Ok(SearchSuggestions::default());
    };

    let mut users_by_login: std::collections::HashMap<String, GqlAutocompleteUserNode> =
        std::collections::HashMap::new();
    let mut ordered_users: Vec<GqlAutocompleteUserNode> = Vec::new();
    if let Some(users_conn) = data.search_users {
        for edge in users_conn.edges {
            if let Some(node) = edge.node {
                let key = node.login.trim().to_ascii_lowercase();
                if !key.is_empty() && !users_by_login.contains_key(&key) {
                    users_by_login.insert(
                        key,
                        GqlAutocompleteUserNode {
                            id: node.id.clone(),
                            login: node.login.clone(),
                            display_name: node.display_name.clone(),
                            profile_image_url: node.profile_image_url.clone(),
                            roles: node.roles.as_ref().map(|r| GqlBroadcasterRoles {
                                is_partner: r.is_partner,
                            }),
                            followers: node.followers.as_ref().map(|f| GqlFollowersNode {
                                total_count: f.total_count,
                            }),
                            stream: node.stream.as_ref().map(|s| GqlAutocompleteStreamNode {
                                title: s.title.clone(),
                                viewers_count: s.viewers_count,
                                game: s.game.as_ref().map(|g| GqlStreamGame {
                                    display_name: g.display_name.clone(),
                                }),
                            }),
                        },
                    );
                    ordered_users.push(node);
                }
            }
        }
    }

    let ordered_cats: Vec<GqlAutocompleteCategoryNode> = data
        .search_categories
        .map(|c| c.edges.into_iter().filter_map(|e| e.node).collect())
        .unwrap_or_default();

    let mut text_suggestions: Vec<String> = Vec::new();
    let mut seen_texts: std::collections::HashSet<String> = std::collections::HashSet::new();
    seen_texts.insert(query.trim().to_ascii_lowercase());

    let mut items: Vec<SearchSuggestionItem> = Vec::with_capacity(limit);
    let mut seen_channels: std::collections::HashSet<String> = std::collections::HashSet::new();
    let mut seen_categories: std::collections::HashSet<String> = std::collections::HashSet::new();

    if let Some(sugg_conn) = data.search_suggestions {
        for edge in sugg_conn.edges {
            let Some(node) = edge.node else {
                continue;
            };
            let text_clean = node.text.trim().to_string();
            match node.content {
                Some(content) if content.typename == "SearchSuggestionChannel" => {
                    if items.len() >= limit {
                        continue;
                    }
                    let login = content
                        .user
                        .as_ref()
                        .map(|u| u.login.trim().to_ascii_lowercase())
                        .filter(|l| !l.is_empty())
                        .unwrap_or_else(|| content.login.trim().to_ascii_lowercase());
                    if login.is_empty() || !seen_channels.insert(login.clone()) {
                        continue;
                    }
                    let item = if let Some(ref u) = content.user {
                        map_user_to_suggestion(
                            u,
                            &content.profile_image_url,
                            content.is_verified,
                            content.is_live,
                        )
                    } else if let Some(u) = users_by_login.get(&login) {
                        map_user_to_suggestion(
                            u,
                            &content.profile_image_url,
                            content.is_verified,
                            content.is_live,
                        )
                    } else {
                        let title = if !text_clean.is_empty() {
                            text_clean
                        } else {
                            login.clone()
                        };
                        Some(SearchSuggestionItem {
                            kind: if content.is_live {
                                SearchSuggestionKind::LiveChannel
                            } else {
                                SearchSuggestionKind::OfflineChannel
                            },
                            id: login.clone(),
                            title,
                            login: Some(login),
                            subtitle: None,
                            stream_title: None,
                            image_url: content.profile_image_url,
                            is_partner: content.is_verified,
                            viewer_count: None,
                            follower_count: None,
                        })
                    };
                    if let Some(it) = item {
                        items.push(it);
                    }
                }
                Some(content) if content.typename == "SearchSuggestionCategory" => {
                    if items.len() >= limit {
                        continue;
                    }
                    let item = if let Some(ref g) = content.game {
                        map_category_to_suggestion(g, &content.id, &text_clean, &content.box_art_url)
                    } else if !text_clean.is_empty() {
                        Some(SearchSuggestionItem {
                            kind: SearchSuggestionKind::Category,
                            id: if !content.id.trim().is_empty() {
                                content.id.trim().to_string()
                            } else {
                                text_clean.to_ascii_lowercase()
                            },
                            title: text_clean,
                            login: None,
                            subtitle: None,
                            stream_title: None,
                            image_url: format_thumbnail_url(&content.box_art_url, 144, 192),
                            is_partner: false,
                            viewer_count: None,
                            follower_count: None,
                        })
                    } else {
                        None
                    };
                    if let Some(it) = item {
                        let key = it.title.to_ascii_lowercase();
                        if seen_categories.insert(key) {
                            items.push(it);
                        }
                    }
                }
                _ => {
                    if text_clean.is_empty() {
                        continue;
                    }
                    let lower = text_clean.to_ascii_lowercase();
                    // Enrich text suggestion when it matches a real channel from searchUsers
                    if let Some(u) = users_by_login.get(&lower)
                        && items.len() < limit
                        && seen_channels.insert(lower.clone())
                        && let Some(it) = map_user_to_suggestion(u, "", false, false)
                    {
                        items.push(it);
                    }
                    if text_suggestions.len() < 2 && seen_texts.insert(lower) {
                        text_suggestions.push(text_clean);
                    }
                }
            }
        }
    }

    // Merge remaining live channels, categories, and offline channels up to `limit`
    // (also serves 1-character queries like "h" where Twitch `searchSuggestions` returns empty).
    for user in &ordered_users {
        if items.len() >= limit {
            break;
        }
        if user.stream.is_none() {
            continue;
        }
        let login = user.login.trim().to_ascii_lowercase();
        if !login.is_empty()
            && seen_channels.insert(login)
            && let Some(it) = map_user_to_suggestion(user, "", false, false)
        {
            items.push(it);
        }
    }

    for cat in &ordered_cats {
        if items.len() >= limit {
            break;
        }
        if let Some(it) = map_category_to_suggestion(cat, "", "", "") {
            let key = it.title.to_ascii_lowercase();
            if seen_categories.insert(key) {
                items.push(it);
            }
        }
    }

    for user in &ordered_users {
        if items.len() >= limit {
            break;
        }
        let login = user.login.trim().to_ascii_lowercase();
        if !login.is_empty()
            && seen_channels.insert(login)
            && let Some(it) = map_user_to_suggestion(user, "", false, false)
        {
            items.push(it);
        }
    }

    Ok(SearchSuggestions {
        text_suggestions,
        items,
    })
}

/// Fetches public autocomplete search suggestions (text suggestions + live channels,
/// categories, and offline channels) via unauthenticated Twitch GQL.
pub async fn get_search_suggestions(
    http: &reqwest::Client,
    query: &str,
    limit: u32,
) -> Result<SearchSuggestions, CoreError> {
    let cleaned = query.trim();
    if cleaned.is_empty() {
        return Ok(SearchSuggestions::default());
    }
    let max_items = limit.clamp(1, 20) as usize;

    let fallback_gql = r#"
        query SearchAutocompleteFallback($q: String!) {
            searchUsers(userQuery: $q, first: 8) {
                edges {
                    node {
                        id
                        login
                        displayName
                        profileImageURL(width: 150)
                        roles { isPartner }
                        followers { totalCount }
                        stream {
                            title
                            viewersCount
                            game { displayName }
                        }
                    }
                }
            }
            searchCategories(query: $q, first: 4) {
                edges {
                    node {
                        id
                        name
                        displayName
                        boxArtURL
                        viewersCount
                    }
                }
            }
        }
    "#;

    // Twitch `searchSuggestions` returns empty data for 1-character queries (e.g. "h"),
    // whereas `searchUsers` + `searchCategories` return rich results immediately.
    if cleaned.chars().count() < 2 {
        let resp = http
            .post(GQL_URL)
            .header("Client-Id", TWITCH_WEB_CLIENT_ID)
            .json(&json!({
                "query": fallback_gql,
                "variables": { "q": cleaned }
            }))
            .send()
            .await?;
        let status = resp.status();
        let body = resp.text().await?;
        if !status.is_success() {
            return Err(CoreError::HttpStatus {
                status: status.as_u16(),
                message: body,
            });
        }
        return parse_search_suggestions_payload(&body, cleaned, max_items);
    }

    let combined_gql = r#"
        query SearchAutocomplete($q: String!) {
            searchSuggestions(queryFragment: $q) {
                edges {
                    node {
                        id
                        text
                        content {
                            __typename
                            ... on SearchSuggestionChannel {
                                id
                                login
                                isLive
                                isVerified
                                profileImageURL(width: 150)
                                user {
                                    id
                                    login
                                    displayName
                                    roles { isPartner }
                                    followers { totalCount }
                                    stream {
                                        title
                                        viewersCount
                                        game { displayName }
                                    }
                                }
                            }
                            ... on SearchSuggestionCategory {
                                id
                                boxArtURL
                                game {
                                    id
                                    name
                                    displayName
                                    viewersCount
                                }
                            }
                        }
                    }
                }
            }
            searchUsers(userQuery: $q, first: 6) {
                edges {
                    node {
                        id
                        login
                        displayName
                        profileImageURL(width: 150)
                        roles { isPartner }
                        followers { totalCount }
                        stream {
                            title
                            viewersCount
                            game { displayName }
                        }
                    }
                }
            }
            searchCategories(query: $q, first: 4) {
                edges {
                    node {
                        id
                        name
                        displayName
                        boxArtURL
                        viewersCount
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": combined_gql,
            "variables": { "q": cleaned }
        }))
        .send()
        .await?;
    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    let parsed = parse_search_suggestions_payload(&body, cleaned, max_items)?;
    if !parsed.items.is_empty() || !parsed.text_suggestions.is_empty() {
        return Ok(parsed);
    }

    // Graceful fallback if `searchSuggestions` returned an empty envelope for a 2+ char edge case.
    let fb_resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": fallback_gql,
            "variables": { "q": cleaned }
        }))
        .send()
        .await?;
    let fb_status = fb_resp.status();
    let fb_body = fb_resp.text().await?;
    if !fb_status.is_success() {
        return Err(CoreError::HttpStatus {
            status: fb_status.as_u16(),
            message: fb_body,
        });
    }
    parse_search_suggestions_payload(&fb_body, cleaned, max_items)
}

pub async fn get_channel_profile(
    http: &reqwest::Client,
    login: &str,
) -> Result<ChannelProfile, CoreError> {
    let cleaned = login.trim().to_ascii_lowercase();
    if cleaned.is_empty() {
        return Err(CoreError::InvalidInput("channel login is required".into()));
    }

    let gql = r#"
        query ChannelProfile($login: String!) {
            user(login: $login) {
                id
                login
                displayName
                description
                profileImageURL(width: 300)
                bannerImageURL
                primaryColorHex
                roles { isPartner }
                followers { totalCount }
                stream {
                    title
                    viewersCount
                    createdAt
                    previewImageURL(width: 640, height: 360)
                    game { displayName }
                }
                panels {
                    ... on DefaultPanel {
                        title
                        description
                        imageURL
                        linkURL
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "login": cleaned }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_channel_profile_payload(&body, &cleaned)
}

pub async fn get_channel_videos(
    http: &reqwest::Client,
    login: &str,
    limit: u32,
) -> Result<Vec<ChannelVideo>, CoreError> {
    let cleaned = login.trim().to_ascii_lowercase();
    if cleaned.is_empty() {
        return Ok(Vec::new());
    }
    let first = limit.clamp(1, 30);

    let gql = r#"
        query ChannelVideos($login: String!, $first: Int!) {
            user(login: $login) {
                videos(first: $first, type: ARCHIVE, sort: TIME) {
                    edges {
                        node {
                            id
                            title
                            previewThumbnailURL(width: 640, height: 360)
                            lengthSeconds
                            viewCount
                            createdAt
                            game { displayName }
                        }
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "login": cleaned, "first": first }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_channel_videos_payload(&body)
}

pub async fn get_channel_clips(
    http: &reqwest::Client,
    login: &str,
    limit: u32,
) -> Result<Vec<ChannelClip>, CoreError> {
    get_channel_clips_by_period(http, login, ClipPeriod::LastMonth, limit).await
}

pub async fn get_channel_clips_by_period(
    http: &reqwest::Client,
    login: &str,
    period: ClipPeriod,
    limit: u32,
) -> Result<Vec<ChannelClip>, CoreError> {
    let cleaned = login.trim().to_ascii_lowercase();
    if cleaned.is_empty() {
        return Ok(Vec::new());
    }
    let first = limit.clamp(1, 30);
    let period_enum = period.as_gql_enum();

    let gql = format!(
        r#"
        query ChannelClips($login: String!, $first: Int!) {{
            user(login: $login) {{
                clips(first: $first, criteria: {{ period: {period_enum} }}) {{
                    edges {{
                        node {{
                            slug
                            title
                            thumbnailURL
                            durationSeconds
                            viewCount
                            createdAt
                            url
                            game {{ displayName }}
                            curator {{ displayName login }}
                        }}
                    }}
                }}
            }}
        }}
    "#
    );

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "login": cleaned, "first": first }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_channel_clips_payload(&body)
}

pub async fn get_channel_schedule(
    http: &reqwest::Client,
    login: &str,
    limit: u32,
) -> Result<Vec<ChannelScheduleSegment>, CoreError> {
    let cleaned = login.trim().to_ascii_lowercase();
    if cleaned.is_empty() {
        return Ok(Vec::new());
    }
    let max_items = limit.clamp(1, 30) as usize;

    let gql = r#"
        query ChannelSchedule($login: String!) {
            user(login: $login) {
                channel {
                    schedule {
                        segments {
                            id
                            title
                            startAt
                            endAt
                            isCancelled
                            categories { name }
                        }
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "login": cleaned }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_channel_schedule_payload(&body, max_items)
}

// --- Phase E3: Filtered directory streams & full Category Detail (public GQL) ---

#[derive(Deserialize)]
struct GqlFilteredStreamsResponse {
    data: Option<GqlFilteredStreamsData>,
}

#[derive(Deserialize)]
struct GqlFilteredStreamsData {
    streams: Option<GqlFilteredStreamConnection>,
    game: Option<GqlFilteredGameStreamsNode>,
}

#[derive(Deserialize)]
struct GqlFilteredGameStreamsNode {
    #[serde(rename = "displayName", default, deserialize_with = "deserialize_null_default")]
    display_name: String,
    streams: Option<GqlFilteredStreamConnection>,
}

#[derive(Deserialize)]
struct GqlFilteredStreamConnection {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    edges: Vec<GqlFilteredStreamEdge>,
}

#[derive(Deserialize)]
struct GqlFilteredStreamEdge {
    node: Option<GqlFilteredStreamNode>,
}

#[derive(Deserialize)]
struct GqlFilteredStreamNode {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    title: String,
    #[serde(rename = "viewersCount", default, deserialize_with = "deserialize_null_default")]
    viewers_count: u64,
    #[serde(rename = "createdAt", default, deserialize_with = "deserialize_null_default")]
    created_at: String,
    #[serde(rename = "previewImageURL", default, deserialize_with = "deserialize_null_default")]
    preview_image_url: String,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    language: String,
    game: Option<GqlStreamGame>,
    broadcaster: Option<GqlFilteredBroadcaster>,
}

#[derive(Deserialize)]
struct GqlFilteredBroadcaster {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    login: String,
    #[serde(rename = "displayName", default, deserialize_with = "deserialize_null_default")]
    display_name: String,
    #[serde(rename = "profileImageURL", default, deserialize_with = "deserialize_null_default")]
    profile_image_url: String,
    roles: Option<GqlBroadcasterRoles>,
}

#[derive(Deserialize)]
struct GqlCategoryDetailResponse {
    data: Option<GqlCategoryDetailData>,
}

#[derive(Deserialize)]
struct GqlCategoryDetailData {
    game: Option<GqlCategoryDetailNode>,
}

#[derive(Deserialize)]
struct GqlCategoryDetailNode {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    slug: String,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    name: String,
    #[serde(rename = "displayName", default, deserialize_with = "deserialize_null_default")]
    display_name: String,
    #[serde(rename = "boxArtURL", default, deserialize_with = "deserialize_null_default")]
    box_art_url: String,
    #[serde(rename = "viewersCount", default, deserialize_with = "deserialize_null_default")]
    viewers_count: u64,
    #[serde(rename = "followersCount")]
    followers_count: Option<u64>,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    tags: Vec<GqlCategoryTagNode>,
}

#[derive(Deserialize)]
struct GqlCategoryTagNode {
    #[serde(rename = "localizedName", default, deserialize_with = "deserialize_null_default")]
    localized_name: String,
}

#[derive(Deserialize)]
struct GqlCategoryVideosResponse {
    data: Option<GqlCategoryVideosData>,
}

#[derive(Deserialize)]
struct GqlCategoryVideosData {
    game: Option<GqlCategoryVideosGame>,
}

#[derive(Deserialize)]
struct GqlCategoryVideosGame {
    #[serde(rename = "displayName", default, deserialize_with = "deserialize_null_default")]
    display_name: String,
    videos: Option<GqlCategoryVideosConn>,
}

#[derive(Deserialize)]
struct GqlCategoryVideosConn {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    edges: Vec<GqlCategoryVideoEdge>,
}

#[derive(Deserialize)]
struct GqlCategoryVideoEdge {
    node: Option<GqlCategoryVideoNode>,
}

#[derive(Deserialize)]
struct GqlCategoryVideoNode {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    id: String,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    title: String,
    #[serde(rename = "previewThumbnailURL", default, deserialize_with = "deserialize_null_default")]
    preview_thumbnail_url: String,
    #[serde(rename = "lengthSeconds", default, deserialize_with = "deserialize_null_default")]
    length_seconds: u64,
    #[serde(rename = "viewCount", default, deserialize_with = "deserialize_null_default")]
    view_count: u64,
    #[serde(rename = "createdAt", default, deserialize_with = "deserialize_null_default")]
    created_at: String,
    game: Option<GqlStreamGame>,
    owner: Option<GqlCategoryMediaOwner>,
}

#[derive(Deserialize)]
struct GqlCategoryMediaOwner {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    login: String,
    #[serde(rename = "displayName", default, deserialize_with = "deserialize_null_default")]
    display_name: String,
    #[serde(rename = "profileImageURL", default, deserialize_with = "deserialize_null_default")]
    profile_image_url: String,
    roles: Option<GqlBroadcasterRoles>,
}

#[derive(Deserialize)]
struct GqlCategoryClipsResponse {
    data: Option<GqlCategoryClipsData>,
}

#[derive(Deserialize)]
struct GqlCategoryClipsData {
    game: Option<GqlCategoryClipsGame>,
}

#[derive(Deserialize)]
struct GqlCategoryClipsGame {
    #[serde(rename = "displayName", default, deserialize_with = "deserialize_null_default")]
    display_name: String,
    clips: Option<GqlCategoryClipsConn>,
}

#[derive(Deserialize)]
struct GqlCategoryClipsConn {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    edges: Vec<GqlCategoryClipEdge>,
}

#[derive(Deserialize)]
struct GqlCategoryClipEdge {
    node: Option<GqlCategoryClipNode>,
}

#[derive(Deserialize)]
struct GqlCategoryClipNode {
    #[serde(default, deserialize_with = "deserialize_null_default")]
    slug: String,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    title: String,
    #[serde(rename = "thumbnailURL", default, deserialize_with = "deserialize_null_default")]
    thumbnail_url: String,
    #[serde(rename = "durationSeconds", default, deserialize_with = "deserialize_null_default")]
    duration_seconds: u32,
    #[serde(rename = "viewCount", default, deserialize_with = "deserialize_null_default")]
    view_count: u64,
    #[serde(rename = "createdAt", default, deserialize_with = "deserialize_null_default")]
    created_at: String,
    #[serde(default, deserialize_with = "deserialize_null_default")]
    url: String,
    game: Option<GqlStreamGame>,
    curator: Option<GqlClipCurator>,
    broadcaster: Option<GqlCategoryMediaOwner>,
}

pub(crate) fn normalize_gql_languages(languages: &[String]) -> Vec<String> {
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for raw in languages {
        let code = raw.trim().to_ascii_uppercase();
        if (2..=3).contains(&code.len())
            && code.chars().all(|c| c.is_ascii_alphabetic())
            && seen.insert(code.clone())
        {
            out.push(code);
        }
    }
    out
}

pub(crate) fn normalize_gql_freeform_tag(tag: Option<&str>) -> Option<String> {
    let raw = tag?.trim();
    let stripped = raw.trim_start_matches('#').trim();
    if stripped.is_empty() {
        return None;
    }
    let collapsed: String = stripped.split_whitespace().collect::<Vec<_>>().join(" ");
    let clipped: String = collapsed.chars().take(25).collect();
    if clipped.is_empty() {
        None
    } else {
        Some(clipped)
    }
}

pub(crate) fn build_directory_stream_options(
    sort: StreamSortOrder,
    languages: &[String],
    tag: Option<&str>,
) -> serde_json::Value {
    let mut obj = serde_json::Map::new();
    obj.insert(
        "sort".to_string(),
        serde_json::Value::String(sort.as_gql_enum().to_string()),
    );
    let langs = normalize_gql_languages(languages);
    if !langs.is_empty() {
        obj.insert("broadcasterLanguages".to_string(), json!(langs));
    }
    if let Some(clean_tag) = normalize_gql_freeform_tag(tag) {
        obj.insert("freeformTags".to_string(), json!([clean_tag]));
    }
    serde_json::Value::Object(obj)
}

fn map_filtered_stream_edges(
    edges: Vec<GqlFilteredStreamEdge>,
    fallback_game: &str,
) -> Vec<DirectoryStreamItem> {
    let mut out = Vec::new();
    for edge in edges {
        let Some(node) = edge.node else {
            continue;
        };
        let Some(b) = node.broadcaster else {
            continue;
        };
        let login = b.login.trim().to_ascii_lowercase();
        if login.is_empty() {
            continue;
        }
        let display_name = if b.display_name.trim().is_empty() {
            login.clone()
        } else {
            b.display_name.trim().to_string()
        };
        let game_name = node
            .game
            .map(|g| g.display_name.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| fallback_game.to_string());
        let lang = {
            let clean = node.language.trim().to_ascii_uppercase();
            if clean.is_empty() {
                None
            } else {
                Some(clean)
            }
        };
        out.push(DirectoryStreamItem {
            broadcaster_id: b.id,
            broadcaster_login: login,
            broadcaster_name: display_name,
            title: node.title,
            game_name,
            viewer_count: node.viewers_count,
            thumbnail_url: format_thumbnail_url(&node.preview_image_url, 640, 360),
            avatar_url: b.profile_image_url,
            started_at: node.created_at,
            is_mature: false,
            is_partner: b.roles.map(|r| r.is_partner).unwrap_or(false),
            language: lang,
        });
    }
    out
}

fn parse_filtered_top_streams_payload(body: &str) -> Result<Vec<DirectoryStreamItem>, CoreError> {
    let parsed: GqlFilteredStreamsResponse = serde_json::from_str(body)?;
    let edges = parsed
        .data
        .and_then(|d| d.streams)
        .map(|s| s.edges)
        .unwrap_or_default();
    Ok(map_filtered_stream_edges(edges, ""))
}

fn parse_filtered_category_streams_payload(
    body: &str,
    fallback_category: &str,
) -> Result<Vec<DirectoryStreamItem>, CoreError> {
    let parsed: GqlFilteredStreamsResponse = serde_json::from_str(body)?;
    let Some(game) = parsed.data.and_then(|d| d.game) else {
        return Ok(Vec::new());
    };
    let display = if !game.display_name.trim().is_empty() {
        game.display_name.trim().to_string()
    } else {
        fallback_category.trim().to_string()
    };
    let edges = game.streams.map(|s| s.edges).unwrap_or_default();
    Ok(map_filtered_stream_edges(edges, &display))
}

fn parse_category_detail_payload(
    body: &str,
    fallback_name: &str,
) -> Result<CategoryDetail, CoreError> {
    let parsed: GqlCategoryDetailResponse = serde_json::from_str(body)?;
    let Some(game) = parsed.data.and_then(|d| d.game) else {
        return Err(CoreError::StreamUnavailable(format!(
            "Category '{fallback_name}' was not found"
        )));
    };
    let name = if !game.name.trim().is_empty() {
        game.name.trim().to_string()
    } else {
        fallback_name.trim().to_string()
    };
    let display_name = if !game.display_name.trim().is_empty() {
        game.display_name.trim().to_string()
    } else {
        name.clone()
    };
    let mut tags = Vec::new();
    let mut seen_tags = std::collections::HashSet::new();
    for t in game.tags {
        let clean = t.localized_name.trim().to_string();
        if !clean.is_empty() && seen_tags.insert(clean.to_ascii_lowercase()) {
            tags.push(clean);
            if tags.len() >= 8 {
                break;
            }
        }
    }
    Ok(CategoryDetail {
        id: game.id,
        slug: game.slug,
        name,
        display_name,
        box_art_url: format_thumbnail_url(&game.box_art_url, 285, 380),
        viewer_count: game.viewers_count,
        follower_count: game.followers_count,
        tags,
    })
}

fn parse_category_videos_payload(
    body: &str,
    fallback_game: &str,
) -> Result<Vec<CategoryVideo>, CoreError> {
    let parsed: GqlCategoryVideosResponse = serde_json::from_str(body)?;
    let Some(game) = parsed.data.and_then(|d| d.game) else {
        return Ok(Vec::new());
    };
    let game_fallback = if !game.display_name.trim().is_empty() {
        game.display_name.trim().to_string()
    } else {
        fallback_game.trim().to_string()
    };
    let edges = game.videos.map(|v| v.edges).unwrap_or_default();
    let mut out = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.node else {
            continue;
        };
        let id = node.id.trim().to_string();
        if id.is_empty() {
            continue;
        }
        let owner = node.owner;
        let channel_login = owner
            .as_ref()
            .map(|o| o.login.trim().to_ascii_lowercase())
            .unwrap_or_default();
        let channel_display_name = owner
            .as_ref()
            .map(|o| o.display_name.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| channel_login.clone());
        let channel_avatar_url = owner
            .as_ref()
            .map(|o| o.profile_image_url.trim().to_string())
            .unwrap_or_default();
        let channel_is_partner = owner
            .and_then(|o| o.roles)
            .map(|r| r.is_partner)
            .unwrap_or(false);
        let game_name = node
            .game
            .map(|g| g.display_name.trim().to_string())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                if game_fallback.is_empty() {
                    None
                } else {
                    Some(game_fallback.clone())
                }
            });
        out.push(CategoryVideo {
            url: format!("https://www.twitch.tv/videos/{id}"),
            id,
            title: node.title,
            thumbnail_url: format_thumbnail_url(&node.preview_thumbnail_url, 640, 360),
            length_seconds: node.length_seconds,
            view_count: node.view_count,
            created_at: node.created_at,
            game_name,
            channel_login,
            channel_display_name,
            channel_avatar_url,
            channel_is_partner,
        });
    }
    Ok(out)
}

fn parse_category_clips_payload(
    body: &str,
    fallback_game: &str,
) -> Result<Vec<CategoryClip>, CoreError> {
    let parsed: GqlCategoryClipsResponse = serde_json::from_str(body)?;
    let Some(game) = parsed.data.and_then(|d| d.game) else {
        return Ok(Vec::new());
    };
    let game_fallback = if !game.display_name.trim().is_empty() {
        game.display_name.trim().to_string()
    } else {
        fallback_game.trim().to_string()
    };
    let edges = game.clips.map(|c| c.edges).unwrap_or_default();
    let mut out = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.node else {
            continue;
        };
        let slug = node.slug.trim().to_string();
        if slug.is_empty() {
            continue;
        }
        let broadcaster = node.broadcaster;
        let channel_login = broadcaster
            .as_ref()
            .map(|o| o.login.trim().to_ascii_lowercase())
            .unwrap_or_default();
        let channel_display_name = broadcaster
            .as_ref()
            .map(|o| o.display_name.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| channel_login.clone());
        let channel_avatar_url = broadcaster
            .as_ref()
            .map(|o| o.profile_image_url.trim().to_string())
            .unwrap_or_default();
        let channel_is_partner = broadcaster
            .and_then(|o| o.roles)
            .map(|r| r.is_partner)
            .unwrap_or(false);
        let curator_name = node
            .curator
            .map(|c| {
                if !c.display_name.trim().is_empty() {
                    c.display_name.trim().to_string()
                } else {
                    c.login.trim().to_string()
                }
            })
            .filter(|s| !s.is_empty());
        let game_name = node
            .game
            .map(|g| g.display_name.trim().to_string())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                if game_fallback.is_empty() {
                    None
                } else {
                    Some(game_fallback.clone())
                }
            });
        let url = if !node.url.trim().is_empty() {
            node.url.trim().to_string()
        } else {
            format!("https://clips.twitch.tv/{slug}")
        };
        out.push(CategoryClip {
            slug,
            title: node.title,
            thumbnail_url: node.thumbnail_url,
            duration_seconds: node.duration_seconds,
            view_count: node.view_count,
            created_at: node.created_at,
            game_name,
            curator_name,
            url,
            channel_login,
            channel_display_name,
            channel_avatar_url,
            channel_is_partner,
        });
    }
    Ok(out)
}

pub async fn get_public_top_streams_filtered(
    http: &reqwest::Client,
    sort: StreamSortOrder,
    languages: &[String],
    tag: Option<&str>,
    limit: u32,
) -> Result<Vec<DirectoryStreamItem>, CoreError> {
    let first = limit.clamp(1, 50);
    let opts = build_directory_stream_options(sort, languages, tag);
    let gql = r#"
        query TopLiveStreamsFiltered($first: Int!, $opts: StreamOptions) {
            streams(first: $first, options: $opts) {
                edges {
                    node {
                        title
                        viewersCount
                        createdAt
                        language
                        previewImageURL(width: 640, height: 360)
                        game { displayName }
                        broadcaster {
                            id
                            login
                            displayName
                            profileImageURL(width: 150)
                            roles { isPartner }
                        }
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "first": first, "opts": opts }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_filtered_top_streams_payload(&body)
}

pub async fn get_category_detail(
    http: &reqwest::Client,
    category_name: &str,
) -> Result<CategoryDetail, CoreError> {
    let trimmed = category_name.trim();
    if trimmed.is_empty() {
        return Err(CoreError::InvalidInput(
            "Category name must not be empty".to_string(),
        ));
    }
    let gql = r#"
        query CategoryDetail($name: String!) {
            game(name: $name) {
                id
                slug
                name
                displayName
                boxArtURL(width: 285, height: 380)
                viewersCount
                followersCount
                tags(tagType: CONTENT) {
                    localizedName
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "name": trimmed }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_category_detail_payload(&body, trimmed)
}

pub async fn get_category_streams_filtered(
    http: &reqwest::Client,
    category_name: &str,
    sort: StreamSortOrder,
    languages: &[String],
    tag: Option<&str>,
    limit: u32,
) -> Result<Vec<DirectoryStreamItem>, CoreError> {
    let trimmed = category_name.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }
    let first = limit.clamp(1, 50);
    let opts = build_directory_stream_options(sort, languages, tag);
    let gql = r#"
        query CategoryStreamsFiltered($name: String!, $first: Int!, $opts: GameStreamOptions) {
            game(name: $name) {
                displayName
                streams(first: $first, options: $opts) {
                    edges {
                        node {
                            title
                            viewersCount
                            createdAt
                            language
                            previewImageURL(width: 640, height: 360)
                            game { displayName }
                            broadcaster {
                                id
                                login
                                displayName
                                profileImageURL(width: 150)
                                roles { isPartner }
                            }
                        }
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "name": trimmed, "first": first, "opts": opts }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_filtered_category_streams_payload(&body, trimmed)
}

pub async fn get_category_videos(
    http: &reqwest::Client,
    category_name: &str,
    limit: u32,
) -> Result<Vec<CategoryVideo>, CoreError> {
    let trimmed = category_name.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }
    let first = limit.clamp(1, 30);
    let gql = r#"
        query CategoryVideos($name: String!, $first: Int!) {
            game(name: $name) {
                displayName
                videos(first: $first, sort: VIEWS, types: [ARCHIVE]) {
                    edges {
                        node {
                            id
                            title
                            previewThumbnailURL(width: 640, height: 360)
                            lengthSeconds
                            viewCount
                            createdAt
                            game { displayName }
                            owner {
                                login
                                displayName
                                profileImageURL(width: 150)
                                roles { isPartner }
                            }
                        }
                    }
                }
            }
        }
    "#;

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "name": trimmed, "first": first }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_category_videos_payload(&body, trimmed)
}

pub async fn get_category_clips(
    http: &reqwest::Client,
    category_name: &str,
    period: ClipPeriod,
    limit: u32,
) -> Result<Vec<CategoryClip>, CoreError> {
    let trimmed = category_name.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }
    let first = limit.clamp(1, 30);
    let period_enum = period.as_gql_enum();
    let gql = format!(
        r#"
        query CategoryClips($name: String!, $first: Int!) {{
            game(name: $name) {{
                displayName
                clips(first: $first, criteria: {{ period: {period_enum} }}) {{
                    edges {{
                        node {{
                            slug
                            title
                            thumbnailURL
                            durationSeconds
                            viewCount
                            createdAt
                            url
                            game {{ displayName }}
                            curator {{ displayName login }}
                            broadcaster {{
                                login
                                displayName
                                profileImageURL(width: 150)
                                roles {{ isPartner }}
                            }}
                        }}
                    }}
                }}
            }}
        }}
    "#
    );

    let resp = http
        .post(GQL_URL)
        .header("Client-Id", TWITCH_WEB_CLIENT_ID)
        .json(&json!({
            "query": gql,
            "variables": { "name": trimmed, "first": first }
        }))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    parse_category_clips_payload(&body, trimmed)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn helix_structs_tolerate_explicit_json_nulls() {
        let stream_json = r#"{"data":[{"user_id":"1","user_login":"a","user_name":"A","title":null,"game_name":null,"viewer_count":null,"thumbnail_url":null,"started_at":null,"is_mature":null}]}"#;
        let parsed: HelixList<HelixStream> = serde_json::from_str(stream_json).expect("valid stream");
        assert_eq!(parsed.data.len(), 1);
        assert_eq!(parsed.data[0].game_name, "");

        let search_json = r#"{"data":[{"id":"2","broadcaster_login":"b","display_name":"B","game_name":null,"title":null,"is_live":null,"thumbnail_url":null}]}"#;
        let parsed_s: HelixList<HelixSearchChannel> =
            serde_json::from_str(search_json).expect("valid search");
        assert_eq!(parsed_s.data.len(), 1);
        assert!(!parsed_s.data[0].is_live);
    }

    #[test]
    fn categories_gql_tolerates_explicit_json_nulls_and_formats_box_art() {
        let payload = r#"{
            "data": {
                "games": {
                    "edges": [
                        { "node": null },
                        {
                            "node": {
                                "id": "509658",
                                "name": "Just Chatting",
                                "displayName": null,
                                "boxArtURL": "https://static-cdn.jtvnw.net/ttv-boxart/509658-{width}x{height}.jpg",
                                "viewersCount": 412000,
                                "tags": [null, { "localizedName": "IRL" }, { "localizedName": null }]
                            }
                        },
                        {
                            "node": {
                                "id": null,
                                "name": null,
                                "displayName": "Path of Exile 2",
                                "boxArtURL": null,
                                "viewersCount": null,
                                "tags": null
                            }
                        }
                    ]
                }
            }
        }"#;
        let categories = parse_top_categories_payload(payload).expect("valid categories");
        assert_eq!(categories.len(), 2);
        assert_eq!(categories[0].name, "Just Chatting");
        assert_eq!(
            categories[0].box_art_url,
            "https://static-cdn.jtvnw.net/ttv-boxart/509658-285x380.jpg"
        );
        assert_eq!(categories[0].viewers_count, 412_000);
        assert_eq!(categories[0].tags, vec!["IRL".to_string()]);
        assert_eq!(categories[1].name, "Path of Exile 2");
        assert_eq!(categories[1].viewers_count, 0);
        assert!(categories[1].tags.is_empty());
    }

    #[test]
    fn category_streams_gql_tolerates_explicit_json_nulls() {
        let payload = r#"{
            "data": {
                "game": {
                    "displayName": null,
                    "streams": {
                        "edges": [
                            { "node": null },
                            {
                                "node": {
                                    "title": null,
                                    "viewersCount": null,
                                    "createdAt": null,
                                    "previewImageURL": null,
                                    "game": null,
                                    "broadcaster": {
                                        "id": "42",
                                        "login": "tester",
                                        "displayName": null,
                                        "profileImageURL": null
                                    }
                                }
                            }
                        ]
                    }
                }
            }
        }"#;
        let streams =
            parse_category_streams_payload(payload, "Just Chatting").expect("valid streams");
        assert_eq!(streams.len(), 1);
        assert_eq!(streams[0].broadcaster_login, "tester");
        assert_eq!(streams[0].broadcaster_name, "tester");
        assert_eq!(streams[0].game_name, "Just Chatting");
        assert_eq!(streams[0].viewer_count, 0);
        assert!(!streams[0].is_partner);
    }

    #[tokio::test]
    async fn live_streams_by_logins_empty_input_returns_empty_without_network() {
        let http = crate::http::build_http_client().expect("http client");
        let empty: Vec<String> = Vec::new();
        let res = get_public_live_streams_by_logins(&http, &empty)
            .await
            .expect("empty logins succeeds");
        assert!(res.is_empty());

        let blanks = vec!["   ".to_string(), "".to_string()];
        let res2 = get_public_live_streams_by_logins(&http, &blanks)
            .await
            .expect("blank logins succeeds");
        assert!(res2.is_empty());
    }

    #[test]
    fn batch_users_gql_tolerates_explicit_json_nulls_and_offline_users() {
        let payload = r#"[
            null,
            {
                "data": {
                    "user": {
                        "id": "100",
                        "login": "shinjifromjapanxd",
                        "displayName": "しんじさん",
                        "profileImageURL": "https://static-cdn.jtvnw.net/avatar.png",
                        "roles": { "isPartner": true },
                        "stream": {
                            "title": "Live JP",
                            "viewersCount": 4500,
                            "createdAt": "2026-12-25T00:00:00Z",
                            "previewImageURL": "https://static-cdn.jtvnw.net/prev-{width}x{height}.jpg",
                            "game": { "displayName": "Just Chatting" }
                        }
                    }
                }
            },
            {
                "data": {
                    "user": {
                        "id": "200",
                        "login": "offline_streamer",
                        "displayName": "OfflineStreamer",
                        "profileImageURL": null,
                        "roles": { "isPartner": null },
                        "stream": null
                    }
                }
            },
            {
                "data": {
                    "user": {
                        "id": null,
                        "login": "null_fields_live",
                        "displayName": null,
                        "profileImageURL": null,
                        "roles": null,
                        "stream": {
                            "title": null,
                            "viewersCount": null,
                            "createdAt": null,
                            "previewImageURL": null,
                            "game": null
                        }
                    }
                }
            },
            { "data": { "user": null } }
        ]"#;
        let channels = parse_batch_users_payload(payload).expect("valid batch payload");
        assert_eq!(channels.len(), 2);
        assert_eq!(channels[0].broadcaster_login, "shinjifromjapanxd");
        assert_eq!(channels[0].broadcaster_name, "しんじさん");
        assert!(channels[0].is_partner);
        assert_eq!(
            channels[0].thumbnail_url,
            "https://static-cdn.jtvnw.net/prev-640x360.jpg"
        );
        assert_eq!(channels[1].broadcaster_login, "null_fields_live");
        assert_eq!(channels[1].broadcaster_name, "null_fields_live");
        assert!(!channels[1].is_partner);
        assert_eq!(channels[1].viewer_count, 0);
    }

    #[test]
    fn format_display_name_handles_case_vs_localized_scripts() {
        assert_eq!(format_display_name("Caedrel", "caedrel"), "Caedrel");
        assert_eq!(format_display_name("OREWASON", "orewason"), "OREWASON");
        assert_eq!(
            format_display_name("しんじさん", "shinjifromjapanxd"),
            "しんじさん (shinjifromjapanxd)"
        );
        assert_eq!(
            format_display_name("Братишкин", "bratishkinoff"),
            "Братишкин (bratishkinoff)"
        );
        assert_eq!(format_display_name("", "fallback_login"), "fallback_login");
        assert_eq!(format_display_name("OnlyName", ""), "OnlyName");
    }

    #[test]
    fn normalize_gql_language_accepts_iso_codes_and_rejects_invalid() {
        assert_eq!(normalize_gql_language(Some("id")), Some("ID".to_string()));
        assert_eq!(normalize_gql_language(Some(" en ")), Some("EN".to_string()));
        assert_eq!(normalize_gql_language(Some("JA")), Some("JA".to_string()));
        assert_eq!(normalize_gql_language(Some("All")), None);
        assert_eq!(normalize_gql_language(Some("")), None);
        assert_eq!(normalize_gql_language(Some("123")), None);
        assert_eq!(normalize_gql_language(None), None);
    }

    #[test]
    fn channel_profile_payload_parses_live_panels_and_nulls() {
        let payload = r#"{
            "data": {
                "user": {
                    "id": "175831187",
                    "login": "ironmouse",
                    "displayName": "ironmouse",
                    "description": "Demon Queen",
                    "profileImageURL": "https://static-cdn.jtvnw.net/avatar.png",
                    "bannerImageURL": "https://static-cdn.jtvnw.net/banner.jpg",
                    "primaryColorHex": "FF38DB",
                    "roles": { "isPartner": true },
                    "followers": { "totalCount": 2569241 },
                    "stream": {
                        "title": "Holiday Stream",
                        "viewersCount": 14200,
                        "createdAt": "2026-12-25T10:00:00Z",
                        "previewImageURL": "https://static-cdn.jtvnw.net/prev-{width}x{height}.jpg",
                        "game": { "displayName": "Just Chatting" }
                    },
                    "panels": [
                        { "title": null, "description": null, "imageURL": null, "linkURL": null },
                        { "title": "Merch", "description": "Official shop", "imageURL": "https://panels.twitch.tv/p.png", "linkURL": "https://ironmouse.com" }
                    ]
                }
            }
        }"#;
        let profile = parse_channel_profile_payload(payload, "ironmouse").expect("valid profile");
        assert_eq!(profile.login, "ironmouse");
        assert!(profile.is_partner);
        assert_eq!(profile.follower_count, 2_569_241);
        assert!(profile.is_live);
        assert_eq!(
            profile.live_stream.as_ref().map(|s| s.title.as_str()),
            Some("Holiday Stream")
        );
        assert_eq!(profile.panels.len(), 1);
        assert_eq!(profile.panels[0].title, "Merch");
        assert_eq!(
            profile.panels[0].link_url.as_deref(),
            Some("https://ironmouse.com")
        );
    }

    #[test]
    fn channel_videos_clips_and_schedule_tolerate_nulls_and_empty_schedule() {
        let videos_json = r#"{
            "data": {
                "user": {
                    "videos": {
                        "edges": [
                            {
                                "node": {
                                    "id": "2968320989",
                                    "title": "Holiday VOD",
                                    "previewThumbnailURL": "https://static-cdn.jtvnw.net/v-{width}x{height}.jpg",
                                    "lengthSeconds": 13666,
                                    "viewCount": 42000,
                                    "createdAt": "2026-12-25T09:00:00Z",
                                    "game": { "displayName": "Grand Theft Auto V" }
                                }
                            },
                            { "node": null }
                        ]
                    }
                }
            }
        }"#;
        let videos = parse_channel_videos_payload(videos_json).expect("valid videos");
        assert_eq!(videos.len(), 1);
        assert_eq!(videos[0].url, "https://www.twitch.tv/videos/2968320989");
        assert_eq!(videos[0].length_seconds, 13_666);

        let clips_json = r#"{
            "data": {
                "user": {
                    "clips": {
                        "edges": [
                            {
                                "node": {
                                    "slug": "CoolClipSlug",
                                    "title": "Huge Play",
                                    "thumbnailURL": "https://static-cdn.jtvnw.net/c.jpg",
                                    "durationSeconds": 28,
                                    "viewCount": 9100,
                                    "createdAt": "2026-12-20T12:00:00Z",
                                    "url": "",
                                    "game": null,
                                    "curator": { "displayName": null, "login": "clipper1" }
                                }
                            }
                        ]
                    }
                }
            }
        }"#;
        let clips = parse_channel_clips_payload(clips_json).expect("valid clips");
        assert_eq!(clips.len(), 1);
        assert_eq!(clips[0].url, "https://clips.twitch.tv/CoolClipSlug");
        assert_eq!(clips[0].curator_name.as_deref(), Some("clipper1"));

        let sched_json = r#"{
            "data": {
                "user": {
                    "channel": {
                        "schedule": {
                            "segments": [
                                {
                                    "id": "seg-1",
                                    "title": "Campaign 4",
                                    "startAt": "2026-12-26T18:00:00Z",
                                    "endAt": "2026-12-26T22:00:00Z",
                                    "isCancelled": false,
                                    "categories": [{ "name": "Dungeons & Dragons" }]
                                },
                                {
                                    "id": "seg-2",
                                    "title": null,
                                    "startAt": "2026-12-27T18:00:00Z",
                                    "endAt": null,
                                    "isCancelled": true,
                                    "categories": null
                                }
                            ]
                        }
                    }
                }
            }
        }"#;
        let segs = parse_channel_schedule_payload(sched_json, 10).expect("valid schedule");
        assert_eq!(segs.len(), 2);
        assert_eq!(segs[0].category_name.as_deref(), Some("Dungeons & Dragons"));
        assert!(segs[1].is_cancelled);

        let empty_sched = r#"{"data":{"user":{"channel":{"schedule":null}}}}"#;
        assert!(parse_channel_schedule_payload(empty_sched, 10)
            .expect("empty schedule ok")
            .is_empty());
    }

    #[test]
    fn search_suggestions_parses_mixed_live_category_offline_and_text_payload() {
        let payload = r##"{
            "data": {
                "searchSuggestions": {
                    "edges": [
                        {
                            "node": {
                                "text": "fps_shaka",
                                "content": {
                                    "__typename": "SearchSuggestionChannel",
                                    "id": "49207184",
                                    "login": "fps_shaka",
                                    "isLive": true,
                                    "isVerified": true,
                                    "profileImageURL": "https://cdn.example/shaka.png",
                                    "user": {
                                        "id": "49207184",
                                        "login": "fps_shaka",
                                        "displayName": "fps_shaka",
                                        "roles": { "isPartner": true },
                                        "followers": { "totalCount": 1714252 },
                                        "stream": {
                                            "title": "#11",
                                            "viewersCount": 26695,
                                            "game": { "displayName": "Grand Theft Auto V" }
                                        }
                                    }
                                }
                            }
                        },
                        {
                            "node": {
                                "text": "Deadlock",
                                "content": {
                                    "__typename": "SearchSuggestionCategory",
                                    "id": "2132205352",
                                    "boxArtURL": "https://cdn.example/deadlock-{width}x{height}.jpg",
                                    "game": {
                                        "id": "2132205352",
                                        "name": "Deadlock",
                                        "displayName": "Deadlock",
                                        "viewersCount": 9324
                                    }
                                }
                            }
                        },
                        {
                            "node": {
                                "text": "shroud",
                                "content": null
                            }
                        }
                    ]
                },
                "searchUsers": {
                    "edges": [
                        {
                            "node": {
                                "id": "37402112",
                                "login": "shroud",
                                "displayName": "shroud",
                                "profileImageURL": "https://cdn.example/shroud.png",
                                "roles": { "isPartner": true },
                                "followers": { "totalCount": 11279157 },
                                "stream": null
                            }
                        }
                    ]
                },
                "searchCategories": {
                    "edges": [
                        {
                            "node": {
                                "id": "500188",
                                "name": "Hunt: Showdown 1896",
                                "displayName": "Hunt: Showdown 1896",
                                "boxArtURL": "https://cdn.example/hunt-{width}x{height}.jpg",
                                "viewersCount": 1693
                            }
                        }
                    ]
                }
            }
        }"##;

        let parsed = parse_search_suggestions_payload(payload, "sh", 12).expect("valid payload");
        assert_eq!(parsed.text_suggestions, vec!["shroud".to_string()]);
        assert_eq!(parsed.items.len(), 4);
        assert_eq!(parsed.items[0].kind, SearchSuggestionKind::LiveChannel);
        assert_eq!(parsed.items[0].login.as_deref(), Some("fps_shaka"));
        assert_eq!(parsed.items[0].viewer_count, Some(26695));
        assert_eq!(parsed.items[0].subtitle.as_deref(), Some("Grand Theft Auto V"));
        assert_eq!(parsed.items[0].stream_title.as_deref(), Some("#11"));
        assert_eq!(parsed.items[1].kind, SearchSuggestionKind::Category);
        assert_eq!(parsed.items[1].title, "Deadlock");
        assert_eq!(parsed.items[1].viewer_count, Some(9324));
        assert!(parsed.items[1].image_url.contains("144x192"));
        assert_eq!(parsed.items[2].kind, SearchSuggestionKind::OfflineChannel);
        assert_eq!(parsed.items[2].login.as_deref(), Some("shroud"));
        assert_eq!(parsed.items[2].follower_count, Some(11279157));
        assert!(parsed.items[2].is_partner);
        assert_eq!(parsed.items[3].kind, SearchSuggestionKind::Category);
        assert_eq!(parsed.items[3].title, "Hunt: Showdown 1896");
    }

    #[tokio::test]
    async fn search_suggestions_empty_query_returns_empty_without_network() {
        let http = crate::http::build_http_client().expect("http client");
        let res = get_search_suggestions(&http, "   ", 12)
            .await
            .expect("empty query ok");
        assert!(res.text_suggestions.is_empty());
        assert!(res.items.is_empty());
    }

    #[test]
    fn stream_sort_order_maps_to_expected_gql_enums() {
        assert_eq!(StreamSortOrder::Recommended.as_gql_enum(), "RELEVANCE");
        assert_eq!(StreamSortOrder::ViewersDesc.as_gql_enum(), "VIEWER_COUNT");
        assert_eq!(StreamSortOrder::ViewersAsc.as_gql_enum(), "VIEWER_COUNT_ASC");
        assert_eq!(StreamSortOrder::RecentlyStarted.as_gql_enum(), "RECENT");
    }

    #[test]
    fn directory_options_normalize_languages_and_freeform_tag() {
        let langs = vec![
            " en ".to_string(),
            "ja".to_string(),
            "EN".to_string(),
            "invalid123".to_string(),
            "".to_string(),
        ];
        assert_eq!(
            normalize_gql_languages(&langs),
            vec!["EN".to_string(), "JA".to_string()]
        );
        assert_eq!(
            normalize_gql_freeform_tag(Some("  ##VTuber  ")),
            Some("VTuber".to_string())
        );
        assert_eq!(normalize_gql_freeform_tag(Some("  ###  ")), None);
        assert_eq!(normalize_gql_freeform_tag(None), None);

        let opts = build_directory_stream_options(
            StreamSortOrder::RecentlyStarted,
            &langs,
            Some("#FPS"),
        );
        assert_eq!(opts["sort"], "RECENT");
        assert_eq!(opts["broadcasterLanguages"], json!(["EN", "JA"]));
        assert_eq!(opts["freeformTags"], json!(["FPS"]));
    }

    #[test]
    fn category_detail_videos_and_clips_parse_with_null_resilience() {
        let detail_json = r#"{
            "data": {
                "game": {
                    "id": "32982",
                    "slug": "grand-theft-auto-v",
                    "name": "Grand Theft Auto V",
                    "displayName": "Grand Theft Auto V",
                    "boxArtURL": "https://cdn.example/gta-{width}x{height}.jpg",
                    "viewersCount": 12450,
                    "followersCount": 82580807,
                    "tags": [
                        { "localizedName": "FPS" },
                        { "localizedName": "Shooter" },
                        { "localizedName": "fps" },
                        { "localizedName": null }
                    ]
                }
            }
        }"#;
        let detail = parse_category_detail_payload(detail_json, "GTA V").expect("detail parses");
        assert_eq!(detail.id, "32982");
        assert_eq!(detail.follower_count, Some(82580807));
        assert_eq!(detail.tags, vec!["FPS".to_string(), "Shooter".to_string()]);
        assert!(detail.box_art_url.contains("285x380"));

        let videos_json = r#"{
            "data": {
                "game": {
                    "displayName": "Grand Theft Auto V",
                    "videos": {
                        "edges": [
                            {
                                "node": {
                                    "id": "2962897468",
                                    "title": "Big Heist",
                                    "previewThumbnailURL": "https://cdn.example/v-{width}x{height}.jpg",
                                    "lengthSeconds": 7200,
                                    "viewCount": 54321,
                                    "createdAt": "2026-12-20T09:00:00Z",
                                    "game": null,
                                    "owner": {
                                        "login": "fps_shaka",
                                        "displayName": "fps_shaka",
                                        "profileImageURL": "https://cdn.example/shaka.png",
                                        "roles": { "isPartner": true }
                                    }
                                }
                            }
                        ]
                    }
                }
            }
        }"#;
        let videos = parse_category_videos_payload(videos_json, "Grand Theft Auto V")
            .expect("videos parse");
        assert_eq!(videos.len(), 1);
        assert_eq!(videos[0].channel_login, "fps_shaka");
        assert!(videos[0].channel_is_partner);
        assert_eq!(videos[0].game_name.as_deref(), Some("Grand Theft Auto V"));
        assert_eq!(videos[0].url, "https://www.twitch.tv/videos/2962897468");

        let clips_json = r#"{
            "data": {
                "game": {
                    "displayName": "Grand Theft Auto V",
                    "clips": {
                        "edges": [
                            {
                                "node": {
                                    "slug": "CoolClipSlug",
                                    "title": "Wild Stunt",
                                    "thumbnailURL": "https://cdn.example/clip.jpg",
                                    "durationSeconds": 28,
                                    "viewCount": 9876,
                                    "createdAt": "2026-12-24T12:00:00Z",
                                    "url": null,
                                    "game": { "displayName": "Grand Theft Auto V" },
                                    "curator": { "displayName": "Clipper", "login": "clipper" },
                                    "broadcaster": {
                                        "login": "shroud",
                                        "displayName": "shroud",
                                        "profileImageURL": "https://cdn.example/shroud.png",
                                        "roles": null
                                    }
                                }
                            }
                        ]
                    }
                }
            }
        }"#;
        let clips = parse_category_clips_payload(clips_json, "Grand Theft Auto V")
            .expect("clips parse");
        assert_eq!(clips.len(), 1);
        assert_eq!(clips[0].slug, "CoolClipSlug");
        assert_eq!(clips[0].channel_login, "shroud");
        assert!(!clips[0].channel_is_partner);
        assert_eq!(clips[0].curator_name.as_deref(), Some("Clipper"));
        assert_eq!(clips[0].url, "https://clips.twitch.tv/CoolClipSlug");

        let streams_json = r#"{
            "data": {
                "streams": {
                    "edges": [
                        {
                            "node": {
                                "title": "Ranked Grind",
                                "viewersCount": 4200,
                                "createdAt": "2026-12-26T05:00:00Z",
                                "language": "ja",
                                "previewImageURL": "https://cdn.example/s-{width}x{height}.jpg",
                                "game": { "displayName": "VALORANT" },
                                "broadcaster": {
                                    "id": "100",
                                    "login": "tenz",
                                    "displayName": "TenZ",
                                    "profileImageURL": "https://cdn.example/tenz.png",
                                    "roles": { "isPartner": true }
                                }
                            }
                        }
                    ]
                }
            }
        }"#;
        let streams = parse_filtered_top_streams_payload(streams_json).expect("streams parse");
        assert_eq!(streams.len(), 1);
        assert_eq!(streams[0].language.as_deref(), Some("JA"));
        assert_eq!(streams[0].broadcaster_login, "tenz");
    }
}
