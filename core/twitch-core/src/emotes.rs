use crate::models::{ChatSegment, EmoteInfo, EmoteProvider};
use serde::Deserialize;
use std::collections::HashMap;
use std::time::Duration;

pub const MIN_EMOTE_ASPECT_RATIO: f32 = 0.75;
pub const MAX_EMOTE_ASPECT_RATIO: f32 = 3.5;

/// Computes a safe clamped width/height aspect ratio (`0.75..=3.5`).
/// Falls back to `1.0` whenever width or height is missing or zero.
pub fn compute_aspect_ratio(width: Option<u32>, height: Option<u32>) -> f32 {
    match (width, height) {
        (Some(w), Some(h)) if w > 0 && h > 0 => {
            (w as f32 / h as f32).clamp(MIN_EMOTE_ASPECT_RATIO, MAX_EMOTE_ASPECT_RATIO)
        }
        _ => 1.0,
    }
}

/// Selects the display URL for an emote given whether animation is enabled.
pub fn select_emote_url<'a>(
    url: &'a str,
    static_url: Option<&'a str>,
    animate: bool,
) -> &'a str {
    if animate {
        url
    } else {
        static_url
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(url)
    }
}

#[derive(Debug, Default, Clone)]
pub struct EmoteCatalog {
    by_code: HashMap<String, EmoteInfo>,
}

impl EmoteCatalog {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn insert(&mut self, emote: EmoteInfo) {
        self.by_code.insert(emote.code.clone(), emote);
    }

    pub fn extend<I: IntoIterator<Item = EmoteInfo>>(&mut self, iter: I) {
        for emote in iter {
            self.insert(emote);
        }
    }

    pub fn merge_from(&mut self, other: &EmoteCatalog) {
        for (code, info) in &other.by_code {
            self.by_code.insert(code.clone(), info.clone());
        }
    }

    pub fn get(&self, code: &str) -> Option<&EmoteInfo> {
        self.by_code.get(code)
    }

    pub fn len(&self) -> usize {
        self.by_code.len()
    }

    pub fn is_empty(&self) -> bool {
        self.by_code.is_empty()
    }
}

/// Fetches global emotes from 7TV, BTTV, and FFZ concurrently for startup prefetch.
pub async fn fetch_global_emotes(http: &reqwest::Client) -> EmoteCatalog {
    let (stv_global, bttv_global, ffz_global) = tokio::join!(
        fetch_7tv_global(http),
        fetch_bttv_global(http),
        fetch_ffz_global(http),
    );
    let mut catalog = EmoteCatalog::new();
    catalog.extend(ffz_global);
    catalog.extend(bttv_global);
    catalog.extend(stv_global);
    catalog
}

/// Fetches channel-specific emotes from 7TV, BTTV, and FFZ concurrently.
pub async fn fetch_channel_emotes(
    http: &reqwest::Client,
    broadcaster_id: Option<&str>,
) -> EmoteCatalog {
    let Some(channel_id) = broadcaster_id.filter(|id| !id.trim().is_empty()) else {
        return EmoteCatalog::new();
    };
    let (stv_chan, bttv_chan, ffz_chan) = tokio::join!(
        fetch_7tv_channel(http, Some(channel_id)),
        fetch_bttv_channel(http, Some(channel_id)),
        fetch_ffz_channel(http, Some(channel_id)),
    );
    let mut catalog = EmoteCatalog::new();
    catalog.extend(ffz_chan);
    catalog.extend(bttv_chan);
    catalog.extend(stv_chan);
    catalog
}

/// Fetches global + channel emotes from 7TV, BTTV, and FFZ concurrently.
/// Individual provider failures are logged and skipped so chat remains responsive.
pub async fn fetch_third_party_emotes(
    http: &reqwest::Client,
    broadcaster_id: Option<&str>,
) -> EmoteCatalog {
    let (mut global, channel) = tokio::join!(
        fetch_global_emotes(http),
        fetch_channel_emotes(http, broadcaster_id),
    );
    global.merge_from(&channel);
    global
}

