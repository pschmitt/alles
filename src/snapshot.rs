//! `GET /api/v1/snapshot`: everything the app shows, in one response the app
//! stores as its offline copy. An ETag keeps unchanged refreshes at 304.

use std::collections::HashSet;

use axum::extract::State;
use axum::http::{HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use serde::Serialize;

use crate::auth::CurrentUser;
use crate::auth::routes::{Me, me_for};
use crate::briefing::Briefing;
use crate::config::{Config, Shortcut, ShortcutAction};
use crate::connectors::Health;
use crate::connectors::home_assistant::EntityState;
use crate::connectors::todoist::Task;
use crate::error::ApiResult;
use crate::state::AppState;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Snapshot {
    pub user: Me,
    pub briefing: Briefing,
    pub shortcuts: Vec<ShortcutView>,
    pub tasks: Vec<Task>,
    pub health: HealthView,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ShortcutView {
    #[serde(flatten)]
    pub shortcut: Shortcut,
    /// Current state of `stateEntity` (`on`, `off`, `21.5`, ...).
    pub state: Option<EntityState>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HealthView {
    pub home_assistant: Option<Health>,
    pub todoist: Option<Health>,
    pub hermes: bool,
}

/// Entities a Home Assistant connection must keep live: what the briefings
/// and shortcuts of the users mapped to it show.
pub fn watched_entities(config: &Config, home_assistant: &str) -> HashSet<String> {
    let mut entities = HashSet::new();
    for username in config.users_of_home_assistant(home_assistant) {
        let user = &config.users[username];
        entities.extend(user.weather_entity.iter().cloned());
        entities.extend(user.person.iter().cloned());
        entities.extend(user.people.iter().cloned());
        entities.extend(user.highlights.iter().map(|h| h.entity_id.clone()));
        for shortcut in config.shortcuts_for(username) {
            entities.extend(shortcut.state_entity.iter().cloned());
            match &shortcut.action {
                ShortcutAction::Toggle { entity_id }
                | ShortcutAction::Script { entity_id }
                | ShortcutAction::Scene { entity_id } => {
                    entities.insert(entity_id.clone());
                }
                _ => {}
            }
        }
    }
    entities
}

/// Whether `username` may toggle `entity_id` directly (it is on their screens).
pub fn user_watches(config: &Config, username: &str, entity_id: &str) -> bool {
    config
        .users
        .get(username)
        .and_then(|u| u.home_assistant.as_deref())
        .is_some_and(|ha| watched_entities(config, ha).contains(entity_id))
}

pub async fn build(state: &AppState, username: &str) -> ApiResult<Snapshot> {
    let todoist = state.todoist_for(username);
    let home_assistant = state.home_assistant_for(username);
    let tasks = match todoist {
        Some(client) => client.today().await,
        None => Vec::new(),
    };
    let briefing = crate::briefing::build(state, username, &tasks).await;
    let mut shortcuts = Vec::new();
    for shortcut in state.config.shortcuts_for(username) {
        let entity = shortcut
            .state_entity
            .clone()
            .or_else(|| match &shortcut.action {
                ShortcutAction::Toggle { entity_id } => Some(entity_id.clone()),
                _ => None,
            });
        let entity_state = match (home_assistant, entity) {
            (Some(ha), Some(entity)) => ha.state(&entity).await,
            _ => None,
        };
        shortcuts.push(ShortcutView {
            shortcut,
            state: entity_state,
        });
    }
    let health = HealthView {
        home_assistant: match home_assistant {
            Some(ha) => Some(ha.health().await),
            None => None,
        },
        todoist: match todoist {
            Some(client) => Some(client.health().await),
            None => None,
        },
        hermes: state.hermes_for(username).is_some(),
    };
    Ok(Snapshot {
        user: me_for(state, username).await?,
        briefing,
        shortcuts,
        tasks,
        health,
    })
}

pub async fn handler(
    State(state): State<AppState>,
    user: CurrentUser,
    headers: HeaderMap,
) -> ApiResult<Response> {
    let snapshot = build(&state, &user.username).await?;
    let body = serde_json::to_vec(&snapshot).map_err(anyhow::Error::from)?;
    let etag = crate::util::etag(&body);
    let not_modified = headers
        .get(header::IF_NONE_MATCH)
        .and_then(|v| v.to_str().ok())
        .is_some_and(|v| v == etag);
    let etag = HeaderValue::from_str(&etag).map_err(anyhow::Error::from)?;
    if not_modified {
        return Ok((StatusCode::NOT_MODIFIED, [(header::ETAG, etag)]).into_response());
    }
    Ok((
        [
            (
                header::CONTENT_TYPE,
                HeaderValue::from_static("application/json"),
            ),
            (
                header::CACHE_CONTROL,
                HeaderValue::from_static("private, no-cache"),
            ),
            (header::ETAG, etag),
        ],
        body,
    )
        .into_response())
}
