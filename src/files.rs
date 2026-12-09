//! The Files tab: the user's own Nextcloud files. File names and paths are
//! private, so these routes sit outside the request trace (see `api.rs`).

use axum::body::Body;
use axum::extract::{Query, State};
use axum::http::{HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use axum::routing::{get, post};
use axum::{Json, Router};
use serde::Deserialize;

use crate::access::{Access, Tab};
use crate::auth::CurrentUser;
use crate::connectors::nextcloud::{Listing, Login, Nextcloud, Refused, SearchResults};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

const PRIVATE: &str = "private, no-store";

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/files", get(list).delete(remove))
        .route(
            "/files/content",
            get(content)
                .put(upload)
                .layer(axum::extract::DefaultBodyLimit::disable()),
        )
        .route("/files/search", get(search))
        .route("/files/preview", get(preview))
        .route("/files/folder", post(create_folder))
        .route("/files/move", post(rename))
        .route_layer(axum::middleware::from_fn(private_response))
}

async fn private_response(
    request: axum::extract::Request,
    next: axum::middleware::Next,
) -> Response {
    let mut response = next.run(request).await;
    let headers = response.headers_mut();
    headers.insert(header::CACHE_CONTROL, HeaderValue::from_static(PRIVATE));
    headers.insert(
        header::REFERRER_POLICY,
        HeaderValue::from_static("no-referrer"),
    );
    response
}

/// The user's Nextcloud and login, when they may use the tab at `need`.
async fn authorized<'a>(
    state: &'a AppState,
    user: &CurrentUser,
    need: Access,
) -> ApiResult<(&'a Nextcloud, &'a Login)> {
    // An admin looking through someone's eyes doesn't get their files.
    if user.impersonating {
        return Err(ApiError::NotFound);
    }
    let (nextcloud, login) = state
        .nextcloud_for(&user.username)
        .ok_or(ApiError::NotFound)?;
    crate::access::require(state, &user.username, Tab::Files, need).await?;
    Ok((nextcloud, login))
}

fn failed(error: anyhow::Error) -> ApiError {
    match error.downcast_ref::<Refused>() {
        Some(Refused::Missing) => ApiError::NotFound,
        Some(refused @ Refused::Forbidden) => ApiError::Denied(refused.to_string()),
        Some(refused) => ApiError::Conflict(refused.to_string()),
        None => ApiError::Upstream("nextcloud", error),
    }
}

/// A path from the user's root: `/`, or `/`-separated names without `.`,
/// `..` or control characters.
fn clean(path: &str) -> ApiResult<String> {
    let segments: Vec<&str> = path.split('/').filter(|s| !s.is_empty()).collect();
    if !path.starts_with('/') || path.len() > 4096 || segments.iter().any(|s| !valid_name(s)) {
        return Err(ApiError::BadRequest("That isn't a valid path.".into()));
    }
    Ok(format!("/{}", segments.join("/")))
}

fn valid_name(name: &str) -> bool {
    !name.is_empty()
        && name != "."
        && name != ".."
        && name.len() <= 250
        && name.trim() == name
        && !name.chars().any(|c| c == '/' || c.is_control())
}

/// The parent folder and the name of a path other than `/`.
fn split(path: &str) -> ApiResult<(&str, &str)> {
    let (parent, name) = path.rsplit_once('/').unwrap_or(("", path));
    if name.is_empty() {
        return Err(ApiError::BadRequest(
            "The root folder can't be changed.".into(),
        ));
    }
    Ok((if parent.is_empty() { "/" } else { parent }, name))
}

#[derive(Deserialize)]
struct PathQuery {
    #[serde(default = "root")]
    path: String,
}

fn root() -> String {
    "/".into()
}

/// `GET /api/v1/files?path=/Photos`: a folder.
async fn list(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<PathQuery>,
) -> ApiResult<Json<Listing>> {
    let (nextcloud, login) = authorized(&state, &user, Access::Read).await?;
    let path = clean(&query.path)?;
    Ok(Json(nextcloud.list(login, &path).await.map_err(failed)?))
}

#[derive(Deserialize)]
struct SearchQuery {
    #[serde(default = "root")]
    path: String,
    q: String,
}

