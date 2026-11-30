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
use crate::config::ShortcutAction;
use crate::connectors::Health;
use crate::connectors::home_assistant::{EntityState, TileControl, tile_control_entity};
use crate::connectors::todoist::{Section, Task};
use crate::error::ApiResult;
use crate::profile::{
    Bookmark, Dashboard, DashboardItem, HomeLayout, MergedDashboard, OverviewCards, Settings, Tile,
    TodayDashboard,
};
use crate::state::AppState;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Snapshot {
    pub user: Me,
    pub briefing: Briefing,
    pub shortcuts: Vec<ShortcutView>,
    pub bookmarks: Vec<Bookmark>,
    pub dashboard: Dashboard,
    pub today_dashboard: TodayDashboard,
    pub merged_dashboard: MergedDashboard,
    pub overview_cards: OverviewCards,
    pub dashboard_items: Vec<DashboardItem>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub home_layout: Option<HomeLayout>,
    /// Live state of the sensor tiles' entities.
    pub sensors: Vec<EntityState>,
    pub tasks: Vec<Task>,
    pub groceries: Option<Vec<Task>>,
    pub grocery_sections: Vec<Section>,
    pub grocery_history: Vec<String>,
    pub groceries_only: bool,
    pub health: HealthView,
    /// Settings from the user's profile, applied by every device.
    pub settings: Settings,
    /// Version of the user's profile, for editors' optimistic updates.
    pub profile_version: i64,
    /// The tabs the app shows (Today always comes first), with the user's
    /// access to each.
    pub tabs: Vec<crate::access::TabView>,
    /// Active announcements for this user on this device, most urgent first.
    pub announcements: Vec<crate::announcements::Announcement>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ShortcutView {
    #[serde(flatten)]
    pub shortcut: Tile,
    /// Current state of `stateEntity` (`on`, `off`, `21.5`, ...).
    pub state: Option<EntityState>,
    pub controls: Vec<TileControl>,
    pub control_entity: Option<String>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HealthView {
    pub home_assistant: Option<Health>,
    pub todoist: Option<Health>,
    pub hermes: bool,
}

/// Entities a Home Assistant connection must keep live: what the briefings
/// and Home tiles of the users mapped to it show.
pub async fn watched_entities(
    state: &AppState,
    home_assistant: &str,
) -> ApiResult<HashSet<String>> {
    let config = &state.config;
    let mut entities = HashSet::new();
    for username in config.users_of_home_assistant(home_assistant) {
        let user = &config.users[username];
        entities.extend(user.weather_entity.iter().cloned());
        entities.extend(user.person.iter().cloned());
        entities.extend(user.people.iter().cloned());
        entities.extend(user.highlights.iter().map(|h| h.entity_id.clone()));
        let profile = crate::profile::load(state, username).await?.profile;
        for tile in &profile.shortcuts {
            entities.extend(tile_entities(tile));
        }
        if let Some(layout) = &profile.home_layout {
            entities.extend(layout.sensor_entities().map(str::to_owned));
        }
    }
    Ok(entities)
}

fn tile_entities(tile: &Tile) -> impl Iterator<Item = String> + '_ {
    let action = match &tile.action {
        ShortcutAction::Toggle { entity_id }
        | ShortcutAction::Script { entity_id }
        | ShortcutAction::Scene { entity_id } => Some(entity_id.clone()),
        _ => None,
    };
    tile.state_entity.iter().cloned().chain(action)
}

/// Whether `username` may toggle `entity_id` directly (it is on their screens).
pub async fn user_watches(state: &AppState, username: &str, entity_id: &str) -> ApiResult<bool> {
    let Some(ha) = state
        .config
        .users
        .get(username)
        .and_then(|u| u.home_assistant.as_deref())
    else {
        return Ok(false);
    };
    Ok(watched_entities(state, ha).await?.contains(entity_id))
}

pub async fn build(state: &AppState, username: &str) -> ApiResult<Snapshot> {
    use crate::access::{Access, Tab, level};
    let profile = crate::profile::load(state, username).await?;
    let tabs = &profile.profile.tabs;
    // A tab an admin switched off sends nothing to the app.
    let todoist = state
        .todoist_for(username)
        .filter(|_| level(state, username, tabs, Tab::Tasks) != Access::Off);
    let home_assistant = state.home_assistant_for(username);
    let home_on = level(state, username, tabs, Tab::Home) != Access::Off;
    let groceries_only = state.groceries_only(username);
    let (groceries, tasks, grocery_sections, grocery_history) = match todoist {
        Some(client) => {
            let (open, history) = tokio::join!(client.open_tasks(), async {
                if level(state, username, tabs, Tab::Tasks) == Access::Write {
                    client.grocery_history().await
                } else {
                    Vec::new()
                }
            });
            let (groceries, tasks) = open
                .tasks
                .into_iter()
                .partition(|task| client.is_grocery(task));
            (
                client.groceries_project().map(|_| groceries),
                if groceries_only { Vec::new() } else { tasks },
                open.grocery_sections,
                history,
            )
        }
        None => (None, Vec::new(), Vec::new(), Vec::new()),
    };
    let briefing = crate::briefing::build(state, username, &tasks).await;
    let visible_tabs = crate::access::visible(state, username, tabs);
    let merged_dashboard = profile.profile.merged_dashboard();
    let mut shortcuts = Vec::new();
    for shortcut in profile
        .profile
        .shortcuts
        .into_iter()
        .filter(|_| home_on && home_assistant.is_some())
    {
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
        let control_entity = tile_control_entity(&shortcut).map(str::to_owned);
        let controls = match (home_assistant, control_entity.as_deref()) {
            (_, Some(entity)) if entity_state.as_ref().is_some_and(|s| s.entity_id == entity) => {
                entity_state
                    .as_ref()
                    .map(EntityState::tile_controls)
                    .unwrap_or_default()
            }
            (Some(ha), Some(entity)) => ha
                .state(entity)
                .await
                .map(|s| s.tile_controls())
                .unwrap_or_default(),
            _ => Vec::new(),
        };
        shortcuts.push(ShortcutView {
            shortcut,
            state: entity_state,
            controls,
            control_entity,
        });
    }
    let mut sensors = Vec::new();
    if let (Some(ha), Some(layout), true) = (home_assistant, &profile.profile.home_layout, home_on)
    {
        for entity in layout.sensor_entities() {
            sensors.extend(ha.state(entity).await);
        }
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
        bookmarks: if home_on {
            profile.profile.bookmarks
        } else {
            Vec::new()
        },
        tasks,
        groceries,
        grocery_sections,
        grocery_history,
        groceries_only,
        dashboard: profile.profile.dashboard,
        today_dashboard: profile.profile.today_dashboard,
        merged_dashboard,
        overview_cards: profile.profile.overview_cards,
        dashboard_items: if home_on {
            profile.profile.dashboard_items
        } else {
            Vec::new()
        },
        home_layout: profile.profile.home_layout,
        sensors,
        health,
        settings: profile.profile.settings,
        tabs: visible_tabs,
        profile_version: profile.version,
        announcements: Vec::new(),
    })
}

pub async fn handler(
    State(state): State<AppState>,
    user: CurrentUser,
    headers: HeaderMap,
) -> ApiResult<Response> {
    let mut snapshot = build(&state, &user.username).await?;
    // Some announcements are for one device: this one's.
    snapshot.announcements =
        crate::announcements::for_device(&state, &user.username, &user.device_id).await?;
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
