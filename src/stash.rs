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
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

const OWNER: &str = "pschmitt";
const PAGE_SIZE: u32 = 30;
const PRIVATE: &str = "private, no-store";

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
    scene: u64,
    filename: Option<String>,
    expires: Instant,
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

async fn authorized<'a>(state: &'a AppState, user: &CurrentUser) -> ApiResult<&'a Stash> {
    if user.impersonating || !enabled(state, &user.username) {
        return Err(ApiError::NotFound);
    }
    crate::access::require(state, &user.username, Tab::Stash, Access::Read).await?;
    state.stash.as_deref().ok_or(ApiError::NotFound)
}

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/stash/scenes", get(search))
        .route("/stash/scenes/{id}/play", post(play))
        .route("/stash/scenes/{id}/download", post(download))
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
    let stash = authorized(&state, &user).await?;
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
    let scenes = data
        .found
        .scenes
        .into_iter()
        .filter_map(|scene| {
            let file = scene.files.into_iter().next()?;
            Some(SceneView {
                id: scene.id,
                title: scene
                    .title
                    .filter(|title| !title.trim().is_empty())
                    .unwrap_or(file.basename),
                duration_seconds: file.duration,
            })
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
    let stash = authorized(&state, &user).await?;
    issue(&state, stash, user.session_id, scene, None).await
}

async fn download(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(scene): Path<u64>,
) -> ApiResult<impl IntoResponse> {
    let stash = authorized(&state, &user).await?;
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
    let session_hash: Vec<u8> = sqlx::query_scalar(
        "SELECT token_hash FROM sessions WHERE id = ? AND username = ? AND impersonator_session_id IS NULL",
    )
    .bind(session)
    .bind(OWNER)
    .fetch_optional(&state.db)
    .await?
    .ok_or(ApiError::Unauthorized)?;
    let token = crate::util::random_token();
    let (path, lifetime) = if filename.is_some() {
        ("original", Duration::from_secs(24 * 3600))
    } else {
        ("video.m3u8", Duration::from_secs(8 * 3600))
    };
    let now = Instant::now();
    let mut tickets = stash.tickets.lock().await;
    tickets.retain(|_, ticket| ticket.expires > now);
    tickets.insert(
        token.clone(),
        Ticket {
            session,
            session_hash,
            scene,
            filename: filename.clone(),
            expires: now + lifetime,
        },
    );
    Ok((
        [(header::CACHE_CONTROL, PRIVATE)],
        Json(Link {
            url: format!("/stash/media/{token}/{path}"),
            filename,
        }),
    ))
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
    let route = match (ticket.filename.is_some(), path.as_str()) {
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
    let mut request = stash.request(
        reqwest::Method::GET,
        &format!("scene/{}/{route}", ticket.scene),
    );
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
    let mut response = crate::tv::file_response(upstream, ticket.filename.as_deref())
        .map_err(|error| ApiError::Internal(error.into()))?;
    response.headers_mut().insert(
        header::CONTENT_TYPE,
        HeaderValue::from_static(if ticket.filename.is_some() {
            "application/octet-stream"
        } else {
            "video/mp2t"
        }),
    );
    Ok(response)
}
