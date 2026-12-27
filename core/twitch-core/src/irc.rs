use crate::config::TWITCH_IRC_WS_URL;
use crate::emotes::{
    fetch_channel_emotes, fetch_global_emotes, retokenize_message, tokenize_message, EmoteCatalog,
};
use crate::error::CoreError;
use crate::http::build_rustls_config;
use crate::models::{ChatBadge, ChatConnectionState, ChatEvent, ChatMessage, ChatRoomState};
use crate::ring_buffer::{RingBuffer, DEFAULT_CHAT_CAPACITY};
use futures_util::{SinkExt, StreamExt};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use tokio::sync::{mpsc, Mutex, RwLock};
use tokio_tungstenite::tungstenite::Message;
use tokio_tungstenite::Connector;

const PING_INTERVAL_SECS: u64 = 45;
const READ_IDLE_TIMEOUT_SECS: u64 = 95;
const WS_CONNECT_TIMEOUT_SECS: u64 = 15;

static NEXT_FALLBACK_ID: AtomicU64 = AtomicU64::new(1);

fn next_fallback_id(prefix: &str) -> String {
    let seq = NEXT_FALLBACK_ID.fetch_add(1, Ordering::Relaxed);
    format!("{prefix}-{}-{seq}", now_millis())
}

#[derive(Debug, Clone)]
pub struct ChatAuth {
    pub login: String,
    pub access_token: String,
}

#[derive(Debug)]
enum OutboundCommand {
    SendPrivMsg(String),
    Shutdown,
}

#[derive(Debug, Clone)]
struct BufferedMessage {
    message: ChatMessage,
    twitch_emotes_tag: Option<String>,
}

/// Handle to an active Twitch IRC chat session backed by a bounded ring buffer.
pub struct ChatSessionHandle {
    channel: String,
    can_send: bool,
    cmd_tx: mpsc::Sender<OutboundCommand>,
    event_rx: Mutex<mpsc::Receiver<ChatEvent>>,
    history: Arc<RwLock<RingBuffer<BufferedMessage>>>,
    state: Arc<RwLock<ChatConnectionState>>,
}

impl ChatSessionHandle {
    pub fn channel(&self) -> &str {
        &self.channel
    }

    pub fn can_send(&self) -> bool {
        self.can_send
    }

    pub async fn connection_state(&self) -> ChatConnectionState {
        *self.state.read().await
    }

    pub async fn history_snapshot(&self) -> Vec<ChatMessage> {
        self.history
            .read()
            .await
            .iter()
            .map(|entry| entry.message.clone())
            .collect()
    }

    pub async fn send_message(&self, text: &str) -> Result<(), CoreError> {
        if !self.can_send {
            return Err(CoreError::Unauthorized(
                "Sign in with Twitch to send chat messages".into(),
            ));
        }
        let cleaned = text.replace(['\r', '\n'], " ");
        let trimmed = cleaned.trim();
        if trimmed.is_empty() {
            return Err(CoreError::InvalidInput("message cannot be empty".into()));
        }
        self.cmd_tx
            .send(OutboundCommand::SendPrivMsg(trimmed.to_string()))
            .await
            .map_err(|_| CoreError::Irc("chat session is closed".into()))
    }

    /// Waits up to `max_wait` and drains up to `max_items` events in one batch
    /// to prevent chatty FFI round-trips in high-velocity channels.
    pub async fn next_batch(&self, max_wait: Duration, max_items: usize) -> Vec<ChatEvent> {
        let cap = max_items.clamp(1, 100);
        let mut rx = self.event_rx.lock().await;
        let mut batch = Vec::with_capacity(cap.min(32));

        match tokio::time::timeout(max_wait, rx.recv()).await {
            Ok(Some(first)) => batch.push(first),
            _ => return batch,
        }

        // Briefly coalesce bursts arriving within 35ms without stalling quiet chats.
        let deadline = tokio::time::Instant::now() + Duration::from_millis(35);
        while batch.len() < cap {
            match rx.try_recv() {
                Ok(ev) => batch.push(ev),
                Err(mpsc::error::TryRecvError::Empty) => {
                    let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
                    if remaining.is_zero() {
                        break;
                    }
                    match tokio::time::timeout(remaining, rx.recv()).await {
                        Ok(Some(ev)) => batch.push(ev),
                        _ => break,
                    }
                }
                Err(mpsc::error::TryRecvError::Disconnected) => break,
            }
        }
        batch
    }

