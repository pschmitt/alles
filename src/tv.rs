//! The TV tab: `GET /tv` (what's on, requests, downloads, upcoming),
//! `GET /tv/search`, `POST /tv/requests` and torrent controls. Reading needs
//! `read` access to TV, everything else `write`.

use std::sync::Arc;

use axum::extract::{Path, Query, State};
use axum::http::StatusCode;
use axum::routing::{get, post};
use axum::{Extension, Json, Router};
use serde::{Deserialize, Serialize};

use crate::access::{Access, Tab};
use crate::auth::CurrentUser;
use crate::connectors::media::{Control, DownloadScope, Media, Overview, Refused, SearchResult};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/tv", get(overview))
        .route("/tv/search", get(search))
        .route("/tv/library", get(library))
        .route("/tv/items/{id}", get(item_details))
        .route("/tv/items/{id}/download", post(start_item_download))
        .route("/tv/requests", post(request))
        .route(
            "/tv/requests/{id}",
            get(request_details).delete(cancel_request),
        )
        .nest("/tv", download_routes(DownloadScope::Tv))
        .route("/tv/play", post(play))
        .route("/tv/play/{token}/progress", post(progress))
}

pub(crate) fn download_routes(scope: DownloadScope) -> Router<AppState> {
    Router::new()
        .route("/downloads/{id}/start", post(start))
        .route("/downloads/{id}/stop", post(stop))
        .route("/downloads/{id}", get(download_details).delete(remove))
        .layer(Extension(scope))
}

async fn torrent_media(
    state: &AppState,
    user: &CurrentUser,
    scope: DownloadScope,
    need: Access,
) -> ApiResult<Arc<Media>> {
    match scope {
        DownloadScope::Tv => media(state, user, need).await,
        DownloadScope::Stash => {
            crate::stash::authorized(state, user, need).await?;
            state
                .media_for(&user.username)
                .cloned()
                .ok_or(ApiError::NotConfigured("media"))
        }
    }
}

async fn item_details(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
) -> ApiResult<Json<crate::connectors::media::ItemDetails>> {
    validate_item_id(&id)?;
    let media = media(&state, &user, Access::Read).await?;
    Ok(Json(
        media
            .item_details(state.jellyfin_user(&user.username), &id)
            .await
            .map_err(|e| ApiError::Upstream("jellyfin", e))?,
    ))
}

#[derive(Serialize)]
struct DownloadLink {
    url: String,
    filename: String,
}

async fn start_item_download(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
) -> ApiResult<Json<DownloadLink>> {
    validate_item_id(&id)?;
    let media = media(&state, &user, Access::Read).await?;
    let filename = media
        .download_name(state.jellyfin_user(&user.username), &id)
        .await
        .map_err(|e| ApiError::Upstream("jellyfin", e))?
        .ok_or_else(|| ApiError::Denied("Download isn't available for this item.".into()))?;
    let token = media
        .issue_download(user.username, user.session_id, id)
        .await;
    Ok(Json(DownloadLink {
        url: format!("/tv/file/{token}"),
        filename,
    }))
}

async fn item_download(
    State(state): State<AppState>,
    Path(token): Path<String>,
    headers: axum::http::HeaderMap,
) -> ApiResult<axum::response::Response> {
    use axum::http::header;
    for connection in state.medias.values() {
        let Some(ticket) = connection.download_ticket(&token).await else {
            continue;
        };
        if !state
            .media_for(&ticket.username)
            .is_some_and(|media| Arc::ptr_eq(media, connection))
        {
            return Err(ApiError::NotFound);
        }
        let session: Option<(Option<i64>,)> = sqlx::query_as(
            "SELECT impersonator_session_id FROM sessions WHERE id = ? AND username = ?",
        )
        .bind(ticket.session_id)
        .bind(&ticket.username)
        .fetch_optional(&state.db)
        .await?;
        let session_exists = match session {
            None => false,
            Some((None,)) => true,
            Some((Some(_),)) => {
                crate::auth::impersonation_active(&state, ticket.session_id).await?
            }
        };
        if !session_exists {
            return Err(ApiError::NotFound);
        }
        crate::access::require(&state, &ticket.username, Tab::Tv, Access::Read).await?;
        let range = headers
            .get(header::RANGE)
            .and_then(|value| value.to_str().ok());
        let (upstream, filename) = connection
            .original_file(state.jellyfin_user(&ticket.username), &ticket.item, range)
            .await
            .map_err(|e| ApiError::Upstream("jellyfin", e))?
            .ok_or(ApiError::NotFound)?;
        let status = upstream.status();
        if !(status.is_success() || status == StatusCode::RANGE_NOT_SATISFIABLE) {
            return Err(ApiError::Upstream(
                "jellyfin",
                anyhow::anyhow!("Jellyfin answered {status}"),
            ));
        }
        return file_response(upstream, Some(&filename))
            .map_err(|e| ApiError::Upstream("jellyfin", e.into()));
    }
    Err(ApiError::NotFound)
}

