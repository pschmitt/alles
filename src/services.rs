//! `GET /admin/services`: whether each service alles talks to is up and
//! reachable right now (Home Assistant, Todoist, Hermes, the media stack,
//! Stash), for the Admin page. Every probe runs live, in parallel, with a
//! short timeout.

use std::time::{Duration, Instant};

use axum::extract::State;
use axum::{Json, Router, routing::get};
use futures_util::future::join_all;
use serde::Serialize;

use crate::auth::CurrentUser;
use crate::connectors::Health;
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

const TIMEOUT: Duration = Duration::from_secs(4);
/// How long a check answers the Admin page before it runs again.
const FRESH_FOR: Duration = Duration::from_secs(60);

/// The last check, so opening the Admin page doesn't wait for every probe.
static LAST: std::sync::Mutex<Option<(Instant, Vec<ServiceStatus>, i64)>> =
    std::sync::Mutex::new(None);

pub fn routes() -> Router<AppState> {
    Router::new().route("/admin/services", get(services))
}

#[derive(Serialize, Clone, Copy, PartialEq, Eq, Debug)]
#[serde(rename_all = "lowercase")]
pub enum Status {
    /// Answered as expected.
    Ok,
    /// Reachable, but refusing or unhappy (4xx, a reconnecting socket).
    Degraded,
    /// No answer, or a server error.
    Down,
}

#[derive(Serialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
pub struct ServiceStatus {
    /// What it is: `Home Assistant`, `Jellyfin`, ...
    pub name: String,
    /// The connection's name in the config, when there are several.
    pub connection: String,
    pub status: Status,
    /// Why, in a few words, when it isn't up: `timed out`, `refused (HTTP 401)`.
    /// Empty when all is well.
    pub detail: String,
    pub latency_ms: Option<u64>,
    /// Its logo (`si:jellyfin`) or a fitting icon (`mdi:robot-happy-outline`).
    pub icon: &'static str,
}

