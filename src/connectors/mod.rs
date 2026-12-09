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

pub fn http_client() -> reqwest::Client {
    crate::util::http_client(|| {
        reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(20))
            .connect_timeout(std::time::Duration::from_secs(5))
            .user_agent(concat!("alles-server/", env!("CARGO_PKG_VERSION")))
    })
}
