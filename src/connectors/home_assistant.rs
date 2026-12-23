//! Home Assistant: REST for service calls, the WebSocket API for live state
//! of the entities the app shows (briefing, shortcut tiles).

use std::collections::{HashMap, HashSet};
use std::sync::Arc;
use std::time::Duration;

use anyhow::{Context, anyhow, bail};
use futures_util::{SinkExt, StreamExt};
use reqwest::StatusCode;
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
    /// Its icon as Home Assistant shows it (`mdi:lightbulb`): the one set
    /// on the entity, else the default for its domain, device class and state.
    #[serde(default)]
    pub icon: Option<String>,
}

/// Attributes worth carrying to the app; the rest stays on the server.
const KEPT_ATTRIBUTES: &[&str] = &[
    "temperature",
    "temperature_unit",
    "humidity",
    "brightness",
    "supported_color_modes",
    "rgb_color",
    "color_temp_kelvin",
    "min_color_temp_kelvin",
    "max_color_temp_kelvin",
    "supported_features",
    "current_position",
    "current_temperature",
    "hvac_action",
    "forecast",
    "device_class",
    "icon",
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
        let icon = text("icon")
            .filter(|icon| crate::icons::path(icon).is_some())
            .or_else(|| {
                default_icon(&entity_id, text("device_class").as_deref(), &state)
                    .map(|name| format!("mdi:{name}"))
            });
        Some(Self {
            entity_id,
            state,
            friendly_name: text("friendly_name"),
            unit: text("unit_of_measurement"),
            attributes,
            icon,
        })
    }
}

/// Home Assistant's default icon for an entity without one of its own,
/// close to what its frontend shows.
fn default_icon(entity_id: &str, device_class: Option<&str>, state: &str) -> Option<&'static str> {
    let domain = entity_id.split_once('.')?.0;
    let on = !matches!(
        state,
        "off" | "closed" | "locked" | "idle" | "standby" | "unavailable" | "unknown"
    );
    let pick = |yes, no| if on { yes } else { no };
    Some(match (domain, device_class) {
        ("light", _) => pick("lightbulb", "lightbulb-outline"),
        ("switch", Some("outlet")) => pick("power-plug", "power-plug-off"),
        ("switch", _) => pick("toggle-switch-variant", "toggle-switch-variant-off"),
        ("input_boolean", _) => pick("toggle-switch", "toggle-switch-off"),
        ("fan", _) => pick("fan", "fan-off"),
        ("cover", Some("garage")) => pick("garage-open", "garage"),
        ("cover", Some("blind" | "shade" | "shutter")) => pick("blinds-open", "blinds"),
        ("cover", Some("curtain")) => pick("curtains", "curtains-closed"),
        ("cover", Some("door")) => pick("door-open", "door-closed"),
        ("cover", _) => pick("window-shutter-open", "window-shutter"),
        ("lock", _) => pick("lock-open-variant", "lock"),
        ("scene", _) => "palette",
        ("script", _) => "script-text",
        ("automation", _) => pick("robot", "robot-off"),
        ("button" | "input_button", _) => "gesture-tap-button",
        ("media_player", Some("tv")) => pick("television", "television-off"),
        ("media_player", Some("speaker")) => pick("speaker", "speaker-off"),
        ("media_player", _) => pick("cast-connected", "cast"),
        ("vacuum", _) => "robot-vacuum",
        ("climate", _) => "thermostat",
        ("humidifier", _) => pick("air-humidifier", "air-humidifier-off"),
        ("siren", _) => "bullhorn",
        ("person", _) => "account",
        ("weather", _) => "weather-partly-cloudy",
        ("counter", _) => "counter",
        ("input_number", _) => "ray-vertex",
        ("binary_sensor", Some("door" | "garage_door" | "opening")) => {
            pick("door-open", "door-closed")
        }
        ("binary_sensor", Some("window")) => pick("window-open", "window-closed"),
        ("binary_sensor", Some("motion")) => pick("motion-sensor", "motion-sensor-off"),
        ("binary_sensor", Some("occupancy" | "presence")) => pick("home", "home-outline"),
        ("binary_sensor", Some("moisture")) => pick("water", "water-off"),
        ("binary_sensor", Some("smoke")) => pick("smoke-detector-alert", "smoke-detector"),
        ("binary_sensor", Some("connectivity")) => pick("check-network", "close-network"),
        ("binary_sensor", Some("battery")) => pick("battery-alert", "battery"),
        ("binary_sensor", Some("lock")) => pick("lock-open-variant", "lock"),
        ("binary_sensor", _) => pick("checkbox-marked-circle", "radiobox-blank"),
        ("sensor", Some("temperature")) => "thermometer",
        ("sensor", Some("humidity")) => "water-percent",
        ("sensor", Some("power")) => "flash",
        ("sensor", Some("energy")) => "lightning-bolt",
        ("sensor", Some("battery")) => "battery",
        ("sensor", Some("illuminance")) => "brightness-5",
        ("sensor", Some("pressure" | "atmospheric_pressure")) => "gauge",
        ("sensor", Some("timestamp" | "date")) => "clock-outline",
        ("sensor", Some("duration")) => "timer-outline",
        ("sensor", Some("carbon_dioxide")) => "molecule-co2",
        ("sensor", Some("voltage")) => "sine-wave",
        ("sensor", Some("current")) => "current-ac",
        ("sensor", Some("signal_strength")) => "wifi",
        ("sensor", _) => "eye",
        _ => return None,
    })
}

