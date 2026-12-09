use std::collections::HashMap;
use std::time::{Duration, Instant};

use axum::extract::{Path, Query, State};
use axum::http::{HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use axum::routing::{get, post};
use axum::{Json, Router};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use tokio::sync::Mutex;

use crate::access::{Access, Tab};
use crate::auth::CurrentUser;
use crate::config::{StashConfig, read_secret};
use crate::connectors::media::{Download, DownloadScope};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

const OWNER: &str = "pschmitt";
const PAGE_SIZE: u32 = 30;
const PRIVATE: &str = "private, no-store";

impl Stash {
    /// For the Admin page: Stash answers with our key.
    pub async fn probe(&self) -> crate::services::ServiceStatus {
        crate::services::check(
            "Stash",
            "",
            self.client
                .get(self.url.clone())
                .header("ApiKey", self.key.clone()),
            &[],
        )
        .await
    }
}

pub struct Stash {
    url: url::Url,
    client: reqwest::Client,
    key: HeaderValue,
    tickets: Mutex<HashMap<String, Ticket>>,
}

#[derive(Clone)]
struct Ticket {
    session: i64,
    session_hash: Vec<u8>,
    scope: TicketScope,
    expires: Instant,
}

#[derive(Clone)]
enum TicketScope {
    Media {
        scene: u64,
        filename: Option<String>,
    },
    Artwork(Vec<u64>),
}

impl Stash {
    pub fn new(config: &StashConfig) -> anyhow::Result<Self> {
        let mut url = config.url.clone();
        anyhow::ensure!(
            matches!(url.scheme(), "http" | "https")
                && url.host().is_some()
                && url.username().is_empty()
                && url.password().is_none()
                && url.query().is_none()
                && url.fragment().is_none(),
            "stash.url must be an HTTP(S) base URL"
        );
        if !url.path().ends_with('/') {
            url.set_path(&format!("{}/", url.path()));
        }
        let mut key = HeaderValue::from_str(&read_secret(&config.api_key_file)?)?;
        key.set_sensitive(true);
        Ok(Self {
            url,
            client: reqwest::Client::builder()
                .redirect(reqwest::redirect::Policy::none())
                .connect_timeout(Duration::from_secs(10))
                .read_timeout(Duration::from_secs(45))
                .build()?,
            key,
            tickets: Mutex::default(),
        })
    }

    fn request(&self, method: reqwest::Method, path: &str) -> reqwest::RequestBuilder {
        self.client
            .request(
                method,
                self.url.join(path).expect("fixed relative Stash route"),
            )
            .header("ApiKey", self.key.clone())
    }

    async fn query<T: serde::de::DeserializeOwned>(
        &self,
        query: &str,
        variables: Value,
    ) -> ApiResult<T> {
        #[derive(Deserialize)]
        struct Reply<T> {
            data: Option<T>,
            #[serde(default)]
            errors: Vec<Value>,
        }
        let result = self
            .request(reqwest::Method::POST, "graphql")
            .timeout(Duration::from_secs(25))
            .json(&json!({ "query": query, "variables": variables }))
            .send()
            .await
            .map_err(upstream_error)?;
        if !result.status().is_success() {
            return Err(unavailable());
        }
        let reply: Reply<T> = result.json().await.map_err(upstream_error)?;
        reply
            .data
            .filter(|_| reply.errors.is_empty())
            .ok_or_else(unavailable)
    }
}

fn upstream_error(error: reqwest::Error) -> ApiError {
    ApiError::Upstream("stash", error.without_url().into())
}

fn unavailable() -> ApiError {
    ApiError::Upstream("stash", anyhow::anyhow!("Stash request failed"))
}

pub fn enabled(state: &AppState, username: &str) -> bool {
    username == OWNER && crate::profile::is_admin(state, username) && state.stash.is_some()
}

pub(crate) async fn authorized<'a>(
    state: &'a AppState,
    user: &CurrentUser,
    need: Access,
) -> ApiResult<&'a Stash> {
    if user.impersonating || !enabled(state, &user.username) {
        return Err(ApiError::NotFound);
    }
    crate::access::require(state, &user.username, Tab::Stash, need).await?;
    state.stash.as_deref().ok_or(ApiError::NotFound)
}

