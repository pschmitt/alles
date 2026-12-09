//! The TV tab's media stack: Jellyfin (what you watch), Seerr (what you
//! request), Transmission (what is downloading), Sonarr and Radarr (what is
//! coming). Credentials and upstream sessions stay on the server.
//!
//! Jellyfin's API key is an admin key that acts for a user by id; Seerr's
//! acts for a user with `X-Api-User`. A user who has no Seerr account yet is
//! imported from Jellyfin on their first request. A stack with a personal
//! login authenticates directly as that user in both services.

use std::collections::HashMap;
use std::time::{Duration, Instant};

use anyhow::{Context, anyhow, bail};
use reqwest::header::{HeaderMap, HeaderName, HeaderValue};
use serde::Serialize;
use serde_json::{Value, json};
use tokio::sync::RwLock;

use crate::config::{MediaConfig, MediaService, read_secret};

mod auth;
pub mod play;

const TMDB_IMAGES: &str = "https://image.tmdb.org/t/p";
const DOWNLOAD_TICKET_AGE: Duration = Duration::from_secs(2 * 60 * 60);

/// Seerr declined (already requested, over quota, ...): the user's to read.
#[derive(Debug, thiserror::Error)]
#[error("{0}")]
pub struct Refused(pub String);

pub struct Media {
    http: reqwest::Client,
    personal: Option<auth::PersonalMedia>,
    jellyfin: Option<Service>,
    seerr: Option<Service>,
    sonarr: Option<Service>,
    radarr: Option<Service>,
    transmission: Option<Transmission>,
    /// Jellyfin user name (lowercase) to id.
    jellyfin_users: RwLock<HashMap<String, String>>,
    /// Jellyfin user id to Seerr user id.
    seerr_users: RwLock<HashMap<String, i64>>,
    /// Seerr request lists carry only TMDB ids; titles and posters are
    /// looked up once.
    titles: RwLock<HashMap<(String, i64), Title>>,
    /// Playback sessions by stream token (see `play.rs`).
    streams: RwLock<HashMap<String, play::Stream>>,
    download_tickets: RwLock<HashMap<String, DownloadTicket>>,
    /// For video: no overall timeout, a stream can run for hours.
    stream_http: reqwest::Client,
}

#[derive(Clone)]
pub struct DownloadTicket {
    pub username: String,
    pub session_id: i64,
    pub item: String,
    issued: Instant,
}

struct Service {
    base: url::Url,
    public: url::Url,
    key: Option<String>,
}

struct Transmission {
    url: url::Url,
    auth: Option<(String, String)>,
    session: RwLock<Option<String>>,
}

#[derive(Clone)]
struct Title {
    overview: Option<String>,
    title: String,
    year: Option<String>,
    poster: Option<String>,
}

/// What the TV tab shows. A section is `None` when its service is not set
/// up; services that failed this time are listed in `unavailable`.
#[derive(Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Overview {
    pub watching: Option<Watching>,
    pub requests: Option<Vec<RequestView>>,
    pub downloads: Option<Vec<Download>>,
    pub upcoming: Option<Vec<Upcoming>>,
    pub unavailable: Vec<&'static str>,
    /// Seerr is set up, so search and requests work.
    pub can_request: bool,
    /// Jellyfin's address for "open in Jellyfin".
    pub jellyfin_url: Option<String>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Watching {
    pub resume: Vec<Item>,
    pub next_up: Vec<Item>,
    pub latest: Vec<Item>,
}

#[derive(Serialize, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Item {
    pub id: String,
    pub title: String,
    pub subtitle: Option<String>,
    /// `movie`, `episode`, `series`, `season` or `other`.
    pub kind: &'static str,
    /// 0 to 1 for something started.
    pub progress: Option<f64>,
    /// Portrait artwork (poster).
    pub poster: Option<String>,
    /// Landscape artwork (episode still, backdrop).
    pub thumb: Option<String>,
    pub url: String,
    pub series_id: Option<String>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ItemDetails {
    pub item: Item,
    pub overview: Option<String>,
    pub genres: Vec<String>,
    pub rating: Option<String>,
    pub runtime_minutes: Option<i64>,
    pub download_name: Option<String>,
    pub episodes: Vec<Item>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RequestView {
    pub id: i64,
    pub media_type: String,
    pub tmdb_id: i64,
    pub title: String,
    pub year: Option<String>,
    pub poster: Option<String>,
    /// The request: `pending`, `approved`, `declined`, `failed` or `completed`.
    pub status: &'static str,
    /// The media: `available`, `partial`, `processing`, `pending` or `unknown`.
    pub availability: &'static str,
    pub can_remove: bool,
    pub requested_at: Option<i64>,
    pub url: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RequestDetails {
    pub request: RequestView,
    pub overview: Option<String>,
    pub seasons: Vec<i64>,
}

#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct SearchResult {
    pub media_type: String,
    pub tmdb_id: i64,
    pub title: String,
    pub year: Option<String>,
    pub overview: Option<String>,
    pub poster: Option<String>,
    /// `available`, `partial`, `processing`, `pending` or `null` (not requested).
    pub availability: Option<&'static str>,
}

#[derive(Serialize, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Download {
    pub id: i64,
    pub name: String,
    pub labels: Vec<String>,
    pub progress: f64,
    /// `stopped`, `queued`, `checking`, `downloading` or `seeding`.
    pub status: &'static str,
    pub rate_down: i64,
    pub rate_up: i64,
    /// Seconds left, when Transmission knows.
    pub eta: Option<i64>,
    pub size: i64,
    pub error: Option<String>,
    pub added_at: Option<i64>,
}

#[derive(Clone, Copy)]
pub enum DownloadScope {
    Tv,
    Stash,
}