#[derive(Serialize)]
pub struct TileControl {
    pub id: &'static str,
    pub label: &'static str,
    pub min: Option<u64>,
    pub max: Option<u64>,
    pub value: Option<u64>,
}

impl EntityState {
    pub fn tile_controls(&self) -> Vec<TileControl> {
        let mut controls = Vec::new();
        if matches!(self.state.as_str(), "unavailable" | "unknown") {
            return controls;
        }
        let number = |key: &str| self.attributes.get(key).and_then(Value::as_u64);
        let mut add = |id, label, range: Option<(u64, u64)>, value: Option<u64>| {
            controls.push(TileControl {
                id,
                label,
                min: range.map(|(min, _)| min),
                max: range.map(|(_, max)| max),
                value: value.map(|value| range.map_or(value, |(min, max)| value.clamp(min, max))),
            });
        };
        if self.entity_id.starts_with("light.") {
            let modes = self
                .attributes
                .get("supported_color_modes")
                .and_then(Value::as_array);
            let supports = |choices: &[&str]| {
                modes
                    .into_iter()
                    .flatten()
                    .filter_map(Value::as_str)
                    .any(|mode| choices.contains(&mode))
            };
            let rgb = supports(&["hs", "xy", "rgb", "rgbw", "rgbww"]);
            if rgb || supports(&["brightness", "color_temp", "white"]) {
                add(
                    "brightness",
                    "Brightness",
                    Some((0, 100)),
                    number("brightness").map(|n| (n.min(255) * 100 + 127) / 255),
                );
            }
            if rgb {
                let color = self
                    .attributes
                    .get("rgb_color")
                    .and_then(Value::as_array)
                    .filter(|rgb| rgb.len() == 3)
                    .and_then(|rgb| {
                        rgb.iter().try_fold(0_u64, |packed, channel| {
                            channel
                                .as_u64()
                                .filter(|n| *n <= 255)
                                .map(|n| packed * 256 + n)
                        })
                    });
                add("color", "Color", Some((0, 0xffffff)), color);
            }
            if supports(&["color_temp"]) {
                let min = number("min_color_temp_kelvin").unwrap_or(2000);
                let max = number("max_color_temp_kelvin").unwrap_or(6535);
                if min > 0 && min < max && max <= i32::MAX as u64 {
                    add(
                        "temperature",
                        "Color temperature",
                        Some((min, max)),
                        number("color_temp_kelvin"),
                    );
                }
            }
        } else if self.entity_id.starts_with("cover.") {
            let features = number("supported_features").unwrap_or_default();
            for (flag, id, label) in [
                (1, "open", "Open"),
                (8, "stop", "Stop"),
                (2, "close", "Close"),
            ] {
                if features & flag != 0 {
                    add(id, label, None, None);
                }
            }
            if features & 4 != 0 {
                add(
                    "position",
                    "Position",
                    Some((0, 100)),
                    number("current_position"),
                );
            }
        }
        controls
    }

