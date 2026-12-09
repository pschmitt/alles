//! alles-server: the backend of the alles Android app.
//!
//! It signs users in through OIDC, aggregates Home Assistant, Todoist and
//! Hermes behind one small API, keeps a briefing ready for the welcome
//! screen, takes the app's offline outbox, and pushes changes to devices
//! (live over SSE, in the background over Web Push / UnifiedPush).

mod access;
mod actions;
mod admin;
mod announcements;
mod api;
mod auth;
mod avatar;
mod briefing;
mod chat;
mod chat_attachments;
mod config;
mod connectors;
mod db;
mod device;
mod diagnostics;
mod entities;
mod error;
mod events;
mod files;
mod icons;
mod profile;
mod push;
mod services;
mod snapshot;
mod stash;
mod state;
mod tasks;
mod tv;
mod util;
mod weather;
mod web;

use std::path::PathBuf;

use anyhow::Context;
use clap::{Parser, Subcommand};
use tracing_subscriber::EnvFilter;

#[derive(Parser)]
#[command(version, about)]
struct Cli {
    /// Configuration file.
    #[arg(
        long,
        short,
        env = "ALLES_CONFIG",
        default_value = "/etc/alles/config.toml"
    )]
    config: PathBuf,
    /// Log as JSON lines (journald, Loki).
    #[arg(long, env = "ALLES_LOG_JSON")]
    log_json: bool,
    #[command(subcommand)]
    command: Option<Command>,
}

#[derive(Subcommand)]
enum Command {
    /// Run the HTTP server (default).
    Serve,
    /// Parse and validate the configuration, then exit.
    CheckConfig,
    /// Probe `/healthz` on the configured listen address (container health check).
    HealthCheck,
}

#[tokio::main]
async fn main() -> anyhow::Result<()> {
    let cli = Cli::parse();
    let filter = EnvFilter::try_from_default_env()
        .unwrap_or_else(|_| EnvFilter::new("alles_server=info,tower_http=info"));
    if cli.log_json {
        tracing_subscriber::fmt()
            .json()
            .with_env_filter(filter)
            .init();
    } else {
        tracing_subscriber::fmt().with_env_filter(filter).init();
    }

    let config = config::Config::load(&cli.config)?;
    match cli.command.unwrap_or(Command::Serve) {
        Command::CheckConfig => {
            println!(
                "configuration ok: {} user(s), {} shortcut(s)",
                config.users.len(),
                config.shortcuts.len()
            );
            Ok(())
        }
        Command::HealthCheck => {
            let url = format!("http://{}/healthz", config.listen);
            let status = reqwest::get(&url).await.context("health check")?.status();
            anyhow::ensure!(status.is_success(), "health check returned {status}");
            Ok(())
        }
        Command::Serve => serve(config).await,
    }
}

async fn serve(config: config::Config) -> anyhow::Result<()> {
    let listen = config.listen;
    let _crash_reporting = diagnostics::configure(&config.sentry)?;
    web::configure(&config);
    let state = state::AppState::build(config).await?;
    state.spawn_background_tasks();

    let app = api::router(state.clone());
    let listener = tokio::net::TcpListener::bind(listen)
        .await
        .with_context(|| format!("binding {listen}"))?;
    tracing::info!(%listen, "alles-server listening");
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await?;
    state.db.close().await;
    Ok(())
}

async fn shutdown_signal() {
    let ctrl_c = async {
        let _ = tokio::signal::ctrl_c().await;
    };
    #[cfg(unix)]
    let terminate = async {
        if let Ok(mut signal) =
            tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate())
        {
            signal.recv().await;
        }
    };
    #[cfg(not(unix))]
    let terminate = std::future::pending::<()>();
    tokio::select! {
        () = ctrl_c => {},
        () = terminate => {},
    }
    tracing::info!("shutting down");
}