/// Re-tokenizes an existing `ChatMessage` when new channel emotes finish loading.
/// Returns `true` if segments changed.
pub fn retokenize_message(
    message: &mut crate::models::ChatMessage,
    twitch_emotes_tag: Option<&str>,
    catalog: &EmoteCatalog,
) -> bool {
    if message.is_system {
        return false;
    }
    let updated = tokenize_message(&message.raw_text, twitch_emotes_tag, catalog);
    if updated != message.segments {
        message.segments = updated;
        true
    } else {
        false
    }
}

/// Parses Twitch native `emotes=` tag spans and third-party emotes into ordered segments.
pub fn tokenize_message(
    raw_text: &str,
    twitch_emotes_tag: Option<&str>,
    catalog: &EmoteCatalog,
) -> Vec<ChatSegment> {
    if raw_text.is_empty() {
        return Vec::new();
    }

    let char_count = raw_text.chars().count();
    let mut twitch_spans = parse_twitch_emote_spans(twitch_emotes_tag.unwrap_or(""), char_count);
    twitch_spans.sort_by_key(|span| span.start_char);

    let chars: Vec<char> = raw_text.chars().collect();
    let mut segments = Vec::new();
    let mut cursor = 0usize;

    for span in twitch_spans {
        if span.start_char < cursor || span.end_char_inclusive >= chars.len() {
            continue;
        }
        if span.start_char > cursor {
            let chunk: String = chars[cursor..span.start_char].iter().collect();
            tokenize_third_party_chunk(&chunk, catalog, &mut segments);
        }
        let code: String = chars[span.start_char..=span.end_char_inclusive]
            .iter()
            .collect();
        segments.push(ChatSegment::Emote {
            code,
            url: twitch_emote_url(&span.emote_id),
            static_url: Some(twitch_static_emote_url(&span.emote_id)),
            aspect_ratio: 1.0,
            is_animated: true,
            provider: EmoteProvider::Twitch,
        });
        cursor = span.end_char_inclusive + 1;
    }

    if cursor < chars.len() {
        let tail: String = chars[cursor..].iter().collect();
        tokenize_third_party_chunk(&tail, catalog, &mut segments);
    }

    merge_adjacent_text(segments)
}

fn twitch_emote_url(emote_id: &str) -> String {
    format!(
        "https://static-cdn.jtvnw.net/emoticons/v2/{}/default/dark/2.0",
        emote_id
    )
}

fn twitch_static_emote_url(emote_id: &str) -> String {
    format!(
        "https://static-cdn.jtvnw.net/emoticons/v2/{}/static/dark/2.0",
        emote_id
    )
}

#[derive(Debug, Clone)]
struct TwitchEmoteSpan {
    emote_id: String,
    start_char: usize,
    end_char_inclusive: usize,
}

fn parse_twitch_emote_spans(tag: &str, max_chars: usize) -> Vec<TwitchEmoteSpan> {
    if tag.is_empty() || max_chars == 0 {
        return Vec::new();
    }
    let mut spans = Vec::new();
    for entry in tag.split('/') {
        let Some((emote_id, ranges)) = entry.split_once(':') else {
            continue;
        };
        if emote_id.is_empty() {
            continue;
        }
        for range in ranges.split(',') {
            let Some((start_s, end_s)) = range.split_once('-') else {
                continue;
            };
            if let (Ok(start), Ok(end)) = (start_s.parse::<usize>(), end_s.parse::<usize>())
                && start <= end
                && end < max_chars
            {
                spans.push(TwitchEmoteSpan {
                    emote_id: emote_id.to_string(),
                    start_char: start,
                    end_char_inclusive: end,
                });
            }
        }
    }
    spans
}

