use crate::error::CoreError;
use crate::models::{AuthSession, DeviceCodeChallenge, PkceAuthRequest};
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use base64::Engine;
use serde::Deserialize;
use sha2::{Digest, Sha256};

const TWITCH_AUTHORIZE_URL: &str = "https://id.twitch.tv/oauth2/authorize";
const TWITCH_DEVICE_URL: &str = "https://id.twitch.tv/oauth2/device";
const TWITCH_TOKEN_URL: &str = "https://id.twitch.tv/oauth2/token";
const TWITCH_VALIDATE_URL: &str = "https://id.twitch.tv/oauth2/validate";

pub const DEFAULT_REDIRECT_URI: &str = "twitchnitro://auth/callback";

pub const DEFAULT_SCOPES: &[&str] = &[
    "user:read:follows",
    "chat:read",
    "chat:edit",
];

#[derive(Debug, Deserialize)]
struct DeviceResponse {
    device_code: String,
    user_code: String,
    verification_uri: String,
    expires_in: u64,
    interval: u64,
}

#[derive(Debug, Deserialize)]
struct TokenSuccessResponse {
    access_token: String,
    refresh_token: Option<String>,
    expires_in: Option<u64>,
    scope: Option<Vec<String>>,
}

#[derive(Debug, Deserialize)]
struct TokenErrorResponse {
    message: Option<String>,
    error: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct TokenValidation {
    pub client_id: String,
    pub login: String,
    pub user_id: String,
    pub expires_in: u64,
    #[serde(default, deserialize_with = "crate::deserialize_null_default")]
    pub scopes: Vec<String>,
}

/// Computes RFC 7636 S256 `code_challenge = BASE64URL-ENCODE(SHA256(ASCII(code_verifier)))`.
pub fn compute_pkce_s256_challenge(code_verifier: &str) -> String {
    let digest = Sha256::digest(code_verifier.as_bytes());
    URL_SAFE_NO_PAD.encode(digest)
}

/// Generates a cryptographically random OAuth 2.0 Authorization Code + PKCE request
/// for a Twitch Public client (no `client_secret`).
pub fn create_pkce_auth_request(
    client_id: &str,
    redirect_uri: &str,
    scopes: &[&str],
) -> Result<PkceAuthRequest, CoreError> {
    let client_id = client_id.trim();
    if client_id.is_empty() {
        return Err(CoreError::InvalidInput(
            "Twitch Client ID is required for OAuth PKCE sign-in".to_string(),
        ));
    }

    let redirect = if redirect_uri.trim().is_empty() {
        DEFAULT_REDIRECT_URI
    } else {
        redirect_uri.trim()
    };

    let mut verifier_bytes = [0u8; 48];
    getrandom::fill(&mut verifier_bytes)
        .map_err(|e| CoreError::InvalidInput(format!("entropy error: {e}")))?;
    let code_verifier = URL_SAFE_NO_PAD.encode(verifier_bytes);
    let code_challenge = compute_pkce_s256_challenge(&code_verifier);

    let mut state_bytes = [0u8; 24];
    getrandom::fill(&mut state_bytes)
        .map_err(|e| CoreError::InvalidInput(format!("entropy error: {e}")))?;
    let state = URL_SAFE_NO_PAD.encode(state_bytes);

    let scope_str = if scopes.is_empty() {
        DEFAULT_SCOPES.join(" ")
    } else {
        scopes.join(" ")
    };

    let mut url = reqwest::Url::parse(TWITCH_AUTHORIZE_URL)
        .map_err(|e| CoreError::InvalidInput(e.to_string()))?;
    url.query_pairs_mut()
        .append_pair("response_type", "code")
        .append_pair("client_id", client_id)
        .append_pair("redirect_uri", redirect)
        .append_pair("scope", &scope_str)
        .append_pair("state", &state)
        .append_pair("code_challenge", &code_challenge)
        .append_pair("code_challenge_method", "S256");

    Ok(PkceAuthRequest {
        authorize_url: url.to_string(),
        code_verifier,
        code_challenge,
        state,
        redirect_uri: redirect.to_string(),
    })
}

/// Exchanges a PKCE authorization code for an OAuth access + refresh token (Public client).
pub async fn exchange_pkce_code(
    http: &reqwest::Client,
    client_id: &str,
    code: &str,
    code_verifier: &str,
    redirect_uri: &str,
) -> Result<AuthSession, CoreError> {
    let client_id = client_id.trim();
    let code = code.trim();
    let verifier = code_verifier.trim();
    let redirect = if redirect_uri.trim().is_empty() {
        DEFAULT_REDIRECT_URI
    } else {
        redirect_uri.trim()
    };
    if client_id.is_empty() || code.is_empty() || verifier.is_empty() {
        return Err(CoreError::InvalidInput(
            "client_id, authorization code, and code_verifier are required".to_string(),
        ));
    }

    let resp = http
        .post(TWITCH_TOKEN_URL)
        .form(&[
            ("client_id", client_id),
            ("code", code),
            ("code_verifier", verifier),
            ("grant_type", "authorization_code"),
            ("redirect_uri", redirect),
        ])
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if status.as_u16() == 400 || status.as_u16() == 401 {
        return Err(CoreError::Unauthorized(body));
    }
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    let parsed: TokenSuccessResponse = serde_json::from_str(&body)?;
    Ok(AuthSession {
        access_token: parsed.access_token,
        refresh_token: parsed.refresh_token,
        expires_in_secs: parsed.expires_in.unwrap_or(0),
        scopes: parsed.scope.unwrap_or_default(),
    })
}

pub async fn start_device_flow(
    http: &reqwest::Client,
    client_id: &str,
    scopes: &[&str],
) -> Result<DeviceCodeChallenge, CoreError> {
    let client_id = client_id.trim();
    if client_id.is_empty() {
        return Err(CoreError::InvalidInput(
            "Twitch Client ID is required for OAuth Device Code sign-in".to_string(),
        ));
    }

    let scope_str = if scopes.is_empty() {
        DEFAULT_SCOPES.join(" ")
    } else {
        scopes.join(" ")
    };

    let resp = http
        .post(TWITCH_DEVICE_URL)
        .form(&[("client_id", client_id), ("scopes", scope_str.as_str())])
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

    let parsed: DeviceResponse = serde_json::from_str(&body)?;
    Ok(DeviceCodeChallenge {
        device_code: parsed.device_code,
        user_code: parsed.user_code,
        verification_uri: parsed.verification_uri,
        expires_in_secs: parsed.expires_in,
        interval_secs: parsed.interval.max(2),
    })
}

pub async fn poll_device_token(
    http: &reqwest::Client,
    client_id: &str,
    device_code: &str,
) -> Result<AuthSession, CoreError> {
    let resp = http
        .post(TWITCH_TOKEN_URL)
        .form(&[
            ("client_id", client_id.trim()),
            ("device_code", device_code.trim()),
            (
                "grant_type",
                "urn:ietf:params:oauth:grant-type:device_code",
            ),
        ])
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if status.is_success() {
        let parsed: TokenSuccessResponse = serde_json::from_str(&body)?;
        return Ok(AuthSession {
            access_token: parsed.access_token,
            refresh_token: parsed.refresh_token,
            expires_in_secs: parsed.expires_in.unwrap_or(0),
            scopes: parsed.scope.unwrap_or_default(),
        });
    }

    if let Ok(err_body) = serde_json::from_str::<TokenErrorResponse>(&body) {
        let code = err_body
            .message
            .as_deref()
            .or(err_body.error.as_deref())
            .unwrap_or("");
        return Err(map_device_poll_error(status.as_u16(), code, &body));
    }

    Err(CoreError::HttpStatus {
        status: status.as_u16(),
        message: body,
    })
}

pub async fn refresh_access_token(
    http: &reqwest::Client,
    client_id: &str,
    refresh_token: &str,
) -> Result<AuthSession, CoreError> {
    let resp = http
        .post(TWITCH_TOKEN_URL)
        .form(&[
            ("client_id", client_id.trim()),
            ("refresh_token", refresh_token.trim()),
            ("grant_type", "refresh_token"),
        ])
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if status.as_u16() == 400 || status.as_u16() == 401 {
        return Err(CoreError::Unauthorized(body));
    }
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    let parsed: TokenSuccessResponse = serde_json::from_str(&body)?;
    Ok(AuthSession {
        access_token: parsed.access_token,
        refresh_token: parsed.refresh_token,
        expires_in_secs: parsed.expires_in.unwrap_or(0),
        scopes: parsed.scope.unwrap_or_default(),
    })
}

pub async fn validate_token(
    http: &reqwest::Client,
    access_token: &str,
) -> Result<TokenValidation, CoreError> {
    let resp = http
        .get(TWITCH_VALIDATE_URL)
        .header("Authorization", format!("OAuth {}", access_token.trim()))
        .send()
        .await?;

    let status = resp.status();
    let body = resp.text().await?;
    if status.as_u16() == 401 {
        return Err(CoreError::Unauthorized("token invalid or expired".to_string()));
    }
    if !status.is_success() {
        return Err(CoreError::HttpStatus {
            status: status.as_u16(),
            message: body,
        });
    }

    Ok(serde_json::from_str(&body)?)
}

fn map_device_poll_error(status: u16, code: &str, raw: &str) -> CoreError {
    match code {
        "authorization_pending" => CoreError::AuthPending,
        "slow_down" => CoreError::AuthSlowDown,
        "expired_token" | "invalid device code" => CoreError::AuthExpired,
        "access_denied" => CoreError::AuthDenied,
        _ => CoreError::HttpStatus {
            status,
            message: raw.to_string(),
        },
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pkce_s256_matches_rfc7636_appendix_b_vector() {
        let verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        let expected = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
        assert_eq!(compute_pkce_s256_challenge(verifier), expected);
    }

    #[test]
    fn pkce_auth_request_builds_valid_twitch_authorize_url() {
        let req = create_pkce_auth_request("demo_client_123", DEFAULT_REDIRECT_URI, DEFAULT_SCOPES)
            .expect("valid pkce request");
        assert!(req.code_verifier.len() >= 43);
        assert_eq!(
            compute_pkce_s256_challenge(&req.code_verifier),
            req.code_challenge
        );
        assert!(req.authorize_url.starts_with(TWITCH_AUTHORIZE_URL));
        assert!(req.authorize_url.contains("code_challenge_method=S256"));
        assert!(req.authorize_url.contains("client_id=demo_client_123"));
        assert!(req.authorize_url.contains(&req.state));
    }

    #[test]
    fn maps_device_code_poll_states() {
        assert!(matches!(
            map_device_poll_error(400, "authorization_pending", ""),
            CoreError::AuthPending
        ));
        assert!(matches!(
            map_device_poll_error(400, "slow_down", ""),
            CoreError::AuthSlowDown
        ));
        assert!(matches!(
            map_device_poll_error(400, "expired_token", ""),
            CoreError::AuthExpired
        ));
        assert!(matches!(
            map_device_poll_error(400, "access_denied", ""),
            CoreError::AuthDenied
        ));
    }

    #[test]
    fn validate_token_handles_explicit_null_scopes() {
        let json = r#"{"client_id":"cid","login":"user","user_id":"42","expires_in":3600,"scopes":null}"#;
        let parsed: TokenValidation = serde_json::from_str(json).expect("valid null scopes");
        assert!(parsed.scopes.is_empty());
    }
}
