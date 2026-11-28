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
        .route("/tv/requests", post(request))
        .route("/tv/downloads/{id}/start", post(start))
        .route("/tv/downloads/{id}/stop", post(stop))
        .route("/tv/downloads/{id}", delete(remove))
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