    pub async fn close(&self) {
        let _ = self.cmd_tx.send(OutboundCommand::Shutdown).await;
    }
}

pub fn spawn_chat_session(
    http: reqwest::Client,
    global_emotes: Arc<RwLock<EmoteCatalog>>,
    channel_login: String,
    broadcaster_id: Option<String>,
    auth: Option<ChatAuth>,
    capacity: usize,
) -> ChatSessionHandle {
    let channel = channel_login
        .trim()
        .trim_start_matches('#')
        .to_ascii_lowercase();
    let can_send = auth.is_some();

    let (cmd_tx, cmd_rx) = mpsc::channel::<OutboundCommand>(32);
    let (event_tx, event_rx) = mpsc::channel::<ChatEvent>(512);
    let history = Arc::new(RwLock::new(RingBuffer::<BufferedMessage>::new(if capacity == 0 {
        DEFAULT_CHAT_CAPACITY
    } else {
        capacity
    })));
    let state = Arc::new(RwLock::new(ChatConnectionState::Connecting));
    let initial_global = global_emotes
        .try_read()
        .map(|g| g.clone())
        .unwrap_or_default();
    let catalog = Arc::new(RwLock::new(initial_global));

    // Fetch channel emotes (and ensure global emotes are warm) without delaying IRC.
    // Once loaded, retroactively re-tokenize already-buffered messages and push a refresh.
    let emote_catalog_ref = Arc::clone(&catalog);
    let history_for_emotes = Arc::clone(&history);
    let event_tx_for_emotes = event_tx.clone();
    let http_emotes = http.clone();
    let ch_for_emotes = channel.clone();
    tokio::spawn(async move {
        let global_fut = async {
            let existing = global_emotes.read().await;
            if existing.is_empty() {
                drop(existing);
                let fetched = fetch_global_emotes(&http_emotes).await;
                if !fetched.is_empty() {
                    *global_emotes.write().await = fetched.clone();
                }
                fetched
            } else {
                existing.clone()
            }
        };

        let channel_fut = async {
            let resolved_id = match broadcaster_id {
                Some(id) if !id.trim().is_empty() => Some(id),
                _ => crate::helix::resolve_broadcaster_id(&http_emotes, &ch_for_emotes).await,
            };
            fetch_channel_emotes(&http_emotes, resolved_id.as_deref()).await
        };

        let (mut merged, channel_set) = tokio::join!(global_fut, channel_fut);
        merged.merge_from(&channel_set);
        tracing::info!(channel = %ch_for_emotes, emotes = merged.len(), "loaded third-party emotes");
        *emote_catalog_ref.write().await = merged.clone();

        {
            let mut guard = history_for_emotes.write().await;
            let mut any_changed = false;
            for entry in guard.iter_mut() {
                if retokenize_message(&mut entry.message, entry.twitch_emotes_tag.as_deref(), &merged) {
                    any_changed = true;
                }
            }
            if any_changed {
                let messages = guard.iter().map(|e| e.message.clone()).collect::<Vec<_>>();
                // Non-blocking try_send inside write lock preserves strict FIFO ordering
                // between HistoryRefresh and subsequent Message events.
                let _ = event_tx_for_emotes.try_send(ChatEvent::HistoryRefresh(messages));
            }
        }
    });

    let task_channel = channel.clone();
    let task_history = Arc::clone(&history);
    let task_state = Arc::clone(&state);
    tokio::spawn(async move {
        run_irc_loop(
            task_channel,
            auth,
            cmd_rx,
            event_tx,
            task_history,
            task_state,
            catalog,
        )
        .await;
    });

    ChatSessionHandle {
        channel,
        can_send,
        cmd_tx,
        event_rx: Mutex::new(event_rx),
        history,
        state,
    }
}

