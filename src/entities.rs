//! Home Assistant entities beyond tiles: `GET /ha/entities` (the search
//! tile and the sensor picker), `GET /ha/entities/{id}` (one entity and what
//! its dialog can do) and `GET /ha/entities/{id}/history` (a sensor's graph
//! and what happened to it). Changes go through the `entity_control` action.

use axum::extract::{Path, Query, State};
use axum::{Json, Router, routing::get};
use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::access::{Access, Tab};
use crate::auth::CurrentUser;
use crate::connectors::home_assistant::{
    ACTIONABLE_DOMAINS, EntityState, HomeAssistant, SENSOR_DOMAINS, TileControl, valid_entity_id,
};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

const SEARCH_LIMIT: usize = 60;
/// Points a graph needs; longer histories are averaged into this many.
const GRAPH_POINTS: usize = 240;
const ACTIVITY_LIMIT: usize = 50;

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/ha/entities", get(search))
        .route("/ha/entities/{id}", get(entity))
        .route("/ha/entities/{id}/history", get(history))
        .route("/ha/direct", get(direct))
}

#[derive(Serialize)]
struct DirectAccess {
    url: String,
    token: String,
}

/// Home Assistant's address and the user's own token, so the apps call it
/// themselves (their default route for tiles and controls, and what still
/// works while alles is down). Admins without a token of their own get the
/// connection's; anyone else needs one (`home_assistant_token_file`).
async fn direct(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<impl axum::response::IntoResponse> {
    crate::access::require(&state, &user.username, Tab::Home, Access::Write).await?;
    let ha = state
        .home_assistant_for(&user.username)
        .ok_or(ApiError::NotConfigured("home_assistant"))?;
    let token = state
        .home_assistant_token_for(&user.username)
        .map(str::to_owned)
        .or_else(|| {
            crate::profile::is_admin(&state, &user.username)
                .then(|| ha.connection_token().to_owned())
        })
        .ok_or_else(|| {
            ApiError::Denied("Direct access needs your own Home Assistant token.".into())
        })?;
    Ok((
        [(axum::http::header::CACHE_CONTROL, "no-store")],
        Json(DirectAccess {
            url: ha.base_url().trim_end_matches('/').to_owned(),
            token,
        }),
    ))
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityView {
    entity_id: String,
    name: String,
    domain: String,
    state: String,
    unit: Option<String>,
    device_class: Option<String>,
    /// Home Assistant's icon for it (`mdi:lightbulb`).
    icon: Option<String>,
    /// The on/off switch applies.
    toggle: bool,
    on: bool,
    /// Commands (no range) and sliders, as on Home Assistant tiles.
    controls: Vec<TileControl>,
}

impl EntityView {
    fn new(entity: &EntityState) -> Self {
        Self {
            entity_id: entity.entity_id.clone(),
            name: name(entity),
            domain: entity.domain().to_owned(),
            state: entity.state.clone(),
            unit: entity.unit.clone(),
            device_class: entity
                .attributes
                .get("device_class")
                .and_then(Value::as_str)
                .map(str::to_owned),
            icon: entity.icon.clone(),
            toggle: entity.toggleable(),
            on: entity.is_on(),
            controls: entity.entity_controls(),
        }
    }
}

fn name(entity: &EntityState) -> String {
    entity
        .friendly_name
        .clone()
        .filter(|name| !name.trim().is_empty())
        .unwrap_or_else(|| entity.entity_id.clone())
}

async fn home_assistant<'a>(
    state: &'a AppState,
    user: &CurrentUser,
) -> ApiResult<&'a std::sync::Arc<HomeAssistant>> {
    crate::access::require(state, &user.username, Tab::Home, Access::Read).await?;
    state
        .home_assistant_for(&user.username)
        .ok_or(ApiError::NotConfigured("home_assistant"))
}

#[derive(Deserialize)]
struct SearchQuery {
    #[serde(default)]
    q: String,
    /// `actionable` (default) or `sensor`.
    #[serde(default)]
    kind: Option<String>,
}

async fn search(
    State(state): State<AppState>,
    user: CurrentUser,
    Query(query): Query<SearchQuery>,
) -> ApiResult<Json<Vec<EntityView>>> {
    let ha = home_assistant(&state, &user).await?;
    let domains = match query.kind.as_deref() {
        None | Some("actionable") => ACTIONABLE_DOMAINS,
        Some("sensor") => SENSOR_DOMAINS,
        Some(_) => return Err(ApiError::BadRequest("Unknown entity kind.".into())),
    };
    Ok(Json(rank(ha.entities().await, domains, &query.q)))
}

