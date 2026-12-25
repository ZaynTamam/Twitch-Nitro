use crate::config::{TWITCH_GQL_URL as GQL_URL, TWITCH_HELIX_BASE as HELIX_BASE, TWITCH_WEB_CLIENT_ID};
use crate::error::CoreError;
use crate::models::{
    AuthUser, CategoryInfo, ChannelClip, ChannelPanel, ChannelProfile, ChannelScheduleSegment,
    ChannelSearchItem, ChannelVideo, ClipPeriod, LiveChannel,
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
}