fn tokenize_third_party_chunk(
    chunk: &str,
    catalog: &EmoteCatalog,
    out: &mut Vec<ChatSegment>,
) {
    if catalog.is_empty() {
        if !chunk.is_empty() {
            out.push(ChatSegment::Text {
                text: chunk.to_string(),
            });
        }
        return;
    }

    let mut pending_text = String::new();
    let mut byte_idx = 0usize;
    let bytes = chunk.as_bytes();

    while byte_idx < bytes.len() {
        if bytes[byte_idx].is_ascii_whitespace() {
            let start = byte_idx;
            while byte_idx < bytes.len() && bytes[byte_idx].is_ascii_whitespace() {
                byte_idx += 1;
            }
            pending_text.push_str(&chunk[start..byte_idx]);
        } else {
            let start = byte_idx;
            while byte_idx < bytes.len() && !bytes[byte_idx].is_ascii_whitespace() {
                byte_idx += 1;
            }
            let word = &chunk[start..byte_idx];
            if let Some(emote) = catalog.get(word) {
                if !pending_text.is_empty() {
                    out.push(ChatSegment::Text {
                        text: std::mem::take(&mut pending_text),
                    });
                }
                out.push(ChatSegment::Emote {
                    code: emote.code.clone(),
                    url: emote.url_2x.clone(),
                    static_url: emote.static_url_2x.clone(),
                    aspect_ratio: emote.aspect_ratio,
                    is_animated: emote.is_animated,
                    provider: emote.provider,
                });
            } else {
                pending_text.push_str(word);
            }
        }
    }

    if !pending_text.is_empty() {
        out.push(ChatSegment::Text { text: pending_text });
    }
}

fn merge_adjacent_text(segments: Vec<ChatSegment>) -> Vec<ChatSegment> {
    let mut merged: Vec<ChatSegment> = Vec::with_capacity(segments.len());
    for seg in segments {
        if let (
            Some(ChatSegment::Text { text: prev }),
            ChatSegment::Text { text: curr },
        ) = (merged.last_mut(), &seg)
        {
            prev.push_str(curr);
        } else {
            merged.push(seg);
        }
    }
    merged
}

// --- Provider fetchers (7TV v3, BTTV v3, FFZ v1) ---

const EMOTE_FETCH_TIMEOUT_SECS: u64 = 18;

async fn get_json_soft<T: for<'de> Deserialize<'de>>(
    http: &reqwest::Client,
    url: &str,
) -> Option<T> {
    for attempt in 0..2 {
        match http
            .get(url)
            .timeout(Duration::from_secs(EMOTE_FETCH_TIMEOUT_SECS))
            .send()
            .await
        {
            Ok(resp) => {
                if !resp.status().is_success() {
                    tracing::warn!(url, status = resp.status().as_u16(), "emote provider returned non-2xx");
                    return None;
                }
                match resp.json::<T>().await {
                    Ok(parsed) => return Some(parsed),
                    Err(err) => {
                        tracing::warn!(url, error = %err, attempt, "emote provider JSON decode failed");
                        if attempt == 0 {
                            tokio::time::sleep(Duration::from_millis(400)).await;
                            continue;
                        }
                        return None;
                    }
                }
            }
            Err(err) => {
                tracing::warn!(url, error = %err, attempt, "emote provider HTTP request failed");
                if attempt == 0 {
                    tokio::time::sleep(Duration::from_millis(400)).await;
                    continue;
                }
                return None;
            }
        }
    }
    None
}

#[derive(Deserialize)]
struct SevenTvEmoteSet {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    emotes: Vec<SevenTvActiveEmote>,
}

#[derive(Deserialize)]
struct SevenTvUserResp {
    emote_set: Option<SevenTvEmoteSet>,
}

#[derive(Deserialize)]
struct SevenTvActiveEmote {
    id: String,
    name: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    flags: u32,
    data: Option<SevenTvEmoteData>,
}

#[derive(Deserialize)]
struct SevenTvEmoteData {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    animated: bool,
    host: Option<SevenTvHost>,
}

#[derive(Deserialize)]
struct SevenTvFile {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    name: String,
    #[serde(default)]
    static_name: Option<String>,
    #[serde(default)]
    width: Option<u32>,
    #[serde(default)]
    height: Option<u32>,
}

#[derive(Deserialize)]
struct SevenTvHost {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    url: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    files: Vec<Option<SevenTvFile>>,
}

