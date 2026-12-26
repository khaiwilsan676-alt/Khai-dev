use axum::{
    extract::DefaultBodyLimit,
    http::StatusCode,
    response::IntoResponse,
    routing::{get, post},
    Json, Router,
};
use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine as _};
use hmac::{Hmac, Mac};
use serde::{Deserialize, Serialize};
use sha2::Sha256;
use std::{env, net::SocketAddr, time::{SystemTime, UNIX_EPOCH}};
use subtle::ConstantTimeEq;
use tower_http::trace::TraceLayer;

type HmacSha256 = Hmac<Sha256>;
const SESSION_TTL_MS: u64 = 12 * 60 * 60 * 1000;

#[derive(Clone)]
struct Config {
    email: String,
    password: String,
    secret: Vec<u8>,
}

#[derive(Deserialize)]
struct LoginRequest {
    email: Option<String>,
    password: Option<String>,
}

#[derive(Deserialize)]
struct VerifyRequest {
    token: Option<String>,
}

#[derive(Serialize)]
struct LoginResponse {
    token: String,
    #[serde(rename = "expiresIn")]
    expires_in: u64,
}

#[derive(Serialize)]
struct OkResponse {
    ok: bool,
}

#[derive(Serialize)]
struct ErrorResponse {
    error: &'static str,
}

#[derive(Serialize, Deserialize)]
struct SessionPayload {
    role: String,
    exp: u64,
}

fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

fn safe_equal(left: &str, right: &str) -> bool {
    left.as_bytes().ct_eq(right.as_bytes()).into()
}

fn sign(payload: &str, secret: &[u8]) -> Result<String, ()> {
    let mut mac = HmacSha256::new_from_slice(secret).map_err(|_| ())?;
    mac.update(payload.as_bytes());
    Ok(URL_SAFE_NO_PAD.encode(mac.finalize().into_bytes()))
}

// Token format intentionally matches the existing Node service:
// base64url(JSON { role: "owner", exp: epoch_milliseconds }) + "." + HMAC-SHA256.
fn create_token(secret: &[u8]) -> Result<String, ()> {
    let payload = serde_json::to_vec(&SessionPayload {
        role: "owner".to_owned(),
        exp: now_ms().saturating_add(SESSION_TTL_MS),
    }).map_err(|_| ())?;
    let encoded = URL_SAFE_NO_PAD.encode(payload);
    let signature = sign(&encoded, secret)?;
    Ok(format!("{encoded}.{signature}"))
}

fn verify_token(token: &str, secret: &[u8]) -> bool {
    let mut parts = token.split('.');
    let (Some(payload), Some(signature), None) = (parts.next(), parts.next(), parts.next()) else {
        return false;
    };
    let Ok(mut mac) = HmacSha256::new_from_slice(secret) else { return false; };
    mac.update(payload.as_bytes());
    let Ok(signature_bytes) = URL_SAFE_NO_PAD.decode(signature) else { return false; };
    if mac.verify_slice(&signature_bytes).is_err() {
        return false;
    }
    let Ok(payload_bytes) = URL_SAFE_NO_PAD.decode(payload) else { return false; };
    let Ok(session) = serde_json::from_slice::<SessionPayload>(&payload_bytes) else { return false; };
    session.role == "owner" && session.exp > now_ms()
}

async fn health() -> impl IntoResponse {
    (StatusCode::OK, Json(serde_json::json!({
        "status": "ok",
        "service": "Zyora Rust Owner Service"
    })))
}

async fn login(
    axum::extract::State(config): axum::extract::State<Config>,
    Json(body): Json<LoginRequest>,
) -> impl IntoResponse {
    if config.email.is_empty() || config.password.is_empty() || config.secret.len() < 32 {
        return (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(serde_json::json!(ErrorResponse {
                error: "Owner login is not configured on the server yet."
            })),
        );
    }

    let email = body.email.unwrap_or_default().trim().to_ascii_lowercase();
    let password = body.password.unwrap_or_default();
    if !safe_equal(&email, &config.email) || !safe_equal(&password, &config.password) {
        return (
            StatusCode::UNAUTHORIZED,
            Json(serde_json::json!(ErrorResponse {
                error: "Invalid email or password."
            })),
        );
    }

    match create_token(&config.secret) {
        Ok(token) => (
            StatusCode::OK,
            Json(serde_json::json!(LoginResponse {
                token,
                expires_in: 12 * 60 * 60
            })),
        ),
        Err(_) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!(ErrorResponse { error: "Internal error" })),
        ),
    }
}

async fn verify(
    axum::extract::State(config): axum::extract::State<Config>,
    Json(body): Json<VerifyRequest>,
) -> impl IntoResponse {
    if body.token.as_deref().is_some_and(|token| verify_token(token, &config.secret)) {
        (StatusCode::OK, Json(serde_json::json!(OkResponse { ok: true })))
    } else {
        (
            StatusCode::UNAUTHORIZED,
            Json(serde_json::json!(ErrorResponse { error: "Owner session expired." })),
        )
    }
}

#[tokio::main]
async fn main() {
    let secret = env::var("OWNER_PANEL_SESSION_SECRET").unwrap_or_default().into_bytes();
    if secret.len() < 32 {
        eprintln!("OWNER_PANEL_SESSION_SECRET must contain at least 32 bytes");
        std::process::exit(1);
    }

    let config = Config {
        email: env::var("OWNER_PANEL_EMAIL").unwrap_or_default().trim().to_ascii_lowercase(),
        password: env::var("OWNER_PANEL_PASSWORD").unwrap_or_default(),
        secret,
    };

    let app = Router::new()
        .route("/health", get(health))
        .route("/api/owner/login", post(login))
        .route("/api/owner/verify", post(verify))
        .layer(DefaultBodyLimit::max(16 * 1024))
        .layer(TraceLayer::new_for_http())
        .with_state(config);

    let port = env::var("PORT").ok().and_then(|value| value.parse::<u16>().ok()).unwrap_or(10000);
    let address = SocketAddr::from(([0, 0, 0, 0], port));
    let listener = tokio::net::TcpListener::bind(address).await.expect("bind listener");
    axum::serve(listener, app).await.expect("serve Rust owner service");
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn token_round_trip_and_expiration_contract() {
        let secret = b"0123456789abcdef0123456789abcdef";
        let token = create_token(secret).expect("token");
        assert!(verify_token(&token, secret));
        assert!(!verify_token(&token, b"abcdef0123456789abcdef0123456789"));
        assert!(!verify_token("not-a-token", secret));
    }

    #[test]
    fn token_payload_uses_owner_role_and_millisecond_expiry() {
        let secret = b"0123456789abcdef0123456789abcdef";
        let token = create_token(secret).expect("token");
        let payload = token.split('.').next().expect("payload");
        let decoded = URL_SAFE_NO_PAD.decode(payload).expect("base64");
        let session: SessionPayload = serde_json::from_slice(&decoded).expect("json");
        assert_eq!(session.role, "owner");
        assert!(session.exp > now_ms());
        assert!(session.exp - now_ms() <= SESSION_TTL_MS);
    }
}