async fn set_state(
    state: &Arc<RwLock<ChatConnectionState>>,
    tx: &mpsc::Sender<ChatEvent>,
    next: ChatConnectionState,
) {
    *state.write().await = next;
    let _ = tx.try_send(ChatEvent::StateChanged(next));
}

async fn wait_backoff_or_shutdown(
    backoff_secs: u64,
    cmd_rx: &mut mpsc::Receiver<OutboundCommand>,
) -> bool {
    let deadline = tokio::time::Instant::now() + Duration::from_secs(backoff_secs);
    loop {
        let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
        if remaining.is_zero() {
            return false;
        }
        tokio::select! {
            _ = tokio::time::sleep(remaining) => return false,
            cmd = cmd_rx.recv() => {
                if matches!(cmd, Some(OutboundCommand::Shutdown) | None) {
                    return true;
                }
            }
        }
    }
}

async fn push_and_emit_message(
    history: &Arc<RwLock<RingBuffer<BufferedMessage>>>,
    event_tx: &mpsc::Sender<ChatEvent>,
    message: ChatMessage,
    twitch_emotes_tag: Option<String>,
) {
    let mut guard = history.write().await;
    guard.push(BufferedMessage {
        message: message.clone(),
        twitch_emotes_tag,
    });
    // Pure non-blocking try_send under the write lock prevents HistoryRefresh/Message inversion.
    let _ = event_tx.try_send(ChatEvent::Message(Box::new(message)));
}

