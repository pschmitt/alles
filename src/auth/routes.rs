use axum::Json;
use axum::extract::{Query, State};
use axum::response::{IntoResponse, Redirect, Response};
use serde::{Deserialize, Serialize};
use subtle::ConstantTimeEq;

use super::CurrentUser;
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;
use crate::util::{now_ms, pkce_s256, random_token, sha256};

#[derive(Deserialize)]
pub struct LoginQuery {
    redirect_uri: String,
    state: String,
    code_challenge: String,
    #[serde(default = "s256")]
    code_challenge_method: String,
}

fn s256() -> String {
    "S256".into()
}

/// `GET /auth/login`: start a sign-in from the app's Custom Tab.
pub async fn login(
    State(state): State<AppState>,
    Query(q): Query<LoginQuery>,
) -> ApiResult<Redirect> {
    let web_redirect = state.config.public_url.join("/").expect("valid public URL");
    if q.redirect_uri != web_redirect.as_str()
        && !state
            .config
            .oidc
            .native_redirect_uris
            .contains(&q.redirect_uri)
    {
        return Err(ApiError::BadRequest("redirect_uri is not allowed".into()));
    }
    if q.code_challenge_method != "S256" || !valid_b64url(&q.code_challenge, 43, 128) {
        return Err(ApiError::BadRequest(
            "an S256 code_challenge is required".into(),
        ));
    }
    if q.state.is_empty() || q.state.len() > 256 {
        return Err(ApiError::BadRequest("bad state".into()));
    }
    let started = state
        .oidc
        .start()
        .await
        .map_err(|e| ApiError::Upstream("oidc", e))?;
    state.handoffs.insert_login(
        &started.state,
        started.nonce,
        started.verifier,
        q.redirect_uri,
        q.state,
        q.code_challenge,
    )?;
    Ok(Redirect::to(started.url.as_str()))
}

#[derive(Deserialize)]
pub struct CallbackQuery {
    code: Option<String>,
    state: Option<String>,
    error: Option<String>,
}

/// `GET /auth/callback`: the provider's redirect. Always ends in the app.
pub async fn callback(State(state): State<AppState>, Query(q): Query<CallbackQuery>) -> Response {
    let Some(login) = q
        .state
        .as_deref()
        .and_then(|s| state.handoffs.take_login(s))
    else {
        return (
            axum::http::StatusCode::BAD_REQUEST,
            "This sign-in expired. Start again from the app.",
        )
            .into_response();
    };
    let web_redirect = state.config.public_url.join("/").expect("valid public URL");
    let back = |params: &[(&str, &str)]| {
        let mut url = url::Url::parse(&login.app_redirect).expect("validated at login");
        if url == web_redirect {
            let mut fragment = url::form_urlencoded::Serializer::new(String::new());
            fragment
                .extend_pairs(params)
                .append_pair("state", &login.app_state);
            url.set_fragment(Some(&fragment.finish()));
        } else {
            url.query_pairs_mut()
                .extend_pairs(params)
                .append_pair("state", &login.app_state);
        }
        Redirect::to(url.as_str()).into_response()
    };
    if let Some(error) = q.error.as_deref() {
        return back(&[("error", error)]);
    }
    let Some(code) = q.code.as_deref() else {
        return back(&[("error", "missing_code")]);
    };
    let identity = match state.oidc.finish(code, &login.nonce, &login.verifier).await {
        Ok(identity) => identity,
        Err(error) => {
            tracing::warn!(error = %format!("{error:#}"), "OIDC callback failed");
            return back(&[("error", "sign_in_failed")]);
        }
    };
    if !state.config.users.contains_key(&identity.username) {
        tracing::warn!(username = %identity.username, "sign-in by a user not in the allow list");
        return back(&[("error", "not_allowed")]);
    }
    match upsert_user(&state, &identity).await {
        Ok(true) => {}
        Ok(false) => return back(&[("error", "subject_mismatch")]),
        Err(error) => {
            tracing::error!(%error, "storing user failed");
            return back(&[("error", "server_error")]);
        }
    }
    let handoff = random_token();
    state
        .handoffs
        .insert_handoff(&handoff, identity.username, login.app_challenge);
    tracing::info!("sign-in completed");
    back(&[("code", &handoff)])
}

