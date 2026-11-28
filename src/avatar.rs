//! Avatars: one picture per user, from the first source that has one:
//!
//! 1. a photo uploaded in Alles (by the user or an admin),
//! 2. their Gravatar (from the email they sign in with),
//! 3. the picture of their Home Assistant person entity.
//!
//! Apps load `/avatars/<key>`. The key is random and unguessable, so image
//! tags work without a bearer token, and the server fetches the Gravatar and
//! Home Assistant pictures itself: neither the email hash nor Home Assistant
//! is exposed to clients. Fetched pictures are cached for a day.

use axum::body::Bytes;
use axum::extract::{Path, State};
use axum::http::{HeaderMap, HeaderValue, header};
use axum::response::{IntoResponse, Response};
use axum::routing::{get, put};
use axum::{Json, Router};
use serde::Serialize;

use crate::auth::CurrentUser;
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;
use crate::util::{now_ms, random_token};

const MAX_AGE_MS: i64 = 24 * 60 * 60 * 1000;
const MAX_UPLOAD: usize = 512 * 1024;

/// Public routes (no bearer token): the images themselves.
pub fn public_routes() -> Router<AppState> {
    Router::new().route("/avatars/{key}", get(serve))
}

/// `/api/v1` routes: set or remove an uploaded photo.
pub fn routes() -> Router<AppState> {
    Router::new().route(
        "/users/{username}/avatar",
        put(upload).delete(remove).get(info),
    )
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AvatarInfo {
    /// Where to load the picture; it may answer 404 when no source has one.
    pub url: Option<String>,
    /// Whether a photo was uploaded in Alles (the others are fallbacks).
    pub uploaded: bool,
}

/// The avatar URL for `username`, creating its key on first use. `None` when
/// we already know that no source has a picture.
pub async fn url_for(state: &AppState, username: &str) -> ApiResult<Option<String>> {
    Ok(info_for(state, username).await?.url)
}

pub async fn info_for(state: &AppState, username: &str) -> ApiResult<AvatarInfo> {
    sqlx::query("INSERT OR IGNORE INTO avatars (username, key) VALUES (?, ?)")
        .bind(username)
        .bind(random_token())
        .execute(&state.db)
        .await?;
    let (key, uploaded, source, fetched_at, version): (String, bool, Option<String>, i64, i64) =
        sqlx::query_as(
            "SELECT key, uploaded IS NOT NULL, cached_source, fetched_at, version FROM avatars WHERE username = ?",
        )
        .bind(username)
        .fetch_one(&state.db)
        .await?;
    let known_empty =
        !uploaded && source.as_deref() == Some("none") && now_ms() - fetched_at < MAX_AGE_MS;
    let mut base = state.config.public_url.clone();
    base.set_path(&format!("/avatars/{key}"));
    base.set_query(Some(&format!("v={version}")));
    Ok(AvatarInfo {
        url: (!known_empty).then(|| base.to_string()),
        uploaded,
    })
}

/// `GET /avatars/{key}`
async fn serve(State(state): State<AppState>, Path(key): Path<String>) -> ApiResult<Response> {
    type Row = (
        String,
        Option<Vec<u8>>,
        Option<String>,
        Option<Vec<u8>>,
        Option<String>,
        i64,
    );
    let row: Option<Row> = sqlx::query_as(
        "SELECT username, uploaded, uploaded_type, cached, cached_type, fetched_at FROM avatars WHERE key = ?",
    )
    .bind(&key)
    .fetch_optional(&state.db)
    .await?;
    let Some((username, uploaded, uploaded_type, mut cached, mut cached_type, fetched_at)) = row
    else {
        return Err(ApiError::NotFound);
    };
    if let (Some(data), Some(kind)) = (uploaded, uploaded_type) {
        return Ok(image(data, &kind));
    }
    if now_ms() - fetched_at >= MAX_AGE_MS {
        let fetched = fetch_fallback(&state, &username).await;
        let (source, data, kind) = match fetched {
            Some((source, data, kind)) => (source, Some(data), Some(kind)),
            None => ("none", None, None),
        };
        sqlx::query(
            "UPDATE avatars SET cached = ?, cached_type = ?, cached_source = ?, fetched_at = ?, \
             version = version + (CASE WHEN cached IS ? THEN 0 ELSE 1 END) WHERE username = ?",
        )
        .bind(&data)
        .bind(&kind)
        .bind(source)
        .bind(now_ms())
        .bind(&data)
        .bind(&username)
        .execute(&state.db)
        .await?;
        cached = data;
        cached_type = kind;
    }
    match (cached, cached_type) {
        (Some(data), Some(kind)) => Ok(image(data, &kind)),
        _ => Err(ApiError::NotFound),
    }
}

fn image(data: Vec<u8>, kind: &str) -> Response {
    let mut headers = HeaderMap::new();
    headers.insert(
        header::CONTENT_TYPE,
        HeaderValue::from_str(kind).unwrap_or(HeaderValue::from_static("image/jpeg")),
    );
    headers.insert(
        header::CACHE_CONTROL,
        HeaderValue::from_static("private, max-age=3600"),
    );
    headers.insert(
        header::X_CONTENT_TYPE_OPTIONS,
        HeaderValue::from_static("nosniff"),
    );
    (headers, data).into_response()
}

/// Gravatar, then the Home Assistant person picture: (source, bytes, type).
async fn fetch_fallback(
    state: &AppState,
    username: &str,
) -> Option<(&'static str, Vec<u8>, String)> {
    let email: Option<String> =
        sqlx::query_scalar("SELECT email FROM users WHERE username = ? AND email IS NOT NULL")
            .bind(username)
            .fetch_optional(&state.db)
            .await
            .ok()
            .flatten();
    if let Some(email) = email {
        let url = crate::util::gravatar_url(&email);
        match fetch_image(&url).await {
            Ok(Some((data, kind))) => return Some(("gravatar", data, kind)),
            Ok(None) => {}
            Err(error) => tracing::debug!(user = username, error = %error, "Gravatar unavailable"),
        }
    }
    let person = state.config.users.get(username)?.person.as_deref()?;
    let ha = state.home_assistant_for(username)?;
    match ha.person_picture(person).await {
        Ok(Some((data, kind))) => Some(("home_assistant", data, kind)),
        Ok(None) => None,
        Err(error) => {
            tracing::debug!(user = username, error = %format!("{error:#}"), "Home Assistant picture unavailable");
            None
        }
    }
}

async fn fetch_image(url: &str) -> anyhow::Result<Option<(Vec<u8>, String)>> {
    let response = crate::connectors::http_client().get(url).send().await?;
    if response.status() == reqwest::StatusCode::NOT_FOUND {
        return Ok(None);
    }
    let response = response.error_for_status()?;
    let data = response.bytes().await?.to_vec();
    Ok(sniff(&data).map(|kind| (data, kind.to_owned())))
}

/// The image type from its first bytes; only common photo formats pass.
pub fn sniff(data: &[u8]) -> Option<&'static str> {
    if data.len() > 4 * 1024 * 1024 {
        return None;
    }
    if data.starts_with(b"\x89PNG\r\n\x1a\n") {
        Some("image/png")
    } else if data.starts_with(&[0xFF, 0xD8, 0xFF]) {
        Some("image/jpeg")
    } else if data.len() > 12 && &data[..4] == b"RIFF" && &data[8..12] == b"WEBP" {
        Some("image/webp")
    } else if data.starts_with(b"GIF87a") || data.starts_with(b"GIF89a") {
        Some("image/gif")
    } else {
        None
    }
}