/// Entities of `domains` whose name or id contains every word of `query`.
/// A word naming the domain ("light", "switch", "scene") ranks that domain's
/// entities first; then names equal to the query, then names starting with
/// it, then by name.
fn rank(entities: Vec<EntityState>, domains: &[&str], query: &str) -> Vec<EntityView> {
    let query = query.trim().to_lowercase();
    let words: Vec<&str> = query.split_whitespace().collect();
    let names_domain = |domain: &str| {
        let spoken = domain.replace('_', " ");
        words.iter().any(|word| {
            *word == domain
                || spoken.split(' ').any(|part| part == *word)
                || (word.len() >= 4 && domain.starts_with(word))
        })
    };
    let mut hits: Vec<((bool, bool, bool), String, EntityView)> = entities
        .iter()
        .filter(|entity| domains.contains(&entity.domain()))
        .filter_map(|entity| {
            let name = name(entity).to_lowercase();
            let haystack = format!(
                "{name} {} {}",
                entity.entity_id,
                entity.domain().replace('_', " ")
            );
            words.iter().all(|word| haystack.contains(word)).then(|| {
                let order = (
                    !names_domain(entity.domain()),
                    name != query,
                    !name.starts_with(&query),
                );
                (order, name, EntityView::new(entity))
            })
        })
        .collect();
    hits.sort_by(|a, b| (a.0, &a.1).cmp(&(b.0, &b.1)));
    hits.into_iter()
        .take(SEARCH_LIMIT)
        .map(|(_, _, view)| view)
        .collect()
}

async fn entity(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
) -> ApiResult<Json<EntityView>> {
    if !valid_entity_id(&id) {
        return Err(ApiError::NotFound);
    }
    let ha = home_assistant(&state, &user).await?;
    let entity = ha.state(&id).await.ok_or(ApiError::NotFound)?;
    Ok(Json(EntityView::new(&entity)))
}

