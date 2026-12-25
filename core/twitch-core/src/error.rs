use thiserror::Error;

#[derive(Debug, Error)]
pub enum CoreError {
    #[error("network error: {0}")]
    Network(String),

    #[error("http error {status}: {message}")]
    HttpStatus { status: u16, message: String },

    #[error("response decode error: {0}")]
    Decode(String),

    #[error("authorization still pending")]
    AuthPending,

    #[error("polling too fast; slow down")]
    AuthSlowDown,

    #[error("device code expired")]
    AuthExpired,

    #[error("authorization denied by user")]
    AuthDenied,

    #[error("authentication required: {0}")]
    Unauthorized(String),

    #[error("channel '{0}' is offline")]
    ChannelOffline(String),

    #[error("stream unavailable: {0}")]
    StreamUnavailable(String),

    #[error("subscriber-only content: {0}")]
    SubscriberOnly(String),

    #[error("irc error: {0}")]
    Irc(String),

    #[error("invalid input: {0}")]
    InvalidInput(String),
}

impl From<reqwest::Error> for CoreError {
    fn from(err: reqwest::Error) -> Self {
        Self::Network(err.to_string())
    }
}

impl From<serde_json::Error> for CoreError {
    fn from(err: serde_json::Error) -> Self {
        Self::Decode(err.to_string())
    }
}
