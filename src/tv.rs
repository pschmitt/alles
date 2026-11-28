//! The TV tab: `GET /tv` (what's on, requests, downloads, upcoming),
//! `GET /tv/search`, `POST /tv/requests` and torrent controls. Reading needs
//! `read` access to TV, everything else `write`.

use std::sync::Arc;

use axum::extract::{Path, Query, State};
use axum::http::StatusCode;
use axum::routing::{delete, get, post};
use axum::{Json, Router};
use serde::{Deserialize, Serialize};

use crate::access::{Access, Tab};
use crate::auth::CurrentUser;
use crate::connectors::media::{Control, Media, Overview, Refused, SearchResult};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/tv", get(overview))
        .route("/tv/search", get(search))
        .route("/tv/library", get(library))
        .route("/tv/requests", post(request))
        .route("/tv/downloads/{id}/start", post(start))
        .route("/tv/downloads/{id}/stop", post(stop))
        .route("/tv/downloads/{id}", delete(remove))
        .route("/tv/play", post(play))
        .route("/tv/play/{token}/progress", post(progress))
}

/// Outside `/api/v1`: players can't send a bearer token, the stream token
/// in the path is the permission.
pub fn stream_routes() -> Router<AppState> {
    Router::new().route("/tv/stream/{token}/{*path}", get(stream))
}