fn convert_7tv(emotes: Vec<SevenTvActiveEmote>) -> Vec<EmoteInfo> {
    emotes
        .into_iter()
        .map(|e| {
            let animated = e.data.as_ref().is_some_and(|d| d.animated);
            let host = e.data.as_ref().and_then(|d| d.host.as_ref());
            let base = host
                .map(|h| h.url.trim())
                .filter(|u| !u.is_empty())
                .map(|u| {
                    if u.starts_with("//") {
                        format!("https:{u}")
                    } else {
                        u.to_string()
                    }
                })
                .unwrap_or_else(|| format!("https://cdn.7tv.app/emote/{}", e.id));

            let preferred_file = host.and_then(|h| {
                h.files
                    .iter()
                    .flatten()
                    .find(|f| f.name == "2x.webp")
                    .or_else(|| {
                        h.files
                            .iter()
                            .flatten()
                            .find(|f| f.width.is_some_and(|w| w > 0) && f.height.is_some_and(|h| h > 0))
                    })
            });

            let aspect_ratio = preferred_file
                .map(|f| compute_aspect_ratio(f.width, f.height))
                .unwrap_or(1.0);

            let url_2x = format!("{base}/2x.webp");
            let static_url_2x = if animated {
                let static_name = preferred_file
                    .and_then(|f| f.static_name.as_deref())
                    .map(str::trim)
                    .filter(|s| !s.is_empty() && s.ends_with(".webp"))
                    .unwrap_or("2x_static.webp");
                Some(format!("{base}/{static_name}"))
            } else {
                Some(url_2x.clone())
            };

            EmoteInfo {
                id: e.id,
                code: e.name,
                provider: EmoteProvider::SevenTv,
                url_1x: format!("{base}/1x.webp"),
                url_2x,
                url_3x: format!("{base}/3x.webp"),
                static_url_2x,
                aspect_ratio,
                is_animated: animated,
                zero_width: (e.flags & 1) != 0,
            }
        })
        .collect()
}

async fn fetch_7tv_global(http: &reqwest::Client) -> Vec<EmoteInfo> {
    get_json_soft::<SevenTvEmoteSet>(http, "https://7tv.io/v3/emote-sets/global")
        .await
        .map(|s| convert_7tv(s.emotes))
        .unwrap_or_default()
}

async fn fetch_7tv_channel(http: &reqwest::Client, channel_id: Option<&str>) -> Vec<EmoteInfo> {
    let Some(id) = channel_id else {
        return Vec::new();
    };
    let url = format!("https://7tv.io/v3/users/twitch/{id}");
    get_json_soft::<SevenTvUserResp>(http, &url)
        .await
        .and_then(|u| u.emote_set)
        .map(|s| convert_7tv(s.emotes))
        .unwrap_or_default()
}

#[derive(Deserialize)]
struct BttvEmote {
    id: String,
    code: String,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    animated: bool,
    #[serde(default)]
    width: Option<u32>,
    #[serde(default)]
    height: Option<u32>,
}

#[derive(Deserialize)]
struct BttvChannelResp {
    #[serde(rename = "channelEmotes", default, deserialize_with = "crate::deserialize_null_default")]
    channel_emotes: Vec<BttvEmote>,
    #[serde(rename = "sharedEmotes", default, deserialize_with = "crate::deserialize_null_default")]
    shared_emotes: Vec<BttvEmote>,
}

fn convert_bttv(list: Vec<BttvEmote>) -> Vec<EmoteInfo> {
    list.into_iter()
        .map(|e| {
            let url_2x = format!("https://cdn.betterttv.net/emote/{}/2x.webp", e.id);
            let static_url_2x = if e.animated {
                Some(format!("https://cdn.betterttv.net/emote/{}/static/2x.webp", e.id))
            } else {
                Some(url_2x.clone())
            };
            let aspect_ratio = compute_aspect_ratio(e.width, e.height);
            EmoteInfo {
                url_1x: format!("https://cdn.betterttv.net/emote/{}/1x.webp", e.id),
                url_2x,
                url_3x: format!("https://cdn.betterttv.net/emote/{}/3x.webp", e.id),
                static_url_2x,
                aspect_ratio,
                id: e.id,
                code: e.code,
                provider: EmoteProvider::Bttv,
                is_animated: e.animated,
                zero_width: false,
            }
        })
        .collect()
}