/// The words of a search: at least one, none shorter than two characters.
fn search_words(query: &str) -> ApiResult<Vec<String>> {
    let words: Vec<String> = query
        .split_whitespace()
        .take(8)
        .map(|word| word.chars().take(100).collect())
        .collect();
    if words.is_empty() || words.iter().any(|word: &String| word.chars().count() < 2) {
        return Err(ApiError::BadRequest(
            "Search for words of two or more letters.".into(),
        ));
    }
    Ok(words)
}

/// `GET /api/v1/files/search?path=/Photos&q=beach`: matching names in the
/// folder and everything under it.
async fn search(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<SearchQuery>,
) -> ApiResult<Json<SearchResults>> {
    let (nextcloud, login) = authorized(&state, &user, Access::Read).await?;
    let path = clean(&query.path)?;
    let words = search_words(&query.q)?;
    Ok(Json(
        nextcloud
            .search(login, &path, &words)
            .await
            .map_err(failed)?,
    ))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ContentQuery {
    path: String,
    /// Save it rather than show it.
    #[serde(default)]
    download: bool,
}

/// `GET /api/v1/files/content?path=…`: the file, with `Range` support.
async fn content(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<ContentQuery>,
    headers: HeaderMap,
) -> ApiResult<Response> {
    let (nextcloud, login) = authorized(&state, &user, Access::Read).await?;
    let path = clean(&query.path)?;
    let (_, name) = split(&path)?;
    let range = headers
        .get(header::RANGE)
        .and_then(|value| value.to_str().ok());
    let upstream = nextcloud
        .download(login, &path, range)
        .await
        .map_err(failed)?;
    let mut response = Response::builder().status(upstream.status());
    for name in [
        header::CONTENT_TYPE,
        header::CONTENT_LENGTH,
        header::CONTENT_RANGE,
        header::ACCEPT_RANGES,
        header::ETAG,
        header::LAST_MODIFIED,
    ] {
        if let Some(value) = upstream.headers().get(&name) {
            response = response.header(name, value.clone());
        }
    }
    let disposition = if query.download {
        "attachment"
    } else {
        "inline"
    };
    response = response
        .header(header::CONTENT_DISPOSITION, content_disposition(disposition, name))
        .header(header::X_CONTENT_TYPE_OPTIONS, "nosniff")
        // Shown inline, a file never runs as part of alles.
        .header(header::CONTENT_SECURITY_POLICY, "sandbox; default-src 'none'; img-src 'self' data:; media-src 'self'; style-src 'unsafe-inline'");
    response
        .body(Body::from_stream(upstream.bytes_stream()))
        .map_err(|error| ApiError::Internal(error.into()))
}

/// `inline; filename*=UTF-8''…` with a plain ASCII fallback.
fn content_disposition(kind: &str, name: &str) -> HeaderValue {
    let ascii: String = name
        .chars()
        .map(|c| {
            if c.is_ascii_graphic() && c != '"' && c != '\\' || c == ' ' {
                c
            } else {
                '_'
            }
        })
        .collect();
    let encoded = percent_encoding::utf8_percent_encode(name, percent_encoding::NON_ALPHANUMERIC);
    HeaderValue::from_str(&format!(
        "{kind}; filename=\"{ascii}\"; filename*=UTF-8''{encoded}"
    ))
    .unwrap_or_else(|_| HeaderValue::from_static("attachment"))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct UploadQuery {
    path: String,
    /// Replace a file of that name instead of failing.
    #[serde(default)]
    overwrite: bool,
}

/// `PUT /api/v1/files/content?path=…`: the body becomes the file.
async fn upload(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<UploadQuery>,
    headers: HeaderMap,
    body: Body,
) -> ApiResult<StatusCode> {
    let (nextcloud, login) = authorized(&state, &user, Access::Write).await?;
    let path = clean(&query.path)?;
    split(&path)?;
    let length = headers
        .get(header::CONTENT_LENGTH)
        .and_then(|value| value.to_str().ok())
        .and_then(|value| value.parse().ok());
    let body = reqwest::Body::wrap_stream(body.into_data_stream());
    nextcloud
        .upload(login, &path, body, length, query.overwrite)
        .await
        .map_err(failed)?;
    Ok(StatusCode::NO_CONTENT)
}

#[derive(Deserialize)]
struct PreviewQuery {
    id: u64,
    #[serde(default = "default_preview")]
    size: u32,
}

fn default_preview() -> u32 {
    256
}

/// `GET /api/v1/files/preview?id=…&size=256`: a square thumbnail.
async fn preview(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<PreviewQuery>,
) -> ApiResult<Response> {
    let (nextcloud, login) = authorized(&state, &user, Access::Read).await?;
    let size = query.size.clamp(32, 1024);
    let upstream = nextcloud
        .preview(login, query.id, size)
        .await
        .map_err(failed)?;
    let kind = upstream
        .headers()
        .get(header::CONTENT_TYPE)
        .filter(|value| value.as_bytes().starts_with(b"image/"))
        .cloned()
        .ok_or(ApiError::NotFound)?;
    let bytes = upstream
        .bytes()
        .await
        .map_err(|error| ApiError::Upstream("nextcloud", error.without_url().into()))?;
    Ok((
        [
            (header::CONTENT_TYPE, kind),
            (
                header::X_CONTENT_TYPE_OPTIONS,
                HeaderValue::from_static("nosniff"),
            ),
        ],
        bytes,
    )
        .into_response())
}

#[derive(Deserialize)]
struct FolderRequest {
    path: String,
}

/// `POST /api/v1/files/folder {path}`: a new, empty folder.
async fn create_folder(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(request): Json<FolderRequest>,
) -> ApiResult<StatusCode> {
    let (nextcloud, login) = authorized(&state, &user, Access::Write).await?;
    let path = clean(&request.path)?;
    split(&path)?;
    nextcloud
        .create_folder(login, &path)
        .await
        .map_err(failed)?;
    Ok(StatusCode::NO_CONTENT)
}

#[derive(Deserialize)]
struct MoveRequest {
    from: String,
    to: String,
}

/// `POST /api/v1/files/move {from, to}`: rename or move; never replaces.
async fn rename(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(request): Json<MoveRequest>,
) -> ApiResult<StatusCode> {
    let (nextcloud, login) = authorized(&state, &user, Access::Write).await?;
    let (from, to) = (clean(&request.from)?, clean(&request.to)?);
    split(&from)?;
    split(&to)?;
    if to == from || to.starts_with(&format!("{from}/")) {
        return Err(ApiError::BadRequest(
            "A folder can't go inside itself.".into(),
        ));
    }
    nextcloud.rename(login, &from, &to).await.map_err(failed)?;
    Ok(StatusCode::NO_CONTENT)
}

/// `DELETE /api/v1/files?path=…`: to the user's Nextcloud trash bin.
async fn remove(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<PathQuery>,
) -> ApiResult<StatusCode> {
    let (nextcloud, login) = authorized(&state, &user, Access::Write).await?;
    let path = clean(&query.path)?;
    split(&path)?;
    nextcloud.delete(login, &path).await.map_err(failed)?;
    Ok(StatusCode::NO_CONTENT)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn splits_search_words() {
        assert_eq!(search_words("  beach  2026 ").unwrap(), ["beach", "2026"]);
        assert!(search_words("   ").is_err());
        assert!(search_words("a beach").is_err());
    }

    #[test]
    fn cleans_paths() {
        assert_eq!(clean("/").unwrap(), "/");
        assert_eq!(clean("/Photos//2026/").unwrap(), "/Photos/2026");
        assert_eq!(clean("/a b/ä.txt").unwrap(), "/a b/ä.txt");
        for bad in ["", "Photos", "/../etc", "/a/./b", "/a\u{0}b", "/ lead"] {
            assert!(clean(bad).is_err(), "{bad:?}");
        }
        assert_eq!(split("/Photos/a.jpg").unwrap(), ("/Photos", "a.jpg"));
        assert_eq!(split("/a.jpg").unwrap(), ("/", "a.jpg"));
        assert!(split("/").is_err());
    }

    #[test]
    fn names_downloads() {
        assert_eq!(
            content_disposition("inline", "Bild ä \"x\".jpg"),
            "inline; filename=\"Bild _ _x_.jpg\"; filename*=UTF-8''Bild%20%C3%A4%20%22x%22%2Ejpg"
        );
    }
}
