//! The weather tile's details: `GET /api/v1/weather`, the user's weather
//! entity now with Home Assistant's hourly and daily forecasts.

use axum::extract::State;
use axum::routing::get;
use axum::{Json, Router};
use serde::Serialize;
use serde_json::Value;

use crate::access::{Access, Tab};
use crate::auth::CurrentUser;
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

pub fn routes() -> Router<AppState> {
    Router::new().route("/weather", get(weather))
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct WeatherDetail {
    pub name: Option<String>,
    pub condition: String,
    pub temperature: Option<f64>,
    pub apparent_temperature: Option<f64>,
    pub temperature_unit: Option<String>,
    pub humidity: Option<f64>,
    pub wind_speed: Option<f64>,
    pub wind_speed_unit: Option<String>,
    pub wind_bearing: Option<f64>,
    pub pressure: Option<f64>,
    pub pressure_unit: Option<String>,
    pub precipitation_unit: Option<String>,
    pub hourly: Vec<Forecast>,
    pub daily: Vec<Forecast>,
}

#[derive(Debug, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Forecast {
    pub datetime: String,
    pub condition: Option<String>,
    pub temperature: Option<f64>,
    pub templow: Option<f64>,
    pub precipitation: Option<f64>,
    pub precipitation_probability: Option<f64>,
}

fn number(value: &Value, key: &str) -> Option<f64> {
    value.get(key).and_then(Value::as_f64)
}

fn text(value: &Value, key: &str) -> Option<String> {
    value.get(key).and_then(Value::as_str).map(str::to_owned)
}

/// Home Assistant's `partlycloudy` and `clear-night` read as words.
pub(crate) fn condition(raw: &str) -> String {
    match raw {
        "partlycloudy" => "partly cloudy".into(),
        other => other.replace('-', " "),
    }
}

impl Forecast {
    fn from_raw(raw: &Value) -> Option<Self> {
        Some(Self {
            datetime: text(raw, "datetime")?,
            condition: raw.get("condition").and_then(Value::as_str).map(condition),
            temperature: number(raw, "temperature"),
            templow: number(raw, "templow"),
            precipitation: number(raw, "precipitation"),
            precipitation_probability: number(raw, "precipitation_probability"),
        })
    }
}

fn detail(state: &Value, hourly: &[Value], daily: &[Value]) -> Option<WeatherDetail> {
    let attributes = state.get("attributes")?;
    Some(WeatherDetail {
        name: text(attributes, "friendly_name"),
        condition: condition(state.get("state")?.as_str()?),
        temperature: number(attributes, "temperature"),
        apparent_temperature: number(attributes, "apparent_temperature"),
        temperature_unit: text(attributes, "temperature_unit"),
        humidity: number(attributes, "humidity"),
        wind_speed: number(attributes, "wind_speed"),
        wind_speed_unit: text(attributes, "wind_speed_unit"),
        wind_bearing: number(attributes, "wind_bearing"),
        pressure: number(attributes, "pressure"),
        pressure_unit: text(attributes, "pressure_unit"),
        precipitation_unit: text(attributes, "precipitation_unit"),
        hourly: hourly
            .iter()
            .filter_map(Forecast::from_raw)
            .take(12)
            .collect(),
        daily: daily
            .iter()
            .filter_map(Forecast::from_raw)
            .take(7)
            .collect(),
    })
}

async fn weather(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Json<WeatherDetail>> {
    crate::access::require(&state, &user.username, Tab::Home, Access::Read).await?;
    let ha = state
        .home_assistant_for(&user.username)
        .ok_or(ApiError::NotConfigured("home_assistant"))?;
    let entity = state
        .config
        .users
        .get(&user.username)
        .and_then(|config| config.weather_entity.clone())
        .ok_or(ApiError::NotFound)?;
    let now = ha
        .full_state(&entity)
        .await
        .map_err(|error| ApiError::Upstream("home_assistant", error))?;
    // A forecast Home Assistant can't give leaves its list empty.
    let (hourly, daily) = tokio::join!(
        ha.forecast(&entity, "hourly"),
        ha.forecast(&entity, "daily")
    );
    detail(
        &now,
        &hourly.unwrap_or_default(),
        &daily.unwrap_or_default(),
    )
    .map(Json)
    .ok_or(ApiError::NotFound)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn weather_details_from_home_assistant() {
        let state = serde_json::json!({
            "state": "partlycloudy",
            "attributes": {
                "friendly_name": "Home",
                "temperature": -1.2,
                "apparent_temperature": -4.0,
                "temperature_unit": "°C",
                "humidity": 81,
                "wind_speed": 12.5,
                "wind_speed_unit": "km/h"
            }
        });
        let hourly = vec![serde_json::json!({
            "datetime": "2026-11-29T22:00:00+00:00",
            "condition": "clear-night",
            "temperature": -2.0,
            "precipitation_probability": 10
        })];
        let detail = detail(&state, &hourly, &[]).unwrap();
        assert_eq!(detail.condition, "partly cloudy");
        assert_eq!(detail.humidity, Some(81.0));
        assert_eq!(detail.hourly[0].condition.as_deref(), Some("clear night"));
        assert_eq!(detail.hourly[0].precipitation_probability, Some(10.0));
        assert!(detail.daily.is_empty());
    }
}
