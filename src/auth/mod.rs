//! Sign-in for the native app.
//!
//! 1. The app opens `GET /auth/login` in a Custom Tab with its own PKCE
//!    challenge, its state and the `alles://auth` redirect.
//! 2. The server runs the confidential code flow against the OIDC provider
//!    and checks the user against the configured allow list.
//! 3. It redirects to `alles://auth?code=…&state=…` with a one-time code
//!    bound to the app's challenge (an intercepted redirect is useless
//!    without the verifier).
//! 4. The app trades code + verifier for a device bearer token at
//!    `POST /api/v1/auth/token`. Only the token's SHA-256 is stored.

pub mod oidc;
pub mod routes;

use std::collections::HashMap;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use axum::extract::FromRequestParts;
use axum::http::request::Parts;
use sqlx::SqlitePool;

use crate::error::ApiError;
use crate::state::AppState;
use crate::util::{now_ms, sha256};

const FLOW_TTL: Duration = Duration::from_secs(10 * 60);
const HANDOFF_TTL: Duration = Duration::from_secs(120);
const MAX_PENDING: usize = 1024;
const SESSION_IDLE_DAYS: i64 = 180;

/// A login waiting for the provider's callback.
pub struct PendingLogin {
    pub nonce: String,
    pub verifier: String,
    pub app_redirect: String,
    pub app_state: String,
    pub app_challenge: String,
    created: Instant,
}

/// A signed-in user waiting for the app to redeem its one-time code.
pub struct Handoff {
    pub username: String,
    pub app_challenge: String,
    created: Instant,
}

/// Short-lived sign-in state. Kept in memory: a restart only aborts logins
/// that are in flight.
#[derive(Clone, Default)]
pub struct HandoffStore {
    logins: Arc<Mutex<HashMap<[u8; 32], PendingLogin>>>,
    handoffs: Arc<Mutex<HashMap<[u8; 32], Handoff>>>,
}

impl HandoffStore {
    pub fn insert_login(
        &self,
        state: &str,
        nonce: String,
        verifier: String,
        app_redirect: String,
        app_state: String,
        app_challenge: String,
    ) -> Result<(), ApiError> {
        let mut logins = self.logins.lock().expect("login lock");
        logins.retain(|_, l| l.created.elapsed() < FLOW_TTL);
        if logins.len() >= MAX_PENDING {
            return Err(ApiError::BadRequest("too many pending logins".into()));
        }
        logins.insert(
            sha256(state.as_bytes()),
            PendingLogin {
                nonce,
                verifier,
                app_redirect,
                app_state,
                app_challenge,
                created: Instant::now(),
            },
        );
        Ok(())
    }

    /// Single use: the entry is gone whether or not the callback succeeds.
    pub fn take_login(&self, state: &str) -> Option<PendingLogin> {
        let login = self
            .logins
            .lock()
            .expect("login lock")
            .remove(&sha256(state.as_bytes()))?;
        (login.created.elapsed() < FLOW_TTL).then_some(login)
    }

    pub fn insert_handoff(&self, code: &str, username: String, app_challenge: String) {
        let mut handoffs = self.handoffs.lock().expect("handoff lock");
        handoffs.retain(|_, h| h.created.elapsed() < HANDOFF_TTL);
        handoffs.insert(
            sha256(code.as_bytes()),
            Handoff {
                username,
                app_challenge,
                created: Instant::now(),
            },
        );
    }

    pub fn take_handoff(&self, code: &str) -> Option<Handoff> {
        let handoff = self
            .handoffs
            .lock()
            .expect("handoff lock")
            .remove(&sha256(code.as_bytes()))?;
        (handoff.created.elapsed() < HANDOFF_TTL).then_some(handoff)
    }
}

