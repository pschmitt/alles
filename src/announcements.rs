//! Announcements: an admin puts a message on people's Home, for everyone, one
//! user or one of a user's devices, as info, a warning or critical. The admin
//! clears it; each user can dismiss it for themselves. Optionally it is also
//! sent as a notification. Apps get the active ones in the snapshot.

use axum::extract::{Path, State};
use axum::http::StatusCode;
use axum::routing::{delete, get, post};
use axum::{Json, Router};
use serde::{Deserialize, Serialize};

use crate::admin::require_admin;
use crate::auth::CurrentUser;
use crate::error::{ApiError, ApiResult};
use crate::events::Event;
use crate::state::AppState;
use crate::util::now_ms;

const MAX_TITLE: usize = 120;
const MAX_MESSAGE: usize = 2000;

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/admin/announcements", get(list).post(create))
        .route("/admin/announcements/{id}", delete(clear))
        .route("/announcements/{id}/dismiss", post(dismiss))
}

#[derive(Serialize, Deserialize, Clone, Copy, Debug, PartialEq, Eq, sqlx::Type)]
#[serde(rename_all = "lowercase")]
#[sqlx(rename_all = "lowercase", type_name = "TEXT")]
pub enum Level {
    Info,
    Warning,
    Critical,
}

/// An announcement as Home shows it.
#[derive(Serialize, Debug, Clone, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct Announcement {
    pub id: String,
    pub level: Level,
    pub title: String,
    pub message: String,
    pub author: String,
    /// The author's display name.
    #[sqlx(skip)]
    pub author_name: String,
    pub created_at: i64,
}