impl DownloadScope {
    fn contains(self, labels: &[String]) -> bool {
        let has = |name| {
            labels
                .iter()
                .any(|label| label.trim().eq_ignore_ascii_case(name))
        };
        let whisparr = has("whisparr");
        match self {
            Self::Tv => !whisparr && ["sonarr", "radarr", "seerr"].into_iter().any(has),
            Self::Stash => whisparr,
        }
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadDetails {
    pub download: Download,
    pub files: Vec<DownloadFile>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadFile {
    pub name: String,
    pub size: i64,
    pub completed: i64,
}

#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Upcoming {
    /// `episode` or `movie`.
    pub kind: &'static str,
    pub title: String,
    pub subtitle: Option<String>,
    /// Unix milliseconds.
    pub at: i64,
    /// For movies: `cinema`, `digital` or `physical`.
    pub release: Option<&'static str>,
    pub poster: Option<String>,
    pub has_file: bool,
}

impl Media {
    pub fn allows_user(&self, username: &str) -> bool {
        self.personal
            .as_ref()
            .is_none_or(|personal| personal.matches(username))
    }

    pub fn new(config: &MediaConfig) -> anyhow::Result<Self> {
        let mut headers = HeaderMap::new();
        if let Some(file) = &config.headers_file {
            let text = read_secret(file)?;
            for line in text.lines().map(str::trim).filter(|l| !l.is_empty()) {
                let (name, value) = line
                    .split_once(':')
                    .with_context(|| format!("{}: expected `Name: value`", file.display()))?;
                let mut value = HeaderValue::from_str(value.trim())
                    .with_context(|| format!("{}: bad header value", file.display()))?;
                value.set_sensitive(true);
                headers.insert(
                    HeaderName::from_bytes(name.trim().as_bytes())
                        .with_context(|| format!("{}: bad header name", file.display()))?,
                    value,
                );
            }
        }
        let http = crate::util::http_client(|| {
            reqwest::Client::builder()
                .timeout(Duration::from_secs(15))
                .connect_timeout(Duration::from_secs(5))
                .user_agent(concat!("alles-server/", env!("CARGO_PKG_VERSION")))
                .default_headers(headers.clone())
        });
        let personal = config
            .user_login_file
            .as_deref()
            .map(auth::PersonalMedia::new)
            .transpose()?;
        let service =
            |s: &Option<MediaService>, needs_key: bool| -> anyhow::Result<Option<Service>> {
                s.as_ref()
                    .map(|s| {
                        Ok(Service {
                            base: s.url.clone(),
                            public: s.public_url.clone().unwrap_or_else(|| s.url.clone()),
                            key: needs_key
                                .then(|| read_secret(&s.api_key_file))
                                .transpose()?,
                        })
                    })
                    .transpose()
            };
        let transmission = match &config.transmission {
            Some(t) => Some(Transmission {
                url: t.url.clone(),
                auth: match (&t.username_file, &t.password_file) {
                    (Some(u), Some(p)) => Some((read_secret(u)?, read_secret(p)?)),
                    (None, None) => None,
                    _ => bail!("transmission: set both username_file and password_file"),
                },
                session: RwLock::new(None),
            }),
            None => None,
        };
        Ok(Self {
            http,
            jellyfin: service(&config.jellyfin, personal.is_none())?,
            seerr: service(&config.seerr, personal.is_none())?,
            personal,
            sonarr: service(&config.sonarr, true)?,
            radarr: service(&config.radarr, true)?,
            transmission,
            jellyfin_users: RwLock::default(),
            seerr_users: RwLock::default(),
            titles: RwLock::default(),
            streams: RwLock::default(),
            download_tickets: RwLock::default(),
            stream_http: crate::util::http_client(|| {
                reqwest::Client::builder()
                    .connect_timeout(Duration::from_secs(5))
                    .read_timeout(Duration::from_secs(60))
                    .user_agent(concat!("alles-server/", env!("CARGO_PKG_VERSION")))
                    .default_headers(headers.clone())
            }),
        })
    }

    /// For the Admin page: each configured service of this stack, on a cheap
    /// endpoint (public status pages where there are; Transmission's 409 is
    /// its handshake, so it counts as up).
    pub async fn probe(&self, connection: &str) -> Vec<crate::services::ServiceStatus> {
        use crate::services::{check, misconfigured};
        let services = [
            ("Jellyfin", &self.jellyfin, "System/Info/Public", false),
            ("Seerr", &self.seerr, "api/v1/status", false),
            ("Sonarr", &self.sonarr, "api/v3/system/status", true),
            ("Radarr", &self.radarr, "api/v3/system/status", true),
        ];
        let mut broken = Vec::new();
        let mut requests = Vec::new();
        for (name, service, path, keyed) in services {
            let Some(service) = service else { continue };
            match service.base.join(path) {
                Ok(url) => {
                    let mut request = self.http.get(url);
                    if let (true, Some(key)) = (keyed, &service.key) {
                        request = request.header("X-Api-Key", key);
                    }
                    requests.push((name, request));
                }
                Err(_) => broken.push(misconfigured(name, connection)),
            }
        }
        let mut results = futures_util::future::join_all(
            requests
                .into_iter()
                .map(|(name, request)| check(name, connection, request, &[])),
        )
        .await;
        results.append(&mut broken);
        if let Some(transmission) = &self.transmission {
            let mut request = self
                .http
                .post(transmission.url.clone())
                .json(&serde_json::json!({
                    "method": "session-get",
                    "arguments": {"fields": ["version"]}
                }));
            if let Some((user, password)) = &transmission.auth {
                request = request.basic_auth(user, Some(password));
            }
            results.push(check("Transmission", connection, request, &[409]).await);
        }
        results
    }

    pub fn can_request(&self) -> bool {
        self.seerr.is_some()
    }

    /// Everything the TV tab shows for `user` (their Jellyfin name), fetched
    /// in parallel; a failing service only blanks its own section.
    pub async fn overview(&self, user: &str) -> Overview {
        let (watching, requests, downloads, upcoming) = tokio::join!(
            async {
                match &self.jellyfin {
                    Some(_) => Some(self.watching(user).await),
                    None => None,
                }
            },
            async {
                match &self.seerr {
                    Some(_) => Some(self.requests(user).await),
                    None => None,
                }
            },
            async {
                match &self.transmission {
                    Some(_) => Some(self.downloads(DownloadScope::Tv).await),
                    None => None,
                }
            },
            async {
                if self.sonarr.is_some() || self.radarr.is_some() {
                    Some(self.upcoming().await)
                } else {
                    None
                }
            },
        );
        let mut overview = Overview {
            can_request: self.can_request(),
            jellyfin_url: self.jellyfin.as_ref().map(|j| j.public.to_string()),
            ..Overview::default()
        };
        let unavailable = &mut overview.unavailable;
        let watching = take("jellyfin", watching, unavailable);
        let requests = take("seerr", requests, unavailable);
        let downloads = take("transmission", downloads, unavailable);
        let upcoming = take("upcoming", upcoming, unavailable);
        overview.watching = watching;
        overview.requests = requests;
        overview.downloads = downloads;
        overview.upcoming = upcoming;
        overview
    }

    /* ---------- Jellyfin ---------- */

    async fn jellyfin_get(&self, path: &str, query: &[(&str, &str)]) -> anyhow::Result<Value> {
        let jf = self.jellyfin.as_ref().context("Jellyfin is not set up")?;
        let request = self.http.get(jf.base.join(path)?).query(query);
        let response = self.jellyfin_request(request).await?;
        if !response.status().is_success() {
            bail!("Jellyfin answered {}", response.status());
        }
        Ok(response.json().await?)
    }

    async fn jellyfin_user_id(&self, user: &str) -> anyhow::Result<String> {
        if let Some(personal) = &self.personal {
            return personal.jellyfin_user_id(self, user).await;
        }
        let key = user.to_lowercase();
        if let Some(id) = self.jellyfin_users.read().await.get(&key) {
            return Ok(id.clone());
        }
        let users = self.jellyfin_get("Users", &[]).await?;
        let mut map = self.jellyfin_users.write().await;
        for u in users.as_array().into_iter().flatten() {
            if let (Some(name), Some(id)) = (u["Name"].as_str(), u["Id"].as_str()) {
                map.insert(name.to_lowercase(), id.to_owned());
            }
        }
        map.get(&key)
            .cloned()
            .ok_or_else(|| anyhow!("no Jellyfin user named {user}"))
    }

    async fn jellyfin_item(&self, user_id: &str, id: &str) -> anyhow::Result<Value> {
        self.jellyfin_get(&format!("Items/{id}"), &[("userId", user_id)])
            .await
    }

    async fn can_download(&self, user_id: &str) -> anyhow::Result<bool> {
        let user = self.jellyfin_get(&format!("Users/{user_id}"), &[]).await?;
        Ok(user["Policy"]["EnableContentDownloading"].as_bool() == Some(true))
    }

    pub async fn item_details(&self, user: &str, id: &str) -> anyhow::Result<ItemDetails> {
        let uid = self.jellyfin_user_id(user).await?;
        let raw = self.jellyfin_item(&uid, id).await?;
        let item = self.item(&raw).context("Jellyfin returned no item")?;
        let mut download_name = original_filename(&raw);
        if download_name.is_some() && !self.can_download(&uid).await? {
            download_name = None;
        }
        let episodes = if item.kind == "series" {
            self.jellyfin_get(&format!("Shows/{id}/Episodes"), &[("userId", &uid)])
                .await?["Items"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(|episode| self.item(episode))
                .collect()
        } else {
            Vec::new()
        };
        Ok(ItemDetails {
            item,
            overview: raw["Overview"].as_str().map(str::to_owned),
            genres: raw["Genres"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(|genre| genre.as_str().map(str::to_owned))
                .collect(),
            rating: raw["OfficialRating"].as_str().map(str::to_owned),
            runtime_minutes: raw["RunTimeTicks"]
                .as_i64()
                .map(|ticks| ticks / 600_000_000),
            download_name,
            episodes,
        })
    }

    pub async fn download_name(&self, user: &str, id: &str) -> anyhow::Result<Option<String>> {
        let uid = self.jellyfin_user_id(user).await?;
        let raw = self.jellyfin_item(&uid, id).await?;
        let name = original_filename(&raw);
        if name.is_some() && !self.can_download(&uid).await? {
            return Ok(None);
        }
        Ok(name)
    }

    pub async fn issue_download(&self, username: String, session_id: i64, item: String) -> String {
        let token = crate::util::random_token();
        let mut tickets = self.download_tickets.write().await;
        tickets.retain(|_, ticket| ticket.issued.elapsed() < DOWNLOAD_TICKET_AGE);
        tickets.insert(
            token.clone(),
            DownloadTicket {
                username,
                session_id,
                item,
                issued: Instant::now(),
            },
        );
        token
    }

    pub async fn download_ticket(&self, token: &str) -> Option<DownloadTicket> {
        self.download_tickets
            .read()
            .await
            .get(token)
            .filter(|ticket| ticket.issued.elapsed() < DOWNLOAD_TICKET_AGE)
            .cloned()
    }

    pub async fn original_file(
        &self,
        user: &str,
        id: &str,
        range: Option<&str>,
    ) -> anyhow::Result<Option<(reqwest::Response, String)>> {
        let Some(name) = self.download_name(user, id).await? else {
            return Ok(None);
        };
        Ok(Some((
            self.forward(&format!("Items/{id}/Download"), None, range)
                .await?,
            name,
        )))
    }

    /// Movies, shows and episodes in the user's Jellyfin library matching
    /// `query`.
    pub async fn library(&self, user: &str, query: &str) -> anyhow::Result<Vec<Item>> {
        let id = self.jellyfin_user_id(user).await?;
        let found = self
            .jellyfin_get(
                "Items",
                &[
                    ("userId", id.as_str()),
                    ("searchTerm", query),
                    ("IncludeItemTypes", "Movie,Series,Episode"),
                    ("Recursive", "true"),
                    ("Limit", "20"),
                    ("Fields", "PrimaryImageAspectRatio,ProductionYear"),
                    ("EnableImageTypes", "Primary,Thumb,Backdrop"),
                    ("EnableUserData", "true"),
                ],
            )
            .await?;
        Ok(found["Items"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(|raw| self.item(raw))
            .collect())
    }

    async fn watching(&self, user: &str) -> anyhow::Result<Watching> {
        let id = self.jellyfin_user_id(user).await?;
        let fields = "PrimaryImageAspectRatio,ProductionYear";
        let images = "Primary,Thumb,Backdrop";
        let resume_query = [
            ("userId", id.as_str()),
            ("Limit", "12"),
            ("MediaTypes", "Video"),
            ("Fields", fields),
            ("EnableImageTypes", images),
        ];
        let next_up_query = [
            ("userId", id.as_str()),
            ("Limit", "12"),
            ("Fields", fields),
            ("EnableImageTypes", images),
            ("EnableResumable", "false"),
        ];
        let latest_query = [
            ("userId", id.as_str()),
            ("Limit", "16"),
            ("Fields", fields),
            ("EnableImageTypes", images),
        ];
        let (resume, next_up, latest) = tokio::join!(
            self.jellyfin_get("UserItems/Resume", &resume_query),
            self.jellyfin_get("Shows/NextUp", &next_up_query),
            self.jellyfin_get("Items/Latest", &latest_query),
        );
        let items = |value: Value| -> Vec<Item> {
            let list = match value {
                Value::Array(list) => list,
                mut other => match other["Items"].take() {
                    Value::Array(list) => list,
                    _ => Vec::new(),
                },
            };
            list.iter().filter_map(|raw| self.item(raw)).collect()
        };
        Ok(Watching {
            resume: items(resume?),
            next_up: items(next_up?),
            latest: items(latest?),
        })
    }

    fn item(&self, raw: &Value) -> Option<Item> {
        let jf = self.jellyfin.as_ref()?;
        let id = raw["Id"].as_str()?.to_owned();
        let image = |item: &str, kind: &str, tag: &str, height: u32| {
            let mut url = jf
                .public
                .join(&format!("Items/{item}/Images/{kind}"))
                .ok()?;
            url.query_pairs_mut()
                .append_pair("fillHeight", &height.to_string())
                .append_pair("quality", "85")
                .append_pair("tag", tag);
            Some(url.to_string())
        };
        let tag = |value: &Value| value.as_str().map(str::to_owned);
        let kind = match raw["Type"].as_str()? {
            "Movie" => "movie",
            "Episode" => "episode",
            "Series" => "series",
            "Season" => "season",
            _ => "other",
        };
        let own_primary = tag(&raw["ImageTags"]["Primary"]);
        let own_thumb = tag(&raw["ImageTags"]["Thumb"]);
        let own_backdrop = tag(&raw["BackdropImageTags"][0]);
        let (title, subtitle, poster, thumb) = match kind {
            "episode" => {
                let series = raw["SeriesName"].as_str().unwrap_or_default().to_owned();
                let mut parts = Vec::new();
                if let (Some(s), Some(e)) = (
                    raw["ParentIndexNumber"].as_i64(),
                    raw["IndexNumber"].as_i64(),
                ) {
                    parts.push(format!("S{s} · E{e}"));
                }
                if let Some(name) = raw["Name"].as_str() {
                    parts.push(name.to_owned());
                }
                let poster = match (raw["SeriesId"].as_str(), tag(&raw["SeriesPrimaryImageTag"])) {
                    (Some(series), Some(t)) => image(series, "Primary", &t, 360),
                    _ => None,
                };
                let thumb = own_primary
                    .as_ref()
                    .and_then(|t| image(&id, "Primary", t, 270))
                    .or_else(|| {
                        match (
                            raw["ParentThumbItemId"].as_str(),
                            tag(&raw["ParentThumbImageTag"]),
                        ) {
                            (Some(item), Some(t)) => image(item, "Thumb", &t, 270),
                            _ => None,
                        }
                    })
                    .or_else(|| {
                        match (
                            raw["ParentBackdropItemId"].as_str(),
                            tag(&raw["ParentBackdropImageTags"][0]),
                        ) {
                            (Some(item), Some(t)) => image(item, "Backdrop/0", &t, 270),
                            _ => None,
                        }
                    });
                (
                    if series.is_empty() {
                        raw["Name"].as_str()?.to_owned()
                    } else {
                        series
                    },
                    (!parts.is_empty()).then(|| parts.join(" · ")),
                    poster,
                    thumb,
                )
            }
            "season" => {
                let series = raw["SeriesName"].as_str().map(str::to_owned);
                let poster = own_primary
                    .as_ref()
                    .and_then(|t| image(&id, "Primary", t, 360))
                    .or_else(|| {
                        match (raw["SeriesId"].as_str(), tag(&raw["SeriesPrimaryImageTag"])) {
                            (Some(series), Some(t)) => image(series, "Primary", &t, 360),
                            _ => None,
                        }
                    });
                let name = raw["Name"].as_str()?.to_owned();
                match series {
                    Some(series) => (series, Some(name), poster, None),
                    None => (name, None, poster, None),
                }
            }
            _ => {
                let poster = own_primary
                    .as_ref()
                    .and_then(|t| image(&id, "Primary", t, 360));
                let thumb = own_thumb
                    .as_ref()
                    .and_then(|t| image(&id, "Thumb", t, 270))
                    .or_else(|| {
                        own_backdrop
                            .as_ref()
                            .and_then(|t| image(&id, "Backdrop/0", t, 270))
                    });
                let year = raw["ProductionYear"].as_i64().map(|y| y.to_string());
                (raw["Name"].as_str()?.to_owned(), year, poster, thumb)
            }
        };
        let progress = raw["UserData"]["PlayedPercentage"]
            .as_f64()
            .map(|p| (p / 100.0).clamp(0.0, 1.0))
            .filter(|p| *p > 0.0);
        let mut url = jf.public.join("web/").ok()?;
        url.set_fragment(Some(&format!(
            "/details?id={id}&serverId={}",
            raw["ServerId"].as_str().unwrap_or_default()
        )));
        Some(Item {
            id,
            title,
            subtitle,
            kind,
            progress,
            poster,
            thumb,
            url: url.to_string(),
            series_id: raw["SeriesId"]
                .as_str()
                .filter(|id| play::valid_item(id))
                .map(str::to_owned),
        })
    }

    /* ---------- Seerr ---------- */

    async fn seerr_call(
        &self,
        method: reqwest::Method,
        path: &str,
        acting_as: Option<i64>,
        body: Option<Value>,
    ) -> anyhow::Result<Value> {
        let seerr = self.seerr.as_ref().context("Seerr is not set up")?;
        let mut request = self
            .http
            .request(method, seerr.base.join(&format!("api/v1/{path}"))?);
        if let Some(body) = body {
            request = request.json(&body);
        }
        let response = if let Some(personal) = &self.personal {
            personal.seerr_request(self, request, acting_as).await?
        } else {
            request = request.header(
                "X-Api-Key",
                seerr.key.as_deref().context("missing Seerr API key")?,
            );
            if let Some(user) = acting_as {
                request = request.header("X-Api-User", user.to_string());
            }
            request.send().await.context("Seerr unreachable")?
        };
        let status = response.status();
        let value: Value = response.json().await.unwrap_or(Value::Null);
        if status.is_client_error() && status != reqwest::StatusCode::UNAUTHORIZED {
            let message = value["message"]
                .as_str()
                .filter(|m| !m.is_empty())
                .unwrap_or("Seerr declined.");
            return Err(Refused(message.to_owned()).into());
        }
        if !status.is_success() {
            bail!("Seerr answered {status}");
        }
        Ok(value)
    }

    /// The user's Seerr id, importing them from Jellyfin when Seerr does not
    /// know them yet.
    async fn seerr_user(&self, user: &str) -> anyhow::Result<i64> {
        let jellyfin_id = self.jellyfin_user_id(user).await?;
        if let Some(personal) = &self.personal {
            return personal.seerr_user_id(self, &jellyfin_id).await;
        }
        if let Some(id) = self.seerr_users.read().await.get(&jellyfin_id) {
            return Ok(*id);
        }
        let find = |list: &Value| {
            list["results"]
                .as_array()
                .or_else(|| list.as_array())
                .into_iter()
                .flatten()
                .find(|u| {
                    u["jellyfinUserId"].as_str() == Some(jellyfin_id.as_str())
                        || u["jellyfinUsername"]
                            .as_str()
                            .is_some_and(|n| n.eq_ignore_ascii_case(user))
                })
                .and_then(|u| u["id"].as_i64())
        };
        let users = self
            .seerr_call(reqwest::Method::GET, "user?take=1000", None, None)
            .await?;
        let id = match find(&users) {
            Some(id) => id,
            None => {
                tracing::info!(user, "importing Jellyfin user into Seerr");
                let created = self
                    .seerr_call(
                        reqwest::Method::POST,
                        "user/import-from-jellyfin",
                        None,
                        Some(json!({ "jellyfinUserIds": [jellyfin_id] })),
                    )
                    .await?;
                find(&created).context("Seerr did not import the user")?
            }
        };
        self.seerr_users.write().await.insert(jellyfin_id, id);
        Ok(id)
    }

    async fn requests(&self, user: &str) -> anyhow::Result<Vec<RequestView>> {
        let id = self.seerr_user(user).await?;
        let list = self
            .seerr_call(
                reqwest::Method::GET,
                &format!("request?take=20&skip=0&filter=all&sort=added&requestedBy={id}"),
                None,
                None,
            )
            .await?;
        let mut views = Vec::new();
        for raw in list["results"].as_array().into_iter().flatten() {
            let media = &raw["media"];
            let (Some(media_type), Some(tmdb_id)) =
                (media["mediaType"].as_str(), media["tmdbId"].as_i64())
            else {
                continue;
            };
            // Available ones are in Jellyfin already; the list is for what's
            // still coming.
            if availability(media["status"].as_i64()) == Some("available") {
                continue;
            }
            if let Some((request, _)) = self.request_view(raw, media_type, tmdb_id).await {
                views.push(request);
            }
        }
        Ok(views)
    }

    pub async fn request_details(
        &self,
        user: &str,
        id: i64,
    ) -> anyhow::Result<Option<RequestDetails>> {
        let owner = self.seerr_user(user).await?;
        let raw = self
            .seerr_call(reqwest::Method::GET, &format!("request/{id}"), None, None)
            .await?;
        if raw["requestedBy"]["id"].as_i64() != Some(owner) {
            return Ok(None);
        }
        let media = &raw["media"];
        let (Some(kind), Some(tmdb_id)) = (media["mediaType"].as_str(), media["tmdbId"].as_i64())
        else {
            return Ok(None);
        };
        Ok(self
            .request_view(&raw, kind, tmdb_id)
            .await
            .map(|(request, overview)| RequestDetails {
                request,
                overview,
                seasons: raw["seasons"]
                    .as_array()
                    .into_iter()
                    .flatten()
                    .filter_map(|season| season["seasonNumber"].as_i64())
                    .collect(),
            }))
    }

    pub async fn cancel_request(&self, user: &str, id: i64) -> anyhow::Result<bool> {
        let owner = self.seerr_user(user).await?;
        let path = format!("request/{id}");
        let raw = self
            .seerr_call(reqwest::Method::GET, &path, Some(owner), None)
            .await?;
        if raw["requestedBy"]["id"].as_i64() != Some(owner) || !can_remove_request(&raw) {
            return Ok(false);
        }
        self.seerr_call(reqwest::Method::DELETE, &path, Some(owner), None)
            .await?;
        Ok(true)
    }

    async fn request_view(
        &self,
        raw: &Value,
        media_type: &str,
        tmdb_id: i64,
    ) -> Option<(RequestView, Option<String>)> {
        let seerr = self.seerr.as_ref()?;
        let media = &raw["media"];
        let title = self.title(media_type, tmdb_id).await.unwrap_or(Title {
            title: format!("TMDB {tmdb_id}"),
            year: None,
            poster: None,
            overview: None,
        });
        let request = RequestView {
            id: raw["id"].as_i64().unwrap_or_default(),
            media_type: media_type.to_owned(),
            tmdb_id,
            title: title.title,
            year: title.year,
            poster: title.poster,
            status: request_status(raw["status"].as_i64()),
            availability: availability(media["status"].as_i64()).unwrap_or("unknown"),
            can_remove: can_remove_request(raw),
            requested_at: raw["createdAt"]
                .as_str()
                .and_then(|t| t.parse::<jiff::Timestamp>().ok())
                .map(|t| t.as_millisecond()),
            url: seerr
                .public
                .join(&format!("{media_type}/{tmdb_id}"))
                .map(|u| u.to_string())
                .unwrap_or_default(),
        };
        Some((request, title.overview))
    }

    async fn title(&self, media_type: &str, tmdb_id: i64) -> Option<Title> {
        let key = (media_type.to_owned(), tmdb_id);
        if let Some(title) = self.titles.read().await.get(&key) {
            return Some(title.clone());
        }
        let path = match media_type {
            "movie" => format!("movie/{tmdb_id}"),
            "tv" => format!("tv/{tmdb_id}"),
            _ => return None,
        };
        let raw = self
            .seerr_call(reqwest::Method::GET, &path, None, None)
            .await
            .ok()?;
        let title = Title {
            overview: raw["overview"].as_str().map(str::to_owned),
            title: raw["title"].as_str().or(raw["name"].as_str())?.to_owned(),
            year: year_of(&raw),
            poster: poster(&raw["posterPath"], "w342"),
        };
        self.titles.write().await.insert(key, title.clone());
        Some(title)
    }

    pub async fn search(&self, query: &str) -> anyhow::Result<Vec<SearchResult>> {
        let raw = self
            .seerr_call(
                reqwest::Method::GET,
                &format!("search?query={}&page=1", encode(query)),
                None,
                None,
            )
            .await?;
        Ok(raw["results"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(|r| {
                let media_type = r["mediaType"].as_str()?;
                if media_type != "movie" && media_type != "tv" {
                    return None;
                }
                Some(SearchResult {
                    media_type: media_type.to_owned(),
                    tmdb_id: r["id"].as_i64()?,
                    title: r["title"].as_str().or(r["name"].as_str())?.to_owned(),
                    year: year_of(r),
                    overview: r["overview"]
                        .as_str()
                        .filter(|o| !o.is_empty())
                        .map(|o| truncate(o, 280)),
                    poster: poster(&r["posterPath"], "w342"),
                    availability: availability(r["mediaInfo"]["status"].as_i64()),
                })
            })
            .take(20)
            .collect())
    }

    /// Request a movie or every season of a show, as `user`.
    pub async fn request(&self, user: &str, media_type: &str, tmdb_id: i64) -> anyhow::Result<()> {
        let id = self.seerr_user(user).await?;
        let mut body = json!({ "mediaType": media_type, "mediaId": tmdb_id });
        if media_type == "tv" {
            body["seasons"] = json!("all");
        }
        self.seerr_call(reqwest::Method::POST, "request", Some(id), Some(body))
            .await?;
        Ok(())
    }

    /* ---------- Transmission ---------- */

    async fn rpc(&self, method: &str, arguments: Value) -> anyhow::Result<Value> {
        let t = self
            .transmission
            .as_ref()
            .context("Transmission is not set up")?;
        let body = json!({ "method": method, "arguments": arguments });
        for _ in 0..2 {
            let mut request = self.http.post(t.url.clone()).json(&body);
            if let Some((user, password)) = &t.auth {
                request = request.basic_auth(user, Some(password));
            }
            if let Some(session) = t.session.read().await.as_deref() {
                request = request.header("X-Transmission-Session-Id", session);
            }
            let response = request.send().await.context("Transmission unreachable")?;
            if response.status() == reqwest::StatusCode::CONFLICT {
                let session = response
                    .headers()
                    .get("X-Transmission-Session-Id")
                    .and_then(|v| v.to_str().ok())
                    .map(str::to_owned);
                *t.session.write().await = session;
                continue;
            }
            if !response.status().is_success() {
                bail!("Transmission answered {}", response.status());
            }
            let reply: Value = response.json().await?;
            if reply["result"].as_str() != Some("success") {
                bail!(
                    "Transmission: {}",
                    reply["result"].as_str().unwrap_or("unknown error")
                );
            }
            return Ok(reply["arguments"].clone());
        }
        bail!("Transmission kept asking for a new session")
    }

    pub async fn downloads(&self, scope: DownloadScope) -> anyhow::Result<Vec<Download>> {
        let reply = self
            .rpc(
                "torrent-get",
                json!({ "fields": [
                    "id", "name", "percentDone", "status", "rateDownload", "rateUpload",
                    "eta", "totalSize", "error", "errorString", "addedDate", "labels",
                ] }),
            )
            .await?;
        let mut list: Vec<Download> = reply["torrents"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(download)
            .filter(|item| scope.contains(&item.labels))
            .collect();
        // Busy ones first, then the newest.
        list.sort_by_key(|d| {
            (
                !matches!(d.status, "downloading" | "checking" | "queued"),
                std::cmp::Reverse(d.added_at),
            )
        });
        list.truncate(50);
        Ok(list)
    }

    pub async fn download_details(
        &self,
        id: i64,
        scope: DownloadScope,
    ) -> anyhow::Result<Option<DownloadDetails>> {
        let reply = self
            .rpc(
                "torrent-get",
                json!({
                    "ids": [id],
                    "fields": ["id", "name", "percentDone", "status", "rateDownload", "rateUpload",
                        "eta", "totalSize", "error", "errorString", "addedDate", "labels", "files"],
                }),
            )
            .await?;
        let raw = &reply["torrents"][0];
        let Some(download) = download(raw) else {
            return Ok(None);
        };
        if !scope.contains(&download.labels) {
            return Ok(None);
        }
        let files = raw["files"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(|file| {
                Some(DownloadFile {
                    name: file["name"].as_str()?.to_owned(),
                    size: file["length"].as_i64().unwrap_or_default(),
                    completed: file["bytesCompleted"].as_i64().unwrap_or_default(),
                })
            })
            .collect();
        Ok(Some(DownloadDetails { download, files }))
    }

    /// `start`, `stop` or `remove` one torrent.
    pub async fn control(
        &self,
        id: i64,
        scope: DownloadScope,
        command: Control,
    ) -> anyhow::Result<bool> {
        let reply = self
            .rpc(
                "torrent-get",
                json!({ "ids": [id], "fields": ["labels", "hashString"] }),
            )
            .await?;
        let torrent = &reply["torrents"][0];
        let Some(hash) = torrent["hashString"].as_str() else {
            return Ok(false);
        };
        if !scope.contains(&download_labels(torrent)) {
            return Ok(false);
        }

        let (method, arguments) = match command {
            Control::Start => ("torrent-start", json!({ "ids": [hash] })),
            Control::Stop => ("torrent-stop", json!({ "ids": [hash] })),
            Control::Remove { delete_data } => (
                "torrent-remove",
                json!({ "ids": [hash], "delete-local-data": delete_data }),
            ),
        };
        self.rpc(method, arguments).await?;
        Ok(true)
    }

    pub fn has_transmission(&self) -> bool {
        self.transmission.is_some()
    }

    /* ---------- Sonarr and Radarr ---------- */

    async fn arr_get(
        &self,
        service: &Service,
        path: &str,
        query: &[(&str, String)],
    ) -> anyhow::Result<Value> {
        let response = self
            .http
            .get(service.base.join(path)?)
            .query(query)
            .header(
                "X-Api-Key",
                service.key.as_deref().context("missing API key")?,
            )
            .send()
            .await
            .context("unreachable")?;
        if !response.status().is_success() {
            bail!("answered {}", response.status());
        }
        Ok(response.json().await?)
    }

    async fn upcoming(&self) -> anyhow::Result<Vec<Upcoming>> {
        let now = jiff::Timestamp::now();
        let start = now - jiff::SignedDuration::from_hours(24);
        let end = now + jiff::SignedDuration::from_hours(24 * 14);
        let range = [
            ("start", start.to_string()),
            ("end", end.to_string()),
            ("unmonitored", "false".to_owned()),
        ];
        let (episodes, movies) = tokio::join!(
            async {
                match &self.sonarr {
                    Some(s) => {
                        let mut query = range.to_vec();
                        query.push(("includeSeries", "true".to_owned()));
                        self.arr_get(s, "api/v3/calendar", &query)
                            .await
                            .context("Sonarr")
                            .map(Some)
                    }
                    None => Ok(None),
                }
            },
            async {
                match &self.radarr {
                    Some(r) => self
                        .arr_get(r, "api/v3/calendar", &range)
                        .await
                        .context("Radarr")
                        .map(Some),
                    None => Ok(None),
                }
            },
        );
        let (episodes, movies) = (episodes?, movies?);
        let mut list = Vec::new();
        for e in episodes.iter().filter_map(Value::as_array).flatten() {
            let Some(at) = e["airDateUtc"].as_str().and_then(millis) else {
                continue;
            };
            let mut parts = Vec::new();
            if let (Some(s), Some(n)) = (e["seasonNumber"].as_i64(), e["episodeNumber"].as_i64()) {
                parts.push(format!("S{s} · E{n}"));
            }
            if let Some(title) = e["title"].as_str().filter(|t| *t != "TBA") {
                parts.push(title.to_owned());
            }
            list.push(Upcoming {
                kind: "episode",
                title: e["series"]["title"]
                    .as_str()
                    .unwrap_or("Episode")
                    .to_owned(),
                subtitle: (!parts.is_empty()).then(|| parts.join(" · ")),
                at,
                release: None,
                poster: arr_poster(&e["series"]["images"]),
                has_file: e["hasFile"].as_bool().unwrap_or(false),
            });
        }
        let (from, to) = (start.as_millisecond(), end.as_millisecond());
        for m in movies.iter().filter_map(Value::as_array).flatten() {
            let release = [
                ("digitalRelease", "digital"),
                ("physicalRelease", "physical"),
                ("inCinemas", "cinema"),
            ]
            .into_iter()
            .filter_map(|(field, kind)| Some((m[field].as_str().and_then(millis)?, kind)))
            .filter(|(at, _)| (from..=to).contains(at))
            .min_by_key(|(at, _)| *at);
            let Some((at, kind)) = release else { continue };
            list.push(Upcoming {
                kind: "movie",
                title: m["title"].as_str().unwrap_or("Movie").to_owned(),
                subtitle: m["year"].as_i64().map(|y| y.to_string()),
                at,
                release: Some(kind),
                poster: arr_poster(&m["images"]),
                has_file: m["hasFile"].as_bool().unwrap_or(false),
            });
        }
        list.sort_by_key(|u| u.at);
        list.truncate(40);
        Ok(list)
    }
}

/// A section's value, or `None` with the service noted as unavailable.
fn take<T>(
    name: &'static str,
    result: Option<anyhow::Result<T>>,
    unavailable: &mut Vec<&'static str>,
) -> Option<T> {
    match result {
        Some(Ok(value)) => Some(value),
        Some(Err(error)) => {
            tracing::warn!(service = name, error = %format!("{error:#}"), "media service failed");
            unavailable.push(name);
            None
        }
        None => None,
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Control {
    Start,
    Stop,
    Remove { delete_data: bool },
}

fn original_filename(raw: &Value) -> Option<String> {
    if !matches!(raw["Type"].as_str(), Some("Movie" | "Episode")) {
        return None;
    }
    let name = raw["Path"].as_str()?.rsplit(['/', '\\']).next()?;
    if name.is_empty() || matches!(name, "." | "..") || name.chars().any(char::is_control) {
        return None;
    }
    Some(name.to_owned())
}

fn download_labels(raw: &Value) -> Vec<String> {
    raw["labels"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(Value::as_str)
        .map(str::to_owned)
        .collect()
}

fn download(raw: &Value) -> Option<Download> {
    let status = match raw["status"].as_i64()? {
        0 => "stopped",
        1 | 3 | 5 => "queued",
        2 => "checking",
        4 => "downloading",
        6 => "seeding",
        _ => "stopped",
    };
    Some(Download {
        id: raw["id"].as_i64()?,
        name: raw["name"].as_str()?.to_owned(),
        labels: download_labels(raw),
        progress: raw["percentDone"].as_f64().unwrap_or(0.0).clamp(0.0, 1.0),
        status,
        rate_down: raw["rateDownload"].as_i64().unwrap_or(0),
        rate_up: raw["rateUpload"].as_i64().unwrap_or(0),
        eta: raw["eta"].as_i64().filter(|e| *e >= 0),
        size: raw["totalSize"].as_i64().unwrap_or(0),
        error: raw["errorString"]
            .as_str()
            .filter(|e| !e.is_empty() && raw["error"].as_i64().unwrap_or(0) != 0)
            .map(str::to_owned),
        added_at: raw["addedDate"]
            .as_i64()
            .filter(|t| *t > 0)
            .map(|t| t * 1000),
    })
}

fn can_remove_request(raw: &Value) -> bool {
    // Seerr lets owners remove pending requests. Other statuses require
    // ADMIN or MANAGE_REQUESTS, even when acting as the owner.
    const ADMIN_OR_MANAGE_REQUESTS: i64 = (1 << 1) | (1 << 4);
    raw["status"].as_i64() == Some(1)
        || raw["requestedBy"]["permissions"]
            .as_i64()
            .unwrap_or_default()
            & ADMIN_OR_MANAGE_REQUESTS
            != 0
}

fn request_status(status: Option<i64>) -> &'static str {
    match status {
        Some(1) => "pending",
        Some(2) => "approved",
        Some(3) => "declined",
        Some(4) => "failed",
        Some(5) => "completed",
        _ => "pending",
    }
}

fn availability(status: Option<i64>) -> Option<&'static str> {
    match status? {
        5 => Some("available"),
        4 => Some("partial"),
        3 => Some("processing"),
        2 => Some("pending"),
        _ => None,
    }
}

fn year_of(raw: &Value) -> Option<String> {
    raw["releaseDate"]
        .as_str()
        .or(raw["firstAirDate"].as_str())
        .and_then(|d| d.get(..4))
        .filter(|y| y.bytes().all(|b| b.is_ascii_digit()))
        .map(str::to_owned)
}

fn poster(path: &Value, size: &str) -> Option<String> {
    path.as_str()
        .filter(|p| p.starts_with('/'))
        .map(|p| format!("{TMDB_IMAGES}/{size}{p}"))
}

fn arr_poster(images: &Value) -> Option<String> {
    images
        .as_array()?
        .iter()
        .find(|i| i["coverType"].as_str() == Some("poster"))
        .and_then(|i| i["remoteUrl"].as_str())
        .filter(|u| u.starts_with("https://"))
        .map(str::to_owned)
}

fn millis(text: &str) -> Option<i64> {
    text.parse::<jiff::Timestamp>()
        .ok()
        .map(|t| t.as_millisecond())
}

fn truncate(text: &str, max: usize) -> String {
    if text.chars().count() <= max {
        return text.to_owned();
    }
    let cut: String = text.chars().take(max).collect();
    format!("{}…", cut.trim_end())
}

/// Percent-encode a query value. Seerr rejects `+` for spaces.
fn encode(value: &str) -> String {
    let mut out = String::new();
    for byte in value.bytes() {
        if byte.is_ascii_alphanumeric() || matches!(byte, b'-' | b'_' | b'.' | b'~') {
            out.push(byte as char);
        } else {
            out.push_str(&format!("%{byte:02X}"));
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn transmission_labels_route_downloads_to_one_view() {
        for (raw, tv, stash) in [
            (json!({}), false, false),
            (json!({"labels": []}), false, false),
            (json!({"labels": ["other", 7]}), false, false),
            (json!({"labels": ["Sonarr"]}), true, false),
            (json!({"labels": ["radarr", "other"]}), true, false),
            (json!({"labels": ["seerr"]}), true, false),
            (json!({"labels": ["whisparr"]}), false, true),
            (json!({"labels": ["radarr", " WHISPARR "]}), false, true),
        ] {
            let labels = download_labels(&raw);
            assert_eq!(DownloadScope::Tv.contains(&labels), tv, "{raw}");
            assert_eq!(DownloadScope::Stash.contains(&labels), stash, "{raw}");
        }
    }

    #[test]
    fn seerr_owners_need_request_management_permission_after_approval() {
        for (status, permissions, expected) in [
            (1, 32, true),
            (2, 128 | 32, false),
            (2, 16, true),
            (2, 2, true),
        ] {
            let request = serde_json::json!({
                "status": status,
                "requestedBy": { "permissions": permissions }
            });
            assert_eq!(can_remove_request(&request), expected);
        }
    }

    fn media() -> Media {
        Media {
            http: reqwest::Client::new(),
            personal: None,
            jellyfin: Some(Service {
                base: "http://jellyfin.internal/".parse().unwrap(),
                public: "https://tv.example.org/".parse().unwrap(),
                key: Some("k".into()),
            }),
            seerr: None,
            sonarr: None,
            radarr: None,
            transmission: None,
            jellyfin_users: RwLock::default(),
            seerr_users: RwLock::default(),
            titles: RwLock::default(),
            streams: RwLock::default(),
            download_tickets: RwLock::default(),
            stream_http: reqwest::Client::new(),
        }
    }

    #[test]
    fn episodes_show_series_and_episode() {
        let raw = json!({
            "Id": "ep1", "Type": "Episode", "Name": "Pilot", "SeriesName": "Show",
            "SeriesId": "s1", "SeriesPrimaryImageTag": "t1", "ParentIndexNumber": 1,
            "IndexNumber": 2, "ImageTags": {"Primary": "t2"}, "ServerId": "srv",
            "UserData": {"PlayedPercentage": 42.0}
        });
        let item = media().item(&raw).unwrap();
        assert_eq!(item.title, "Show");
        assert_eq!(item.subtitle.as_deref(), Some("S1 · E2 · Pilot"));
        assert_eq!(item.kind, "episode");
        assert_eq!(item.progress, Some(0.42));
        assert!(
            item.poster
                .unwrap()
                .starts_with("https://tv.example.org/Items/s1/Images/Primary?")
        );
        assert!(
            item.thumb
                .unwrap()
                .starts_with("https://tv.example.org/Items/ep1/Images/Primary?")
        );
        assert_eq!(
            item.url,
            "https://tv.example.org/web/#/details?id=ep1&serverId=srv"
        );
    }

    #[test]
    fn movies_use_their_year_and_backdrop() {
        let raw = json!({
            "Id": "m1", "Type": "Movie", "Name": "Film", "ProductionYear": 2024,
            "ImageTags": {"Primary": "p"}, "BackdropImageTags": ["b"], "ServerId": "srv"
        });
        let item = media().item(&raw).unwrap();
        assert_eq!(item.subtitle.as_deref(), Some("2024"));
        assert!(item.thumb.unwrap().contains("/Images/Backdrop/0?"));
        assert_eq!(item.progress, None);
    }

    #[test]
    fn download_names_expose_only_the_original_basename() {
        let movie = json!({ "Type": "Movie", "Path": "/media/Café.mkv" });
        let episode = json!({ "Type": "Episode", "Path": "D:\\shows\\Pilot.mp4" });
        let series = json!({ "Type": "Series", "Path": "/media/show" });
        assert_eq!(original_filename(&movie).as_deref(), Some("Café.mkv"));
        assert_eq!(original_filename(&episode).as_deref(), Some("Pilot.mp4"));
        assert_eq!(original_filename(&series), None);
    }

    #[tokio::test]
    async fn download_tickets_bind_the_item_and_session_and_expire() {
        let media = media();
        let token = media
            .issue_download("viewer".into(), 12, "movie".into())
            .await;
        let ticket = media.download_ticket(&token).await.unwrap();
        assert_eq!(
            (
                ticket.username.as_str(),
                ticket.session_id,
                ticket.item.as_str()
            ),
            ("viewer", 12, "movie")
        );
        assert!(media.download_ticket("other-token").await.is_none());
        media
            .download_tickets
            .write()
            .await
            .get_mut(&token)
            .unwrap()
            .issued -= DOWNLOAD_TICKET_AGE;
        assert!(media.download_ticket(&token).await.is_none());
    }

    #[test]
    fn torrents_map_status_and_eta() {
        let d = download(&json!({
            "id": 7, "name": "x", "percentDone": 0.5, "status": 4, "eta": -1,
            "totalSize": 10, "error": 0, "errorString": "", "addedDate": 2
        }))
        .unwrap();
        assert_eq!(d.status, "downloading");
        assert_eq!(d.eta, None);
        assert_eq!(d.added_at, Some(2000));
        assert_eq!(d.error, None);
    }

    #[test]
    fn query_values_are_percent_encoded() {
        assert_eq!(encode("dune part two"), "dune%20part%20two");
        assert_eq!(encode("amélie & co"), "am%C3%A9lie%20%26%20co");
    }
}
