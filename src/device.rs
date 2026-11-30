//! "Ask a phone": an admin picks a person and what to ask their phone
//! (battery, network, sound, ...); Alles for Android answers with a short list
//! of facts when the person turned on "Answer status requests". Location is
//! one of the choices and goes through the location requests (`admin.rs`).
//! Requests expire after 15 minutes, like location requests.

use axum::extract::{Path, State};
use axum::http::StatusCode;
use axum::routing::{get, post};
use axum::{Json, Router};
use serde::{Deserialize, Serialize};

use crate::admin::{request_location, require_admin};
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
}

#[derive(Deserialize)]
struct DeviceRequest {
    recipient: String,
    property: String,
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
    if asked.id == "location" {
        return request_location(&state, &user.username, &req.recipient).await;
    }
    if !state.config.users.contains_key(&req.recipient) {
        return Err(ApiError::BadRequest("Unknown recipient".into()));
    }
    // Read before the transaction: SQLite would wait on its write lock.
    let automatic = crate::profile::load(&state, &req.recipient)
        .await
        .map(|stored| stored.profile.settings.device_sharing)
        .unwrap_or(false);
    let now = now_ms();
    let mut tx = state.db.begin().await?;
    sqlx::query("DELETE FROM device_requests WHERE expires_at <= ?")
        .bind(now)
        .execute(&mut *tx)
        .await?;
    let id = uuid::Uuid::now_v7().to_string();
    let inserted = sqlx::query(
        "INSERT OR IGNORE INTO device_requests (id, requester, recipient, property, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)",
    )
    .bind(&id)
    .bind(&user.username)
    .bind(&req.recipient)
    .bind(asked.id)
    .bind(now)
    .bind(now + REQUEST_DURATION_MS)
    .execute(&mut *tx)
    .await?
    .rows_affected();
    if inserted == 0 {
        tx.commit().await?;
        return Ok(StatusCode::ACCEPTED);
    }
    if automatic {
        // The phone answers by itself: wake it with a silent push.
        tx.commit().await?;
        changed(&state, &user.username);
        changed(&state, &req.recipient);
        state
            .push
            .send_to_android(&req.recipient, &Payload::sync("device_requests"))
            .await;
        return Ok(StatusCode::ACCEPTED);
    }
    // Not shared: tell the person, who can turn it on in Settings.
    let title = "Status requested".to_owned();
    let body = format!(
        "{} asked for {} in Alles. Turn on Answer status requests in Settings to share it.",
        state.config.users[&user.username].display_name, asked.phrase
    );
    let payload = Payload::notification(
        title.clone(),
        body.clone(),
        Some(id),
        Some("alles://settings".into()),
    );
    crate::push::record(&mut *tx, &req.recipient, &payload).await?;
    tx.commit().await?;
    changed(&state, &user.username);
    changed(&state, &req.recipient);
    state.hub.to_user(
        &req.recipient,
        Event::Notification {
            title,
            body,
            url: payload.url.clone(),
            actions: Vec::new(),
            options: None,
        },
    );
    state.push.send_to_android(&req.recipient, &payload).await;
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

async fn inbox(State(state): State<AppState>, user: CurrentUser) -> ApiResult<Json<Vec<Pending>>> {
    Ok(Json(
        sqlx::query_as(
            "SELECT id, requester, property, expires_at FROM device_requests
             WHERE recipient = ? AND status = 'pending' AND expires_at > ? ORDER BY created_at",
        )
        .bind(&user.username)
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

#[derive(sqlx::FromRow)]
struct SentRow {
    id: String,
    recipient: String,
    property: String,
    created_at: i64,
    expires_at: i64,
    status: String,
    device: Option<String>,
    facts: Option<String>,
    answered_at: Option<i64>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Sent {
    id: String,
    recipient: String,
    property: String,
    label: String,
    icon: String,
    created_at: i64,
    expires_at: i64,
    status: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    device: Option<String>,
    facts: Vec<Fact>,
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
        "SELECT id, recipient, property, created_at, expires_at, status, device, facts, answered_at
         FROM device_requests WHERE requester = ? AND expires_at > ? ORDER BY created_at DESC",
    )
    .bind(&user.username)
    .bind(now)
    .fetch_all(&state.db)
    .await?;
    let requests = rows
        .into_iter()
        .map(|row| {
            let asked = property(&row.property);
            Sent {
                label: asked.map_or(row.property.clone(), |p| p.label.to_owned()),
                icon: asked.map_or("mdi:cellphone", |p| p.icon).to_owned(),
                id: row.id,
                recipient: row.recipient,
                property: row.property,
                created_at: row.created_at,
                expires_at: row.expires_at,
                status: row.status,
                device: row.device,
                facts: row
                    .facts
                    .and_then(|facts| serde_json::from_str(&facts).ok())
                    .unwrap_or_default(),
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
        facts: Vec<Fact>,
    },
}

/// Checks an answer's size and shape; trims the text.
fn clean(device: Option<String>, facts: Vec<Fact>) -> ApiResult<(Option<String>, Vec<Fact>)> {
    if facts.is_empty() || facts.len() > MAX_FACTS {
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
    let mut cleaned = Vec::with_capacity(facts.len());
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
    Ok((device, cleaned))
}

async fn answer(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
    Json(decision): Json<Decision>,
) -> ApiResult<StatusCode> {
    let (status, device, facts) = match decision {
        Decision::Decline => ("declined", None, None),
        Decision::Share { device, facts } => {
            let (device, facts) = clean(device, facts)?;
            let facts = serde_json::to_string(&facts)
                .map_err(|_| ApiError::BadRequest("Invalid facts".into()))?;
            ("shared", device, Some(facts))
        }
    };
    let now = now_ms();
    let requester: Option<String> = sqlx::query_scalar(
        "UPDATE device_requests SET status = ?, device = ?, facts = ?, answered_at = ?
         WHERE id = ? AND recipient = ? AND expires_at > ? AND status = 'pending' RETURNING requester",
    )
    .bind(status)
    .bind(device)
    .bind(facts)
    .bind(now)
    .bind(id)
    .bind(&user.username)
    .bind(now)
    .fetch_optional(&state.db)
    .await?;
    let requester = requester.ok_or(ApiError::NotFound)?;
    changed(&state, &requester);
    changed(&state, &user.username);
    Ok(StatusCode::NO_CONTENT)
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

    fn app(state: &AppState) -> Router {
        crate::admin::routes()
            .merge(routes())
            .with_state(state.clone())
    }

    async fn share_status(state: &AppState, user: &str) {
        crate::profile::load(state, user).await.unwrap();
        sqlx::query(
            "UPDATE profiles SET document = json_set(document, '$.settings.deviceSharing', json('true')) WHERE username = ?",
        )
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

    #[tokio::test]
    async fn only_admins_ask_and_only_known_properties() {
        let state = setup().await;
        let app = app(&state);
        let ask = |property: &str| json!({"recipient":"alice","property":property});
        let (status, _) = send(&app, Method::POST, "/admin/device", "bob", ask("battery")).await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, _) = send(&app, Method::GET, "/admin/device", "bob", Value::Null).await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, _) = send(&app, Method::POST, "/admin/device", "admin", ask("secrets")).await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        let (status, _) = send(
            &app,
            Method::POST,
            "/admin/device",
            "admin",
            json!({"recipient":"nobody","property":"battery"}),
        )
        .await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        assert_eq!(list["properties"][0]["id"], "location");
        assert_eq!(list["requests"], json!([]));
    }

    #[tokio::test]
    async fn without_sharing_the_person_is_told_and_the_phone_stays_quiet() {
        let state = setup().await;
        let app = app(&state);
        let before = notifications(&state, "alice").await;
        let (status, _) = send(
            &app,
            Method::POST,
            "/admin/device",
            "admin",
            json!({"recipient":"alice","property":"battery"}),
        )
        .await;
        assert_eq!(status, StatusCode::ACCEPTED);
        assert_eq!(notifications(&state, "alice").await, before + 1);
    }

    #[tokio::test]
    async fn a_shared_answer_reaches_the_admin_until_it_expires() {
        let state = setup().await;
        let app = app(&state);
        share_status(&state, "alice").await;
        let before = notifications(&state, "alice").await;
        for _ in 0..2 {
            let (status, _) = send(
                &app,
                Method::POST,
                "/admin/device",
                "admin",
                json!({"recipient":"alice","property":"battery"}),
            )
            .await;
            assert_eq!(status, StatusCode::ACCEPTED);
        }
        // Silent: no notification, and one pending request however often asked.
        assert_eq!(notifications(&state, "alice").await, before);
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

        sqlx::query("UPDATE device_requests SET expires_at = 0")
            .execute(&state.db)
            .await
            .unwrap();
        let (_, list) = send(&app, Method::GET, "/admin/device", "admin", Value::Null).await;
        assert_eq!(list["requests"], json!([]));
    }

    #[tokio::test]
    async fn location_goes_through_location_requests() {
        let state = setup().await;
        let app = app(&state);
        let (status, _) = send(
            &app,
            Method::POST,
            "/admin/device",
            "admin",
            json!({"recipient":"alice","property":"location"}),
        )
        .await;
        assert_eq!(status, StatusCode::ACCEPTED);
        let (_, location) = send(
            &app,
            Method::GET,
            "/location/requests",
            "alice",
            Value::Null,
        )
        .await;
        assert_eq!(location.as_array().unwrap().len(), 1);
        let (_, device) = send(&app, Method::GET, "/device/requests", "alice", Value::Null).await;
        assert_eq!(device, json!([]));
    }
}