/// Identify the browser family without storing its version or User-Agent.
fn browser_family(user_agent: &str) -> Option<&'static str> {
    let user_agent = user_agent.to_ascii_lowercase();
    [
        ("edg/", "edge"),
        ("edga/", "edge"),
        ("edgios/", "edge"),
        ("opr/", "opera"),
        ("opios/", "opera"),
        ("samsungbrowser/", "samsung"),
        ("vivaldi/", "vivaldi"),
        ("firefox/", "firefox"),
        ("fxios/", "firefox"),
        ("chromium/", "chromium"),
        ("chrome/", "chrome"),
        ("crios/", "chrome"),
        ("safari/", "safari"),
    ]
    .into_iter()
    .find_map(|(marker, family)| user_agent.contains(marker).then_some(family))
}

/// The authenticated caller of an `/api/v1` route.
#[derive(Debug, Clone)]
pub struct CurrentUser {
    pub username: String,
    pub session_id: i64,
    pub device_id: String,
    pub impersonating: bool,
}

#[derive(sqlx::FromRow)]
struct SessionRow {
    id: i64,
    username: String,
    notification_device_id: String,
    impersonator_session_id: Option<i64>,
    impersonation_expires_at: Option<i64>,
    actor: Option<String>,
}

fn valid_impersonation(
    state: &AppState,
    username: &str,
    expires: Option<i64>,
    actor: Option<&str>,
) -> bool {
    expires.is_some_and(|expiry| now_ms() < expiry)
        && actor.is_some_and(|admin| crate::profile::is_admin(state, admin))
        && !crate::profile::is_admin(state, username)
        && state.config.users.contains_key(username)
}

pub(crate) async fn impersonation_active(
    state: &AppState,
    session_id: i64,
) -> Result<bool, sqlx::Error> {
    let row: Option<(String, Option<i64>, String)> = sqlx::query_as(
        "SELECT s.username, s.impersonation_expires_at, parent.username
         FROM sessions s JOIN sessions parent ON parent.id = s.impersonator_session_id WHERE s.id = ?",
    )
    .bind(session_id)
    .fetch_optional(&state.db)
    .await?;
    Ok(row.is_some_and(|(user, expires, actor)| {
        valid_impersonation(state, &user, expires, Some(&actor))
    }))
}

impl FromRequestParts<AppState> for CurrentUser {
    type Rejection = ApiError;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &AppState,
    ) -> Result<Self, Self::Rejection> {
        let token = bearer(parts).ok_or(ApiError::Unauthorized)?;
        let hash = sha256(token.as_bytes()).to_vec();
        let row: Option<SessionRow> = sqlx::query_as(
            "SELECT s.id, s.username, s.notification_device_id, s.impersonator_session_id,
                        s.impersonation_expires_at, parent.username AS actor
                 FROM sessions s LEFT JOIN sessions parent ON parent.id = s.impersonator_session_id
                 WHERE s.token_hash = ?",
        )
        .bind(&hash)
        .fetch_optional(&state.db)
        .await?;
        let SessionRow {
            id: session_id,
            username,
            notification_device_id: device_id,
            impersonator_session_id: parent,
            impersonation_expires_at: expires,
            actor,
        } = row.ok_or(ApiError::Unauthorized)?;
        let now = now_ms();
        if parent.is_some() {
            if !valid_impersonation(state, &username, expires, actor.as_deref()) {
                return Err(ApiError::Unauthorized);
            }
            if !matches!(parts.method, http::Method::GET | http::Method::HEAD) {
                tracing::info!(admin = ?actor, user = %username, method = %parts.method, "impersonated request");
            }
            return Ok(Self {
                username,
                session_id,
                device_id,
                impersonating: true,
            });
        }
        // A user removed from the config loses access immediately.
        if !state.config.users.contains_key(&username) {
            return Err(ApiError::Forbidden);
        }
        let browser = parts
            .headers
            .get(axum::http::header::USER_AGENT)
            .and_then(|value| value.to_str().ok())
            .and_then(browser_family);
        sqlx::query(
            "UPDATE sessions SET last_seen_at = ?, browser = coalesce(browser, CASE WHEN device_name = 'Alles Web' THEN ? END)
             WHERE id = ? AND (last_seen_at < ? OR (device_name = 'Alles Web' AND browser IS NULL AND ? IS NOT NULL))",
        )
        .bind(now)
        .bind(browser)
        .bind(session_id)
        .bind(now - 5 * 60 * 1000)
        .bind(browser)
        .execute(&state.db)
        .await?;
        Ok(Self {
            username,
            session_id,
            device_id,
            impersonating: false,
        })
    }
}

