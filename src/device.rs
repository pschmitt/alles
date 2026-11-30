//! "Ask a phone": an admin asks a person's phones, or one of them, for a
//! location or other status (battery, network, sound, ...). Alles for Android
//! answers by itself with a short list of facts (and coordinates for a
//! location) when the person allowed it: "Answer location requests" for the
//! location, "Answer status requests" for the rest. Requests expire after 15
//! minutes.
//!
//! `/location/requests` is the older location-only API, kept so phones with
//! an older Alles can still answer.

use axum::extract::{Path, State};
use axum::http::StatusCode;
use axum::routing::{get, post};
use axum::{Json, Router};
use serde::{Deserialize, Serialize};

use crate::admin::require_admin;
use crate::auth::CurrentUser;
use crate::error::{ApiError, ApiResult};
use crate::events::Event;
use crate::push::Payload;
use crate::state::AppState;
use crate::util::now_ms;

const REQUEST_DURATION_MS: i64 = 15 * 60 * 1000;
/// Bounds on an answer, so a phone can't fill the database.
const MAX_FACTS: usize = 60;
const MAX_LABEL: usize = 60;
const MAX_VALUE: usize = 200;
const MAX_DEVICE: usize = 80;

/// What an admin can ask for, in the order the picker shows it.
#[derive(Serialize, Clone, Copy)]
#[serde(rename_all = "camelCase")]
pub struct Property {
    pub id: &'static str,
    pub label: &'static str,
    /// How the question reads in a notification: "your battery level".
    #[serde(skip)]
    pub phrase: &'static str,
    pub icon: &'static str,
}

impl Property {
    /// Location has its own consent ("Answer location requests").
    fn is_location(&self) -> bool {
        self.id == "location"
    }
}

pub const PROPERTIES: &[Property] = &[
    Property {
        id: "location",
        label: "Location",
        phrase: "your location",
        icon: "mdi:map-marker",
    },
    Property {
        id: "battery",
        label: "Battery",
        phrase: "your battery level",
        icon: "mdi:battery-70",
    },
    Property {
        id: "network",
        label: "Network and Wi-Fi",
        phrase: "your network",
        icon: "mdi:wifi",
    },
    Property {
        id: "sound",
        label: "Sound and Do Not Disturb",
        phrase: "your sound settings",
        icon: "mdi:volume-high",
    },
    Property {
        id: "screen",
        label: "Screen and lock",
        phrase: "whether your phone is in use",
        icon: "mdi:cellphone-lock",
    },
    Property {
        id: "storage",
        label: "Storage",
        phrase: "your free storage",
        icon: "mdi:harddisk",
    },
    Property {
        id: "phone",
        label: "Phone and app",
        phrase: "your phone and app version",
        icon: "mdi:cellphone-information",
    },
    Property {
        id: "debug",
        label: "Debug data",
        phrase: "debug data from your phone",
        icon: "mdi:bug",
    },
    Property {
        id: "everything",
        label: "Everything",
        phrase: "your phone's status",
        icon: "mdi:clipboard-list-outline",
    },
];

fn property(id: &str) -> Option<&'static Property> {
    PROPERTIES.iter().find(|p| p.id == id)
}

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/admin/device", get(sent).post(request))
        .route("/device/requests", get(inbox))
        .route("/device/requests/{id}", post(answer))
        .route("/location/requests", get(legacy_inbox))
        .route("/location/requests/{id}", post(legacy_answer))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct DeviceRequest {
    recipient: String,
    property: String,
    /// One of the recipient's phones (its notification device ID, as in
    /// `/admin/notify/devices`); all of them when left out.
    #[serde(default)]
    device_id: Option<String>,
}