fn authorize(state: &AppState, actor: &str, target: &str) -> ApiResult<()> {
    if !state.config.users.contains_key(target) {
        return Err(ApiError::NotFound);
    }
    let admin = state.config.users.get(actor).is_some_and(|u| u.admin);
    if actor == target || admin {
        Ok(())
    } else {
        Err(ApiError::Forbidden)
    }
}

/// `GET /api/v1/users/{username}/avatar`
async fn info(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(username): Path<String>,
) -> ApiResult<Json<AvatarInfo>> {
    authorize(&state, &user.username, &username)?;
    Ok(Json(info_for(&state, &username).await?))
}

/// `PUT /api/v1/users/{username}/avatar`: the image bytes as the body.
async fn upload(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(username): Path<String>,
    body: Bytes,
) -> ApiResult<Json<AvatarInfo>> {
    authorize(&state, &user.username, &username)?;
    if body.len() > MAX_UPLOAD {
        return Err(ApiError::BadRequest(
            "The photo is too large; use one under 512 KB.".into(),
        ));
    }
    let kind = sniff(&body)
        .ok_or_else(|| ApiError::BadRequest("Use a PNG, JPEG, WebP or GIF photo.".into()))?;
    info_for(&state, &username).await?;
    sqlx::query(
        "UPDATE avatars SET uploaded = ?, uploaded_type = ?, version = version + 1 WHERE username = ?",
    )
    .bind(body.to_vec())
    .bind(kind)
    .bind(&username)
    .execute(&state.db)
    .await?;
    tracing::info!(user = %username, by = %user.username, "avatar uploaded");
    state.snapshot_changed(&username, "avatar").await;
    Ok(Json(info_for(&state, &username).await?))
}

/// `DELETE /api/v1/users/{username}/avatar`: back to Gravatar or Home Assistant.
async fn remove(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(username): Path<String>,
) -> ApiResult<Json<AvatarInfo>> {
    authorize(&state, &user.username, &username)?;
    info_for(&state, &username).await?;
    sqlx::query(
        "UPDATE avatars SET uploaded = NULL, uploaded_type = NULL, fetched_at = 0, version = version + 1 WHERE username = ?",
    )
    .bind(&username)
    .execute(&state.db)
    .await?;
    state.snapshot_changed(&username, "avatar").await;
    Ok(Json(info_for(&state, &username).await?))
}

#[cfg(test)]
mod tests {
    use super::sniff;

    #[test]
    fn only_images_pass() {
        assert_eq!(sniff(b"\x89PNG\r\n\x1a\nrest"), Some("image/png"));
        assert_eq!(sniff(&[0xFF, 0xD8, 0xFF, 0xE0]), Some("image/jpeg"));
        assert_eq!(sniff(b"RIFF\0\0\0\0WEBPVP8 "), Some("image/webp"));
        assert_eq!(sniff(b"<svg onload=alert(1)>"), None);
    }
}
