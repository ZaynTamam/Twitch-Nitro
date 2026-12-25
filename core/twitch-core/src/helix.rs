use crate::config::{TWITCH_GQL_URL as GQL_URL, TWITCH_HELIX_BASE as HELIX_BASE, TWITCH_WEB_CLIENT_ID};
use crate::error::CoreError;
use crate::models::{AuthUser, CategoryInfo, ChannelSearchItem, LiveChannel};
use serde::Deserialize;
use serde_json::json;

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
            thumbnail_url: c.thumbnail_url,
            viewer_count: 0,
        })
        .collect())
}

// --- Public read-only GQL directory for unauthenticated browsing & search ---

pub async fn get_public_top_streams(
    http: &reqwest::Client,
    limit: u32,
) -> Result<Vec<LiveChannel>, CoreError> {
    let first = limit.clamp(1, 50);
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
                        }
                    }
                }
            }
        }
    "#;

    let payload = json!({
        "query": query,
        "variables": { "first": first }
    });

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

    let parsed: serde_json::Value = serde_json::from_str(&body)?;
    let edges = parsed
        .pointer("/data/streams/edges")
        .and_then(|v| v.as_array())
        .ok_or_else(|| CoreError::Decode("unexpected GQL streams payload".into()))?;

    let mut channels = Vec::with_capacity(edges.len());
    for edge in edges {
        let Some(node) = edge.get("node") else {
            continue;
        };
        let Some(broadcaster) = node.get("broadcaster") else {
            continue;
        };
        let login = broadcaster
            .get("login")
            .and_then(|v| v.as_str())
            .unwrap_or_default()
            .to_string();
        if login.is_empty() {
            continue;
        }
        channels.push(LiveChannel {
            broadcaster_id: broadcaster
                .get("id")
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            broadcaster_login: login.clone(),
            broadcaster_name: broadcaster
                .get("displayName")
                .and_then(|v| v.as_str())
                .unwrap_or(&login)
                .to_string(),
            title: node
                .get("title")
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            game_name: node
                .pointer("/game/displayName")
                .and_then(|v| v.as_str())
                .unwrap_or("Just Chatting")
                .to_string(),
            viewer_count: node
                .get("viewersCount")
                .and_then(|v| v.as_u64())
                .unwrap_or(0),
            thumbnail_url: node
                .get("previewImageURL")
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            avatar_url: broadcaster
                .get("profileImageURL")
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            started_at: node
                .get("createdAt")
                .and_then(|v| v.as_str())
                .unwrap_or_default()
                .to_string(),
            is_mature: false,
        });
    }

    Ok(channels)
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
        let thumbnail = stream
            .and_then(|s| s.get("previewImageURL"))
            .and_then(|v| v.as_str())
            .or_else(|| node.get("profileImageURL").and_then(|v| v.as_str()))
            .unwrap_or_default()
            .to_string();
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
            viewer_count: stream
                .and_then(|s| s.get("viewersCount"))
                .and_then(|v| v.as_u64())
                .unwrap_or(0),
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
            .unwrap_or_else(|| category_display.clone());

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
        });
    }
    Ok(channels)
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

/// Fetches live streams for a specific category from public unauthenticated Twitch GQL.
pub async fn get_public_live_streams_by_category(
    http: &reqwest::Client,
    category_name: &str,
    limit: u32,
) -> Result<Vec<LiveChannel>, CoreError> {
    let trimmed = category_name.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }
    let first = limit.clamp(1, 50);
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
            "query": query,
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

    parse_category_streams_payload(&body, trimmed)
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
    }
}
