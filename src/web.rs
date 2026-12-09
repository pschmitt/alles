use axum::Router;
use axum::http::{HeaderMap, HeaderValue, header};
use axum::response::IntoResponse;
use axum::routing::get;

use crate::state::AppState;

/// Where page images may come from: Alles, map tiles, and (with a media
/// stack) Jellyfin and the artwork hosts TMDB, TheTVDB and fanart.tv.
static CSP: std::sync::OnceLock<HeaderValue> = std::sync::OnceLock::new();

/// Build the Content-Security-Policy once, from the configured media stacks.
pub fn configure(config: &crate::config::Config) {
    let _ = CSP.set(HeaderValue::from_str(&policy(config)).expect("CSP is ASCII without newlines"));
}

fn policy(config: &crate::config::Config) -> String {
    let mut images = vec![
        "'self'".to_owned(),
        "data:".to_owned(),
        "blob:".to_owned(),
        "https://tile.openstreetmap.org".to_owned(),
    ];
    if !config.media.is_empty() {
        for host in [
            "https://image.tmdb.org",
            "https://artworks.thetvdb.com",
            "https://assets.fanart.tv",
        ] {
            images.push(host.to_owned());
        }
    }
    for media in config.media.values() {
        if let Some(jellyfin) = &media.jellyfin {
            let url = jellyfin.public_url.as_ref().unwrap_or(&jellyfin.url);
            let origin = url.origin().ascii_serialization();
            if origin.starts_with("http") && !images.contains(&origin) {
                images.push(origin);
            }
        }
    }
    let sentry = crate::diagnostics::web_origin()
        .map(|origin| {
            format!(
                "; script-src 'self' https://browser.sentry-cdn.com; connect-src 'self' {origin}"
            )
        })
        .unwrap_or_default();
    format!(
        "default-src 'self'; img-src {}; media-src 'self' blob:; worker-src 'self' blob:; frame-src 'self' blob:; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'{sentry}",
        images.join(" ")
    )
}

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/diagnostics", get(crate::diagnostics::clients))
        .route(
            "/hermes.png",
            get(|| async {
                asset(
                    "image/png",
                    include_bytes!("../android/app/src/main/res/drawable-nodpi/hermes.png"),
                )
            }),
        )
        .route(
            "/icon.svg",
            get(|| async { asset("image/svg+xml", include_bytes!("../assets/icon.svg")) }),
        )
        .route(
            "/vendor/markdown-it/markdown-it.min.mjs",
            get(|| async {
                asset(
                    "text/javascript; charset=utf-8",
                    include_bytes!("../web/vendor/markdown-it/markdown-it.min.mjs"),
                )
            }),
        )
        .route(
            "/vendor/leaflet/leaflet.js",
            get(|| async {
                asset(
                    "text/javascript; charset=utf-8",
                    include_bytes!("../web/vendor/leaflet/leaflet.js"),
                )
            }),
        )
        .route(
            "/vendor/leaflet/leaflet.css",
            get(|| async {
                asset(
                    "text/css; charset=utf-8",
                    include_bytes!("../web/vendor/leaflet/leaflet.css"),
                )
            }),
        )
        .route(
            "/vendor/hls/hls.min.js",
            get(|| async {
                asset(
                    "text/javascript; charset=utf-8",
                    include_bytes!("../web/vendor/hls/hls.min.js"),
                )
            }),
        )
        .route(
            "/vendor/hls/LICENSE",
            get(|| async {
                asset(
                    "text/plain; charset=utf-8",
                    include_bytes!("../web/vendor/hls/LICENSE"),
                )
            }),
        )
        .route(
            "/vendor/leaflet/LICENSE",
            get(|| async {
                asset(
                    "text/plain; charset=utf-8",
                    include_bytes!("../web/vendor/leaflet/LICENSE"),
                )
            }),
        )
        .route(
            "/icons/icon-192.png",
            get(|| async { asset("image/png", include_bytes!("../web/icons/icon-192.png")) }),
        )
        .route(
            "/icons/icon-512.png",
            get(|| async { asset("image/png", include_bytes!("../web/icons/icon-512.png")) }),
        )
        .route(
            "/icons/maskable-512.png",
            get(|| async { asset("image/png", include_bytes!("../web/icons/maskable-512.png")) }),
        )
        .route(
            "/icons/apple-touch-icon.png",
            get(|| async {
                asset(
                    "image/png",
                    include_bytes!("../web/icons/apple-touch-icon.png"),
                )
            }),
        )
        .route("/", get(index))
        .route("/home", get(index))
        .route("/tv", get(index))
        .route("/stash", get(index))
        .route("/files", get(index))
        .route("/files/{*path}", get(index))
        .route("/stash/downloads/{id}", get(index))
        .route("/tv/items/{id}", get(index))
        .route("/tv/downloads/{id}", get(index))
        .route("/tv/requests/{id}", get(index))
        .route("/tasks", get(index))
        .route("/tasks/{id}", get(index))
        .route("/chat", get(index))
        .route("/chat/{id}", get(index))
        .route("/admin", get(index))
        .route("/settings", get(index))
        .route("/manage/{username}", get(index))
        .route(
            "/crash.js",
            get(|| async {
                asset(
                    "text/javascript; charset=utf-8",
                    include_bytes!("../web/crash.js"),
                )
            }),
        )
        .route(
            "/app.js",
            get(|| async {
                asset(
                    "text/javascript; charset=utf-8",
                    include_bytes!("../web/app.js"),
                )
            }),
        )
        .route(
            "/app.css",
            get(|| async { asset("text/css; charset=utf-8", include_bytes!("../web/app.css")) }),
        )
        .route(
            "/sw.js",
            get(|| async {
                asset(
                    "text/javascript; charset=utf-8",
                    include_bytes!("../web/sw.js"),
                )
            }),
        )
        .route(
            "/manifest.webmanifest",
            get(|| async {
                asset(
                    "application/manifest+json",
                    include_bytes!("../web/manifest.webmanifest"),
                )
            }),
        )
        .route(
            "/brand.ttf",
            get(|| async {
                asset(
                    "font/ttf",
                    include_bytes!("../android/app/src/main/res/font/bricolage_grotesque.ttf"),
                )
            }),
        )
        .route(
            "/inter.ttf",
            get(|| async {
                asset(
                    "font/ttf",
                    include_bytes!("../android/app/src/main/res/font/inter.ttf"),
                )
            }),
        )
}

