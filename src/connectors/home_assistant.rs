//! Home Assistant: REST for service calls, the WebSocket API for live state
//! of the entities the app shows (briefing, shortcut tiles).

use std::collections::{HashMap, HashSet};
use std::sync::Arc;
use std::time::Duration;

use anyhow::{Context, anyhow, bail};
use futures_util::{SinkExt, StreamExt};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use tokio::sync::RwLock;
use tokio_tungstenite::tungstenite::Message;

use super::Health;
use crate::config::HomeAssistantConfig;
use crate::events::Event;
use crate::state::AppState;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityState {
    pub entity_id: String,
    pub state: String,
    #[serde(default)]
    pub friendly_name: Option<String>,
    #[serde(default)]
    pub unit: Option<String>,
    /// The handful of attributes the app uses (temperature, brightness, ...).
    #[serde(default)]
    pub attributes: serde_json::Map<String, Value>,
}

/// Attributes worth carrying to the app; the rest stays on the server.
const KEPT_ATTRIBUTES: &[&str] = &[
    "temperature",
    "temperature_unit",
    "humidity",
    "brightness",
    "current_temperature",
    "hvac_action",
    "forecast",
];

impl EntityState {
    fn from_raw(raw: &Value) -> Option<Self> {
        let entity_id = raw.get("entity_id")?.as_str()?.to_owned();
        let state = raw.get("state")?.as_str()?.to_owned();
        let attrs = raw.get("attributes").and_then(Value::as_object);
        let text = |key: &str| {
            attrs
                .and_then(|a| a.get(key))
                .and_then(Value::as_str)
                .map(str::to_owned)
        };
        let mut attributes = serde_json::Map::new();
        if let Some(attrs) = attrs {
            for key in KEPT_ATTRIBUTES {
                if let Some(value) = attrs.get(*key) {
                    attributes.insert((*key).to_owned(), value.clone());
                }
            }
        }
        Some(Self {
            entity_id,
            state,
            friendly_name: text("friendly_name"),
            unit: text("unit_of_measurement"),
            attributes,
        })
    }
}

pub struct HomeAssistant {
    /// The connection's name in the config (`[home_assistant.<name>]`).
    name: String,
    base: url::Url,
    token: String,
    http: reqwest::Client,
    /// Every entity, for the tile editors' picker.
    states: RwLock<HashMap<String, EntityState>>,
    /// Entities whose changes are pushed to the app (what profiles show).
    watched: RwLock<HashSet<String>>,
    health: RwLock<Health>,
}

impl HomeAssistant {
    pub fn new(name: &str, config: &HomeAssistantConfig, token: String) -> anyhow::Result<Self> {
        Ok(Self {
            name: name.to_owned(),
            base: config.url.clone(),
            token,
            http: super::http_client(),
            states: RwLock::default(),
            watched: RwLock::default(),
            health: RwLock::new(Health::Down),
        })
    }

    pub async fn health(&self) -> Health {
        *self.health.read().await
    }

    pub async fn state(&self, entity_id: &str) -> Option<EntityState> {
        self.states.read().await.get(entity_id).cloned()
    }

    pub async fn entities(&self) -> Vec<EntityState> {
        self.states.read().await.values().cloned().collect()
    }

    /// The picture of a person entity (`entity_picture`), as bytes and type.
    pub async fn person_picture(
        &self,
        entity_id: &str,
    ) -> anyhow::Result<Option<(Vec<u8>, String)>> {
        if !valid_entity_id(entity_id) {
            bail!("invalid entity {entity_id}");
        }
        let state: Value = self
            .http
            .get(self.base.join(&format!("api/states/{entity_id}"))?)
            .bearer_auth(&self.token)
            .send()
            .await?
            .error_for_status()?
            .json()
            .await?;
        let Some(path) = state
            .pointer("/attributes/entity_picture")
            .and_then(Value::as_str)
        else {
            return Ok(None);
        };
        // Only pictures Home Assistant serves itself; never follow it elsewhere.
        if !path.starts_with('/') || path.starts_with("//") {
            return Ok(None);
        }
        let data = self
            .http
            .get(self.base.join(path.trim_start_matches('/'))?)
            .bearer_auth(&self.token)
            .send()
            .await?
            .error_for_status()?
            .bytes()
            .await?
            .to_vec();
        Ok(crate::avatar::sniff(&data).map(|kind| (data, kind.to_owned())))
    }

