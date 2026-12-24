use crate::config::{TWITCH_GQL_URL, TWITCH_USHER_HLS_BASE, TWITCH_WEB_CLIENT_ID};
use crate::error::CoreError;
use crate::models::{ResolvedStream, StreamVariant};
use serde_json::json;
use std::collections::HashMap;
use std::future::Future;
use std::pin::Pin;
use std::sync::Arc;

pub type BoxFuture<'a, T> = Pin<Box<dyn Future<Output = T> + Send + 'a>>;

/// Modular contract separating HLS playlist discovery from specific Twitch endpoints.
pub trait StreamResolver: Send + Sync {
    fn name(&self) -> &'static str;

    fn resolve_live_stream<'a>(
        &'a self,
        channel_login: &'a str,
        oauth_token: Option<&'a str>,
    ) -> BoxFuture<'a, Result<ResolvedStream, CoreError>>;
}

/// Primary resolver using Twitch GQL `streamPlaybackAccessToken` + Usher HLS master playlist.
pub struct TwitchGqlStreamResolver {
    http: reqwest::Client,
    client_id: String,
    player_type: &'static str,
}

impl TwitchGqlStreamResolver {
    pub fn new(http: reqwest::Client) -> Self {
        Self {
            http,
            client_id: TWITCH_WEB_CLIENT_ID.to_string(),
            player_type: "site",
        }
    }

    pub fn with_player_type(http: reqwest::Client, player_type: &'static str) -> Self {
        Self {
            http,
            client_id: TWITCH_WEB_CLIENT_ID.to_string(),
            player_type,
        }
    }

    /// Builds an unauthenticated GQL PlaybackAccessToken request.
    /// Deliberately omits third-party `Authorization: OAuth` tokens because Twitch GQL
    /// rejects any OAuth token that does not match `TWITCH_WEB_CLIENT_ID` with HTTP 401.
    fn build_playback_token_request(&self, login: &str) -> reqwest::RequestBuilder {
        let gql = r#"
            query PlaybackAccessToken($login: String!, $playerType: String!) {
                streamPlaybackAccessToken(
                    channelName: $login,
                    params: {
                        platform: "web",
                        playerBackend: "mediaplayer",
                        playerType: $playerType
                    }
                ) {
                    value
                    signature
                }
            }
        "#;

        self.http
            .post(TWITCH_GQL_URL)
            .header("Client-Id", &self.client_id)
            .json(&json!({
                "query": gql,
                "variables": {
                    "login": login,
                    "playerType": self.player_type
                }
            }))
    }
}

impl StreamResolver for TwitchGqlStreamResolver {
    fn name(&self) -> &'static str {
        if self.player_type == "embed" {
            "twitch-gql-embed"
        } else {
            "twitch-gql-site"
        }
    }

    fn resolve_live_stream<'a>(
        &'a self,
        channel_login: &'a str,
        _oauth_token: Option<&'a str>,
    ) -> BoxFuture<'a, Result<ResolvedStream, CoreError>> {
        Box::pin(async move {
            let login = channel_login.trim().trim_start_matches('#').to_ascii_lowercase();
            if login.is_empty() {
                return Err(CoreError::InvalidInput("channel login cannot be empty".into()));
            }

            let req = self.build_playback_token_request(&login);
            let resp = req.send().await?;
            let status = resp.status();
            let body = resp.text().await?;
            if !status.is_success() {
                return Err(CoreError::HttpStatus {
                    status: status.as_u16(),
                    message: body,
                });
            }

            let parsed: serde_json::Value = serde_json::from_str(&body)?;
            let token_obj = parsed
                .pointer("/data/streamPlaybackAccessToken")
                .filter(|v| !v.is_null())
                .ok_or_else(|| CoreError::StreamUnavailable("missing playback access token".into()))?;

            let sig = token_obj
                .get("signature")
                .and_then(|v| v.as_str())
                .ok_or_else(|| CoreError::Decode("missing playback token signature".into()))?;
            let value = token_obj
                .get("value")
                .and_then(|v| v.as_str())
                .ok_or_else(|| CoreError::Decode("missing playback token value".into()))?;

            let p_rand = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| (d.subsec_nanos() % 9_000_000) + 1_000_000)
                .unwrap_or(1_234_567);

            let mut master_url = reqwest::Url::parse(&format!(
                "{TWITCH_USHER_HLS_BASE}/{login}.m3u8"
            ))
            .map_err(|e| CoreError::StreamUnavailable(e.to_string()))?;

            master_url
                .query_pairs_mut()
                .append_pair("allow_source", "true")
                .append_pair("allow_audio_only", "true")
                .append_pair("fast_bread", "true")
                .append_pair("player_backend", "mediaplayer")
                .append_pair("playlist_include_framerate", "true")
                .append_pair("sig", sig)
                .append_pair("token", value)
                .append_pair("p", &p_rand.to_string());

            let usher_resp = self.http.get(master_url.clone()).send().await?;
            let usher_status = usher_resp.status();
            let playlist_text = usher_resp.text().await?;

            if usher_status.as_u16() == 404 {
                return Err(CoreError::ChannelOffline(login));
            }
            if !usher_status.is_success() {
                return Err(CoreError::StreamUnavailable(format!(
                    "usher returned HTTP {}: {}",
                    usher_status.as_u16(),
                    playlist_text.chars().take(160).collect::<String>()
                )));
            }

            let variants = parse_hls_master_playlist(&playlist_text);
            if variants.is_empty() {
                return Err(CoreError::StreamUnavailable(
                    "master playlist contained no playable variants".into(),
                ));
            }

            Ok(ResolvedStream {
                channel_login: login,
                master_playlist_url: master_url.to_string(),
                variants,
                resolver_name: self.name().to_string(),
            })
        })
    }
}