async fn request(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<DeviceRequest>,
) -> ApiResult<StatusCode> {
    require_admin(&state, &user)?;
    let Some(asked) = property(&req.property) else {
        return Err(ApiError::BadRequest("Unknown property".into()));
    };
    if !state.config.users.contains_key(&req.recipient) {
        return Err(ApiError::BadRequest("Unknown recipient".into()));
    }
    let device_id = req.device_id.filter(|id| !id.is_empty());
    if let Some(device_id) = &device_id {
        // One of the recipient's own phones (not a browser, not an
        // impersonation session).
        let known: Option<i64> = sqlx::query_scalar(
            "SELECT id FROM sessions WHERE notification_device_id = ? AND username = ?
             AND device_name != 'Alles Web' AND impersonator_session_id IS NULL",
        )
        .bind(device_id)
        .bind(&req.recipient)
        .fetch_optional(&state.db)
        .await?;
        if known.is_none() {
            return Err(ApiError::BadRequest("Unknown device".into()));
        }
    }
    // Read before the transaction: SQLite would wait on its write lock.
    let automatic = crate::profile::load(&state, &req.recipient)
        .await
        .map(|stored| {
            let settings = stored.profile.settings;
            if asked.is_location() {
                settings.location_sharing
            } else {
                settings.device_sharing
            }
        })
        .unwrap_or(false);
    let now = now_ms();
    let mut tx = state.db.begin().await?;
    sqlx::query("DELETE FROM device_requests WHERE expires_at <= ?")
        .bind(now)
        .execute(&mut *tx)
        .await?;
    let id = uuid::Uuid::now_v7().to_string();
    let inserted = sqlx::query(
        "INSERT OR IGNORE INTO device_requests
         (id, requester, recipient, property, device_id, created_at, expires_at)
         VALUES (?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(&id)
    .bind(&user.username)
    .bind(&req.recipient)
    .bind(asked.id)
    .bind(&device_id)
    .bind(now)
    .bind(now + REQUEST_DURATION_MS)
    .execute(&mut *tx)
    .await?
    .rows_affected();
    if inserted == 0 {
        tx.commit().await?;
        return Ok(StatusCode::ACCEPTED);
    }
    let push = |payload: Payload| {
        let state = state.clone();
        let recipient = req.recipient.clone();
        let device_id = device_id.clone();
        async move {
            match device_id {
                Some(device) => {
                    state
                        .push
                        .send_to_device(&recipient, &payload, &device)
                        .await
                }
                None => state.push.send_to_android(&recipient, &payload).await,
            }
        }
    };
    if automatic {
        // The phone answers by itself: wake it with a silent push.
        tx.commit().await?;
        changed(&state, &user.username);
        changed(&state, &req.recipient);
        push(Payload::sync("device_requests")).await;
        return Ok(StatusCode::ACCEPTED);
    }
    // Not shared: tell the person, who can turn it on in Settings.
    let (title, setting, url) = if asked.is_location() {
        (
            "Location requested",
            "Answer location requests",
            "alles://location",
        )
    } else {
        (
            "Status requested",
            "Answer status requests",
            "alles://settings",
        )
    };
    let body = format!(
        "{} asked for {} in Alles. Turn on {setting} in Settings to share it.",
        state.config.users[&user.username].display_name, asked.phrase
    );
    let payload = Payload::notification(title.into(), body.clone(), Some(id), Some(url.into()));
    crate::push::record(&mut *tx, &req.recipient, &payload).await?;
    tx.commit().await?;
    changed(&state, &user.username);
    changed(&state, &req.recipient);
    state.hub.to_user(
        &req.recipient,
        Event::Notification {
            title: title.into(),
            body,
            url: payload.url.clone(),
            actions: Vec::new(),
            options: None,
        },
    );
    push(payload).await;
    Ok(StatusCode::ACCEPTED)
}

/// A pending request, as the recipient's phone sees it.
#[derive(Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
struct Pending {
    id: String,
    requester: String,
    property: String,
    expires_at: i64,
}

/// The caller's pending requests meant for this device: those for all of
/// the user's phones and those for this one. Binds the username, the device
/// ID and now. (A macro, so the queries stay static strings.)
macro_rules! pending_for_device {
    () => {
        "recipient = ? AND (device_id IS NULL OR device_id = ?)
         AND status = 'pending' AND expires_at > ?"
    };
}

async fn inbox(State(state): State<AppState>, user: CurrentUser) -> ApiResult<Json<Vec<Pending>>> {
    Ok(Json(
        sqlx::query_as(concat!(
            "SELECT id, requester, property, expires_at FROM device_requests WHERE ",
            pending_for_device!(),
            " ORDER BY created_at"
        ))
        .bind(&user.username)
        .bind(&user.device_id)
        .bind(now_ms())
        .fetch_all(&state.db)
        .await?,
    ))
}

/// One line of an answer: "Battery" "82 %, charging".
#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Fact {
    pub label: String,
    pub value: String,
    /// An `mdi:` icon for the line.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub icon: Option<String>,
}

/// Where the phone is, for a location (or Everything with location allowed).
#[derive(Serialize, Deserialize, Clone, Copy, Debug, PartialEq)]
pub struct Coordinates {
    pub latitude: f64,
    pub longitude: f64,
    /// Meters.
    pub accuracy: f64,
}

impl Coordinates {
    fn valid(&self) -> bool {
        (-90.0..=90.0).contains(&self.latitude)
            && (-180.0..=180.0).contains(&self.longitude)
            && self.accuracy.is_finite()
            && self.accuracy >= 0.0
    }

    fn fact(&self) -> Fact {
        let accuracy = if self.accuracy >= 1000.0 {
            format!("about {:.1} km", self.accuracy / 1000.0)
        } else {
            format!("about {} m", self.accuracy.round())
        };
        Fact {
            label: "Accuracy".into(),
            value: accuracy,
            icon: Some("mdi:map-marker-radius".into()),
        }
    }
}

#[derive(sqlx::FromRow)]
struct SentRow {
    id: String,
    recipient: String,
    property: String,
    device_id: Option<String>,
    target_name: Option<String>,
    created_at: i64,
    expires_at: i64,
    status: String,
    device: Option<String>,
    facts: Option<String>,
    answered_at: Option<i64>,
    latitude: Option<f64>,
    longitude: Option<f64>,
    accuracy: Option<f64>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Sent {
    id: String,
    recipient: String,
    property: String,
    label: String,
    icon: String,
    /// The phone asked, when it was one of them; its name in `deviceName`.
    #[serde(skip_serializing_if = "Option::is_none")]
    device_id: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    device_name: Option<String>,
    created_at: i64,
    expires_at: i64,
    status: String,
    /// The phone that answered.
    #[serde(skip_serializing_if = "Option::is_none")]
    device: Option<String>,
    facts: Vec<Fact>,
    #[serde(flatten)]
    location: Option<Coordinates>,
    #[serde(skip_serializing_if = "Option::is_none")]
    answered_at: Option<i64>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SentList {
    /// The choices for the picker, Location first.
    properties: &'static [Property],
    requests: Vec<Sent>,
}

async fn sent(State(state): State<AppState>, user: CurrentUser) -> ApiResult<Json<SentList>> {
    require_admin(&state, &user)?;
    let now = now_ms();
    let rows: Vec<SentRow> = sqlx::query_as(
        "SELECT r.id, r.recipient, r.property, r.device_id, s.device_name AS target_name,
                r.created_at, r.expires_at, r.status, r.device, r.facts, r.answered_at,
                r.latitude, r.longitude, r.accuracy
         FROM device_requests r LEFT JOIN sessions s ON s.notification_device_id = r.device_id
         WHERE r.requester = ? AND r.expires_at > ? ORDER BY r.created_at DESC",
    )
    .bind(&user.username)
    .bind(now)
    .fetch_all(&state.db)
    .await?;
    let requests = rows
        .into_iter()
        .map(|row| {
            let asked = property(&row.property);
            let location = match (row.latitude, row.longitude, row.accuracy) {
                (Some(latitude), Some(longitude), Some(accuracy)) => Some(Coordinates {
                    latitude,
                    longitude,
                    accuracy,
                }),
                _ => None,
            };
            Sent {
                label: asked.map_or(row.property.clone(), |p| p.label.to_owned()),
                icon: asked.map_or("mdi:cellphone", |p| p.icon).to_owned(),
                id: row.id,
                recipient: row.recipient,
                property: row.property,
                device_id: row.device_id,
                device_name: row.target_name,
                created_at: row.created_at,
                expires_at: row.expires_at,
                status: row.status,
                device: row.device,
                facts: row
                    .facts
                    .and_then(|facts| serde_json::from_str(&facts).ok())
                    .unwrap_or_default(),
                location,
                answered_at: row.answered_at,
            }
        })
        .collect();
    Ok(Json(SentList {
        properties: PROPERTIES,
        requests,
    }))
}

#[derive(Deserialize)]
#[serde(tag = "decision", rename_all = "snake_case")]
enum Decision {
    Decline,
    Share {
        #[serde(default)]
        device: Option<String>,
        #[serde(default)]
        facts: Vec<Fact>,
        #[serde(default)]
        location: Option<Coordinates>,
    },
}

/// A checked answer, ready to store.
struct Answer {
    status: &'static str,
    device: Option<String>,
    facts: Option<String>,
    location: Option<Coordinates>,
}

/// Checks an answer's size and shape; trims the text; adds the accuracy of a
/// location as a fact.
fn clean(decision: Decision) -> ApiResult<Answer> {
    let Decision::Share {
        device,
        facts,
        location,
    } = decision
    else {
        return Ok(Answer {
            status: "declined",
            device: None,
            facts: None,
            location: None,
        });
    };
    if location.is_some_and(|location| !location.valid()) {
        return Err(ApiError::BadRequest("Invalid location".into()));
    }
    if (facts.is_empty() && location.is_none()) || facts.len() > MAX_FACTS {
        return Err(ApiError::BadRequest("Send between 1 and 60 facts".into()));
    }
    let device = device
        .map(|d| d.trim().to_owned())
        .filter(|d| !d.is_empty());
    if device
        .as_ref()
        .is_some_and(|d| d.chars().count() > MAX_DEVICE)
    {
        return Err(ApiError::BadRequest("Device name too long".into()));
    }
    let mut cleaned = Vec::with_capacity(facts.len() + 1);
    if let Some(location) = location {
        cleaned.push(location.fact());
    }
    for fact in facts {
        let label = fact.label.trim().to_owned();
        let value = fact.value.trim().to_owned();
        if label.is_empty()
            || label.chars().count() > MAX_LABEL
            || value.chars().count() > MAX_VALUE
        {
            return Err(ApiError::BadRequest("Invalid fact".into()));
        }
        let icon = fact
            .icon
            .filter(|icon| icon.starts_with("mdi:") && icon.len() <= 64);
        cleaned.push(Fact { label, value, icon });
    }
    let facts = serde_json::to_string(&cleaned)
        .map_err(|_| ApiError::BadRequest("Invalid facts".into()))?;
    Ok(Answer {
        status: "shared",
        device,
        facts: Some(facts),
        location,
    })
}

/// Stores the answer to one of the caller's pending requests for this device;
/// `property` limits it (the location-only API).
async fn store(
    state: &AppState,
    user: &CurrentUser,
    id: &str,
    property: Option<&str>,
    answer: Answer,
) -> ApiResult<StatusCode> {
    // Without a name from the phone, the name it signed in with.
    let device = match answer.device {
        Some(device) => Some(device),
        None => {
            sqlx::query_scalar("SELECT device_name FROM sessions WHERE id = ?")
                .bind(user.session_id)
                .fetch_optional(&state.db)
                .await?
        }
    };
    let now = now_ms();
    let requester: Option<String> = sqlx::query_scalar(concat!(
        "UPDATE device_requests SET status = ?, device = ?, facts = ?, answered_at = ?,
                latitude = ?, longitude = ?, accuracy = ?
         WHERE id = ? AND (? IS NULL OR property = ?) AND ",
        pending_for_device!(),
        " RETURNING requester"
    ))
    .bind(answer.status)
    .bind(device)
    .bind(answer.facts)
    .bind(now)
    .bind(answer.location.map(|l| l.latitude))
    .bind(answer.location.map(|l| l.longitude))
    .bind(answer.location.map(|l| l.accuracy))
    .bind(id)
    .bind(property)
    .bind(property)
    .bind(&user.username)
    .bind(&user.device_id)
    .bind(now)
    .fetch_optional(&state.db)
    .await?;
    let requester = requester.ok_or(ApiError::NotFound)?;
    changed(state, &requester);
    changed(state, &user.username);
    Ok(StatusCode::NO_CONTENT)
}

async fn answer(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
    Json(decision): Json<Decision>,
) -> ApiResult<StatusCode> {
    store(&state, &user, &id, None, clean(decision)?).await
}

/// A pending location request, as older Alles for Android reads it.
#[derive(Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
struct LegacyPending {
    id: String,
    requester: String,
    expires_at: i64,
}

async fn legacy_inbox(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Json<Vec<LegacyPending>>> {
    Ok(Json(
        sqlx::query_as(concat!(
            "SELECT id, requester, expires_at FROM device_requests WHERE property = 'location' AND ",
            pending_for_device!(),
            " ORDER BY created_at DESC"
        ))
        .bind(&user.username)
        .bind(&user.device_id)
        .bind(now_ms())
        .fetch_all(&state.db)
        .await?,
    ))
}

#[derive(Deserialize)]
#[serde(tag = "decision", rename_all = "snake_case")]
enum LegacyDecision {
    Decline,
    Share {
        latitude: f64,
        longitude: f64,
        accuracy: f64,
    },
}

async fn legacy_answer(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
    Json(decision): Json<LegacyDecision>,
) -> ApiResult<StatusCode> {
    let decision = match decision {
        LegacyDecision::Decline => Decision::Decline,
        LegacyDecision::Share {
            latitude,
            longitude,
            accuracy,
        } => Decision::Share {
            device: None,
            facts: Vec::new(),
            location: Some(Coordinates {
                latitude,
                longitude,
                accuracy,
            }),
        },
    };
    store(&state, &user, &id, Some("location"), clean(decision)?).await
}

pub async fn prune(db: &sqlx::SqlitePool) -> Result<(), sqlx::Error> {
    sqlx::query("DELETE FROM device_requests WHERE expires_at <= ?")
        .bind(now_ms())
        .execute(db)
        .await
        .map(|_| ())
}

fn changed(state: &AppState, user: &str) {
    state.hub.to_user(
        user,
        Event::SnapshotChanged {
            reason: "device_requests".into(),
        },
    );
}

#[cfg(test)]
mod tests {
    use axum::http::Method;
    use serde_json::{Value, json};

    use super::*;
    use crate::admin::tests::{send, setup};
    use crate::util::sha256;

    fn app(state: &AppState) -> Router {
        crate::admin::routes()
            .merge(routes())
            .with_state(state.clone())
    }

    async fn allow(state: &AppState, user: &str, setting: &str) {
        crate::profile::load(state, user).await.unwrap();
        sqlx::query(
            "UPDATE profiles SET document = json_set(document, ?, json('true')) WHERE username = ?",
        )
        .bind(format!("$.settings.{setting}"))
        .bind(user)
        .execute(&state.db)
        .await
        .unwrap();
    }

    async fn notifications(state: &AppState, user: &str) -> i64 {
        sqlx::query_scalar("SELECT COUNT(*) FROM notifications WHERE username = ?")
            .bind(user)
            .fetch_one(&state.db)
            .await
            .unwrap()
    }

    /// A second phone for `user`, signed in with the bearer token `token`;
    /// returns its device ID.
    async fn second_phone(state: &AppState, user: &str, token: &str) -> String {
        sqlx::query("INSERT INTO sessions (username, token_hash, device_name, created_at, last_seen_at) VALUES (?, ?, 'Second phone', 0, 0)")
            .bind(user)
            .bind(sha256(token.as_bytes()).to_vec())
            .execute(&state.db)
            .await
            .unwrap();
        sqlx::query_scalar("SELECT notification_device_id FROM sessions WHERE token_hash = ?")
            .bind(sha256(token.as_bytes()).to_vec())
            .fetch_one(&state.db)
            .await
            .unwrap()
    }

    async fn ask(app: &Router, body: Value) -> StatusCode {
        send(app, Method::POST, "/admin/device", "admin", body)
            .await
            .0
    }

    #[tokio::test]
    async fn only_admins_ask_and_only_known_properties_and_devices() {
        let state = setup().await;
        let app = app(&state);
        let body = |property: &str| json!({"recipient":"alice","property":property});
        let (status, _) = send(&app, Method::POST, "/admin/device", "bob", body("battery")).await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, _) = send(&app, Method::GET, "/admin/device", "bob", Value::Null).await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        assert_eq!(ask(&app, body("secrets")).await, StatusCode::BAD_REQUEST);
        assert_eq!(
            ask(&app, json!({"recipient":"nobody","property":"battery"})).await,
            StatusCode::BAD_REQUEST
        );
        // Bob's phone is not one of Alice's.
        let bobs = second_phone(&state, "bob", "bob-2").await;
        assert_eq!(
            ask(
                &app,
                json!({"recipient":"alice","property":"battery","deviceId":bobs})
            )
            .await,
            StatusCode::BAD_REQUEST
        );
        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        assert_eq!(list["properties"][0]["id"], "location");
        assert_eq!(list["requests"], json!([]));
    }

    #[tokio::test]
    async fn each_property_asks_for_its_own_consent() {
        let state = setup().await;
        let app = app(&state);
        allow(&state, "alice", "deviceSharing").await;
        let before = notifications(&state, "alice").await;
        // Status is shared: silent.
        let status = ask(&app, json!({"recipient":"alice","property":"battery"})).await;
        assert_eq!(status, StatusCode::ACCEPTED);
        assert_eq!(notifications(&state, "alice").await, before);
        // Location is not: Alice is told.
        let status = ask(&app, json!({"recipient":"alice","property":"location"})).await;
        assert_eq!(status, StatusCode::ACCEPTED);
        assert_eq!(notifications(&state, "alice").await, before + 1);
    }

    #[tokio::test]
    async fn a_shared_answer_reaches_the_admin_until_it_expires() {
        let state = setup().await;
        let app = app(&state);
        allow(&state, "alice", "deviceSharing").await;
        for _ in 0..2 {
            let status = ask(&app, json!({"recipient":"alice","property":"battery"})).await;
            assert_eq!(status, StatusCode::ACCEPTED);
        }
        let (_, bob) = send(&app, Method::GET, "/device/requests", "bob", Value::Null).await;
        assert_eq!(bob, json!([]));
        let (_, pending) = send(&app, Method::GET, "/device/requests", "alice", Value::Null).await;
        assert_eq!(pending.as_array().unwrap().len(), 1);
        assert_eq!(pending[0]["property"], "battery");
        let path = format!("/device/requests/{}", pending[0]["id"].as_str().unwrap());

        let too_long =
            json!({"decision":"share","facts":[{"label":"Battery","value":"x".repeat(500)}]});
        let (status, _) = send(&app, Method::POST, &path, "alice", too_long).await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        let empty = json!({"decision":"share","facts":[]});
        let (status, _) = send(&app, Method::POST, &path, "alice", empty).await;
        assert_eq!(status, StatusCode::BAD_REQUEST);

        let answer = json!({"decision":"share","device":" Pixel 9 ","facts":[
            {"label":"Battery","value":"82 %","icon":"mdi:battery-80"},
            {"label":"Charging","value":"No","icon":"javascript:alert(1)"}
        ]});
        let (status, _) = send(&app, Method::POST, &path, "bob", answer.clone()).await;
        assert_eq!(status, StatusCode::NOT_FOUND);
        let (status, _) = send(&app, Method::POST, &path, "alice", answer.clone()).await;
        assert_eq!(status, StatusCode::NO_CONTENT);
        let (status, _) = send(&app, Method::POST, &path, "alice", answer).await;
        assert_eq!(status, StatusCode::NOT_FOUND);

        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        let shared = &list["requests"][0];
        assert_eq!(shared["status"], "shared");
        assert_eq!(shared["label"], "Battery");
        assert_eq!(shared["device"], "Pixel 9");
        assert_eq!(shared["facts"][0]["value"], "82 %");
        assert!(shared["facts"][1]["icon"].is_null());
        assert!(shared["latitude"].is_null());

        sqlx::query("UPDATE device_requests SET expires_at = 0")
            .execute(&state.db)
            .await
            .unwrap();
        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        assert_eq!(list["requests"], json!([]));
    }

    #[tokio::test]
    async fn a_request_for_one_phone_is_only_seen_and_answered_by_it() {
        let state = setup().await;
        let app = app(&state);
        allow(&state, "alice", "locationSharing").await;
        let phone = second_phone(&state, "alice", "alice-2").await;
        let status = ask(
            &app,
            json!({"recipient":"alice","property":"location","deviceId":phone}),
        )
        .await;
        assert_eq!(status, StatusCode::ACCEPTED);
        // The same question for all of Alice's phones is a request of its own.
        let status = ask(&app, json!({"recipient":"alice","property":"location"})).await;
        assert_eq!(status, StatusCode::ACCEPTED);

        let (_, first) = send(&app, Method::GET, "/device/requests", "alice", Value::Null).await;
        assert_eq!(first.as_array().unwrap().len(), 1);
        let (_, second) = send(
            &app,
            Method::GET,
            "/device/requests",
            "alice-2",
            Value::Null,
        )
        .await;
        assert_eq!(second.as_array().unwrap().len(), 2);

        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        let targeted = list["requests"]
            .as_array()
            .unwrap()
            .iter()
            .find(|r| r["deviceId"] == phone)
            .unwrap()
            .clone();
        assert_eq!(targeted["deviceName"], "Second phone");
        let path = format!("/device/requests/{}", targeted["id"].as_str().unwrap());
        let answer = json!({"decision":"share","location":
            {"latitude":12.0,"longitude":34.0,"accuracy":15.4}});
        let (status, _) = send(&app, Method::POST, &path, "alice", answer.clone()).await;
        assert_eq!(status, StatusCode::NOT_FOUND);
        let bad = json!({"decision":"share","location":
            {"latitude":120.0,"longitude":34.0,"accuracy":15.0}});
        let (status, _) = send(&app, Method::POST, &path, "alice-2", bad).await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        let (status, _) = send(&app, Method::POST, &path, "alice-2", answer).await;
        assert_eq!(status, StatusCode::NO_CONTENT);

        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        let answered = list["requests"]
            .as_array()
            .unwrap()
            .iter()
            .find(|r| r["deviceId"] == phone)
            .unwrap()
            .clone();
        assert_eq!(answered["latitude"], 12.0);
        assert_eq!(answered["accuracy"], 15.4);
        assert_eq!(answered["device"], "Second phone");
        assert_eq!(answered["facts"][0]["label"], "Accuracy");
        assert_eq!(answered["facts"][0]["value"], "about 15 m");
    }

    #[tokio::test]
    async fn older_phones_answer_location_through_the_old_api() {
        let state = setup().await;
        let app = app(&state);
        allow(&state, "alice", "locationSharing").await;
        allow(&state, "alice", "deviceSharing").await;
        ask(&app, json!({"recipient":"alice","property":"battery"})).await;
        ask(&app, json!({"recipient":"alice","property":"location"})).await;
        let (_, pending) = send(
            &app,
            Method::GET,
            "/location/requests",
            "alice",
            Value::Null,
        )
        .await;
        assert_eq!(pending.as_array().unwrap().len(), 1);
        let path = format!("/location/requests/{}", pending[0]["id"].as_str().unwrap());
        let share = json!({"decision":"share","latitude":12.0,"longitude":34.0,"accuracy":1500.0});
        let (status, _) = send(&app, Method::POST, &path, "alice", share).await;
        assert_eq!(status, StatusCode::NO_CONTENT);
        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        let location = list["requests"]
            .as_array()
            .unwrap()
            .iter()
            .find(|r| r["property"] == "location")
            .unwrap()
            .clone();
        assert_eq!(location["status"], "shared");
        assert_eq!(location["longitude"], 34.0);
        assert_eq!(location["facts"][0]["value"], "about 1.5 km");
        // The battery request can't be answered through the location API.
        let (_, pending) = send(&app, Method::GET, "/device/requests", "alice", Value::Null).await;
        let battery = format!("/location/requests/{}", pending[0]["id"].as_str().unwrap());
        let share = json!({"decision":"share","latitude":1.0,"longitude":1.0,"accuracy":1.0});
        let (status, _) = send(&app, Method::POST, &battery, "alice", share).await;
        assert_eq!(status, StatusCode::NOT_FOUND);
    }
}