    pub async fn set_watched(&self, watched: HashSet<String>) {
        *self.watched.write().await = watched;
    }

    /// `POST /api/services/<domain>/<service>`, as the user who owns
    /// `as_user` (a token of their own Home Assistant account) when given.
    pub async fn call_service(
        &self,
        domain: &str,
        service: &str,
        data: &Value,
        as_user: Option<&str>,
    ) -> anyhow::Result<()> {
        if !is_identifier(domain) || !is_identifier(service) {
            bail!("invalid service {domain}.{service}");
        }
        let url = self
            .base
            .join(&format!("api/services/{domain}/{service}"))?;
        let response = self
            .http
            .post(url)
            .bearer_auth(as_user.unwrap_or(&self.token))
            .json(data)
            .send()
            .await
            .context("Home Assistant unreachable")?;
        if !response.status().is_success() {
            bail!("Home Assistant answered {}", response.status());
        }
        Ok(())
    }

    async fn fetch_all(&self) -> anyhow::Result<()> {
        let url = self.base.join("api/states")?;
        let raw: Vec<Value> = self
            .http
            .get(url)
            .bearer_auth(&self.token)
            .send()
            .await?
            .error_for_status()?
            .json()
            .await?;
        let mut states = self.states.write().await;
        states.clear();
        for entity in raw.iter().filter_map(EntityState::from_raw) {
            states.insert(entity.entity_id.clone(), entity);
        }
        Ok(())
    }

    /// Keep the cache live: fetch everything, then follow `state_changed`
    /// over the WebSocket. Reconnects with backoff forever.
    pub async fn run(self: Arc<Self>, app: AppState) {
        let mut backoff = Duration::from_secs(1);
        loop {
            match self.session(&app).await {
                Ok(()) => backoff = Duration::from_secs(1),
                Err(error) => {
                    tracing::warn!(connection = %self.name, error = %format!("{error:#}"), "Home Assistant connection lost");
                }
            }
            *self.health.write().await = Health::Down;
            tokio::time::sleep(backoff).await;
            backoff = (backoff * 2).min(Duration::from_secs(60));
        }
    }

    async fn session(&self, app: &AppState) -> anyhow::Result<()> {
        let mut ws_url = self.base.join("api/websocket")?;
        let scheme = if ws_url.scheme() == "https" {
            "wss"
        } else {
            "ws"
        };
        ws_url
            .set_scheme(scheme)
            .map_err(|()| anyhow!("bad websocket scheme"))?;
        let (mut ws, _) = tokio_tungstenite::connect_async(ws_url.as_str())
            .await
            .context("connecting to the Home Assistant websocket")?;

        expect_type(&mut ws, "auth_required").await?;
        ws.send(Message::text(
            json!({"type": "auth", "access_token": self.token}).to_string(),
        ))
        .await?;
        expect_type(&mut ws, "auth_ok").await?;
        ws.send(Message::text(
            json!({"id": 1, "type": "subscribe_events", "event_type": "state_changed"}).to_string(),
        ))
        .await?;

        // Subscribe before the bulk fetch so no change slips between them.
        self.fetch_all().await?;
        *self.health.write().await = Health::Ok;
        let entities = self.states.read().await.len();
        tracing::info!(connection = %self.name, entities, "Home Assistant connected");

        let mut ping = tokio::time::interval(Duration::from_secs(30));
        let mut next_id = 2u64;
        loop {
            tokio::select! {
                _ = ping.tick() => {
                    ws.send(Message::text(json!({"id": next_id, "type": "ping"}).to_string())).await?;
                    next_id += 1;
                }
                message = ws.next() => {
                    let Some(message) = message else { bail!("websocket closed") };
                    let message = message?;
                    let Message::Text(text) = message else { continue };
                    let value: Value = serde_json::from_str(&text)?;
                    if value.get("type").and_then(Value::as_str) != Some("event") {
                        continue;
                    }
                    let Some(new_state) = value.pointer("/event/data/new_state") else { continue };
                    let Some(entity) = EntityState::from_raw(new_state) else { continue };
                    let changed = {
                        let mut states = self.states.write().await;
                        let changed = states.get(&entity.entity_id).is_none_or(|old| old.state != entity.state);
                        states.insert(entity.entity_id.clone(), entity.clone());
                        changed
                    };
                    if changed && is_watched(&*self.watched.read().await, &entity.entity_id) {
                        for user in app.config.users_of_home_assistant(&self.name) {
                            app.hub.to_user(user, Event::HomeState {
                                entity_id: entity.entity_id.clone(),
                                state: entity.state.clone(),
                            });
                        }
                    }
                }
            }
        }
    }
}

