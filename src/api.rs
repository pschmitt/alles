use std::convert::Infallible;
use std::time::Duration;

use axum::Json;
use axum::Router;
use axum::extract::State;
use axum::http::StatusCode;
use axum::response::sse::{Event as SseEvent, KeepAlive, Sse};
use axum::routing::{delete, get, post};
use futures_util::Stream;
use serde::{Deserialize, Serialize};
use tower_http::compression::CompressionLayer;
use tower_http::trace::TraceLayer;

use crate::auth::{CurrentUser, ServiceCaller, routes as auth};
use crate::error::{ApiError, ApiResult};
use crate::events::Event;
use crate::push::Payload;
use crate::state::AppState;
use crate::util::now_ms;

pub fn router(state: AppState) -> Router {
    let api = Router::new()
        .route("/auth/token", post(auth::token))
        .route("/auth/logout", post(auth::logout))
        .route("/me", get(auth::me))
        .route("/snapshot", get(crate::snapshot::handler))
        .route("/actions", post(crate::actions::handler))
        .route("/events", get(events))
        .route("/chat/conversations", get(crate::chat::conversations))
        .route(
            "/chat/conversations/{id}",
            delete(crate::chat::delete_conversation),
        )
        .route(
            "/chat/conversations/{id}/archive",
            post(crate::chat::archive_conversation),
        )
        .route(
            "/chat/conversations/{id}/messages",
            get(crate::chat::messages),
        )
        .route("/chat/messages", post(crate::chat::send))
        .route("/notifications", get(crate::push::inbox))
        .route("/push/vapid", get(vapid))
        .route("/push/subscriptions", post(subscribe).delete(unsubscribe))
        .route("/notify", post(notify))
        .merge(crate::admin::routes())
        .merge(crate::profile::routes())
        .merge(crate::avatar::routes())
        .merge(crate::tasks::routes())
        .merge(crate::tv::routes());

    crate::web::routes()
        .merge(crate::avatar::public_routes())
        .route("/healthz", get(|| async { "ok" }))
        .route("/auth/login", get(auth::login))
        .route("/auth/callback", get(auth::callback))
        .nest("/api/v1", api)
        .layer(CompressionLayer::new())
        // Added after the compression layer, so video is never gzipped.
        .merge(crate::tv::stream_routes())
        .layer(TraceLayer::new_for_http())
        .with_state(state)
}

