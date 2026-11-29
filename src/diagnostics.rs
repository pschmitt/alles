use std::path::Path;
use std::sync::OnceLock;

use anyhow::Context;
use axum::Json;
use axum::http::header;
use axum::response::IntoResponse;
use serde::Serialize;
use url::Url;

use crate::config::{SentryConfig, read_secret};

static CLIENTS: OnceLock<ClientDiagnostics> = OnceLock::new();

#[derive(Default, Serialize)]
#[serde(rename_all = "camelCase")]
struct ClientDiagnostics {
    web_dsn: Option<Url>,
    android_dsn: Option<Url>,
}

fn dsn(path: Option<&Path>, name: &str) -> anyhow::Result<Option<Url>> {
    path.map(|path| {
        let value = read_secret(path)?;
        let url = Url::parse(&value).with_context(|| format!("invalid {name} Sentry DSN"))?;
        anyhow::ensure!(
            url.scheme() == "https"
                && url.host_str().is_some()
                && !url.username().is_empty()
                && url.password().is_none()
                && url.query().is_none()
                && url.fragment().is_none()
                && url.path_segments().and_then(Iterator::last).is_some_and(
                    |id| !id.is_empty() && id.bytes().all(|byte| byte.is_ascii_digit())
                ),
            "invalid {name} Sentry DSN"
        );
        Ok(url)
    })
    .transpose()
}

pub fn configure(config: &SentryConfig) -> anyhow::Result<Option<sentry::ClientInitGuard>> {
    let server = dsn(config.server_dsn_file.as_deref(), "server")?;
    let clients = ClientDiagnostics {
        web_dsn: dsn(config.web_dsn_file.as_deref(), "web")?,
        android_dsn: dsn(config.android_dsn_file.as_deref(), "Android")?,
    };
    let _ = CLIENTS.set(clients);
    let server = server
        .map(|url| url.as_str().parse::<sentry::types::Dsn>())
        .transpose()
        .context("invalid server Sentry DSN")?;
    Ok(server.map(|dsn| {
        let mut options = sentry::ClientOptions::default();
        options.release = sentry::release_name!();
        options.send_default_pii = false;
        options.attach_stacktrace = true;
        sentry::init((dsn, options))
    }))
}

pub fn web_origin() -> Option<String> {
    Some(
        CLIENTS
            .get()?
            .web_dsn
            .as_ref()?
            .origin()
            .ascii_serialization(),
    )
}

pub async fn clients() -> impl IntoResponse {
    ([(header::CACHE_CONTROL, "no-store")], Json(CLIENTS.get()))
}