async fn index() -> impl IntoResponse {
    asset(
        "text/html; charset=utf-8",
        include_bytes!("../web/index.html"),
    )
}

fn asset(content_type: &'static str, body: &'static [u8]) -> impl IntoResponse {
    let mut headers = HeaderMap::new();
    headers.insert(header::CONTENT_TYPE, HeaderValue::from_static(content_type));
    headers.insert(header::CACHE_CONTROL, HeaderValue::from_static("no-cache"));
    headers.insert(
        "permissions-policy",
        HeaderValue::from_static("geolocation=()"),
    );
    headers.insert(
        header::X_CONTENT_TYPE_OPTIONS,
        HeaderValue::from_static("nosniff"),
    );
    headers.insert(
        header::REFERRER_POLICY,
        HeaderValue::from_static("no-referrer"),
    );
    headers.insert(
        header::CONTENT_SECURITY_POLICY,
        CSP.get().cloned().unwrap_or_else(|| {
            HeaderValue::from_static(
                "default-src 'self'; img-src 'self' data: https://tile.openstreetmap.org; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'",
            )
        }),
    );
    (headers, body)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn media_stacks_open_their_image_hosts() {
        let mut config: crate::config::Config =
            toml::from_str(include_str!("../examples/config.toml")).unwrap();
        let csp = policy(&config);
        assert!(csp.contains(
            "img-src 'self' data: blob: https://tile.openstreetmap.org https://image.tmdb.org"
        ));
        assert!(csp.contains("https://tv.example.org"));
        config.media.clear();
        assert!(!policy(&config).contains("tmdb"));
    }
}