async fn download_details(
    State(state): State<AppState>,
    user: CurrentUser,
    Extension(scope): Extension<DownloadScope>,
    Path(id): Path<i64>,
) -> ApiResult<Json<crate::connectors::media::DownloadDetails>> {
    let media = torrent_media(&state, &user, scope, Access::Read).await?;
    Ok(Json(
        media
            .download_details(id, scope)
            .await
            .map_err(|e| ApiError::Upstream("transmission", e))?
            .ok_or(ApiError::NotFound)?,
    ))
}

async fn request_details(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<i64>,
) -> ApiResult<Json<crate::connectors::media::RequestDetails>> {
    let media = media(&state, &user, Access::Read).await?;
    Ok(Json(
        media
            .request_details(state.jellyfin_user(&user.username), id)
            .await
            .map_err(|e| ApiError::Upstream("seerr", e))?
            .ok_or(ApiError::NotFound)?,
    ))
}

async fn cancel_request(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<i64>,
) -> ApiResult<StatusCode> {
    let media = media(&state, &user, Access::Write).await?;
    let cancelled = media
        .cancel_request(state.jellyfin_user(&user.username), id)
        .await
        .map_err(|e| match e.downcast::<Refused>() {
            Ok(refused) => ApiError::Denied(refused.0),
            Err(error) => ApiError::Upstream("seerr", error),
        })?;
    if !cancelled {
        return Err(ApiError::Denied(
            "Seerr does not allow you to remove this request.".into(),
        ));
    }
    state.snapshot_changed(&user.username, "tv").await;
    Ok(StatusCode::NO_CONTENT)
}

fn validate_item_id(id: &str) -> ApiResult<()> {
    if !crate::connectors::media::play::valid_item(id) {
        return Err(ApiError::BadRequest("Invalid item id.".into()));
    }
    Ok(())
}

/// Outside `/api/v1`: players can't send a bearer token, the stream token
/// in the path is the permission.
pub fn stream_routes() -> Router<AppState> {
    Router::new()
        .route("/tv/stream/{token}/{*path}", get(stream))
        .route("/tv/file/{token}", get(item_download))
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
    scope: DownloadScope,
    command: Control,
) -> ApiResult<StatusCode> {
    let media = torrent_media(&state, &user, scope, Access::Write).await?;
    if !media.has_transmission() {
        return Err(ApiError::NotConfigured("transmission"));
    }
    if !media
        .control(id, scope, command)
        .await
        .map_err(|e| ApiError::Upstream("transmission", e))?
    {
        return Err(ApiError::NotFound);
    }
    tracing::info!(user = %user.username, torrent = id, ?command, "torrent changed");
    Ok(StatusCode::NO_CONTENT)
}

async fn start(
    State(state): State<AppState>,
    user: CurrentUser,
    Extension(scope): Extension<DownloadScope>,
    Path(id): Path<i64>,
) -> ApiResult<StatusCode> {
    control(state, user, id, scope, Control::Start).await
}

async fn stop(
    State(state): State<AppState>,
    user: CurrentUser,
    Extension(scope): Extension<DownloadScope>,
    Path(id): Path<i64>,
) -> ApiResult<StatusCode> {
    control(state, user, id, scope, Control::Stop).await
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
    Extension(scope): Extension<DownloadScope>,
    Path(id): Path<i64>,
    Query(query): Query<RemoveQuery>,
) -> ApiResult<StatusCode> {
    control(
        state,
        user,
        id,
        scope,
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
    validate_item_id(&req.item_id)?;
    let media = media(&state, &user, Access::Read).await?;
    let playback = media
        .start(
            &user.username,
            state.jellyfin_user(&user.username),
            user.impersonating.then_some(user.session_id),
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
        if let Some(impersonation) = candidate.stream_allows(&token, &path).await {
            if let Some(id) = impersonation
                && !crate::auth::impersonation_active(&state, id)
                    .await
                    .unwrap_or(false)
            {
                return Err(StatusCode::NOT_FOUND);
            }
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
    file_response(upstream, None).map_err(|_| StatusCode::INTERNAL_SERVER_ERROR)
}

pub(crate) fn file_response(
    upstream: reqwest::Response,
    filename: Option<&str>,
) -> Result<axum::response::Response, axum::http::Error> {
    use axum::http::header;
    let mut response = axum::response::Response::builder().status(upstream.status());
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
    if let Some(filename) = filename {
        let encoded: String = url::form_urlencoded::byte_serialize(filename.as_bytes()).collect();
        response = response
            .header(
                header::CONTENT_DISPOSITION,
                format!(
                    "attachment; filename*=UTF-8''{}",
                    encoded.replace('+', "%20")
                ),
            )
            .header(header::X_CONTENT_TYPE_OPTIONS, "nosniff")
            .header(header::REFERRER_POLICY, "no-referrer");
    }
    response = response.header(header::CACHE_CONTROL, "private, no-store");
    response.body(axum::body::Body::from_stream(upstream.bytes_stream()))
}