async fn fetch_bttv_global(http: &reqwest::Client) -> Vec<EmoteInfo> {
    get_json_soft::<Vec<BttvEmote>>(http, "https://api.betterttv.net/3/cached/emotes/global")
        .await
        .map(convert_bttv)
        .unwrap_or_default()
}

async fn fetch_bttv_channel(http: &reqwest::Client, channel_id: Option<&str>) -> Vec<EmoteInfo> {
    let Some(id) = channel_id else {
        return Vec::new();
    };
    let url = format!("https://api.betterttv.net/3/cached/users/twitch/{id}");
    get_json_soft::<BttvChannelResp>(http, &url)
        .await
        .map(|mut r| {
            r.channel_emotes.append(&mut r.shared_emotes);
            convert_bttv(r.channel_emotes)
        })
        .unwrap_or_default()
}

#[derive(Deserialize)]
struct FfzResp {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    sets: HashMap<String, FfzSet>,
}

#[derive(Deserialize)]
struct FfzSet {
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    emoticons: Vec<FfzEmoticon>,
}

#[derive(Deserialize)]
struct FfzEmoticon {
    id: u64,
    name: String,
    #[serde(default)]
    width: Option<u32>,
    #[serde(default)]
    height: Option<u32>,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    urls: HashMap<String, Option<String>>,
    #[serde(default)]
    animated: Option<HashMap<String, Option<String>>>,
}

fn convert_ffz(resp: FfzResp) -> Vec<EmoteInfo> {
    let mut out = Vec::new();
    for set in resp.sets.into_values() {
        for e in set.emoticons {
            let anim_non_empty = e
                .animated
                .as_ref()
                .filter(|m| m.values().any(|v| v.as_deref().is_some_and(|s| !s.is_empty())));
            let is_animated = anim_non_empty.is_some();
            let source = anim_non_empty.unwrap_or(&e.urls);
            let get_from = |map: &HashMap<String, Option<String>>, k: &str| -> String {
                map.get(k)
                    .and_then(|v| v.as_deref())
                    .unwrap_or_default()
                    .to_string()
            };
            let u1 = get_from(source, "1");
            let u2 = {
                let v = get_from(source, "2");
                if v.is_empty() { u1.clone() } else { v }
            };
            let u3 = {
                let v = get_from(source, "4");
                if v.is_empty() { u2.clone() } else { v }
            };
            if u2.is_empty() {
                continue;
            }
            let static_u2 = {
                let s2 = get_from(&e.urls, "2");
                let chosen = if s2.is_empty() { get_from(&e.urls, "1") } else { s2 };
                if chosen.is_empty() {
                    Some(normalize_https(&u2))
                } else {
                    Some(normalize_https(&chosen))
                }
            };
            out.push(EmoteInfo {
                id: e.id.to_string(),
                code: e.name,
                provider: EmoteProvider::Ffz,
                url_1x: normalize_https(&u1),
                url_2x: normalize_https(&u2),
                url_3x: normalize_https(&u3),
                static_url_2x: static_u2,
                aspect_ratio: compute_aspect_ratio(e.width, e.height),
                is_animated,
                zero_width: false,
            });
        }
    }
    out
}

fn normalize_https(url: &str) -> String {
    if url.starts_with("//") {
        format!("https:{url}")
    } else {
        url.to_string()
    }
}

async fn fetch_ffz_global(http: &reqwest::Client) -> Vec<EmoteInfo> {
    get_json_soft::<FfzResp>(http, "https://api.frankerfacez.com/v1/set/global")
        .await
        .map(convert_ffz)
        .unwrap_or_default()
}