/// Returns false when the username is already bound to another subject.
async fn upsert_user(
    state: &AppState,
    identity: &super::oidc::Identity,
) -> Result<bool, sqlx::Error> {
    let now = now_ms();
    let existing: Option<String> =
        sqlx::query_scalar("SELECT subject FROM users WHERE username = ?")
            .bind(&identity.username)
            .fetch_optional(&state.db)
            .await?;
    match existing {
        Some(subject) if subject != identity.subject => Ok(false),
        Some(_) => {
            sqlx::query("UPDATE users SET email = ?, last_login_at = ? WHERE username = ?")
                .bind(&identity.email)
                .bind(now)
                .bind(&identity.username)
                .execute(&state.db)
                .await?;
            Ok(true)
        }
        None => {
            sqlx::query(
                "INSERT INTO users (username, subject, email, created_at, last_login_at) VALUES (?, ?, ?, ?, ?)",
            )
            .bind(&identity.username)
            .bind(&identity.subject)
            .bind(&identity.email)
            .bind(now)
            .bind(now)
            .execute(&state.db)
            .await?;
            Ok(true)
        }
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TokenRequest {
    code: String,
    code_verifier: String,
    device_name: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TokenResponse {
    token: String,
    user: Me,
}

/// `POST /api/v1/auth/token`: redeem the one-time code for a device token.
pub async fn token(
    State(state): State<AppState>,
    Json(req): Json<TokenRequest>,
) -> ApiResult<Json<TokenResponse>> {
    let handoff = state
        .handoffs
        .take_handoff(&req.code)
        .ok_or(ApiError::Unauthorized)?;
    if !valid_b64url(&req.code_verifier, 43, 128) {
        return Err(ApiError::Unauthorized);
    }
    let matches: bool = pkce_s256(&req.code_verifier)
        .as_bytes()
        .ct_eq(handoff.app_challenge.as_bytes())
        .into();
    if !matches {
        return Err(ApiError::Unauthorized);
    }
    let device_name: String = req.device_name.chars().take(80).collect();
    let token = random_token();
    let now = now_ms();
    sqlx::query(
        "INSERT INTO sessions (username, token_hash, device_name, created_at, last_seen_at) VALUES (?, ?, ?, ?, ?)",
    )
    .bind(&handoff.username)
    .bind(sha256(token.as_bytes()).to_vec())
    .bind(&device_name)
    .bind(now)
    .bind(now)
    .execute(&state.db)
    .await?;
    let user = me_for(&state, &handoff.username).await?;
    Ok(Json(TokenResponse { token, user }))
}

#[derive(Deserialize)]
pub struct ImpersonationRequest {
    username: String,
}

/// Issue a one-hour session tied to the initiating admin device.
pub async fn impersonate(
    State(state): State<AppState>,
    admin: CurrentUser,
    Json(request): Json<ImpersonationRequest>,
) -> ApiResult<Json<TokenResponse>> {
    if admin.impersonating || !crate::profile::is_admin(&state, &admin.username) {
        return Err(ApiError::Forbidden);
    }
    let username = request.username;
    if !state.config.users.contains_key(&username) {
        return Err(ApiError::NotFound);
    }
    if username == admin.username || crate::profile::is_admin(&state, &username) {
        return Err(ApiError::BadRequest(
            "Choose a non-admin account to impersonate.".into(),
        ));
    }
    let known: bool = sqlx::query_scalar("SELECT EXISTS(SELECT 1 FROM users WHERE username = ?)")
        .bind(&username)
        .fetch_one(&state.db)
        .await?;
    if !known {
        return Err(ApiError::BadRequest(
            "This user needs to sign in to Alles once first.".into(),
        ));
    }
    let user = me_for(&state, &username).await?;
    let token = random_token();
    let now = now_ms();
    let mut transaction = state.db.begin().await?;
    sqlx::query("DELETE FROM sessions WHERE impersonator_session_id = ?")
        .bind(admin.session_id)
        .execute(&mut *transaction)
        .await?;
    sqlx::query(
        "INSERT INTO sessions (username, token_hash, device_name, created_at, last_seen_at,
                              impersonator_session_id, impersonation_expires_at)
         VALUES (?, ?, 'Impersonation', ?, ?, ?, ?)",
    )
    .bind(&username)
    .bind(sha256(token.as_bytes()).to_vec())
    .bind(now)
    .bind(now)
    .bind(admin.session_id)
    .bind(now + 60 * 60 * 1000)
    .execute(&mut *transaction)
    .await?;
    transaction.commit().await?;
    tracing::info!(admin = %admin.username, user = %username, "impersonation started");
    Ok(Json(TokenResponse { token, user }))
}

/// `POST /api/v1/auth/logout`: forget this device (and its push subscription).
pub async fn logout(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<axum::http::StatusCode> {
    sqlx::query("DELETE FROM sessions WHERE id = ?")
        .bind(user.session_id)
        .execute(&state.db)
        .await?;
    if user.impersonating {
        tracing::info!(user = %user.username, "impersonation stopped");
    }
    Ok(axum::http::StatusCode::NO_CONTENT)
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct Me {
    pub username: String,
    pub display_name: String,
    pub admin: bool,
    pub connectors: Connectors,
    /// The user's picture (`/avatars/<key>`): uploaded, Gravatar or Home
    /// Assistant, see `avatar.rs`.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub avatar: Option<String>,
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct Connectors {
    pub home_assistant: bool,
    pub todoist: bool,
    pub hermes: bool,
    pub media: bool,
}

pub async fn me_for(state: &AppState, username: &str) -> ApiResult<Me> {
    let user = state
        .config
        .users
        .get(username)
        .ok_or(ApiError::Forbidden)?;
    Ok(Me {
        username: username.to_owned(),
        display_name: user.display_name.clone(),
        admin: user.admin,
        connectors: Connectors {
            home_assistant: state.home_assistant_for(username).is_some(),
            todoist: state.todoist_for(username).is_some(),
            hermes: state.hermes_for(username).is_some(),
            media: state.media_for(username).is_some(),
        },
        avatar: crate::avatar::url_for(state, username).await?,
    })
}

/// `GET /api/v1/me`
pub async fn me(State(state): State<AppState>, user: CurrentUser) -> ApiResult<Json<Me>> {
    Ok(Json(me_for(&state, &user.username).await?))
}

fn valid_b64url(value: &str, min: usize, max: usize) -> bool {
    (min..=max).contains(&value.len())
        && value
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~'))
}