    pub fn tile_control_call(
        &self,
        id: &str,
        value: Option<u64>,
    ) -> Option<(&'static str, &'static str, Value)> {
        let control = self
            .tile_controls()
            .into_iter()
            .find(|control| control.id == id)?;
        match (control.min, control.max, value) {
            (Some(min), Some(max), Some(value)) if (min..=max).contains(&value) => {}
            (None, None, None) => {}
            _ => return None,
        }
        let mut data = serde_json::json!({ "entity_id": self.entity_id });
        let (domain, service) = match id {
            "open" => ("cover", "open_cover"),
            "close" => ("cover", "close_cover"),
            "stop" => ("cover", "stop_cover"),
            "position" => {
                data["position"] = serde_json::json!(value?);
                ("cover", "set_cover_position")
            }
            "brightness" => {
                data["brightness_pct"] = serde_json::json!(value?);
                ("light", "turn_on")
            }
            "temperature" => {
                data["color_temp_kelvin"] = serde_json::json!(value?);
                ("light", "turn_on")
            }
            "color" => {
                let rgb = value?;
                data["rgb_color"] = serde_json::json!([rgb >> 16, (rgb >> 8) & 255, rgb & 255]);
                ("light", "turn_on")
            }
            _ => return None,
        };
        Some((domain, service, data))
    }
}

/// Domains the Home Assistant search offers: things a tap can change.
pub const ACTIONABLE_DOMAINS: &[&str] = &[
    "light",
    "switch",
    "fan",
    "cover",
    "lock",
    "scene",
    "script",
    "button",
    "input_button",
    "input_boolean",
    "automation",
    "media_player",
    "vacuum",
    "climate",
    "humidifier",
    "siren",
];

/// Domains a sensor tile shows: things that only report.
pub const SENSOR_DOMAINS: &[&str] = &["sensor", "binary_sensor", "counter", "input_number"];

/// Domains `homeassistant.toggle` turns on and off.
const TOGGLE_DOMAINS: &[&str] = &[
    "light",
    "switch",
    "fan",
    "input_boolean",
    "automation",
    "media_player",
    "climate",
    "humidifier",
    "siren",
];

impl EntityState {
    pub fn domain(&self) -> &str {
        self.entity_id
            .split_once('.')
            .map_or("", |(domain, _)| domain)
    }

    fn available(&self) -> bool {
        !matches!(self.state.as_str(), "unavailable" | "unknown")
    }

    /// Whether the entity's on/off switch applies.
    pub fn toggleable(&self) -> bool {
        self.available() && TOGGLE_DOMAINS.contains(&self.domain())
    }

    /// Whether the entity is on, for the on/off switch.
    pub fn is_on(&self) -> bool {
        !matches!(
            self.state.as_str(),
            "off" | "idle" | "standby" | "paused" | "unavailable" | "unknown"
        )
    }

    /// Everything the entity dialog can do besides on/off: one-tap commands
    /// (no range) and the tile sliders.
    pub fn entity_controls(&self) -> Vec<TileControl> {
        let command = |id, label| TileControl {
            id,
            label,
            min: None,
            max: None,
            value: None,
        };
        let mut controls = Vec::new();
        if self.available() {
            match self.domain() {
                "scene" => controls.push(command("run", "Activate")),
                "script" | "automation" => controls.push(command("run", "Run")),
                "button" | "input_button" => controls.push(command("run", "Press")),
                "lock" => {
                    controls.push(command("lock", "Lock"));
                    controls.push(command("unlock", "Unlock"));
                }
                "media_player" if self.state != "off" => {
                    controls.push(command("play_pause", "Play/Pause"))
                }
                "vacuum" => {
                    controls.push(command("start", "Start"));
                    controls.push(command("return", "Dock"));
                }
                _ => {}
            }
        }
        controls.extend(self.tile_controls());
        controls
    }