async fn media(state: &AppState, user: &CurrentUser, need: Access) -> ApiResult<Arc<Media>> {
    let media = state
        .media_for(&user.username)
        .cloned()
        .ok_or(ApiError::NotConfigured("media"))?;
    crate::access::require(state, &user.username, Tab::Tv, need).await?;
    Ok(media)
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct OverviewView {
    #[serde(flatten)]
    overview: Overview,
    access: Access,
}

async fn overview(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Json<OverviewView>> {
    let media = media(&state, &user, Access::Read).await?;
    let access = crate::access::of(&state, &user.username, Tab::Tv).await?;
    Ok(Json(OverviewView {
        overview: media.overview(state.jellyfin_user(&user.username)).await,
        access,
    }))
}

#[derive(Deserialize)]
struct SearchQuery {
    q: String,
}

async fn search(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<SearchQuery>,
) -> ApiResult<Json<Vec<SearchResult>>> {
    let media = media(&state, &user, Access::Read).await?;
    let q = query.q.trim();
    if q.is_empty() || q.chars().count() > 100 {
        return Err(ApiError::BadRequest(
            "Search for 1 to 100 characters.".into(),
        ));
    }
    if !media.can_request() {
        return Err(ApiError::NotConfigured("seerr"));
    }
    Ok(Json(
        media
            .search(q)
            .await
            .map_err(|e| ApiError::Upstream("seerr", e))?,
    ))
}

/// `GET /api/v1/tv/library?q=`: what the user's Jellyfin already has.
async fn library(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<SearchQuery>,
) -> ApiResult<Json<Vec<crate::connectors::media::Item>>> {
    let media = media(&state, &user, Access::Read).await?;
    let q = query.q.trim();
    if q.is_empty() || q.chars().count() > 100 {
        return Err(ApiError::BadRequest(
            "Search for 1 to 100 characters.".into(),
        ));
    }
    Ok(Json(
        media
            .library(state.jellyfin_user(&user.username), q)
            .await
            .map_err(|e| ApiError::Upstream("jellyfin", e))?,
    ))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct NewRequest {
    media_type: String,
    tmdb_id: i64,
}

async fn request(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(new): Json<NewRequest>,
) -> ApiResult<StatusCode> {
    if new.media_type != "movie" && new.media_type != "tv" {
        return Err(ApiError::BadRequest("mediaType is movie or tv.".into()));
    }
    if new.tmdb_id <= 0 {
        return Err(ApiError::BadRequest("Invalid tmdbId.".into()));
    }
    let media = media(&state, &user, Access::Write).await?;
    media
        .request(
            state.jellyfin_user(&user.username),
            &new.media_type,
            new.tmdb_id,
        )
        .await
        .map_err(|e| match e.downcast_ref::<Refused>() {
            Some(refused) => ApiError::Conflict(refused.0.clone()),
            None => ApiError::Upstream("seerr", e),
        })?;
    tracing::info!(user = %user.username, media = %new.media_type, tmdb = new.tmdb_id, "requested");
    state.snapshot_changed(&user.username, "tv").await;
    Ok(StatusCode::NO_CONTENT)
}

async fn control(
    state: AppState,
    user: CurrentUser,
    id: i64,
    command: Control,
) -> ApiResult<StatusCode> {
    let media = media(&state, &user, Access::Write).await?;
    if !media.has_transmission() {
        return Err(ApiError::NotConfigured("transmission"));
    }
    media
        .control(id, command)
        .await
        .map_err(|e| ApiError::Upstream("transmission", e))?;
    tracing::info!(user = %user.username, torrent = id, ?command, "torrent changed");
    Ok(StatusCode::NO_CONTENT)
}

async fn start(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<i64>,
) -> ApiResult<StatusCode> {
    control(state, user, id, Control::Start).await
}

async fn stop(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<i64>,
) -> ApiResult<StatusCode> {
    control(state, user, id, Control::Stop).await
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RemoveQuery {
    #[serde(default)]
    delete_data: bool,
}

async fn remove(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<i64>,
    Query(query): Query<RemoveQuery>,
) -> ApiResult<StatusCode> {
    control(
        state,
        user,
        id,
        Control::Remove {
            delete_data: query.delete_data,
        },
    )
    .await
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct PlayRequest {
    item_id: String,
    #[serde(default)]
    audio_index: Option<i64>,
    #[serde(default)]
    subtitle_index: Option<i64>,
    /// Burn the chosen subtitle into the picture (image subtitles).
    #[serde(default)]
    burn: bool,
    #[serde(default)]
    start_ms: Option<i64>,
}

/// `POST /api/v1/tv/play`: how to play a movie or episode, and a stream
/// token for it. Watching needs only read access.
async fn play(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<PlayRequest>,
) -> ApiResult<Json<crate::connectors::media::play::Playback>> {
    if !crate::connectors::media::play::valid_item(&req.item_id) {
        return Err(ApiError::BadRequest("Invalid item id.".into()));
    }
    let media = media(&state, &user, Access::Read).await?;
    let playback = media
        .start(
            &user.username,
            state.jellyfin_user(&user.username),
            crate::connectors::media::play::Request {
                item: req.item_id,
                audio_index: req.audio_index,
                subtitle_index: req.subtitle_index,
                burn: req.burn,
                start_ms: req.start_ms,
            },
        )
        .await
        .map_err(|e| {
            if e.to_string().contains("only movies and episodes") {
                ApiError::BadRequest("Only movies and episodes play in Alles.".into())
            } else {
                ApiError::Upstream("jellyfin", e)
            }
        })?;
    tracing::info!(user = %user.username, kind = playback.kind, "playback started");
    Ok(Json(playback))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Progress {
    position_ms: i64,
    #[serde(default)]
    stopped: bool,
}

/// `POST /api/v1/tv/play/{token}/progress`: save the position in Jellyfin;
/// `stopped` also ends the stream.
async fn progress(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(token): Path<String>,
    Json(req): Json<Progress>,
) -> ApiResult<StatusCode> {
    let media = media(&state, &user, Access::Read).await?;
    if media.stream_owner(&token).await.as_deref() != Some(user.username.as_str()) {
        return Err(ApiError::NotFound);
    }
    media
        .progress(&token, req.position_ms, req.stopped)
        .await
        .map_err(|e| ApiError::Upstream("jellyfin", e))?;
    if req.stopped {
        state.snapshot_changed(&user.username, "tv").await;
    }
    Ok(StatusCode::NO_CONTENT)
}

/// `GET /tv/stream/{token}/{*path}`: the video, playlists, segments and
/// subtitles of one playback, forwarded from Jellyfin with range support.
async fn stream(
    State(state): State<AppState>,
    Path((token, path)): Path<(String, String)>,
    axum::extract::RawQuery(query): axum::extract::RawQuery,
    headers: axum::http::HeaderMap,
) -> Result<axum::response::Response, StatusCode> {
    use axum::http::header;
    let mut media = None;
    for candidate in state.medias.values() {
        if candidate.stream_allows(&token, &path).await {
            media = Some(candidate.clone());
            break;
        }
    }
    let media = media.ok_or(StatusCode::NOT_FOUND)?;
    let range = headers
        .get(header::RANGE)
        .and_then(|v| v.to_str().ok())
        .map(str::to_owned);
    let upstream = media
        .forward(&path, query.as_deref(), range.as_deref())
        .await
        .map_err(|e| {
            tracing::warn!(error = %format!("{e:#}"), "stream failed");
            StatusCode::BAD_GATEWAY
        })?;
    let status =
        StatusCode::from_u16(upstream.status().as_u16()).unwrap_or(StatusCode::BAD_GATEWAY);
    let mut response = axum::response::Response::builder().status(status);
    for name in [
        header::CONTENT_TYPE,
        header::CONTENT_LENGTH,
        header::CONTENT_RANGE,
        header::ACCEPT_RANGES,
        header::LAST_MODIFIED,
    ] {
        if let Some(value) = upstream.headers().get(name.as_str())
            && let Ok(value) = axum::http::HeaderValue::from_bytes(value.as_bytes())
        {
            response = response.header(name, value);
        }
    }
    response = response.header(header::CACHE_CONTROL, "private, no-store");
    response
        .body(axum::body::Body::from_stream(upstream.bytes_stream()))
        .map_err(|_| StatusCode::INTERNAL_SERVER_ERROR)
}