/// `GET /api/v1/events`: live events for the signed-in user (SSE).
async fn events(
    State(state): State<AppState>,
    user: CurrentUser,
) -> Sse<impl Stream<Item = Result<SseEvent, Infallible>>> {
    let mut subscription = state.hub.subscribe(&user.username);
    let stream = async_stream::stream! {
        yield Ok(SseEvent::default().event("hello").data("{}"));
        loop {
            match subscription.receiver.recv().await {
                Ok(envelope) if subscription.wants(&envelope) => {
                    let event = &envelope.event;
                    if let Ok(sse) = SseEvent::default().event(event.name()).json_data(event) {
                        yield Ok(sse);
                    }
                }
                Ok(_) => {}
                // Missed events: one refresh catches up on all of them.
                Err(tokio::sync::broadcast::error::RecvError::Lagged(_)) => {
                    let event = Event::SnapshotChanged { reason: "lagged".into() };
                    if let Ok(sse) = SseEvent::default().event(event.name()).json_data(&event) {
                        yield Ok(sse);
                    }
                }
                Err(tokio::sync::broadcast::error::RecvError::Closed) => break,
            }
        }
    };
    Sse::new(stream).keep_alive(KeepAlive::new().interval(Duration::from_secs(20)))
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Vapid {
    public_key: String,
}

async fn vapid(State(state): State<AppState>, _user: CurrentUser) -> ApiResult<Json<Vapid>> {
    Ok(Json(Vapid {
        public_key: state.push.public_key().await?,
    }))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SubscribeRequest {
    endpoint: String,
    /// base64url P-256 public key of the device.
    p256dh: String,
    /// base64url 16-byte auth secret.
    auth: String,
}

async fn subscribe(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<SubscribeRequest>,
) -> ApiResult<StatusCode> {
    use base64::Engine;
    use base64::engine::general_purpose::URL_SAFE_NO_PAD;
    if !state.push.endpoint_allowed(&req.endpoint) {
        return Err(ApiError::BadRequest(
            "push endpoint host is not in push.allowed_hosts".into(),
        ));
    }
    let decode = |v: &str| URL_SAFE_NO_PAD.decode(v.trim_end_matches('='));
    let (Ok(p256dh), Ok(auth)) = (decode(&req.p256dh), decode(&req.auth)) else {
        return Err(ApiError::BadRequest("keys must be base64url".into()));
    };
    if p256dh.len() != 65 || auth.len() != 16 {
        return Err(ApiError::BadRequest("unexpected key sizes".into()));
    }
    let mut tx = state.db.begin().await?;
    // One subscription per device: a new registration replaces the old one.
    sqlx::query("DELETE FROM push_subscriptions WHERE session_id = ?")
        .bind(user.session_id)
        .execute(&mut *tx)
        .await?;
    sqlx::query(
        "INSERT INTO push_subscriptions (session_id, username, endpoint, p256dh, auth, created_at) \
         VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(endpoint) DO UPDATE SET \
         session_id = excluded.session_id, username = excluded.username, p256dh = excluded.p256dh, \
         auth = excluded.auth, created_at = excluded.created_at",
    )
    .bind(user.session_id)
    .bind(&user.username)
    .bind(&req.endpoint)
    .bind(p256dh)
    .bind(auth)
    .bind(now_ms())
    .execute(&mut *tx)
    .await?;
    tx.commit().await?;
    Ok(StatusCode::NO_CONTENT)
}

async fn unsubscribe(State(state): State<AppState>, user: CurrentUser) -> ApiResult<StatusCode> {
    sqlx::query("DELETE FROM push_subscriptions WHERE session_id = ?")
        .bind(user.session_id)
        .execute(&state.db)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct NotifyRequest {
    /// Usernames; empty or missing = everyone.
    #[serde(default)]
    pub(crate) users: Vec<String>,
    title: String,
    body: String,
    tag: Option<String>,
    url: Option<String>,
    /// Up to three buttons, see [`crate::push::NotificationAction`].
    #[serde(default)]
    actions: Vec<crate::push::NotificationAction>,
}

/// `POST /api/v1/notify`: automations push a notification to the app
/// (service token). Example Home Assistant `rest_command` in the README.
async fn notify(
    State(state): State<AppState>,
    _caller: ServiceCaller,
    Json(req): Json<NotifyRequest>,
) -> ApiResult<StatusCode> {
    deliver_notification(&state, req).await
}

pub(crate) async fn deliver_notification(
    state: &AppState,
    req: NotifyRequest,
) -> ApiResult<StatusCode> {
    if req.title.is_empty() || req.title.len() > 200 || req.body.len() > 2000 {
        return Err(ApiError::BadRequest(
            "title 1-200, body up to 2000 characters".into(),
        ));
    }
    crate::push::validate_actions(&req.actions).map_err(ApiError::BadRequest)?;
    let mut users: Vec<String> = if req.users.is_empty() {
        state.config.users.keys().cloned().collect()
    } else {
        req.users
    };
    for user in &users {
        if !state.config.users.contains_key(user) {
            return Err(ApiError::BadRequest(format!("unknown user {user}")));
        }
    }
    users.sort_unstable();
    users.dedup();
    let payload = Payload::notification(
        req.title.clone(),
        req.body.clone(),
        req.tag,
        req.url.clone(),
    )
    .with_actions(req.actions.clone());
    let mut tx = state.db.begin().await?;
    for user in &users {
        crate::push::record(&mut *tx, user, &payload).await?;
    }
    tx.commit().await?;
    for user in &users {
        state.hub.to_user(
            user,
            Event::Notification {
                title: req.title.clone(),
                body: req.body.clone(),
                url: req.url.clone(),
                actions: req.actions.clone(),
            },
        );
        state.push.send_to_user(user, &payload).await;
    }
    Ok(StatusCode::ACCEPTED)
}