async fn fetch_ffz_channel(http: &reqwest::Client, channel_id: Option<&str>) -> Vec<EmoteInfo> {
    let Some(id) = channel_id else {
        return Vec::new();
    };
    let url = format!("https://api.frankerfacez.com/v1/room/id/{id}");
    get_json_soft::<FfzResp>(http, &url)
        .await
        .map(convert_ffz)
        .unwrap_or_default()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tokenizes_twitch_native_and_third_party_emotes_with_unicode() {
        let mut catalog = EmoteCatalog::new();
        catalog.insert(EmoteInfo {
            id: "abc".into(),
            code: "KEKW".into(),
            provider: EmoteProvider::SevenTv,
            url_1x: "https://cdn.7tv.app/emote/abc/1x.webp".into(),
            url_2x: "https://cdn.7tv.app/emote/abc/2x.webp".into(),
            url_3x: "https://cdn.7tv.app/emote/abc/3x.webp".into(),
            static_url_2x: Some("https://cdn.7tv.app/emote/abc/2x.webp".into()),
            aspect_ratio: 1.0,
            is_animated: false,
            zero_width: false,
        });

        // "🔥 Kappa hello KEKW!" -> chars: '🔥'(0) ' '(1) 'K'(2)..'a'(6)
        let segs = tokenize_message("🔥 Kappa hello KEKW", Some("25:2-6"), &catalog);
        assert_eq!(segs.len(), 4);
        assert_eq!(segs[0], ChatSegment::Text { text: "🔥 ".into() });
        assert!(matches!(
            &segs[1],
            ChatSegment::Emote { code, provider: EmoteProvider::Twitch, .. } if code == "Kappa"
        ));
        assert_eq!(segs[2], ChatSegment::Text { text: " hello ".into() });
        assert!(matches!(
            &segs[3],
            ChatSegment::Emote { code, provider: EmoteProvider::SevenTv, .. } if code == "KEKW"
        ));
    }

    #[test]
    fn retokenizes_buffered_message_when_channel_emotes_arrive() {
        let mut msg = crate::models::ChatMessage {
            id: "1".into(),
            channel: "test".into(),
            user_id: "1".into(),
            login: "mod".into(),
            display_name: "StreamElements".into(),
            color_hex: None,
            badges: Vec::new(),
            segments: tokenize_message("happi xdd AlienDance", None, &EmoteCatalog::new()),
            raw_text: "happi xdd AlienDance".into(),
            timestamp_ms: 0,
            is_action: false,
            is_system: false,
        };
        assert_eq!(msg.segments.len(), 1);

        let mut catalog = EmoteCatalog::new();
        for code in ["happi", "xdd", "AlienDance"] {
            catalog.insert(EmoteInfo {
                id: code.into(),
                code: code.into(),
                provider: EmoteProvider::SevenTv,
                url_1x: format!("https://cdn.7tv.app/emote/{code}/1x.webp"),
                url_2x: format!("https://cdn.7tv.app/emote/{code}/2x.webp"),
                url_3x: format!("https://cdn.7tv.app/emote/{code}/3x.webp"),
                static_url_2x: Some(format!("https://cdn.7tv.app/emote/{code}/2x_static.webp")),
                aspect_ratio: 2.0,
                is_animated: true,
                zero_width: false,
            });
        }

        assert!(retokenize_message(&mut msg, None, &catalog));
        let emote_count = msg
            .segments
            .iter()
            .filter(|s| matches!(s, ChatSegment::Emote { .. }))
            .count();
        assert_eq!(emote_count, 3);
    }

    #[test]
    fn deserializes_ffz_and_7tv_payloads_with_explicit_nulls() {
        let ffz_json = r#"{"sets":{"3":{"emoticons":[{"id":25,"name":"CatJam","urls":{"1":"//cdn.frankerfacez.com/emote/25/1","2":null,"4":null},"animated":null}]}}}"#;
        let ffz: FfzResp = serde_json::from_str(ffz_json).expect("ffz with null urls");
        let converted = convert_ffz(ffz);
        assert_eq!(converted.len(), 1);
        assert_eq!(converted[0].code, "CatJam");
        assert_eq!(converted[0].url_2x, "https://cdn.frankerfacez.com/emote/25/1");

        let stv_json = r#"{"emote_set":{"emotes":null}}"#;
        let stv: SevenTvUserResp = serde_json::from_str(stv_json).expect("7tv with null emotes");
        assert!(stv.emote_set.expect("set present").emotes.is_empty());

        let bttv_json = r#"{"channelEmotes":null,"sharedEmotes":null}"#;
        let bttv: BttvChannelResp = serde_json::from_str(bttv_json).expect("bttv with nulls");
        assert!(bttv.channel_emotes.is_empty());
        assert!(bttv.shared_emotes.is_empty());
    }

    #[test]
    fn computes_and_clamps_emote_aspect_ratio_safely() {
        assert!((compute_aspect_ratio(Some(128), Some(64)) - 2.0).abs() < 1e-5);
        assert!((compute_aspect_ratio(Some(600), Some(32)) - MAX_EMOTE_ASPECT_RATIO).abs() < 1e-5);
        assert!((compute_aspect_ratio(Some(10), Some(100)) - MIN_EMOTE_ASPECT_RATIO).abs() < 1e-5);
        assert!((compute_aspect_ratio(None, Some(64)) - 1.0).abs() < 1e-5);
        assert!((compute_aspect_ratio(Some(64), None) - 1.0).abs() < 1e-5);
        assert!((compute_aspect_ratio(Some(0), Some(64)) - 1.0).abs() < 1e-5);
        assert!((compute_aspect_ratio(Some(64), Some(0)) - 1.0).abs() < 1e-5);
    }

    #[test]
    fn extracts_wide_dimensions_and_static_urls_from_7tv_ffz_and_twitch() {
        let stv_json = r#"{
            "emotes": [
                {
                    "id": "wide1",
                    "name": "widepeepoHappy",
                    "flags": 0,
                    "data": {
                        "animated": true,
                        "host": {
                            "url": "//cdn.7tv.app/emote/wide1",
                            "files": [
                                null,
                                { "name": "2x.webp", "static_name": "2x_static.webp", "width": 192, "height": 64 }
                            ]
                        }
                    }
                },
                {
                    "id": "nullsize",
                    "name": "NullSize",
                    "flags": null,
                    "data": {
                        "animated": false,
                        "host": {
                            "url": "//cdn.7tv.app/emote/nullsize",
                            "files": [
                                { "name": "2x.webp", "static_name": null, "width": null, "height": 0 }
                            ]
                        }
                    }
                }
            ]
        }"#;
        let parsed: SevenTvEmoteSet = serde_json::from_str(stv_json).expect("valid 7tv set");
        let converted = convert_7tv(parsed.emotes);
        assert_eq!(converted.len(), 2);
        assert!((converted[0].aspect_ratio - 3.0).abs() < 1e-5);
        assert_eq!(
            converted[0].static_url_2x.as_deref(),
            Some("https://cdn.7tv.app/emote/wide1/2x_static.webp")
        );
        assert_eq!(
            select_emote_url(&converted[0].url_2x, converted[0].static_url_2x.as_deref(), false),
            "https://cdn.7tv.app/emote/wide1/2x_static.webp"
        );
        assert_eq!(
            select_emote_url(&converted[0].url_2x, converted[0].static_url_2x.as_deref(), true),
            "https://cdn.7tv.app/emote/wide1/2x.webp"
        );
        assert!((converted[1].aspect_ratio - 1.0).abs() < 1e-5);

        let segs = tokenize_message("Kappa", Some("25:0-4"), &EmoteCatalog::new());
        assert_eq!(segs.len(), 1);
        match &segs[0] {
            ChatSegment::Emote { url, static_url, aspect_ratio, .. } => {
                assert!(url.contains("/default/dark/2.0"));
                assert_eq!(
                    static_url.as_deref(),
                    Some("https://static-cdn.jtvnw.net/emoticons/v2/25/static/dark/2.0")
                );
                assert!((*aspect_ratio - 1.0).abs() < 1e-5);
            }
            _ => panic!("expected twitch emote"),
        }
    }
}