    /// The service call for an entity dialog control: `toggle`, a command
    /// from [`Self::entity_controls`], or a tile slider with its value.
    pub fn entity_control_call(
        &self,
        id: &str,
        value: Option<u64>,
    ) -> Option<(&'static str, &'static str, Value)> {
        let data = json!({ "entity_id": self.entity_id });
        if id == "toggle" {
            return (self.toggleable() && value.is_none()).then_some((
                "homeassistant",
                "toggle",
                data,
            ));
        }
        let control = self
            .entity_controls()
            .into_iter()
            .find(|control| control.id == id)?;
        if control.min.is_some() {
            return self.tile_control_call(id, value);
        }
        if value.is_some() {
            return None;
        }
        let call = match (self.domain(), id) {
            ("scene", "run") => ("scene", "turn_on"),
            ("script", "run") => ("script", "turn_on"),
            ("automation", "run") => ("automation", "trigger"),
            ("button", "run") => ("button", "press"),
            ("input_button", "run") => ("input_button", "press"),
            ("lock", "lock") => ("lock", "lock"),
            ("lock", "unlock") => ("lock", "unlock"),
            ("media_player", "play_pause") => ("media_player", "media_play_pause"),
            ("vacuum", "start") => ("vacuum", "start"),
            ("vacuum", "return") => ("vacuum", "return_to_base"),
            _ => return self.tile_control_call(id, None),
        };
        Some((call.0, call.1, data))
    }
}