pub fn routes() -> Router<AppState> {
    Router::new()
        .nest(
            "/stash",
            crate::tv::download_routes(DownloadScope::Stash)
                .route_layer(axum::middleware::from_fn(private_request)),
        )
        .route("/stash/downloads", get(downloads))
        .route("/stash/scenes", get(search))
        .route("/stash/scenes/{id}/play", post(play))
        .route("/stash/scenes/{id}/download", post(download))
}

async fn downloads(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<impl IntoResponse> {
    authorized(&state, &user, Access::Read).await?;
    let downloads: Vec<Download> = match state.media_for(&user.username) {
        Some(media) if media.has_transmission() => media
            .downloads(DownloadScope::Stash)
            .await
            .map_err(|e| ApiError::Upstream("transmission", e))?,
        _ => Vec::new(),
    };
    Ok(([(header::CACHE_CONTROL, PRIVATE)], Json(downloads)))
}

pub fn stream_routes() -> Router<AppState> {
    Router::new()
        .route("/stash/media/{token}/{*path}", get(media))
        // The ticket is a scoped credential and must stay out of request traces.
        .route_layer(axum::middleware::from_fn(crate::stash::private_request))
}

async fn private_request(
    request: axum::extract::Request,
    next: axum::middleware::Next,
) -> Response {
    let mut response = next.run(request).await;
    response
        .headers_mut()
        .insert(header::CACHE_CONTROL, HeaderValue::from_static(PRIVATE));
    response.headers_mut().insert(
        header::REFERRER_POLICY,
        HeaderValue::from_static("no-referrer"),
    );
    response.headers_mut().insert(
        header::X_CONTENT_TYPE_OPTIONS,
        HeaderValue::from_static("nosniff"),
    );
    response
}

#[derive(Deserialize)]
struct Search {
    #[serde(default)]
    q: String,
    #[serde(default = "first_page")]
    page: u32,
}

fn first_page() -> u32 {
    1
}

#[derive(Deserialize)]
struct Scene {
    id: String,
    title: Option<String>,
    files: Vec<SceneFile>,
}

#[derive(Deserialize)]
struct SceneFile {
    basename: String,
    duration: Option<f64>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SceneView {
    id: String,
    title: String,
    duration_seconds: Option<f64>,
    thumbnail: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Results {
    scenes: Vec<SceneView>,
    has_more: bool,
}

async fn search(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<Search>,
) -> ApiResult<impl IntoResponse> {
    let stash = authorized(&state, &user, Access::Read).await?;
    let q = query.q.trim();
    if q.chars().count() > 100 || !(1..=10_000).contains(&query.page) {
        return Err(ApiError::BadRequest("Invalid search or page.".into()));
    }
    #[derive(Deserialize)]
    struct Data {
        #[serde(rename = "findScenes")]
        found: Found,
    }
    #[derive(Deserialize)]
    struct Found {
        count: u32,
        scenes: Vec<Scene>,
    }
    let data: Data = stash
        .query(
            "query Scenes($filter: FindFilterType) {
            findScenes(filter: $filter) { count scenes { id title files { basename duration } } }
        }",
            json!({ "filter": { "q": q, "page": query.page, "per_page": PAGE_SIZE,
                            "sort": "created_at", "direction": "DESC" } }),
        )
        .await?;
    let scenes: Vec<_> = data
        .found
        .scenes
        .into_iter()
        .filter_map(|scene| {
            let id = scene.id.parse::<u64>().ok()?;
            let file = scene.files.into_iter().next()?;
            let title = scene
                .title
                .as_deref()
                .map(str::trim)
                .filter(|title| !title.is_empty())
                .map_or_else(|| filename_title(&file.basename), str::to_owned);
            Some((id, title, file.duration))
        })
        .collect();
    let token = issue_ticket(
        &state,
        stash,
        user.session_id,
        TicketScope::Artwork(scenes.iter().map(|(id, _, _)| *id).collect()),
        Duration::from_secs(3600),
    )
    .await?;
    let scenes = scenes
        .into_iter()
        .map(|(id, title, duration_seconds)| SceneView {
            id: id.to_string(),
            title,
            duration_seconds,
            thumbnail: format!("/stash/media/{token}/thumb/{id}"),
        })
        .collect();
    Ok((
        [(header::CACHE_CONTROL, PRIVATE)],
        Json(Results {
            scenes,
            has_more: data.found.count > query.page * PAGE_SIZE && query.page < 10_000,
        }),
    ))
}

fn filename_title(basename: &str) -> String {
    let stem = std::path::Path::new(basename)
        .file_stem()
        .and_then(|stem| stem.to_str())
        .unwrap_or(basename)
        .trim();
    stem.strip_suffix(']')
        .and_then(|stem| stem.rsplit_once(" ["))
        .filter(|(_, id)| {
            (8..=64).contains(&id.len()) && id.bytes().all(|byte| byte.is_ascii_hexdigit())
        })
        .map_or(stem, |(title, _)| title)
        .to_owned()
}

#[derive(Serialize)]
struct Link {
    url: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    filename: Option<String>,
}

async fn play(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(scene): Path<u64>,
) -> ApiResult<impl IntoResponse> {
    let stash = authorized(&state, &user, Access::Read).await?;
    issue(&state, stash, user.session_id, scene, None).await
}

async fn download(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(scene): Path<u64>,
) -> ApiResult<impl IntoResponse> {
    let stash = authorized(&state, &user, Access::Read).await?;
    #[derive(Deserialize)]
    struct Data {
        #[serde(rename = "findScene")]
        scene: Option<Scene>,
    }
    let data: Data = stash
        .query(
            "query File($id: ID!) { findScene(id: $id) { id title files { basename duration } } }",
            json!({ "id": scene.to_string() }),
        )
        .await?;
    let name = data
        .scene
        .and_then(|scene| scene.files.into_iter().next())
        .map(|file| file.basename)
        .ok_or(ApiError::NotFound)?;
    issue(&state, stash, user.session_id, scene, Some(name)).await
}

async fn issue(
    state: &AppState,
    stash: &Stash,
    session: i64,
    scene: u64,
    filename: Option<String>,
) -> ApiResult<impl IntoResponse + use<>> {
    let (path, lifetime) = if filename.is_some() {
        ("original", Duration::from_secs(24 * 3600))
    } else {
        ("video.m3u8", Duration::from_secs(8 * 3600))
    };
    let token = issue_ticket(
        state,
        stash,
        session,
        TicketScope::Media {
            scene,
            filename: filename.clone(),
        },
        lifetime,
    )
    .await?;
    Ok((
        [(header::CACHE_CONTROL, PRIVATE)],
        Json(Link {
            url: format!("/stash/media/{token}/{path}"),
            filename,
        }),
    ))
}

async fn issue_ticket(
    state: &AppState,
    stash: &Stash,
    session: i64,
    scope: TicketScope,
    lifetime: Duration,
) -> ApiResult<String> {
    let session_hash: Vec<u8> = sqlx::query_scalar(
        "SELECT token_hash FROM sessions WHERE id = ? AND username = ? AND impersonator_session_id IS NULL",
    )
    .bind(session)
    .bind(OWNER)
    .fetch_optional(&state.db)
    .await?
    .ok_or(ApiError::Unauthorized)?;
    let token = crate::util::random_token();
    let now = Instant::now();
    let mut tickets = stash.tickets.lock().await;
    tickets.retain(|_, ticket| ticket.expires > now);
    tickets.insert(
        token.clone(),
        Ticket {
            session,
            session_hash,
            scope,
            expires: now + lifetime,
        },
    );
    Ok(token)
}

async fn media(
    State(state): State<AppState>,
    Path((token, path)): Path<(String, String)>,
    headers: HeaderMap,
) -> ApiResult<Response> {
    let stash = state
        .stash
        .as_deref()
        .filter(|_| enabled(&state, OWNER))
        .ok_or(ApiError::NotFound)?;
    let ticket = stash
        .tickets
        .lock()
        .await
        .get(&token)
        .filter(|ticket| ticket.expires > Instant::now())
        .cloned()
        .ok_or(ApiError::NotFound)?;
    let active: bool = sqlx::query_scalar(
        "SELECT EXISTS(SELECT 1 FROM sessions WHERE id = ? AND username = ? AND token_hash = ? AND impersonator_session_id IS NULL)",
    ).bind(ticket.session).bind(OWNER).bind(&ticket.session_hash).fetch_one(&state.db).await?;
    if !active {
        return Err(ApiError::NotFound);
    }
    crate::access::require(&state, OWNER, Tab::Stash, Access::Read).await?;
    let (scene, filename) = match ticket.scope {
        TicketScope::Artwork(scenes) => {
            let (kind, id) = path.split_once('/').ok_or(ApiError::NotFound)?;
            let scene = id
                .parse::<u64>()
                .ok()
                .filter(|id| scenes.contains(id))
                .ok_or(ApiError::NotFound)?;
            return match kind {
                "thumb" => thumbnail(stash, scene).await,
                "preview" => preview(stash, scene, headers.get(header::RANGE)).await,
                _ => Err(ApiError::NotFound),
            };
        }
        TicketScope::Media { scene, filename } => (scene, filename),
    };
    let route = match (filename.is_some(), path.as_str()) {
        (true, "original") => "stream".to_owned(),
        (false, "video.m3u8") => "stream.m3u8".to_owned(),
        (false, path) => {
            let segment = path
                .strip_prefix("video.m3u8/")
                .and_then(|s| s.strip_suffix(".ts"))
                .and_then(|s| s.parse::<u32>().ok())
                .ok_or(ApiError::NotFound)?;
            format!("stream.m3u8/{segment}.ts")
        }
        _ => return Err(ApiError::NotFound),
    };
    let mut request = stash.request(reqwest::Method::GET, &format!("scene/{scene}/{route}"));
    if let Some(range) = headers.get(header::RANGE) {
        request = request.header(header::RANGE, range);
    }
    let upstream = request.send().await.map_err(upstream_error)?;
    match upstream.status() {
        StatusCode::NOT_FOUND => return Err(ApiError::NotFound),
        status if status.is_success() || status == StatusCode::RANGE_NOT_SATISFIABLE => {}
        _ => return Err(unavailable()),
    }
    if path == "video.m3u8" {
        let manifest = upstream.text().await.map_err(upstream_error)?;
        let mut rewritten = String::new();
        for line in manifest.lines() {
            if line.starts_with('#') || line.is_empty() {
                if line.contains("URI=") {
                    return Err(unavailable());
                }
                rewritten.push_str(line);
            } else {
                let segment = line
                    .split('?')
                    .next()
                    .and_then(|s| s.rsplit('/').next())
                    .and_then(|s| s.strip_suffix(".ts"))
                    .and_then(|s| s.parse::<u32>().ok())
                    .ok_or_else(unavailable)?;
                rewritten.push_str(&format!("video.m3u8/{segment}.ts"));
            }
            rewritten.push('\n');
        }
        return Ok((
            [(header::CONTENT_TYPE, "application/vnd.apple.mpegurl")],
            rewritten,
        )
            .into_response());
    }
    let mut response = crate::tv::file_response(upstream, filename.as_deref())
        .map_err(|error| ApiError::Internal(error.into()))?;
    response.headers_mut().insert(
        header::CONTENT_TYPE,
        HeaderValue::from_static(if filename.is_some() {
            "application/octet-stream"
        } else {
            "video/mp2t"
        }),
    );
    Ok(response)
}

async fn thumbnail(stash: &Stash, scene: u64) -> ApiResult<Response> {
    let reply = stash
        .request(reqwest::Method::GET, &format!("scene/{scene}/screenshot"))
        .timeout(Duration::from_secs(12))
        .send()
        .await
        .map_err(upstream_error)?;
    let image = reply
        .headers()
        .get(header::CONTENT_TYPE)
        .and_then(|value| value.to_str().ok())
        .is_some_and(|mime| {
            matches!(
                mime,
                "image/jpeg" | "image/png" | "image/webp" | "image/gif"
            )
        });
    if reply.status() != StatusCode::OK || !image {
        return Err(ApiError::NotFound);
    }
    crate::tv::file_response(reply, None).map_err(|error| ApiError::Internal(error.into()))
}

async fn preview(stash: &Stash, scene: u64, range: Option<&HeaderValue>) -> ApiResult<Response> {
    let mut request = stash.request(reqwest::Method::GET, &format!("scene/{scene}/preview"));
    if let Some(range) = range {
        request = request.header(header::RANGE, range);
    }
    let reply = request.send().await.map_err(upstream_error)?;
    let video = reply
        .headers()
        .get(header::CONTENT_TYPE)
        .and_then(|value| value.to_str().ok())
        .is_some_and(|mime| matches!(mime, "video/mp4" | "video/webm"));
    if reply.status() != StatusCode::RANGE_NOT_SATISFIABLE
        && (!matches!(reply.status(), StatusCode::OK | StatusCode::PARTIAL_CONTENT) || !video)
    {
        return Err(ApiError::NotFound);
    }
    crate::tv::file_response(reply, None).map_err(|error| ApiError::Internal(error.into()))
}