/// Ordered fallback resolver chain: tries each `StreamResolver` until one succeeds.
pub struct FallbackStreamResolver {
    resolvers: Vec<Arc<dyn StreamResolver>>,
}

impl FallbackStreamResolver {
    pub fn new(resolvers: Vec<Arc<dyn StreamResolver>>) -> Self {
        Self { resolvers }
    }

    pub fn default_chain(http: reqwest::Client) -> Self {
        let primary: Arc<dyn StreamResolver> = Arc::new(TwitchGqlStreamResolver::new(http.clone()));
        let secondary: Arc<dyn StreamResolver> =
            Arc::new(TwitchGqlStreamResolver::with_player_type(http, "embed"));
        Self::new(vec![primary, secondary])
    }
}

impl StreamResolver for FallbackStreamResolver {
    fn name(&self) -> &'static str {
        "fallback-chain"
    }

    fn resolve_live_stream<'a>(
        &'a self,
        channel_login: &'a str,
        oauth_token: Option<&'a str>,
    ) -> BoxFuture<'a, Result<ResolvedStream, CoreError>> {
        Box::pin(async move {
            let mut last_err: Option<CoreError> = None;
            for resolver in &self.resolvers {
                match resolver.resolve_live_stream(channel_login, oauth_token).await {
                    Ok(stream) => return Ok(stream),
                    Err(CoreError::ChannelOffline(ch)) => return Err(CoreError::ChannelOffline(ch)),
                    Err(err) => {
                        tracing::warn!(resolver = resolver.name(), error = %err, "stream resolver attempt failed");
                        last_err = Some(err);
                    }
                }
            }
            Err(last_err.unwrap_or_else(|| {
                CoreError::StreamUnavailable("no stream resolvers configured".into())
            }))
        })
    }
}

/// Parses an RFC 8216 HLS master playlist into sorted `StreamVariant` entries.
pub fn parse_hls_master_playlist(playlist: &str) -> Vec<StreamVariant> {
    let mut media_names: HashMap<String, String> = HashMap::new();
    let mut variants = Vec::new();
    let mut pending_inf: Option<HashMap<String, String>> = None;

    for raw_line in playlist.lines() {
        let line = raw_line.trim();
        if line.is_empty() {
            continue;
        }
        if let Some(rest) = line.strip_prefix("#EXT-X-MEDIA:") {
            let attrs = parse_m3u8_attributes(rest);
            if let (Some(group_id), Some(name)) = (attrs.get("GROUP-ID"), attrs.get("NAME")) {
                media_names.insert(group_id.clone(), name.clone());
            }
        } else if let Some(rest) = line.strip_prefix("#EXT-X-STREAM-INF:") {
            pending_inf = Some(parse_m3u8_attributes(rest));
        } else if !line.starts_with('#')
            && let Some(attrs) = pending_inf.take()
        {
            let video_group = attrs.get("VIDEO").cloned().unwrap_or_default();
            let is_audio_only = video_group.eq_ignore_ascii_case("audio_only")
                || attrs.get("RESOLUTION").is_none_or(|r| r.is_empty());

            let (width, height) = attrs
                .get("RESOLUTION")
                .and_then(|res| res.split_once('x'))
                .and_then(|(w, h)| Some((w.parse::<u32>().ok()?, h.parse::<u32>().ok()?)))
                .unwrap_or((0, 0));

            let fps = attrs
                .get("FRAME-RATE")
                .and_then(|v| v.parse::<f32>().ok())
                .unwrap_or(0.0);

            let bandwidth = attrs
                .get("BANDWIDTH")
                .and_then(|v| v.parse::<u64>().ok())
                .unwrap_or(0);

            let name = media_names
                .get(&video_group)
                .cloned()
                .filter(|n| !n.is_empty())
                .unwrap_or_else(|| {
                    if is_audio_only {
                        "Audio Only".to_string()
                    } else if height > 0 && fps >= 50.0 {
                        format!("{height}p{}", fps.round() as u32)
                    } else if height > 0 {
                        format!("{height}p")
                    } else {
                        video_group
                    }
                });

            variants.push(StreamVariant {
                name,
                bandwidth,
                width,
                height,
                fps,
                url: line.to_string(),
                is_audio_only,
            });
        }
    }

    // Highest quality first, audio-only last.
    variants.sort_by(|a, b| {
        a.is_audio_only
            .cmp(&b.is_audio_only)
            .then_with(|| b.height.cmp(&a.height))
            .then_with(|| b.bandwidth.cmp(&a.bandwidth))
    });
    variants
}