pub fn tile_control_entity(tile: &crate::profile::Tile) -> Option<&str> {
    match &tile.action {
        crate::config::ShortcutAction::Toggle { entity_id } => Some(entity_id.as_str()),
        _ => tile.state_entity.as_deref(),
    }
    .filter(|id| id.starts_with("light.") || id.starts_with("cover."))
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

    /// Where apps reach Home Assistant themselves, and the connection's
    /// token, for admins without a token of their own (`/ha/direct`).
    pub fn base_url(&self) -> &str {
        self.base.as_str()
    }

    pub fn connection_token(&self) -> &str {
        &self.token
    }

    /// For the Admin page: the REST API answers, and the live socket is up.
    pub async fn probe(&self, connection: &str) -> crate::services::ServiceStatus {
        let Ok(url) = self.base.join("api/") else {
            return crate::services::misconfigured("Home Assistant", connection);
        };
        let mut status = crate::services::check(
            "Home Assistant",
            connection,
            self.http.get(url).bearer_auth(&self.token),
            &[],
        )
        .await;
        if status.status == crate::services::Status::Ok && self.health().await != Health::Ok {
            status.status = crate::services::Status::Degraded;
            status.detail = "live updates reconnecting".into();
        }
        status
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

    /// An entity's full state, with every attribute (the cache keeps a few).
    pub async fn full_state(&self, entity_id: &str) -> anyhow::Result<Value> {
        if !valid_entity_id(entity_id) {
            bail!("invalid entity {entity_id}");
        }
        Ok(self
            .http
            .get(self.base.join(&format!("api/states/{entity_id}"))?)
            .bearer_auth(&self.token)
            .send()
            .await
            .context("Home Assistant unreachable")?
            .error_for_status()?
            .json()
            .await?)
    }

    /// A weather entity's forecast (`hourly` or `daily`) from
    /// `weather.get_forecasts`.
    pub async fn forecast(&self, entity_id: &str, kind: &str) -> anyhow::Result<Vec<Value>> {
        if !valid_entity_id(entity_id) || !is_identifier(kind) {
            bail!("invalid forecast {entity_id} {kind}");
        }
        let url = self
            .base
            .join("api/services/weather/get_forecasts?return_response")?;
        let response: Value = self
            .http
            .post(url)
            .bearer_auth(&self.token)
            .json(&serde_json::json!({"entity_id": entity_id, "type": kind}))
            .send()
            .await
            .context("Home Assistant unreachable")?
            .error_for_status()?
            .json()
            .await?;
        Ok(response
            .pointer(&format!("/service_response/{entity_id}/forecast"))
            .and_then(Value::as_array)
            .cloned()
            .unwrap_or_default())
    }

    /// An entity's state changes between `start` and `end`
    /// (`api/history/period`), oldest first, without attributes. Without an
    /// end Home Assistant stops one day after the start.
    pub async fn history(
        &self,
        entity_id: &str,
        start: &str,
        end: &str,
    ) -> anyhow::Result<Vec<Value>> {
        if !valid_entity_id(entity_id) {
            bail!("invalid entity {entity_id}");
        }
        let mut url = self.base.join(&format!("api/history/period/{start}"))?;
        url.query_pairs_mut()
            .append_pair("filter_entity_id", entity_id)
            .append_pair("end_time", end)
            .append_pair("minimal_response", "")
            .append_pair("no_attributes", "");
        let response: Vec<Vec<Value>> = self
            .http
            .get(url)
            .bearer_auth(&self.token)
            .send()
            .await
            .context("Home Assistant unreachable")?
            .error_for_status()?
            .json()
            .await?;
        Ok(response.into_iter().next().unwrap_or_default())
    }

    /// What happened to an entity between `start` and `end` (`api/logbook`),
    /// oldest first; like the history it defaults to one day.
    pub async fn logbook(
        &self,
        entity_id: &str,
        start: &str,
        end: &str,
    ) -> anyhow::Result<Vec<Value>> {
        if !valid_entity_id(entity_id) {
            bail!("invalid entity {entity_id}");
        }
        let mut url = self.base.join(&format!("api/logbook/{start}"))?;
        url.query_pairs_mut()
            .append_pair("entity", entity_id)
            .append_pair("end_time", end);
        Ok(self
            .http
            .get(url)
            .bearer_auth(&self.token)
            .send()
            .await
            .context("Home Assistant unreachable")?
            .error_for_status()?
            .json()
            .await?)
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
            .map_err(super::write_error)?;
        match response.status() {
            status if status.is_success() => Ok(()),
            // Also what a script gets whose later step names a missing service.
            status @ StatusCode::BAD_REQUEST => {
                Err(anyhow::anyhow!("answered {status}").context(super::AnswerLost))
            }
            status => Err(super::write_refused(status)),
        }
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

/// Services that end in the same state when they run twice. Keep this list the
/// same as in the apps (`HaDirect.kt`, `web/app.js`); a test compares it with
/// the web app's.
const REPEATABLE_SERVICES: &[&str] = &[
    "scene.turn_on",
    "light.turn_on",
    "light.turn_off",
    "switch.turn_on",
    "switch.turn_off",
    "input_boolean.turn_on",
    "input_boolean.turn_off",
    "lock.lock",
    "lock.unlock",
    "vacuum.start",
    "vacuum.return_to_base",
    "cover.open_cover",
    "cover.close_cover",
    "cover.stop_cover",
    "cover.set_cover_position",
];

/// Whether a call may be sent again without knowing if it already ran.
/// Toggles, scripts, buttons and unknown services may not.
pub fn repeatable(domain: &str, service: &str, data: &Value) -> bool {
    REPEATABLE_SERVICES.contains(&format!("{domain}.{service}").as_str())
        && data
            .as_object()
            .is_none_or(|data| data.keys().all(|name| !name.contains("step")))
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
    fn repeatable_calls_match_the_apps() {
        let web = include_str!("../../web/app.js");
        let (_, list) = web
            .split_once("const repeatableServices = new Set([")
            .unwrap();
        let (list, _) = list.split_once("])").unwrap();
        let mut theirs: Vec<_> = list
            .split(',')
            .map(|name| name.trim().trim_matches('"'))
            .collect();
        let mut ours = REPEATABLE_SERVICES.to_vec();
        theirs.sort_unstable();
        ours.sort_unstable();
        assert_eq!(ours, theirs);

        assert!(repeatable(
            "light",
            "turn_on",
            &json!({"brightness_pct": 40})
        ));
        assert!(!repeatable(
            "light",
            "turn_on",
            &json!({"brightness_step": 10})
        ));
        assert!(!repeatable("homeassistant", "toggle", &json!({})));
        assert!(!repeatable("script", "turn_on", &json!({})));
    }

    #[test]
    fn default_icons_exist_in_the_icon_set() {
        let classes = [
            None,
            Some("outlet"),
            Some("garage"),
            Some("blind"),
            Some("curtain"),
            Some("door"),
            Some("tv"),
            Some("speaker"),
            Some("window"),
            Some("motion"),
            Some("occupancy"),
            Some("moisture"),
            Some("smoke"),
            Some("connectivity"),
            Some("battery"),
            Some("lock"),
            Some("temperature"),
            Some("humidity"),
            Some("power"),
            Some("energy"),
            Some("illuminance"),
            Some("pressure"),
            Some("timestamp"),
            Some("duration"),
            Some("carbon_dioxide"),
            Some("voltage"),
            Some("current"),
            Some("signal_strength"),
        ];
        for domain in [
            "light",
            "switch",
            "input_boolean",
            "fan",
            "cover",
            "lock",
            "scene",
            "script",
            "automation",
            "button",
            "media_player",
            "vacuum",
            "climate",
            "humidifier",
            "siren",
            "person",
            "weather",
            "counter",
            "input_number",
            "binary_sensor",
            "sensor",
        ] {
            for class in classes {
                for state in ["on", "off"] {
                    if let Some(name) = default_icon(&format!("{domain}.x"), class, state) {
                        assert!(crate::icons::path(name).is_some(), "{name}");
                    }
                }
            }
        }
        assert!(crate::icons::path("molecule-co2").is_some());
    }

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
    fn off_lights_offer_only_supported_controls() {
        let mut raw = json!({
            "entity_id": "light.test",
            "state": "off",
            "attributes": {"supported_color_modes": ["color_temp"], "min_color_temp_kelvin": 2700}
        });
        let state = EntityState::from_raw(&raw).unwrap();
        let controls = state.tile_controls();
        assert_eq!(
            controls.iter().map(|c| c.id).collect::<Vec<_>>(),
            ["brightness", "temperature"]
        );
        assert_eq!(controls[1].min, Some(2700));
        assert!(state.tile_control_call("temperature", Some(2600)).is_none());
        assert!(state.tile_control_call("color", Some(0xff8844)).is_none());

        raw["attributes"]["supported_color_modes"] = json!(["xy"]);
        let state = EntityState::from_raw(&raw).unwrap();
        assert_eq!(
            state.tile_control_call("color", Some(0xff8844)),
            Some((
                "light",
                "turn_on",
                json!({"entity_id": "light.test", "rgb_color": [255, 136, 68]})
            ))
        );

        raw["attributes"]["supported_color_modes"] = json!(["onoff"]);
        assert!(
            EntityState::from_raw(&raw)
                .unwrap()
                .tile_controls()
                .is_empty()
        );
    }

    #[test]
    fn cover_actions_follow_supported_features() {
        let mut raw = json!({
            "entity_id": "cover.test",
            "state": "open",
            "attributes": {"supported_features": 7, "current_position": 75}
        });
        let state = EntityState::from_raw(&raw).unwrap();
        let controls = state.tile_controls();
        assert_eq!(
            controls.iter().map(|c| c.id).collect::<Vec<_>>(),
            ["open", "close", "position"]
        );
        assert_eq!(controls[2].value, Some(75));
        assert_eq!(
            state.tile_control_call("position", Some(25)),
            Some((
                "cover",
                "set_cover_position",
                json!({"entity_id": "cover.test", "position": 25})
            ))
        );
        assert!(state.tile_control_call("stop", None).is_none());
        assert!(state.tile_control_call("open", Some(1)).is_none());
        raw["state"] = json!("unavailable");
        assert!(
            EntityState::from_raw(&raw)
                .unwrap()
                .tile_controls()
                .is_empty()
        );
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
