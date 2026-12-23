//! Upstream services. Every connector keeps the last good data it saw, so
//! the app's snapshot stays useful while an upstream is down.

pub mod hermes;
pub mod home_assistant;
pub mod media;
pub mod nextcloud;
pub mod todoist;

use serde::Serialize;

#[derive(Debug, Clone, Copy, Serialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum Health {
    Ok,
    Degraded,
    Down,
}

/// The request went out, but nothing says whether the upstream ran it. Attached
/// to an error as its context; without it, the call certainly did not run.
#[derive(Debug, thiserror::Error)]
#[error("no usable answer, the call may have run")]
pub struct AnswerLost;

/// The error of a write that was sent, or never got that far.
pub fn write_error(error: reqwest::Error) -> anyhow::Error {
    let sent = !(error.is_connect() || error.is_builder());
    let error = anyhow::Error::from(error);
    if sent {
        error.context(AnswerLost)
    } else {
        error.context("unreachable")
    }
}

/// The error of a write answered with `status`. A proxy sends 502 and 503
/// when nothing is behind it.
pub fn write_refused(status: reqwest::StatusCode) -> anyhow::Error {
    let error = anyhow::anyhow!("answered {status}");
    if status.is_server_error() && !matches!(status.as_u16(), 502 | 503) {
        error.context(AnswerLost)
    } else {
        error
    }
}

pub fn http_client() -> reqwest::Client {
    crate::util::http_client(|| {
        reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(20))
            .connect_timeout(std::time::Duration::from_secs(5))
            .user_agent(concat!("alles-server/", env!("CARGO_PKG_VERSION")))
    })
}
