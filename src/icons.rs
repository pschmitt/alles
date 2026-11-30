//! Material Design Icons, the set Home Assistant uses (`mdi:lightbulb`), so
//! tiles can show an entity's own icon. The path data is vendored in
//! `web/vendor/mdi` (Apache-2.0); `GET /icons/mdi?names=` hands out paths
//! and `GET /icons/mdi/search?q=` finds names for the icon picker.

use std::collections::{BTreeMap, HashMap};
use std::sync::LazyLock;

use axum::extract::Query;
use axum::http::header;
use axum::response::IntoResponse;
use axum::{Json, Router, routing::get};
use serde::Deserialize;

use crate::state::AppState;

static PATHS: LazyLock<HashMap<&'static str, &'static str>> = LazyLock::new(|| {
    include_str!("../web/vendor/mdi/paths.tsv")
        .lines()
        .filter_map(|line| line.split_once('\t'))
        .collect()
});

/// Most names a request may ask for, and most search results.
const LIMIT: usize = 200;
const SEARCH_LIMIT: usize = 120;

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/icons/mdi", get(paths))
        .route("/icons/mdi/search", get(search))
}

/// Brand logos from Simple Icons (CC0, `web/vendor/simple-icons`) for the
/// services on the Admin page: `si:jellyfin`.
static BRANDS: LazyLock<HashMap<&'static str, &'static str>> = LazyLock::new(|| {
    include_str!("../web/vendor/simple-icons/paths.tsv")
        .lines()
        .filter_map(|line| line.split_once('\t'))
        .collect()
});

/// The path of an icon by its Home Assistant name (`mdi:lightbulb` or
/// `lightbulb`), or of a brand logo (`si:jellyfin`).
pub fn path(name: &str) -> Option<&'static str> {
    if let Some(brand) = name.strip_prefix("si:") {
        return BRANDS.get(brand).copied();
    }
    PATHS
        .get(name.strip_prefix("mdi:").unwrap_or(name))
        .copied()
}

#[derive(Deserialize)]
struct Names {
    names: String,
}

/// `{name: path}` for the known names; icons never change, so they are cached for good.
async fn paths(Query(query): Query<Names>) -> impl IntoResponse {
    let found: BTreeMap<String, &str> = query
        .names
        .split(',')
        .map(str::trim)
        .filter(|name| !name.is_empty())
        .take(LIMIT)
        .filter_map(|name| Some((name.to_owned(), path(name)?)))
        .collect();
    (
        [(header::CACHE_CONTROL, "public, max-age=604800")],
        Json(found),
    )
}

#[derive(Deserialize)]
struct Search {
    #[serde(default)]
    q: String,
}

/// Icon names containing every word of `q`, those starting with it first.
async fn search(Query(query): Query<Search>) -> Json<Vec<String>> {
    Json(find(&query.q))
}

fn find(query: &str) -> Vec<String> {
    let query = query.trim().to_lowercase().replace(' ', "-");
    if query.is_empty() {
        return Vec::new();
    }
    let words: Vec<&str> = query.split('-').filter(|w| !w.is_empty()).collect();
    let mut hits: Vec<&str> = PATHS
        .keys()
        .copied()
        .filter(|name| words.iter().all(|word| name.contains(word)))
        .collect();
    hits.sort_by_key(|name| (!name.starts_with(&query), name.len(), *name));
    hits.into_iter()
        .take(SEARCH_LIMIT)
        .map(|name| format!("mdi:{name}"))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn knows_home_assistant_names() {
        assert!(path("mdi:lightbulb").is_some());
        assert!(path("lightbulb-outline").is_some());
        assert!(path("numeric-1-box").is_some());
        assert!(path("mdi:no-such-icon").is_none());
        assert!(path("si:jellyfin").is_some());
        assert!(path("si:homeassistant").is_some());
    }

    #[test]
    fn search_puts_prefix_matches_first() {
        let hits = find("lightbulb");
        assert_eq!(hits[0], "mdi:lightbulb");
        assert!(hits.iter().all(|name| name.contains("lightbulb")));
        assert!(find("").is_empty());
        assert!(
            find("ceiling light")
                .iter()
                .any(|n| n == "mdi:ceiling-light")
        );
    }
}