/// The logo of a service by its name: Simple Icons where there is one.
fn icon_for(name: &str) -> &'static str {
    match name {
        "Home Assistant" => "si:homeassistant",
        "Todoist" => "si:todoist",
        "Jellyfin" => "si:jellyfin",
        "Sonarr" => "si:sonarr",
        "Radarr" => "si:radarr",
        "Transmission" => "si:transmission",
        "Seerr" => "mdi:movie-search-outline",
        "Stash" => "mdi:folder-play",
        "Hermes" => "mdi:robot-happy-outline",
        _ => "mdi:server",
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Services {
    services: Vec<ServiceStatus>,
    /// When the probes ran, Unix ms.
    checked_at: i64,
}

#[derive(serde::Deserialize)]
struct Check {
    /// Probe now instead of answering with the last check.
    #[serde(default)]
    fresh: bool,
}

async fn services(
    State(state): State<AppState>,
    user: CurrentUser,
    axum::extract::Query(check): axum::extract::Query<Check>,
) -> ApiResult<Json<Services>> {
    if !crate::profile::is_admin(&state, &user.username) {
        return Err(ApiError::Forbidden);
    }
    if !check.fresh
        && let Some((at, services, checked_at)) = LAST.lock().expect("services lock").clone()
        && at.elapsed() < FRESH_FOR
    {
        return Ok(Json(Services {
            services,
            checked_at,
        }));
    }
    let mut probes: Vec<
        std::pin::Pin<Box<dyn std::future::Future<Output = Vec<ServiceStatus>> + Send>>,
    > = Vec::new();
    for (name, ha) in state.home_assistants.iter() {
        let (name, ha) = (name.clone(), ha.clone());
        probes.push(Box::pin(async move { vec![ha.probe(&name).await] }));
    }
    for (name, todoist) in state.todoists.iter() {
        let (name, todoist) = (name.clone(), todoist.clone());
        probes.push(Box::pin(async move {
            vec![from_health("Todoist", &name, todoist.health().await)]
        }));
    }
    for (name, hermes) in state.hermeses.iter() {
        let (name, hermes) = (name.clone(), hermes.clone());
        probes.push(Box::pin(async move { vec![hermes.probe(&name).await] }));
    }
    for (name, media) in state.medias.iter() {
        let (name, media) = (name.clone(), media.clone());
        probes.push(Box::pin(async move { media.probe(&name).await }));
    }
    if let Some(stash) = state.stash.clone() {
        probes.push(Box::pin(async move { vec![stash.probe().await] }));
    }
    let mut services: Vec<ServiceStatus> = join_all(probes).await.into_iter().flatten().collect();
    services.sort_by(|a, b| (&a.name, &a.connection).cmp(&(&b.name, &b.connection)));
    let checked_at = crate::util::now_ms();
    *LAST.lock().expect("services lock") = Some((Instant::now(), services.clone(), checked_at));
    Ok(Json(Services {
        services,
        checked_at,
    }))
}

/// A service known only by the health its connector tracks.
pub fn from_health(name: &str, connection: &str, health: Health) -> ServiceStatus {
    let (status, detail) = match health {
        Health::Ok => (Status::Ok, ""),
        Health::Degraded => (Status::Degraded, "degraded"),
        Health::Down => (Status::Down, "not connected"),
    };
    ServiceStatus {
        name: name.into(),
        connection: connection.into(),
        status,
        detail: detail.into(),
        latency_ms: None,
        icon: icon_for(name),
    }
}

/// Sends `request` and grades the answer: 2xx (or one of `also_ok`) is ok,
/// another answer below 500 is reachable but degraded, the rest is down.
pub async fn check(
    name: &str,
    connection: &str,
    request: reqwest::RequestBuilder,
    also_ok: &[u16],
) -> ServiceStatus {
    let started = Instant::now();
    let answer = tokio::time::timeout(TIMEOUT, request.send()).await;
    let latency_ms = Some(started.elapsed().as_millis() as u64);
    let (status, detail) = match answer {
        Err(_) => (Status::Down, "timed out".to_owned()),
        Ok(Err(error)) => (Status::Down, reason(&error)),
        Ok(Ok(response)) => {
            let code = response.status().as_u16();
            if response.status().is_success() || also_ok.contains(&code) {
                (Status::Ok, String::new())
            } else if code < 500 {
                (Status::Degraded, format!("refused ({code})"))
            } else {
                (Status::Down, format!("server error ({code})"))
            }
        }
    };
    ServiceStatus {
        name: name.into(),
        connection: connection.into(),
        status,
        detail,
        latency_ms,
        icon: icon_for(name),
    }
}

/// A broken request in a few words, without URLs or credentials.
fn reason(error: &reqwest::Error) -> String {
    if error.is_timeout() {
        "timed out".into()
    } else if error.is_connect() {
        let text = format!("{error:#}").to_lowercase();
        if text.contains("dns") || text.contains("resolve") {
            "name not found".into()
        } else if text.contains("refused") {
            "connection refused".into()
        } else if text.contains("certificate") || text.contains("tls") {
            "TLS error".into()
        } else {
            "unreachable".into()
        }
    } else {
        "request failed".into()
    }
}

/// A service whose request could not even be built (a bad URL in the config).
pub fn misconfigured(name: &str, connection: &str) -> ServiceStatus {
    ServiceStatus {
        name: name.into(),
        connection: connection.into(),
        status: Status::Down,
        detail: "bad address in the config".into(),
        latency_ms: None,
        icon: icon_for(name),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_service_icon_exists() {
        for name in [
            "Home Assistant",
            "Todoist",
            "Jellyfin",
            "Sonarr",
            "Radarr",
            "Transmission",
            "Seerr",
            "Stash",
            "Hermes",
            "Other",
        ] {
            assert!(crate::icons::path(icon_for(name)).is_some(), "{name}");
        }
    }
}