/// Automations (Home Assistant `rest_command`, Hermes) authenticated by the
/// configured service token.
pub struct ServiceCaller;

impl FromRequestParts<AppState> for ServiceCaller {
    type Rejection = ApiError;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &AppState,
    ) -> Result<Self, Self::Rejection> {
        use subtle::ConstantTimeEq;
        let expected = state
            .service_token
            .as_deref()
            .ok_or(ApiError::NotConfigured("push.service_token_file"))?;
        let given = bearer(parts).ok_or(ApiError::Unauthorized)?;
        if sha256(given.as_bytes())
            .ct_eq(&sha256(expected.as_bytes()))
            .into()
        {
            Ok(Self)
        } else {
            Err(ApiError::Unauthorized)
        }
    }
}

fn bearer(parts: &Parts) -> Option<String> {
    let value = parts
        .headers
        .get(http::header::AUTHORIZATION)?
        .to_str()
        .ok()?;
    let token = value.strip_prefix("Bearer ")?.trim();
    (!token.is_empty() && token.len() <= 512).then(|| token.to_owned())
}

/// Daily: forget devices that have not been seen for half a year.
pub async fn prune_sessions(db: SqlitePool) {
    let mut interval = tokio::time::interval(Duration::from_secs(24 * 60 * 60));
    loop {
        interval.tick().await;
        let cutoff = now_ms() - SESSION_IDLE_DAYS * 24 * 60 * 60 * 1000;
        match sqlx::query(
            "DELETE FROM sessions WHERE last_seen_at < ? OR impersonation_expires_at <= ?",
        )
        .bind(cutoff)
        .bind(now_ms())
        .execute(&db)
        .await
        {
            Ok(result) if result.rows_affected() > 0 => {
                tracing::info!(removed = result.rows_affected(), "pruned idle sessions");
            }
            Ok(_) => {}
            Err(error) => tracing::warn!(%error, "pruning sessions failed"),
        }
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn identifies_browsers_with_overlapping_user_agent_tokens() {
        use super::browser_family;

        assert_eq!(browser_family("Mozilla Firefox/142.0"), Some("firefox"));
        assert_eq!(
            browser_family("Mozilla FxiOS/142.0 Safari/605.1"),
            Some("firefox")
        );
        assert_eq!(
            browser_family("Mozilla Chrome/149.0 Safari/537.36 Edg/149.0"),
            Some("edge")
        );
        assert_eq!(
            browser_family("Mozilla Chrome/149.0 Safari/537.36 OPR/130.0"),
            Some("opera")
        );
        assert_eq!(
            browser_family("Mozilla Chrome/149.0 Safari/537.36"),
            Some("chrome")
        );
        assert_eq!(
            browser_family("Mozilla Version/18.0 Safari/605.1"),
            Some("safari")
        );
        assert_eq!(browser_family("okhttp/5.3.0"), None);
    }

    use super::*;

    #[test]
    fn logins_and_handoffs_are_single_use() {
        let store = HandoffStore::default();
        store
            .insert_login(
                "s",
                "n".into(),
                "v".into(),
                "alles://auth".into(),
                "a".into(),
                "c".into(),
            )
            .unwrap();
        assert!(store.take_login("s").is_some());
        assert!(store.take_login("s").is_none());
        store.insert_handoff("code", "alice".into(), "c".into());
        assert_eq!(store.take_handoff("code").unwrap().username, "alice");
        assert!(store.take_handoff("code").is_none());
    }
}