async fn run_irc_loop(
    channel: String,
    auth: Option<ChatAuth>,
    mut cmd_rx: mpsc::Receiver<OutboundCommand>,
    event_tx: mpsc::Sender<ChatEvent>,
    history: Arc<RwLock<RingBuffer<BufferedMessage>>>,
    state: Arc<RwLock<ChatConnectionState>>,
    catalog: Arc<RwLock<EmoteCatalog>>,
) {
    let mut backoff_secs = 1u64;

    loop {
        let tls_cfg = match build_rustls_config() {
            Ok(cfg) => Arc::new(cfg),
            Err(err) => {
                let _ = event_tx.try_send(ChatEvent::Notice(err.to_string()));
                set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
                return;
            }
        };

        let connector = Connector::Rustls(tls_cfg);
        let connect_outcome = tokio::select! {
            res = tokio::time::timeout(
                Duration::from_secs(WS_CONNECT_TIMEOUT_SECS),
                tokio_tungstenite::connect_async_tls_with_config(
                    TWITCH_IRC_WS_URL,
                    None,
                    false,
                    Some(connector),
                ),
            ) => Some(res),
            cmd = cmd_rx.recv() => {
                if matches!(cmd, Some(OutboundCommand::Shutdown) | None) {
                    set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
                    return;
                }
                None
            }
        };

        let (mut ws, _) = match connect_outcome {
            Some(Ok(Ok(pair))) => {
                backoff_secs = 1;
                pair
            }
            Some(Ok(Err(err))) => {
                tracing::warn!(channel = %channel, error = %err, "IRC connect failed");
                set_state(&state, &event_tx, ChatConnectionState::Reconnecting).await;
                if wait_backoff_or_shutdown(backoff_secs, &mut cmd_rx).await {
                    set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
                    return;
                }
                backoff_secs = (backoff_secs * 2).min(15);
                continue;
            }
            Some(Err(_)) => {
                tracing::warn!(channel = %channel, "IRC connect timed out");
                set_state(&state, &event_tx, ChatConnectionState::Reconnecting).await;
                if wait_backoff_or_shutdown(backoff_secs, &mut cmd_rx).await {
                    set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
                    return;
                }
                backoff_secs = (backoff_secs * 2).min(15);
                continue;
            }
            None => continue,
        };

        let (nick, pass) = match &auth {
            Some(a) => (
                a.login.trim().to_ascii_lowercase(),
                format!("oauth:{}", a.access_token.trim().trim_start_matches("oauth:")),
            ),
            None => {
                let suffix = now_millis() % 89_999 + 10_000;
                (format!("justinfan{suffix}"), "SCHMOOPIIE".to_string())
            }
        };

        let handshake = [
            "CAP REQ :twitch.tv/tags twitch.tv/commands".to_string(),
            format!("PASS {pass}"),
            format!("NICK {nick}"),
            format!("JOIN #{channel}"),
        ];

        let mut handshake_ok = true;
        for line in handshake {
            if ws.send(Message::Text(line.into())).await.is_err() {
                handshake_ok = false;
                break;
            }
        }
        if !handshake_ok {
            set_state(&state, &event_tx, ChatConnectionState::Reconnecting).await;
            if wait_backoff_or_shutdown(backoff_secs, &mut cmd_rx).await {
                set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
                return;
            }
            backoff_secs = (backoff_secs * 2).min(15);
            continue;
        }

        set_state(&state, &event_tx, ChatConnectionState::Connected).await;
        let mut room_state = ChatRoomState::default();
        let mut ping_interval = tokio::time::interval(Duration::from_secs(PING_INTERVAL_SECS));
        ping_interval.tick().await;
        let mut last_rx = tokio::time::Instant::now();

        let mut should_reconnect = false;
        loop {
            tokio::select! {
                _ = ping_interval.tick() => {
                    if last_rx.elapsed() > Duration::from_secs(READ_IDLE_TIMEOUT_SECS) {
                        tracing::warn!(channel = %channel, "IRC read idle timeout; reconnecting");
                        should_reconnect = true;
                        break;
                    }
                    if ws.send(Message::Text("PING :tmi.twitch.tv".into())).await.is_err() {
                        should_reconnect = true;
                        break;
                    }
                }
                cmd = cmd_rx.recv() => {
                    match cmd {
                        Some(OutboundCommand::SendPrivMsg(text)) => {
                            let wire = format!("PRIVMSG #{channel} :{text}");
                            if ws.send(Message::Text(wire.into())).await.is_err() {
                                should_reconnect = true;
                                break;
                            }
                            if let Some(a) = &auth {
                                let emotes_guard = catalog.read().await;
                                let local_msg = ChatMessage {
                                    id: next_fallback_id("local"),
                                    channel: channel.clone(),
                                    user_id: String::new(),
                                    login: a.login.clone(),
                                    display_name: a.login.clone(),
                                    color_hex: Some("#F4F4F5".to_string()),
                                    badges: Vec::new(),
                                    segments: tokenize_message(&text, None, &emotes_guard),
                                    raw_text: text,
                                    timestamp_ms: now_millis(),
                                    is_action: false,
                                    is_system: false,
                                };
                                drop(emotes_guard);
                                push_and_emit_message(&history, &event_tx, local_msg, None).await;
                            }
                        }
                        Some(OutboundCommand::Shutdown) | None => {
                            let _ = ws.close(None).await;
                            set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
                            return;
                        }
                    }
                }
                frame = ws.next() => {
                    last_rx = tokio::time::Instant::now();
                    match frame {
                        Some(Ok(Message::Text(payload))) => {
                            for raw_line in payload.split("\r\n") {
                                if raw_line.is_empty() {
                                    continue;
                                }
                                let Some(parsed) = parse_irc_line(raw_line) else {
                                    continue;
                                };
                                match parsed.command.as_str() {
                                    "PING" => {
                                        let target = parsed.trailing.as_deref().unwrap_or("tmi.twitch.tv");
                                        let _ = ws.send(Message::Text(format!("PONG :{target}").into())).await;
                                    }
                                    "RECONNECT" => {
                                        should_reconnect = true;
                                        break;
                                    }
                                    "PRIVMSG" => {
                                        let twitch_tag = parsed.tags.get("emotes").cloned();
                                        let emotes_guard = catalog.read().await;
                                        if let Some(msg) = build_privmsg(&channel, &parsed, &emotes_guard) {
                                            drop(emotes_guard);
                                            push_and_emit_message(&history, &event_tx, msg, twitch_tag).await;
                                        }
                                    }
                                    "NOTICE" => {
                                        if let Some(notice) = parsed
                                            .trailing
                                            .as_deref()
                                            .filter(|s| !s.trim().is_empty())
                                            .map(str::to_owned)
                                        {
                                            let sys_msg = build_system_message(&channel, &parsed, notice);
                                            push_and_emit_message(&history, &event_tx, sys_msg, None).await;
                                        }
                                    }
                                    "USERNOTICE" => {
                                        if let Some(sys) = parsed.tags.get("system-msg").filter(|s| !s.is_empty()) {
                                            let sys_msg = build_system_message(&channel, &parsed, sys.clone());
                                            push_and_emit_message(&history, &event_tx, sys_msg, None).await;
                                        }
                                    }
                                    "ROOMSTATE" => {
                                        if apply_roomstate_tags(&mut room_state, &parsed.tags) {
                                            let _ = event_tx.try_send(ChatEvent::RoomStateChanged(room_state));
                                        }
                                    }
                                    _ => {}
                                }
                            }
                            if should_reconnect {
                                break;
                            }
                        }
                        Some(Ok(Message::Ping(data))) => {
                            let _ = ws.send(Message::Pong(data)).await;
                        }
                        Some(Ok(Message::Close(_))) | Some(Err(_)) | None => {
                            should_reconnect = true;
                            break;
                        }
                        _ => {}
                    }
                }
            }
        }

        if !should_reconnect {
            set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
            return;
        }
        set_state(&state, &event_tx, ChatConnectionState::Reconnecting).await;
        if wait_backoff_or_shutdown(backoff_secs, &mut cmd_rx).await {
            set_state(&state, &event_tx, ChatConnectionState::Disconnected).await;
            return;
        }
        backoff_secs = (backoff_secs * 2).min(15);
    }
}