fn parse_m3u8_attributes(input: &str) -> HashMap<String, String> {
    let mut map = HashMap::new();
    let bytes = input.as_bytes();
    let mut i = 0;

    while i < bytes.len() {
        while i < bytes.len() && (bytes[i] == b',' || bytes[i] == b' ') {
            i += 1;
        }
        let key_start = i;
        while i < bytes.len() && bytes[i] != b'=' {
            i += 1;
        }
        if i >= bytes.len() {
            break;
        }
        let key = input[key_start..i].trim().to_string();
        i += 1; // skip '='

        let val = if i < bytes.len() && bytes[i] == b'"' {
            i += 1;
            let val_start = i;
            while i < bytes.len() && bytes[i] != b'"' {
                i += 1;
            }
            let s = input[val_start..i].to_string();
            if i < bytes.len() {
                i += 1;
            }
            s
        } else {
            let val_start = i;
            while i < bytes.len() && bytes[i] != b',' {
                i += 1;
            }
            input[val_start..i].trim().to_string()
        };

        if !key.is_empty() {
            map.insert(key, val);
        }
    }

    map
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_twitch_hls_master_playlist() {
        let sample = r#"#EXTM3U
#EXT-X-TWITCH-INFO:NODE="video-edge"
#EXT-X-MEDIA:TYPE=VIDEO,GROUP-ID="chunked",NAME="1080p60 (source)",AUTOSELECT=YES,DEFAULT=YES
#EXT-X-STREAM-INF:BANDWIDTH=6500000,RESOLUTION=1920x1080,CODECS="avc1.64002A,mp4a.40.2",VIDEO="chunked",FRAME-RATE=60.000
https://video-weaver.example/v1/playlist/1080.m3u8
#EXT-X-MEDIA:TYPE=VIDEO,GROUP-ID="720p60",NAME="720p60",AUTOSELECT=YES,DEFAULT=YES
#EXT-X-STREAM-INF:BANDWIDTH=3200000,RESOLUTION=1280x720,CODECS="avc1.4D401F,mp4a.40.2",VIDEO="720p60",FRAME-RATE=60.000
https://video-weaver.example/v1/playlist/720.m3u8
#EXT-X-MEDIA:TYPE=VIDEO,GROUP-ID="audio_only",NAME="audio_only",AUTOSELECT=NO,DEFAULT=NO
#EXT-X-STREAM-INF:BANDWIDTH=160000,CODECS="mp4a.40.2",VIDEO="audio_only"
https://video-weaver.example/v1/playlist/audio.m3u8
"#;

        let variants = parse_hls_master_playlist(sample);
        assert_eq!(variants.len(), 3);
        assert_eq!(variants[0].name, "1080p60 (source)");
        assert_eq!(variants[0].width, 1920);
        assert_eq!(variants[0].height, 1080);
        assert!(!variants[0].is_audio_only);
        assert_eq!(variants[1].name, "720p60");
        assert!(variants[2].is_audio_only);
    }

    #[test]
    fn gql_playback_request_never_attaches_authorization_header() {
        let http = crate::http::build_http_client().expect("http client");
        let resolver = TwitchGqlStreamResolver::new(http);
        let req = resolver
            .build_playback_token_request("shroud")
            .build()
            .expect("valid request");
        assert!(req.headers().get("Authorization").is_none());
        assert_eq!(
            req.headers().get("Client-Id").and_then(|v| v.to_str().ok()),
            Some(TWITCH_WEB_CLIENT_ID)
        );
    }
}