async fn expect_type<S>(ws: &mut S, expected: &str) -> anyhow::Result<()>
where
    S: StreamExt<Item = Result<Message, tokio_tungstenite::tungstenite::Error>> + Unpin,
{
    let message = tokio::time::timeout(Duration::from_secs(10), ws.next())
        .await
        .context("Home Assistant did not answer")?
        .context("websocket closed")??;
    let value: Value = serde_json::from_str(message.to_text()?)?;
    let kind = value
        .get("type")
        .and_then(Value::as_str)
        .unwrap_or_default();
    if kind != expected {
        bail!("expected {expected}, got {kind}");
    }
    Ok(())
}

/// `person.*` and `weather.*` are always kept: the briefing reads them.
fn is_watched(watched: &HashSet<String>, entity_id: &str) -> bool {
    watched.contains(entity_id)
        || entity_id.starts_with("person.")
        || entity_id.starts_with("weather.")
}

/// `domain.object_id`, as Home Assistant names entities.
pub fn valid_entity_id(value: &str) -> bool {
    value.len() <= 255
        && value
            .split_once('.')
            .is_some_and(|(domain, object)| is_identifier(domain) && is_identifier_long(object))
}

fn is_identifier_long(value: &str) -> bool {
    !value.is_empty()
        && value
            .bytes()
            .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'_')
}

pub fn is_identifier(value: &str) -> bool {
    !value.is_empty()
        && value.len() <= 64
        && value
            .bytes()
            .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'_')
}

/// The service call behind a shortcut, as (domain, service, data).
pub fn shortcut_call(action: &crate::config::ShortcutAction) -> Option<(String, String, Value)> {
    use crate::config::ShortcutAction as A;
    match action {
        A::Script { entity_id } => Some((
            "script".into(),
            "turn_on".into(),
            json!({"entity_id": entity_id}),
        )),
        A::Scene { entity_id } => Some((
            "scene".into(),
            "turn_on".into(),
            json!({"entity_id": entity_id}),
        )),
        A::Toggle { entity_id } => Some((
            "homeassistant".into(),
            "toggle".into(),
            json!({"entity_id": entity_id}),
        )),
        A::Service {
            domain,
            service,
            data,
        } => Some((domain.clone(), service.clone(), data.clone())),
        A::TodoistQuickAdd { .. } => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_state_and_keeps_few_attributes() {
        let raw = json!({
            "entity_id": "weather.home",
            "state": "cloudy",
            "attributes": {"temperature": 4.5, "friendly_name": "Home", "entity_picture": "/x.png"}
        });
        let state = EntityState::from_raw(&raw).unwrap();
        assert_eq!(state.state, "cloudy");
        assert_eq!(state.friendly_name.as_deref(), Some("Home"));
        assert!(state.attributes.contains_key("temperature"));
        assert!(!state.attributes.contains_key("entity_picture"));
    }

    #[test]
    fn entity_ids_are_validated() {
        assert!(valid_entity_id("light.living_room"));
        assert!(!valid_entity_id("light"));
        assert!(!valid_entity_id("light.Living Room"));
    }

    #[test]
    fn service_names_are_validated() {
        assert!(is_identifier("turn_on"));
        assert!(!is_identifier("../config"));
    }
}