#[derive(Deserialize)]
struct HistoryQuery {
    hours: Option<u32>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct History {
    entity: EntityView,
    /// Start of the period, Unix ms.
    since: i64,
    /// Numeric states as `[ms, value]`, averaged down to a graph's worth.
    points: Vec<(i64, f64)>,
    /// Every state change, for entities whose states aren't numbers.
    states: Vec<StateChange>,
    /// What happened, newest first.
    activity: Vec<Activity>,
}

#[derive(Serialize)]
struct StateChange {
    at: i64,
    state: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Activity {
    at: i64,
    message: String,
}

async fn history(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
    Query(query): Query<HistoryQuery>,
) -> ApiResult<Json<History>> {
    if !valid_entity_id(&id) {
        return Err(ApiError::NotFound);
    }
    let ha = home_assistant(&state, &user).await?;
    let entity = ha.state(&id).await.ok_or(ApiError::NotFound)?;
    let hours = query.hours.unwrap_or(24).clamp(1, 24 * 7);
    let now = jiff::Timestamp::now();
    let since = now - jiff::SignedDuration::from_hours(hours.into());
    let (start, end) = (since.to_string(), now.to_string());
    let (changes, logbook) =
        tokio::join!(ha.history(&id, &start, &end), ha.logbook(&id, &start, &end));
    let changes = changes.map_err(|e| ApiError::Upstream("home_assistant", e))?;
    let changes: Vec<StateChange> = changes.iter().filter_map(state_change).collect();
    let numeric = changes
        .iter()
        .filter(|change| !unavailable(&change.state))
        .all(|change| change.state.parse::<f64>().is_ok())
        && changes.iter().any(|change| !unavailable(&change.state));
    let since = since.as_millisecond();
    let points = if numeric {
        downsample(
            changes
                .iter()
                .filter_map(|change| Some((change.at, change.state.parse::<f64>().ok()?)))
                .filter(|(_, value)| value.is_finite())
                .collect(),
            GRAPH_POINTS,
        )
    } else {
        Vec::new()
    };
    let activity = logbook
        .unwrap_or_default()
        .iter()
        .rev()
        .filter_map(activity)
        .take(ACTIVITY_LIMIT)
        .collect();
    Ok(Json(History {
        entity: EntityView::new(&entity),
        since,
        points,
        states: if numeric { Vec::new() } else { changes },
        activity,
    }))
}

fn unavailable(state: &str) -> bool {
    matches!(state, "unavailable" | "unknown" | "")
}

fn millis(value: Option<&Value>) -> Option<i64> {
    value?
        .as_str()?
        .parse::<jiff::Timestamp>()
        .ok()
        .map(|at| at.as_millisecond())
}

fn state_change(raw: &Value) -> Option<StateChange> {
    Some(StateChange {
        at: millis(raw.get("last_changed").or_else(|| raw.get("last_updated")))?,
        state: raw.get("state")?.as_str()?.to_owned(),
    })
}

fn activity(raw: &Value) -> Option<Activity> {
    let message = raw
        .get("message")
        .and_then(Value::as_str)
        .map(str::to_owned)
        .or_else(|| {
            raw.get("state")
                .and_then(Value::as_str)
                .map(|state| format!("changed to {state}"))
        })?;
    Some(Activity {
        at: millis(raw.get("when"))?,
        message,
    })
}

/// Averages `points` into at most `limit` equal time buckets.
fn downsample(points: Vec<(i64, f64)>, limit: usize) -> Vec<(i64, f64)> {
    if points.len() <= limit || limit == 0 {
        return points;
    }
    let (first, last) = (points[0].0, points[points.len() - 1].0);
    let span = (last - first).max(1) as f64;
    let mut buckets: Vec<(i64, f64, u32)> = vec![(0, 0.0, 0); limit];
    for (at, value) in points {
        let index = (((at - first) as f64 / span) * (limit - 1) as f64).round() as usize;
        let bucket = &mut buckets[index.min(limit - 1)];
        bucket.0 += (at - first) / 1000;
        bucket.1 += value;
        bucket.2 += 1;
    }
    buckets
        .into_iter()
        .filter(|bucket| bucket.2 > 0)
        .map(|(seconds, sum, count)| {
            (
                first + seconds / i64::from(count) * 1000,
                sum / f64::from(count),
            )
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn entity(id: &str, name: &str, state: &str) -> EntityState {
        serde_json::from_value(json!({
            "entityId": id, "state": state, "friendlyName": name, "attributes": {}
        }))
        .unwrap()
    }

    #[test]
    fn search_keeps_actionable_entities_and_puts_prefix_matches_first() {
        let entities = vec![
            entity("light.couch", "Couch lamp", "on"),
            entity("sensor.lamp_power", "Lamp power", "12"),
            entity("switch.desk_lamp", "Desk lamp", "off"),
            entity("light.lamp", "Lamp", "off"),
        ];
        let hits = rank(entities.clone(), ACTIONABLE_DOMAINS, "lamp");
        let ids: Vec<_> = hits.iter().map(|hit| hit.entity_id.as_str()).collect();
        assert_eq!(ids, ["light.lamp", "light.couch", "switch.desk_lamp"]);
        assert!(hits[0].toggle);
        let sensors = rank(entities, SENSOR_DOMAINS, "power");
        assert_eq!(sensors.len(), 1);
        assert_eq!(sensors[0].entity_id, "sensor.lamp_power");
    }

    #[test]
    fn a_word_naming_the_domain_ranks_it_first() {
        let entities = vec![
            entity(
                "switch.office_light_eco_mode",
                "Office light Eco mode",
                "off",
            ),
            entity(
                "switch.office_light_access_point",
                "Office light Access point",
                "off",
            ),
            entity("light.office", "Office", "on"),
            entity("light.office_desk", "Office desk", "off"),
        ];
        let hits = rank(entities, ACTIONABLE_DOMAINS, "office light");
        let ids: Vec<_> = hits.iter().map(|hit| hit.entity_id.as_str()).collect();
        assert_eq!(
            ids,
            [
                "light.office",
                "light.office_desk",
                "switch.office_light_access_point",
                "switch.office_light_eco_mode"
            ]
        );
    }

    #[test]
    fn entity_controls_map_to_service_calls() {
        let scene = entity("scene.evening", "Evening", "scening");
        assert_eq!(
            scene.entity_control_call("run", None).map(|c| (c.0, c.1)),
            Some(("scene", "turn_on"))
        );
        assert!(scene.entity_control_call("toggle", None).is_none());
        let lock = entity("lock.door", "Door", "locked");
        assert_eq!(
            lock.entity_control_call("unlock", None).map(|c| (c.0, c.1)),
            Some(("lock", "unlock"))
        );
        assert!(lock.entity_control_call("unlock", Some(3)).is_none());
        let switch = entity("switch.fan", "Fan", "on");
        assert_eq!(
            switch
                .entity_control_call("toggle", None)
                .map(|c| (c.0, c.1)),
            Some(("homeassistant", "toggle"))
        );
        assert!(
            entity("switch.gone", "Gone", "unavailable")
                .entity_control_call("toggle", None)
                .is_none()
        );
    }

    #[test]
    fn downsampling_averages_into_buckets() {
        let points: Vec<_> = (0..1000)
            .map(|i| (i * 1000, f64::from(i as i32 % 2)))
            .collect();
        let down = downsample(points, 100);
        assert!(down.len() <= 100);
        assert!(down.iter().all(|(_, value)| (0.0..=1.0).contains(value)));
        assert_eq!(downsample(vec![(1, 2.0)], 100), vec![(1, 2.0)]);
    }

    #[test]
    fn history_rows_parse() {
        let change =
            state_change(&json!({"state": "21.5", "last_changed": "2026-11-30T08:00:00+00:00"}))
                .unwrap();
        assert_eq!(change.state, "21.5");
        assert!(change.at > 0);
        let item = activity(&json!({"when": "2026-11-30T08:00:00+00:00", "message": "turned on"}))
            .unwrap();
        assert_eq!(item.message, "turned on");
    }
}