/// The active announcements for `username` on the device `device_id`: for
/// everyone, for them, or for this device; not dismissed. Most urgent first,
/// then newest.
pub async fn for_device(
    state: &AppState,
    username: &str,
    device_id: &str,
) -> ApiResult<Vec<Announcement>> {
    let mut found: Vec<Announcement> = sqlx::query_as(
        "SELECT a.id, a.level, a.title, a.message, a.author, a.created_at FROM announcements a
         WHERE (a.recipient IS NULL OR a.recipient = ?)
           AND (a.device_id IS NULL OR a.device_id = ?)
           AND NOT EXISTS (SELECT 1 FROM announcement_dismissals d
                           WHERE d.announcement_id = a.id AND d.username = ?)
         ORDER BY CASE a.level WHEN 'critical' THEN 0 WHEN 'warning' THEN 1 ELSE 2 END,
                  a.created_at DESC",
    )
    .bind(username)
    .bind(device_id)
    .bind(username)
    .fetch_all(&state.db)
    .await?;
    for item in &mut found {
        item.author_name = state
            .config
            .users
            .get(&item.author)
            .map_or_else(|| item.author.clone(), |user| user.display_name.clone());
    }
    Ok(found)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct NewAnnouncement {
    /// A username; everyone when left out.
    #[serde(default)]
    recipient: Option<String>,
    /// One of the recipient's devices (as in `/admin/notify/devices`).
    #[serde(default)]
    device_id: Option<String>,
    level: Level,
    #[serde(default)]
    title: String,
    message: String,
    /// Also send it as a notification. Off unless asked.
    #[serde(default)]
    notify: bool,
}

async fn create(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<NewAnnouncement>,
) -> ApiResult<(StatusCode, Json<Announcement>)> {
    require_admin(&state, &user)?;
    let title = req.title.trim().to_owned();
    let message = req.message.trim().to_owned();
    if message.is_empty()
        || message.chars().count() > MAX_MESSAGE
        || title.chars().count() > MAX_TITLE
    {
        return Err(ApiError::BadRequest(
            "Message 1-2000 characters, title up to 120.".into(),
        ));
    }
    let recipient = req.recipient.filter(|r| !r.is_empty());
    if let Some(recipient) = &recipient
        && !state.config.users.contains_key(recipient)
    {
        return Err(ApiError::BadRequest("Unknown recipient".into()));
    }
    let device_id = req.device_id.filter(|d| !d.is_empty());
    if let Some(device_id) = &device_id {
        // One of the recipient's own devices.
        let Some(recipient) = &recipient else {
            return Err(ApiError::BadRequest("Pick a person for a device".into()));
        };
        let known: Option<i64> = sqlx::query_scalar(
            "SELECT id FROM sessions WHERE notification_device_id = ? AND username = ?
             AND impersonator_session_id IS NULL",
        )
        .bind(device_id)
        .bind(recipient)
        .fetch_optional(&state.db)
        .await?;
        if known.is_none() {
            return Err(ApiError::BadRequest("Unknown device".into()));
        }
    }
    let announcement = Announcement {
        id: uuid::Uuid::now_v7().to_string(),
        level: req.level,
        title,
        message,
        author: user.username.clone(),
        author_name: state.config.users[&user.username].display_name.clone(),
        created_at: now_ms(),
    };
    sqlx::query(
        "INSERT INTO announcements (id, author, recipient, device_id, level, title, message, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(&announcement.id)
    .bind(&announcement.author)
    .bind(&recipient)
    .bind(&device_id)
    .bind(announcement.level)
    .bind(&announcement.title)
    .bind(&announcement.message)
    .bind(announcement.created_at)
    .execute(&state.db)
    .await?;
    changed(&state, recipient.as_deref());
    if req.notify {
        let title = if announcement.title.is_empty() {
            match announcement.level {
                Level::Info => "Announcement",
                Level::Warning => "Warning",
                Level::Critical => "Critical announcement",
            }
            .to_owned()
        } else {
            announcement.title.clone()
        };
        crate::api::deliver_notification(
            &state,
            crate::api::NotifyRequest::simple(
                recipient.clone().into_iter().collect(),
                device_id.clone(),
                title,
                announcement.message.clone(),
                Some("alles://home".into()),
                Some(format!("announcement-{}", announcement.id)),
            ),
        )
        .await?;
    }
    Ok((StatusCode::CREATED, Json(announcement)))
}

#[derive(Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
struct Listed {
    id: String,
    level: Level,
    title: String,
    message: String,
    author: String,
    created_at: i64,
    recipient: Option<String>,
    device_id: Option<String>,
    /// The targeted device's name.
    device_name: Option<String>,
    /// Who dismissed it so far.
    #[sqlx(skip)]
    dismissed_by: Vec<String>,
}

async fn list(State(state): State<AppState>, user: CurrentUser) -> ApiResult<Json<Vec<Listed>>> {
    require_admin(&state, &user)?;
    let mut rows: Vec<Listed> = sqlx::query_as(
        "SELECT a.id, a.level, a.title, a.message, a.author, a.created_at, a.recipient,
                a.device_id, s.device_name
         FROM announcements a LEFT JOIN sessions s ON s.notification_device_id = a.device_id
         ORDER BY a.created_at DESC",
    )
    .fetch_all(&state.db)
    .await?;
    let dismissals: Vec<(String, String)> =
        sqlx::query_as("SELECT announcement_id, username FROM announcement_dismissals")
            .fetch_all(&state.db)
            .await?;
    for row in &mut rows {
        row.dismissed_by = dismissals
            .iter()
            .filter(|(id, _)| *id == row.id)
            .map(|(_, user)| user.clone())
            .collect();
    }
    Ok(Json(rows))
}

async fn clear(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
) -> ApiResult<StatusCode> {
    require_admin(&state, &user)?;
    let recipient: Option<Option<String>> =
        sqlx::query_scalar("DELETE FROM announcements WHERE id = ? RETURNING recipient")
            .bind(&id)
            .fetch_optional(&state.db)
            .await?;
    let recipient = recipient.ok_or(ApiError::NotFound)?;
    changed(&state, recipient.as_deref());
    Ok(StatusCode::NO_CONTENT)
}

/// The user hides an announcement for themselves (on all their devices).
async fn dismiss(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
) -> ApiResult<StatusCode> {
    let visible: Option<String> = sqlx::query_scalar(
        "SELECT id FROM announcements WHERE id = ? AND (recipient IS NULL OR recipient = ?)",
    )
    .bind(&id)
    .bind(&user.username)
    .fetch_optional(&state.db)
    .await?;
    if visible.is_none() {
        return Err(ApiError::NotFound);
    }
    sqlx::query(
        "INSERT OR IGNORE INTO announcement_dismissals (announcement_id, username, dismissed_at)
         VALUES (?, ?, ?)",
    )
    .bind(&id)
    .bind(&user.username)
    .bind(now_ms())
    .execute(&state.db)
    .await?;
    changed(&state, Some(&user.username));
    Ok(StatusCode::NO_CONTENT)
}

/// Tells the affected users' apps to refresh (everyone for `None`).
fn changed(state: &AppState, recipient: Option<&str>) {
    let event = || Event::SnapshotChanged {
        reason: "announcements".into(),
    };
    match recipient {
        Some(user) => state.hub.to_user(user, event()),
        None => {
            for user in state.config.users.keys() {
                state.hub.to_user(user, event());
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use axum::http::Method;
    use serde_json::{Value, json};

    use super::*;
    use crate::admin::tests::{send, setup};

    fn app(state: &AppState) -> Router {
        routes().with_state(state.clone())
    }

    async fn active(state: &AppState, user: &str) -> Vec<Announcement> {
        let device: String = sqlx::query_scalar(
            "SELECT notification_device_id FROM sessions WHERE username = ? LIMIT 1",
        )
        .bind(user)
        .fetch_one(&state.db)
        .await
        .unwrap();
        for_device(state, user, &device).await.unwrap()
    }

    async fn notifications(state: &AppState, user: &str) -> i64 {
        sqlx::query_scalar("SELECT COUNT(*) FROM notifications WHERE username = ?")
            .bind(user)
            .fetch_one(&state.db)
            .await
            .unwrap()
    }

    #[tokio::test]
    async fn only_admins_announce_and_bad_ones_are_refused() {
        let state = setup().await;
        let app = app(&state);
        let body = json!({"level":"info","message":"Hi"});
        let (status, _) = send(&app, Method::POST, "/admin/announcements", "bob", body).await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        for bad in [
            json!({"level":"info","message":"  "}),
            json!({"level":"loud","message":"Hi"}),
            json!({"level":"info","message":"Hi","recipient":"nobody"}),
            json!({"level":"info","message":"Hi","deviceId":"abc"}),
        ] {
            let (status, _) = send(&app, Method::POST, "/admin/announcements", "admin", bad).await;
            assert!(status.is_client_error(), "{status}");
        }
    }

    #[tokio::test]
    async fn announcements_reach_their_targets_until_cleared_or_dismissed() {
        let state = setup().await;
        let app = app(&state);
        let before = notifications(&state, "alice").await;
        let (status, everyone) = send(
            &app,
            Method::POST,
            "/admin/announcements",
            "admin",
            json!({"level":"info","message":"Pizza tonight"}),
        )
        .await;
        assert_eq!(status, StatusCode::CREATED);
        let (_, alice_only) = send(
            &app,
            Method::POST,
            "/admin/announcements",
            "admin",
            json!({"level":"critical","title":"Door","message":"Front door is open","recipient":"alice"}),
        )
        .await;
        // Not asked to notify: no notification.
        assert_eq!(notifications(&state, "alice").await, before);

        let alice = active(&state, "alice").await;
        assert_eq!(alice.len(), 2);
        // Most urgent first.
        assert_eq!(alice[0].level, Level::Critical);
        assert_eq!(active(&state, "bob").await.len(), 1);

        // Bob can't dismiss Alice's; Alice dismisses hers for herself only.
        let path = format!(
            "/announcements/{}/dismiss",
            alice_only["id"].as_str().unwrap()
        );
        let (status, _) = send(&app, Method::POST, &path, "bob", Value::Null).await;
        assert_eq!(status, StatusCode::NOT_FOUND);
        let shared = format!(
            "/announcements/{}/dismiss",
            everyone["id"].as_str().unwrap()
        );
        let (status, _) = send(&app, Method::POST, &shared, "alice", Value::Null).await;
        assert_eq!(status, StatusCode::NO_CONTENT);
        assert_eq!(active(&state, "alice").await.len(), 1);
        assert_eq!(active(&state, "bob").await.len(), 1);

        let (_, listed) = send(
            &app,
            Method::GET,
            "/admin/announcements",
            "admin",
            Value::Null,
        )
        .await;
        let shared_row = listed
            .as_array()
            .unwrap()
            .iter()
            .find(|row| row["id"] == everyone["id"])
            .unwrap()
            .clone();
        assert_eq!(shared_row["dismissedBy"], json!(["alice"]));

        // The admin clears it for everyone.
        let clear = format!("/admin/announcements/{}", everyone["id"].as_str().unwrap());
        let (status, _) = send(&app, Method::DELETE, &clear, "bob", Value::Null).await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, _) = send(&app, Method::DELETE, &clear, "admin", Value::Null).await;
        assert_eq!(status, StatusCode::NO_CONTENT);
        assert_eq!(active(&state, "bob").await.len(), 0);
    }

    #[tokio::test]
    async fn a_device_announcement_shows_on_that_device_and_can_notify() {
        let state = setup().await;
        let app = app(&state);
        let device: String = sqlx::query_scalar(
            "SELECT notification_device_id FROM sessions WHERE username = 'alice'",
        )
        .fetch_one(&state.db)
        .await
        .unwrap();
        let before = notifications(&state, "alice").await;
        let (status, _) = send(
            &app,
            Method::POST,
            "/admin/announcements",
            "admin",
            json!({"level":"warning","message":"Charge me","recipient":"alice","deviceId":device,"notify":true}),
        )
        .await;
        assert_eq!(status, StatusCode::CREATED);
        assert_eq!(notifications(&state, "alice").await, before + 1);
        assert_eq!(for_device(&state, "alice", &device).await.unwrap().len(), 1);
        assert!(
            for_device(&state, "alice", "other-device")
                .await
                .unwrap()
                .is_empty()
        );
    }
}
