//! User-targeted notifications and explicit, expiring location requests.

use std::time::Duration;

use axum::extract::{Path, State};
use axum::http::StatusCode;
use axum::routing::{get, post};
use axum::{Json, Router};
use serde::{Deserialize, Serialize};

use crate::api::{NotifyRequest, deliver_notification};
use crate::auth::CurrentUser;
use crate::error::{ApiError, ApiResult};
use crate::events::Event;
use crate::push::Payload;
use crate::state::AppState;
use crate::util::now_ms;

const REQUEST_DURATION_MS: i64 = 15 * 60 * 1000;

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/admin/users", get(users))
        .route("/admin/notify", post(notify))
        .route("/admin/notify/devices", get(notification_devices))
        .route("/admin/location", get(sent).post(request))
        .route("/location/requests", get(inbox))
        .route("/location/requests/{id}", post(answer))
}

pub(crate) fn require_admin(state: &AppState, user: &CurrentUser) -> ApiResult<()> {
    if state
        .config
        .users
        .get(&user.username)
        .is_some_and(|u| u.admin)
    {
        Ok(())
    } else {
        Err(ApiError::Forbidden)
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Recipient {
    username: String,
    display_name: String,
    admin: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    avatar: Option<String>,
}

async fn users(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Json<Vec<Recipient>>> {
    require_admin(&state, &user)?;
    let mut recipients = Vec::new();
    for (username, user) in &state.config.users {
        recipients.push(Recipient {
            username: username.clone(),
            display_name: user.display_name.clone(),
            admin: user.admin,
            avatar: crate::avatar::url_for(&state, username).await?,
        });
    }
    Ok(Json(recipients))
}

async fn notification_devices(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Json<Vec<crate::push::NotificationDevice>>> {
    require_admin(&state, &user)?;
    Ok(Json(crate::push::registered_devices(&state).await?))
}

async fn notify(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<NotifyRequest>,
) -> ApiResult<StatusCode> {
    require_admin(&state, &user)?;
    if req.users.is_empty() && req.device_ids.as_ref().is_none_or(Vec::is_empty) {
        return Err(ApiError::BadRequest("Select at least one recipient".into()));
    }
    deliver_notification(&state, req).await
}

#[derive(Deserialize)]
struct LocationRequest {
    recipient: String,
}

async fn request(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<LocationRequest>,
) -> ApiResult<StatusCode> {
    require_admin(&state, &user)?;
    request_location(&state, &user.username, &req.recipient).await
}

/// Asks `recipient`'s phone for its location on behalf of `requester` (an
/// admin; the caller checks). Also reached from "Ask a phone" (`device.rs`).
pub(crate) async fn request_location(
    state: &AppState,
    requester: &str,
    recipient: &str,
) -> ApiResult<StatusCode> {
    let req = LocationRequest {
        recipient: recipient.to_owned(),
    };
    if !state.config.users.contains_key(&req.recipient) {
        return Err(ApiError::BadRequest("Unknown recipient".into()));
    }
    // With automatic sharing on, the phone answers by itself: wake it with a
    // silent push, no notification. Otherwise ask the person to answer. (Read
    // before the transaction: SQLite would wait on its write lock.)
    let automatic = crate::profile::load(state, &req.recipient)
        .await
        .map(|stored| stored.profile.settings.location_sharing)
        .unwrap_or(false);
    let now = now_ms();
    let mut tx = state.db.begin().await?;
    sqlx::query("DELETE FROM location_requests WHERE expires_at <= ?")
        .bind(now)
        .execute(&mut *tx)
        .await?;
    let id = uuid::Uuid::now_v7().to_string();
    let inserted = sqlx::query("INSERT OR IGNORE INTO location_requests (id, requester, recipient, created_at, expires_at) VALUES (?, ?, ?, ?, ?)")
        .bind(&id).bind(requester).bind(&req.recipient).bind(now).bind(now + REQUEST_DURATION_MS)
        .execute(&mut *tx).await?.rows_affected();
    if inserted == 0 {
        tx.commit().await?;
        return Ok(StatusCode::ACCEPTED);
    }
    if automatic {
        tx.commit().await?;
        changed(state, &req.recipient);
        state
            .push
            .send_to_android(&req.recipient, &Payload::sync("location_requests"))
            .await;
        return Ok(StatusCode::ACCEPTED);
    }
    let title = "Location requested".to_owned();
    let body = format!(
        "{} requested your location from Alles for Android.",
        state.config.users[requester].display_name
    );
    let payload = Payload::notification(
        title.clone(),
        body.clone(),
        Some(id),
        Some("alles://location".into()),
    );
    crate::push::record(&mut *tx, &req.recipient, &payload).await?;
    tx.commit().await?;
    changed(state, &req.recipient);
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

#[derive(Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
struct PendingLocation {
    id: String,
    requester: String,
    expires_at: i64,
}

async fn inbox(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Json<Vec<PendingLocation>>> {
    Ok(Json(sqlx::query_as("SELECT id, requester, expires_at FROM location_requests WHERE recipient = ? AND status = 'pending' AND expires_at > ? ORDER BY created_at DESC")
        .bind(&user.username).bind(now_ms()).fetch_all(&state.db).await?))
}

#[derive(Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
struct SentLocation {
    id: String,
    recipient: String,
    expires_at: i64,
    status: String,
    latitude: Option<f64>,
    longitude: Option<f64>,
    accuracy: Option<f64>,
}

async fn sent(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Json<Vec<SentLocation>>> {
    require_admin(&state, &user)?;
    let now = now_ms();
    sqlx::query("DELETE FROM location_requests WHERE expires_at <= ?")
        .bind(now)
        .execute(&state.db)
        .await?;
    Ok(Json(sqlx::query_as("SELECT id, recipient, expires_at, status, latitude, longitude, accuracy FROM location_requests WHERE requester = ? AND expires_at > ? ORDER BY created_at DESC")
        .bind(&user.username).bind(now).fetch_all(&state.db).await?))
}

#[derive(Deserialize)]
#[serde(tag = "decision", rename_all = "snake_case")]
enum Decision {
    Decline,
    Share {
        latitude: f64,
        longitude: f64,
        accuracy: f64,
    },
}

async fn answer(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
    Json(decision): Json<Decision>,
) -> ApiResult<StatusCode> {
    let (status, latitude, longitude, accuracy) = match decision {
        Decision::Decline => ("declined", None, None, None),
        Decision::Share {
            latitude,
            longitude,
            accuracy,
        } if (-90.0..=90.0).contains(&latitude)
            && (-180.0..=180.0).contains(&longitude)
            && accuracy.is_finite()
            && accuracy >= 0.0 =>
        {
            ("shared", Some(latitude), Some(longitude), Some(accuracy))
        }
        Decision::Share { .. } => return Err(ApiError::BadRequest("Invalid location".into())),
    };
    let requester: Option<String> = sqlx::query_scalar(
        "UPDATE location_requests SET status = ?, latitude = ?, longitude = ?, accuracy = ?
         WHERE id = ? AND recipient = ? AND expires_at > ? AND status = 'pending' RETURNING requester",
    )
        .bind(status).bind(latitude).bind(longitude).bind(accuracy).bind(id).bind(&user.username).bind(now_ms())
        .fetch_optional(&state.db).await?;
    let requester = requester.ok_or(ApiError::NotFound)?;
    changed(&state, &requester);
    changed(&state, &user.username);
    Ok(StatusCode::NO_CONTENT)
}

pub async fn prune_expired(db: sqlx::SqlitePool) {
    let mut interval = tokio::time::interval(Duration::from_secs(60));
    loop {
        interval.tick().await;
        if let Err(error) = sqlx::query("DELETE FROM location_requests WHERE expires_at <= ?")
            .bind(now_ms())
            .execute(&db)
            .await
        {
            tracing::warn!(%error, "pruning expired location requests failed");
        }
        if let Err(error) = crate::device::prune(&db).await {
            tracing::warn!(%error, "pruning expired device requests failed");
        }
    }
}

fn changed(state: &AppState, user: &str) {
    state.hub.to_user(
        user,
        Event::SnapshotChanged {
            reason: "location_requests".into(),
        },
    );
}

#[cfg(test)]
pub(crate) mod tests {
    use std::sync::Arc;

    use axum::body::{Body, to_bytes};
    use axum::http::{Method, Request};
    use serde_json::{Value, json};
    use tower::ServiceExt;

    use super::*;
    use crate::auth::oidc::Provider;
    use crate::config::Config;
    use crate::push::Pusher;
    use crate::util::sha256;

    pub(crate) async fn setup() -> AppState {
        let config: Config = toml::from_str(
            r#"
            public_url = "https://alles.example.org"
            [oidc]
            issuer = "https://auth.example.org"
            client_id = "alles"
            client_secret_file = "/unused"
            [users.admin]
            display_name = "Administrator"
            admin = true
            [users.alice]
            display_name = "Alice"
            [users.bob]
            display_name = "Bob"
            "#,
        )
        .unwrap();
        let db = crate::db::memory().await;
        for user in config.users.keys() {
            sqlx::query("INSERT INTO users (username, subject, created_at, last_login_at) VALUES (?, ?, 0, 0)")
                .bind(user).bind(user).execute(&db).await.unwrap();
            sqlx::query("INSERT INTO sessions (username, token_hash, device_name, created_at, last_seen_at) VALUES (?, ?, 'test', 0, 0)")
                .bind(user).bind(sha256(user.as_bytes()).to_vec()).execute(&db).await.unwrap();
        }
        AppState {
            oidc: Arc::new(
                Provider::new(&config.oidc, "dummy".into(), config.callback_url()).unwrap(),
            ),
            push: Arc::new(Pusher::new(&config.push, db.clone()).unwrap()),
            config: Arc::new(config),
            db,
            timezone: jiff::tz::TimeZone::UTC,
            hub: Default::default(),
            handoffs: Default::default(),
            home_assistants: Default::default(),
            home_assistant_tokens: Default::default(),
            hermeses: Default::default(),
            todoists: Default::default(),
            medias: Default::default(),
            stash: None,
            service_token: None,
        }
    }

    pub(crate) async fn send(
        app: &Router,
        method: Method,
        path: &str,
        user: &str,
        payload: Value,
    ) -> (StatusCode, Value) {
        let reply = app
            .clone()
            .oneshot(
                Request::builder()
                    .method(method)
                    .uri(path)
                    .header("authorization", format!("Bearer {user}"))
                    .header("content-type", "application/json")
                    .body(Body::from(payload.to_string()))
                    .unwrap(),
            )
            .await
            .unwrap();
        let status = reply.status();
        let body = to_bytes(reply.into_body(), 64 * 1024).await.unwrap();
        (status, serde_json::from_slice(&body).unwrap_or(Value::Null))
    }

    #[tokio::test]
    async fn stash_is_private_and_media_tickets_are_revocable() {
        let mut state = setup().await;
        let config = Arc::make_mut(&mut state.config);
        config
            .users
            .insert("pschmitt".into(), config.users["admin"].clone());
        sqlx::query("INSERT INTO users (username, subject, created_at, last_login_at) VALUES ('pschmitt', 'pschmitt', 0, 0)")
            .execute(&state.db)
            .await
            .unwrap();
        sqlx::query("INSERT INTO sessions (username, token_hash, device_name, created_at, last_seen_at) VALUES ('pschmitt', ?, 'test', 0, 0)")
            .bind(sha256(b"pschmitt").to_vec()).execute(&state.db).await.unwrap();

        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let upstream = Router::new()
            .route("/graphql", post(|| async {
                Json(json!({"data":{"findScenes":{"count":1,"scenes":[
                    {"id":"42","title":null,"files":[{"basename":"Sample clip [012345abcdef].mp4","duration":90}]}
                ]}}}))
            }))
            .route("/scene/42/screenshot", get(|| async {
                ([(axum::http::header::CONTENT_TYPE, "image/jpeg")], "mock JPEG")
            }))
            .route("/scene/42/preview", get(|headers: axum::http::HeaderMap| async move {
                assert_eq!(headers["range"], "bytes=0-3");
                (StatusCode::PARTIAL_CONTENT, [("content-type", "video/mp4"), ("content-range", "bytes 0-3/20")], "clip")
            }))
            .route("/scene/42/stream.m3u8", get(|| async {
                "#EXTM3U\n#EXTINF:5,\n/scene/42/stream.m3u8/0.ts?example=fixture\n#EXT-X-ENDLIST\n"
            }));
        let server = tokio::spawn(async move { axum::serve(listener, upstream).await.unwrap() });

        let key_file = tempfile::NamedTempFile::new().unwrap();
        std::fs::write(key_file.path(), "test-key").unwrap();
        state.stash = Some(Arc::new(
            crate::stash::Stash::new(&crate::config::StashConfig {
                url: format!("http://{addr}").parse().unwrap(),
                api_key_file: key_file.path().to_owned(),
            })
            .unwrap(),
        ));
        let app = crate::api::router(state.clone());
        for user in ["admin", "bob"] {
            assert_eq!(
                send(&app, Method::GET, "/api/v1/stash/scenes", user, Value::Null)
                    .await
                    .0,
                StatusCode::NOT_FOUND
            );
            assert_eq!(
                send(
                    &app,
                    Method::POST,
                    "/api/v1/stash/scenes/42/play",
                    user,
                    Value::Null
                )
                .await
                .0,
                StatusCode::NOT_FOUND
            );
        }
        let (status, data) = send(
            &app,
            Method::GET,
            "/api/v1/stash/scenes?q=sample",
            "pschmitt",
            Value::Null,
        )
        .await;
        assert_eq!(status, StatusCode::OK);
        assert_eq!(data["scenes"][0]["title"], "Sample clip");
        let thumbnail = data["scenes"][0]["thumbnail"].as_str().unwrap();
        let thumb_request = |path: &str| Request::get(path).body(Body::empty()).unwrap();
        let thumb = app.clone().oneshot(thumb_request(thumbnail)).await.unwrap();
        assert_eq!(thumb.status(), StatusCode::OK);
        assert_eq!(thumb.headers()["content-type"], "image/jpeg");
        assert_eq!(thumb.headers()["cache-control"], "private, no-store");
        let wrong = app
            .clone()
            .oneshot(thumb_request(&thumbnail.replace("/42", "/43")))
            .await
            .unwrap();
        assert_eq!(wrong.status(), StatusCode::NOT_FOUND);
        let preview = thumbnail.replace("/thumb/", "/preview/");
        let request = Request::get(&preview)
            .header("range", "bytes=0-3")
            .body(Body::empty())
            .unwrap();
        let clip = app.clone().oneshot(request).await.unwrap();
        assert_eq!(clip.status(), StatusCode::PARTIAL_CONTENT);
        assert_eq!(clip.headers()["cache-control"], "private, no-store");
        assert_eq!(clip.headers()["content-range"], "bytes 0-3/20");
        let wrong = app
            .clone()
            .oneshot(thumb_request(&preview.replace("/42", "/43")))
            .await
            .unwrap();
        assert_eq!(wrong.status(), StatusCode::NOT_FOUND);

        let (status, data) = send(
            &app,
            Method::POST,
            "/api/v1/stash/scenes/42/play",
            "pschmitt",
            Value::Null,
        )
        .await;
        assert_eq!(status, StatusCode::OK);
        let path = data["url"].as_str().unwrap();
        let stream_request = || Request::get(path).body(Body::empty()).unwrap();
        let response = app.clone().oneshot(stream_request()).await.unwrap();
        assert_eq!(response.status(), StatusCode::OK);
        assert_eq!(response.headers()["cache-control"], "private, no-store");
        let body = to_bytes(response.into_body(), 8192).await.unwrap();
        let body = std::str::from_utf8(&body).unwrap();
        assert!(body.contains("video.m3u8/0.ts"));
        assert!(!body.contains("?example"));

        sqlx::query("UPDATE sessions SET token_hash = ? WHERE username = 'pschmitt'")
            .bind(sha256(b"new-session").to_vec())
            .execute(&state.db)
            .await
            .unwrap();
        let response = app.oneshot(stream_request()).await.unwrap();
        assert_eq!(response.status(), StatusCode::NOT_FOUND);
        server.abort();
    }

    #[tokio::test]
    async fn impersonation_is_separate_and_revocable() {
        let state = setup().await;
        sqlx::query("DELETE FROM users WHERE username = 'alice'")
            .execute(&state.db)
            .await
            .unwrap();
        let app = crate::api::router(state.clone());
        let path = "/api/v1/auth/impersonate";
        let target = json!({"username":"alice"});
        assert_eq!(
            send(&app, Method::POST, path, "bob", target.clone())
                .await
                .0,
            StatusCode::FORBIDDEN
        );
        assert_eq!(
            send(
                &app,
                Method::POST,
                path,
                "admin",
                json!({"username":"admin"})
            )
            .await
            .0,
            StatusCode::BAD_REQUEST
        );
        let (status, child) = send(&app, Method::POST, path, "admin", target.clone()).await;
        assert_eq!(status, StatusCode::OK);
        let token = child["token"].as_str().unwrap();
        let (_, me) = send(&app, Method::GET, "/api/v1/me", token, Value::Null).await;
        assert_eq!(me["username"], "alice");
        assert_eq!(me["admin"], false);
        let mut identity = crate::auth::oidc::Identity {
            subject: "real-provider-subject".into(),
            username: "alice".into(),
            email: None,
        };
        assert!(
            crate::auth::routes::upsert_user(&state, &identity)
                .await
                .unwrap()
        );
        identity.subject = "different-provider-subject".into();
        assert!(
            !crate::auth::routes::upsert_user(&state, &identity)
                .await
                .unwrap()
        );
        assert_eq!(
            send(&app, Method::POST, path, token, target.clone())
                .await
                .0,
            StatusCode::FORBIDDEN
        );
        assert_eq!(
            send(&app, Method::GET, "/api/v1/events", token, Value::Null)
                .await
                .0,
            StatusCode::FORBIDDEN
        );
        assert_eq!(
            crate::push::registered_devices(&state).await.unwrap().len(),
            2
        );
        assert_eq!(
            send(
                &app,
                Method::POST,
                "/api/v1/auth/logout",
                token,
                Value::Null
            )
            .await
            .0,
            StatusCode::NO_CONTENT
        );
        assert_eq!(
            send(&app, Method::GET, "/api/v1/me", token, Value::Null)
                .await
                .0,
            StatusCode::UNAUTHORIZED
        );
        let (_, me) = send(&app, Method::GET, "/api/v1/me", "admin", Value::Null).await;
        assert_eq!(me["username"], "admin");
        let (_, child) = send(&app, Method::POST, path, "admin", target).await;
        let token = child["token"].as_str().unwrap();
        sqlx::query("UPDATE sessions SET impersonation_expires_at = 0 WHERE impersonator_session_id IS NOT NULL")
            .execute(&state.db).await.unwrap();
        assert_eq!(
            send(&app, Method::GET, "/api/v1/me", token, Value::Null)
                .await
                .0,
            StatusCode::UNAUTHORIZED
        );
    }

    #[tokio::test]
    async fn only_admins_set_access_and_it_is_enforced() {
        let state = setup().await;
        let app = crate::api::router(state.clone());
        let path = "/api/v1/users/bob/profile";
        let (_, bob) = send(&app, Method::GET, path, "bob", Value::Null).await;
        assert_eq!(bob["tabs"]["access"], json!({}));
        // Bob may hide tabs, but not give himself (or take away) access.
        let (status, body) = send(
            &app,
            Method::PUT,
            path,
            "bob",
            json!({"version":1,"tabs":{"access":{"home":"read"},"hidden":[]}}),
        )
        .await;
        assert_eq!(status, StatusCode::FORBIDDEN, "{body}");
        let (status, saved) = send(
            &app,
            Method::PUT,
            path,
            "admin",
            json!({"version":1,"tabs":{"access":{"home":"read"},"hidden":[]}}),
        )
        .await;
        assert_eq!(status, StatusCode::OK, "{saved}");
        assert_eq!(saved["tabs"]["access"]["home"], "read");
        let (status, saved) = send(
            &app,
            Method::PUT,
            path,
            "bob",
            json!({"version":2,"tabs":{"access":{"home":"read"},"hidden":["chat","chat"]}}),
        )
        .await;
        assert_eq!(status, StatusCode::OK, "{saved}");
        assert_eq!(saved["tabs"]["hidden"], json!(["chat"]));
        // Read-only Home: no tile changes, and actions are refused for good.
        let tile = json!([{"id":"lamp","title":"Lamp","icon":"bulb","color":"lime",
            "action":{"kind":"toggle","entity_id":"light.lamp"}}]);
        let (status, _) = send(
            &app,
            Method::PUT,
            path,
            "bob",
            json!({"version":3,"shortcuts":tile}),
        )
        .await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, result) = send(
            &app,
            Method::POST,
            "/api/v1/actions",
            "bob",
            json!({"id": uuid::Uuid::now_v7(), "createdAt": crate::util::now_ms(),
                "kind": "home_toggle", "params": {"entityId": "light.lamp"}}),
        )
        .await;
        assert_eq!(status, StatusCode::OK, "{result}");
        assert_eq!(result["status"], "failed");
        // Without a media stack there is no TV tab.
        let (status, _) = send(&app, Method::GET, "/api/v1/tv", "bob", Value::Null).await;
        assert_eq!(status, StatusCode::NOT_IMPLEMENTED);
    }

    #[tokio::test]
    async fn profiles_are_editable_by_their_owner_and_admins() {
        let state = setup().await;
        let app = crate::api::router(state.clone());
        let path = "/api/v1/users/bob/profile";
        let (status, _) = send(&app, Method::GET, path, "alice", Value::Null).await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, bob) = send(&app, Method::GET, path, "bob", Value::Null).await;
        assert_eq!(status, StatusCode::OK);
        assert_eq!(bob["version"], 1);
        let tile = json!({"id":"lamp","title":"Lamp","icon":"bulb","color":"lime",
            "action":{"kind":"toggle","entity_id":"light.lamp"}});
        let (status, saved) = send(
            &app,
            Method::PUT,
            path,
            "bob",
            json!({"version":1,"shortcuts":[tile],"settings":{"locationSharing":true}}),
        )
        .await;
        assert_eq!(status, StatusCode::OK, "{saved}");
        assert_eq!(saved["version"], 2);
        assert_eq!(saved["shortcuts"][0]["id"], "lamp");
        // A stale version is a conflict, not a silent overwrite.
        let (status, _) = send(
            &app,
            Method::PUT,
            path,
            "admin",
            json!({"version":1,"shortcuts":[]}),
        )
        .await;
        assert_eq!(status, StatusCode::CONFLICT);
        // Users may not create arbitrary service calls; admins may.
        let call = json!([{"id":"unlock","title":"Unlock","icon":"lock","color":"coral",
            "action":{"kind":"service","domain":"lock","service":"unlock","data":{}}}]);
        let (status, _) = send(
            &app,
            Method::PUT,
            path,
            "bob",
            json!({"version":2,"shortcuts":call}),
        )
        .await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, saved) = send(
            &app,
            Method::PUT,
            path,
            "admin",
            json!({"version":2,"shortcuts":call}),
        )
        .await;
        assert_eq!(status, StatusCode::OK);
        assert_eq!(saved["updatedBy"], "admin");
        // An admin may turn location sharing off, never on.
        let off = json!({"version":3,"settings":{"locationSharing":false}});
        let (status, _) = send(&app, Method::PUT, path, "admin", off).await;
        assert_eq!(status, StatusCode::OK);
        let on = json!({"version":4,"settings":{"locationSharing":true}});
        let (status, _) = send(&app, Method::PUT, path, "admin", on).await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        let (status, _) = send(
            &app,
            Method::GET,
            "/api/v1/users/nobody/profile",
            "admin",
            Value::Null,
        )
        .await;
        assert_eq!(status, StatusCode::NOT_FOUND);
    }

    #[tokio::test]
    async fn uploaded_avatars_are_served_by_key_and_guarded() {
        let state = setup().await;
        let app = crate::api::router(state.clone());
        let png = b"\x89PNG\r\n\x1a\nnot really a png but sniffed as one".to_vec();
        let put = |user: &'static str, body: Vec<u8>| {
            let app = app.clone();
            async move {
                app.oneshot(
                    Request::builder()
                        .method(Method::PUT)
                        .uri("/api/v1/users/bob/avatar")
                        .header("authorization", format!("Bearer {user}"))
                        .body(Body::from(body))
                        .unwrap(),
                )
                .await
                .unwrap()
            }
        };
        assert_eq!(
            put("alice", png.clone()).await.status(),
            StatusCode::FORBIDDEN
        );
        assert_eq!(
            put("bob", b"<svg/>".to_vec()).await.status(),
            StatusCode::BAD_REQUEST
        );
        let reply = put("admin", png.clone()).await;
        assert_eq!(reply.status(), StatusCode::OK);
        let info: Value =
            serde_json::from_slice(&to_bytes(reply.into_body(), 4096).await.unwrap()).unwrap();
        assert_eq!(info["uploaded"], true);
        let url = url::Url::parse(info["url"].as_str().unwrap()).unwrap();
        // The image needs no bearer token: the key is the secret.
        let image = app
            .clone()
            .oneshot(
                Request::builder()
                    .uri(format!("{}?{}", url.path(), url.query().unwrap()))
                    .body(Body::empty())
                    .unwrap(),
            )
            .await
            .unwrap();
        assert_eq!(image.status(), StatusCode::OK);
        assert_eq!(image.headers()["content-type"], "image/png");
        assert_eq!(
            to_bytes(image.into_body(), 4096).await.unwrap().to_vec(),
            png
        );
        let (_, me) = send(&app, Method::GET, "/api/v1/me", "bob", Value::Null).await;
        assert_eq!(me["avatar"], info["url"]);
    }

    #[tokio::test]
    async fn notification_inbox_is_scoped_and_replayable() {
        let state = setup().await;
        let app = crate::api::router(state.clone());
        let payload = json!({"users":["alice","alice"],"title":"Test","body":"Message"});
        let (status, _) = send(&app, Method::POST, "/api/v1/admin/notify", "admin", payload).await;
        assert_eq!(status, StatusCode::ACCEPTED);
        let path = "/api/v1/notifications";
        let (_, bob) = send(&app, Method::GET, path, "bob", Value::Null).await;
        assert_eq!(bob, json!([]));
        let (_, alice) = send(&app, Method::GET, path, "alice", Value::Null).await;
        assert_eq!(alice.as_array().unwrap().len(), 1);
        assert_eq!(alice[0]["payload"]["title"], "Test");
        let cursor = alice[0]["id"].as_i64().unwrap();
        let (_, replay) = send(&app, Method::GET, path, "alice", Value::Null).await;
        assert_eq!(replay, alice);
        let (_, caught_up) = send(
            &app,
            Method::GET,
            &format!("{path}?after={cursor}"),
            "alice",
            Value::Null,
        )
        .await;
        assert_eq!(caught_up, json!([]));
        sqlx::query("UPDATE notifications SET expires_at = 0")
            .execute(&state.db)
            .await
            .unwrap();
        let (_, expired) = send(&app, Method::GET, path, "alice", Value::Null).await;
        assert_eq!(expired, json!([]));
    }

    #[tokio::test]
    async fn notification_selectors_intersect_and_do_not_replay_on_other_devices() {
        let state = setup().await;
        sqlx::query("INSERT INTO sessions (username, token_hash, device_name, created_at, last_seen_at) VALUES ('alice', ?, 'Alles Web', 0, 0)")
            .bind(sha256(b"alice-web").to_vec()).execute(&state.db).await.unwrap();
        let app = crate::api::router(state.clone());
        let devices_path = "/api/v1/admin/notify/devices";
        assert_eq!(
            send(&app, Method::GET, devices_path, "alice", Value::Null)
                .await
                .0,
            StatusCode::FORBIDDEN
        );
        let (_, devices) = send(&app, Method::GET, devices_path, "admin", Value::Null).await;
        let devices = devices.as_array().unwrap();
        let web = devices
            .iter()
            .find(|device| device["type"] == "web")
            .unwrap();
        let web_id = web["id"].as_str().unwrap();
        let android = devices
            .iter()
            .find(|device| device["type"] == "android" && device["username"] == "alice")
            .unwrap();
        let android_id = android["id"].as_str().unwrap();
        let mut phone = state.hub.subscribe("alice", android_id.to_owned());
        let mut browser = state.hub.subscribe("alice", web_id.to_owned());
        let notify = "/api/v1/admin/notify";
        let (status, _) = send(
            &app,
            Method::POST,
            notify,
            "admin",
            json!({
                "users":["alice"], "deviceIds":[], "title":"Empty target", "body":""
            }),
        )
        .await;
        assert_eq!(status, StatusCode::BAD_REQUEST);

        let (status, _) = send(&app, Method::POST, notify, "admin", json!({
            "users":["alice"], "deviceTypes":["web"], "title":"Web only", "body":"",
            "tag":"release",
            "actions":[{"id":"open","title":"Open","command":"open_url","args":{"url":"https://example.org/"}}],
            "options":{"ttlSeconds":60,"timeoutSeconds":10,"silent":true,"renotify":true}
        })).await;
        assert_eq!(status, StatusCode::ACCEPTED);
        let event = phone.receiver.recv().await.unwrap();
        assert!(!phone.wants(&event));
        let event = browser.receiver.recv().await.unwrap();
        assert!(browser.wants(&event));
        let inbox = "/api/v1/notifications";
        let (_, phone_inbox) = send(&app, Method::GET, inbox, "alice", Value::Null).await;
        assert_eq!(phone_inbox, json!([]));
        let (_, web_inbox) = send(&app, Method::GET, inbox, "alice-web", Value::Null).await;
        assert_eq!(web_inbox[0]["payload"]["title"], "Web only");
        assert_eq!(web_inbox[0]["payload"]["options"]["timeoutSeconds"], 10);
        assert!(web_inbox[0]["payload"]["expiresAt"].as_i64().unwrap() > now_ms());

        let (status, _) = send(
            &app,
            Method::POST,
            notify,
            "admin",
            json!({
                "users":["bob"], "deviceIds":[web_id], "title":"Wrong user", "body":""
            }),
        )
        .await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        let (status, _) = send(
            &app,
            Method::POST,
            notify,
            "admin",
            json!({
                "deviceIds":[android_id], "deviceTypes":["android"], "title":"Phone only", "body":""
            }),
        )
        .await;
        assert_eq!(status, StatusCode::ACCEPTED);
        let (_, phone_inbox) = send(&app, Method::GET, inbox, "alice", Value::Null).await;
        assert_eq!(phone_inbox[0]["payload"]["title"], "Phone only");
        let (_, web_after) = send(&app, Method::GET, inbox, "alice-web", Value::Null).await;
        assert_eq!(web_after, web_inbox);
    }

    #[tokio::test]
    async fn location_request_is_silent_when_sharing_is_automatic() {
        let state = setup().await;
        let app = routes().with_state(state.clone());
        let notifications = || async {
            sqlx::query_scalar::<_, i64>(
                "SELECT COUNT(*) FROM notifications WHERE username = 'alice'",
            )
            .fetch_one(&state.db)
            .await
            .unwrap()
        };
        crate::profile::load(&state, "alice").await.unwrap();
        sqlx::query(
            "UPDATE profiles SET document = json_set(document, '$.settings.locationSharing', json('true')) WHERE username = 'alice'",
        )
        .execute(&state.db)
        .await
        .unwrap();
        let before = notifications().await;
        let (status, _) = send(
            &app,
            Method::POST,
            "/admin/location",
            "admin",
            json!({"recipient":"alice"}),
        )
        .await;
        assert_eq!(status, StatusCode::ACCEPTED);
        assert_eq!(notifications().await, before);
        let (_, pending) = send(
            &app,
            Method::GET,
            "/location/requests",
            "alice",
            Value::Null,
        )
        .await;
        assert_eq!(pending.as_array().unwrap().len(), 1);
    }

    #[tokio::test]
    async fn location_requires_admin_then_recipient_consent_and_expires() {
        let state = setup().await;
        let app = routes().with_state(state.clone());
        let (status, _) = send(
            &app,
            Method::POST,
            "/admin/location",
            "alice",
            json!({"recipient":"bob"}),
        )
        .await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        let (status, _) = send(
            &app,
            Method::POST,
            "/admin/notify",
            "alice",
            json!({"users":["bob"],"title":"Hello","body":"World"}),
        )
        .await;
        assert_eq!(status, StatusCode::FORBIDDEN);
        for _ in 0..2 {
            let (status, _) = send(
                &app,
                Method::POST,
                "/admin/location",
                "admin",
                json!({"recipient":"alice"}),
            )
            .await;
            assert_eq!(status, StatusCode::ACCEPTED);
        }
        let (_, bob) = send(&app, Method::GET, "/location/requests", "bob", Value::Null).await;
        assert_eq!(bob, json!([]));
        let (_, alice) = send(
            &app,
            Method::GET,
            "/location/requests",
            "alice",
            Value::Null,
        )
        .await;
        assert_eq!(alice.as_array().unwrap().len(), 1);
        let path = format!("/location/requests/{}", alice[0]["id"].as_str().unwrap());
        let decision =
            json!({"decision":"share","latitude":12.0,"longitude":34.0,"accuracy":150.0});
        let (status, _) = send(&app, Method::POST, &path, "bob", decision.clone()).await;
        assert_eq!(status, StatusCode::NOT_FOUND);
        let (_, pending) = send(&app, Method::GET, "/admin/location", "admin", Value::Null).await;
        assert!(pending[0]["latitude"].is_null());
        let (status, _) = send(&app, Method::POST, &path, "alice", decision.clone()).await;
        assert_eq!(status, StatusCode::NO_CONTENT);
        let (status, _) = send(&app, Method::POST, &path, "alice", decision).await;
        assert_eq!(status, StatusCode::NOT_FOUND);
        let (_, shared) = send(&app, Method::GET, "/admin/location", "admin", Value::Null).await;
        assert_eq!(shared[0]["latitude"], 12.0);
        assert_eq!(shared[0]["status"], "shared");
        sqlx::query("UPDATE location_requests SET expires_at = 0")
            .execute(&state.db)
            .await
            .unwrap();
        let (_, expired) = send(&app, Method::GET, "/admin/location", "admin", Value::Null).await;
        assert_eq!(expired, json!([]));
    }
}