fn build_system_message(channel: &str, parsed: &ParsedIrcLine, text: String) -> ChatMessage {
    let id = parsed
        .tags
        .get("id")
        .filter(|s| !s.trim().is_empty())
        .cloned()
        .unwrap_or_else(|| next_fallback_id("sys"));
    ChatMessage {
        id,
        channel: channel.to_string(),
        user_id: String::new(),
        login: "twitch".to_string(),
        display_name: "System".to_string(),
        color_hex: None,
        badges: Vec::new(),
        segments: vec![crate::models::ChatSegment::Text { text: text.clone() }],
        raw_text: text,
        timestamp_ms: now_millis(),
        is_action: false,
        is_system: true,
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ParsedIrcLine {
    pub tags: HashMap<String, String>,
    pub prefix: Option<String>,
    pub command: String,
    pub params: Vec<String>,
    pub trailing: Option<String>,
}

/// Pure IRCv3 line parser with tag unescaping.
pub fn parse_irc_line(line: &str) -> Option<ParsedIrcLine> {
    let mut rest = line.trim_end_matches(['\r', '\n']);
    if rest.is_empty() {
        return None;
    }

    let mut tags = HashMap::new();
    if let Some(after_at) = rest.strip_prefix('@') {
        let (tag_part, remainder) = after_at.split_once(' ')?;
        for pair in tag_part.split(';') {
            if let Some((k, v)) = pair.split_once('=') {
                tags.insert(k.to_string(), unescape_irc_tag(v));
            } else if !pair.is_empty() {
                tags.insert(pair.to_string(), String::new());
            }
        }
        rest = remainder.trim_start();
    }

    let mut prefix = None;
    if let Some(after_colon) = rest.strip_prefix(':') {
        let (pref, remainder) = after_colon.split_once(' ')?;
        prefix = Some(pref.to_string());
        rest = remainder.trim_start();
    }

    let (head, trailing) = match rest.split_once(" :") {
        Some((h, t)) => (h, Some(t.to_string())),
        None => (rest, None),
    };

    let mut parts = head.split_whitespace();
    let command = parts.next()?.to_string();
    let params = parts.map(ToString::to_string).collect();

    Some(ParsedIrcLine {
        tags,
        prefix,
        command,
        params,
        trailing,
    })
}

fn unescape_irc_tag(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    let mut chars = value.chars();
    while let Some(ch) = chars.next() {
        if ch == '\\' {
            match chars.next() {
                Some(':') => out.push(';'),
                Some('s') => out.push(' '),
                Some('\\') => out.push('\\'),
                Some('r') => out.push('\r'),
                Some('n') => out.push('\n'),
                Some(other) => out.push(other),
                None => {}
            }
        } else {
            out.push(ch);
        }
    }
    out
}

fn build_privmsg(
    channel: &str,
    parsed: &ParsedIrcLine,
    catalog: &EmoteCatalog,
) -> Option<ChatMessage> {
    let raw_trailing = parsed.trailing.as_deref()?;
    let (is_action, text) = if let Some(inner) = raw_trailing
        .strip_prefix("\x01ACTION ")
        .and_then(|s| s.strip_suffix('\x01'))
    {
        (true, inner)
    } else {
        (false, raw_trailing)
    };

    let login = parsed
        .prefix
        .as_deref()
        .and_then(|p| p.split('!').next())
        .unwrap_or("anonymous")
        .to_string();

    let display_name = parsed
        .tags
        .get("display-name")
        .filter(|s| !s.is_empty())
        .cloned()
        .unwrap_or_else(|| login.clone());

    let color_hex = parsed
        .tags
        .get("color")
        .filter(|s| s.starts_with('#') && s.len() == 7)
        .cloned();

    let badges = parsed
        .tags
        .get("badges")
        .map(|b| parse_badges(b))
        .unwrap_or_default();

    let twitch_emotes = parsed.tags.get("emotes").map(String::as_str);
    let segments = tokenize_message(text, twitch_emotes, catalog);

    let timestamp_ms = parsed
        .tags
        .get("tmi-sent-ts")
        .and_then(|ts| ts.parse::<u64>().ok())
        .unwrap_or_else(now_millis);

    let id = parsed
        .tags
        .get("id")
        .filter(|s| !s.trim().is_empty())
        .cloned()
        .unwrap_or_else(|| next_fallback_id(&login));

    Some(ChatMessage {
        id,
        channel: channel.to_string(),
        user_id: parsed.tags.get("user-id").cloned().unwrap_or_default(),
        login,
        display_name,
        color_hex,
        badges,
        segments,
        raw_text: text.to_string(),
        timestamp_ms,
        is_action,
        is_system: false,
    })
}

/// Applies a full or partial Twitch IRC `ROOMSTATE` tag map onto `current`.
/// Tags omitted from `tags` preserve their previous values.
/// Returns `true` if at least one supported roomstate tag was present.
pub fn apply_roomstate_tags(
    current: &mut ChatRoomState,
    tags: &HashMap<String, String>,
) -> bool {
    let mut touched = false;
    if let Some(raw) = tags.get("slow")
        && let Ok(secs) = raw.trim().parse::<u32>()
    {
        current.slow_mode_secs = secs;
        touched = true;
    }
    if let Some(raw) = tags.get("followers-only")
        && let Ok(mins) = raw.trim().parse::<i64>()
    {
        current.followers_only_mins = if mins < 0 {
            None
        } else {
            Some(mins.min(u32::MAX as i64) as u32)
        };
        touched = true;
    }
    if let Some(raw) = tags.get("subs-only") {
        current.subs_only = raw.trim() == "1";
        touched = true;
    }
    if let Some(raw) = tags.get("emote-only") {
        current.emote_only = raw.trim() == "1";
        touched = true;
    }
    touched
}

fn parse_badges(raw: &str) -> Vec<ChatBadge> {
    raw.split(',')
        .filter_map(|item| {
            let (set_id, version) = item.split_once('/')?;
            if set_id.is_empty() {
                return None;
            }
            Some(ChatBadge {
                set_id: set_id.to_string(),
                version: version.to_string(),
            })
        })
        .collect()
}

fn now_millis() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_twitch_privmsg_with_tags_badges_and_emotes() {
        let raw = "@badge-info=;badges=moderator/1,subscriber/12;color=#1E90FF;display-name=TestUser;emotes=25:6-10;id=msg-123;tmi-sent-ts=1735000000000;user-id=42 :testuser!testuser@testuser.tmi.twitch.tv PRIVMSG #shroud :hello Kappa world";
        let parsed = parse_irc_line(raw).expect("valid irc line");
        assert_eq!(parsed.command, "PRIVMSG");
        let msg = build_privmsg("shroud", &parsed, &EmoteCatalog::new()).expect("valid privmsg");
        assert_eq!(msg.id, "msg-123");
        assert_eq!(msg.display_name, "TestUser");
        assert_eq!(msg.color_hex.as_deref(), Some("#1E90FF"));
        assert_eq!(msg.badges.len(), 2);
        assert_eq!(msg.badges[0].set_id, "moderator");
        assert_eq!(msg.segments.len(), 3);
    }

    #[test]
    fn unescapes_ircv3_system_message() {
        let raw = r"@system-msg=TestUser\ssubscribed\swith\sPrime! :tmi.twitch.tv USERNOTICE #test";
        let parsed = parse_irc_line(raw).expect("valid line");
        assert_eq!(
            parsed.tags.get("system-msg").map(String::as_str),
            Some("TestUser subscribed with Prime!")
        );
    }

    #[test]
    fn generates_unique_fallback_ids_for_empty_or_missing_usernotice_ids() {
        let raw_empty = r"@id=;system-msg=Sub\sgift\s1 :tmi.twitch.tv USERNOTICE #test";
        let raw_missing = r"@system-msg=Sub\sgift\s2 :tmi.twitch.tv USERNOTICE #test";
        let p1 = parse_irc_line(raw_empty).expect("valid line 1");
        let p2 = parse_irc_line(raw_empty).expect("valid line 2");
        let p3 = parse_irc_line(raw_missing).expect("valid line 3");
        let m1 = build_system_message("test", &p1, "Sub gift 1".into());
        let m2 = build_system_message("test", &p2, "Sub gift 1".into());
        let m3 = build_system_message("test", &p3, "Sub gift 2".into());
        assert!(!m1.id.is_empty());
        assert_ne!(m1.id, m2.id);
        assert_ne!(m2.id, m3.id);
        assert_ne!(m1.id, m3.id);
    }

    #[test]
    fn parses_full_and_partial_roomstate_including_followers_only_disabled() {
        let mut state = ChatRoomState::default();

        // Full ROOMSTATE on JOIN: slow=30, followers-only=10, subs-only=1, emote-only=0
        let join_line = "@emote-only=0;followers-only=10;r9k=0;room-id=123;slow=30;subs-only=1 :tmi.twitch.tv ROOMSTATE #test";
        let p1 = parse_irc_line(join_line).expect("valid full roomstate");
        assert_eq!(p1.command, "ROOMSTATE");
        assert!(apply_roomstate_tags(&mut state, &p1.tags));
        assert_eq!(state.slow_mode_secs, 30);
        assert_eq!(state.followers_only_mins, Some(10));
        assert!(state.subs_only);
        assert!(!state.emote_only);

        // Partial ROOMSTATE: moderator turns on emote-only; other modes MUST stay preserved
        let partial_emote = "@emote-only=1;room-id=123 :tmi.twitch.tv ROOMSTATE #test";
        let p2 = parse_irc_line(partial_emote).expect("valid partial roomstate");
        assert!(apply_roomstate_tags(&mut state, &p2.tags));
        assert_eq!(state.slow_mode_secs, 30);
        assert_eq!(state.followers_only_mins, Some(10));
        assert!(state.subs_only);
        assert!(state.emote_only);

        // Partial ROOMSTATE: followers-only=-1 disables followers-only, slow=0 disables slow
        let partial_disable = "@followers-only=-1;slow=0;room-id=123 :tmi.twitch.tv ROOMSTATE #test";
        let p3 = parse_irc_line(partial_disable).expect("valid disable roomstate");
        assert!(apply_roomstate_tags(&mut state, &p3.tags));
        assert_eq!(state.slow_mode_secs, 0);
        assert_eq!(state.followers_only_mins, None);
        assert!(state.subs_only);
        assert!(state.emote_only);

        // Followers-only=0 means enabled (any follower, 0 min threshold)
        let partial_zero = "@followers-only=0 :tmi.twitch.tv ROOMSTATE #test";
        let p4 = parse_irc_line(partial_zero).expect("valid zero followers-only");
        assert!(apply_roomstate_tags(&mut state, &p4.tags));
        assert_eq!(state.followers_only_mins, Some(0));
    }
}
