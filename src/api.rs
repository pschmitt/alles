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
        .route("/auth/impersonate", post(auth::impersonate))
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
        .route(
            "/chat/conversations/{conversation}/messages/{message}/attachments/{index}",
            get(crate::chat::attachment),
        )
        .route(
            "/chat/messages",
            post(crate::chat::send).layer(axum::extract::DefaultBodyLimit::max(
                crate::chat_attachments::BODY_LIMIT,
            )),
        )
        .route("/notifications", get(crate::push::inbox))
        .route("/push/vapid", get(vapid))
        .route("/push/subscriptions", post(subscribe).delete(unsubscribe))
        .route("/notify", post(notify))
        .route("/notify/devices", get(notification_devices))
        .merge(crate::admin::routes())
        .merge(crate::device::routes())
        .merge(crate::announcements::routes())
        .merge(crate::profile::routes())
        .merge(crate::avatar::routes())
        .merge(crate::tasks::routes())
        .merge(crate::weather::routes())
        .merge(crate::entities::routes())
        .merge(crate::icons::routes())
        .merge(crate::services::routes())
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
        .nest("/api/v1", crate::stash::routes())
        .nest("/api/v1", crate::files::routes())
        .merge(crate::stash::stream_routes())
        .with_state(state)
}

/// `GET /api/v1/events`: live events for the signed-in user (SSE).
async fn events(
    State(state): State<AppState>,
    user: CurrentUser,
) -> ApiResult<Sse<impl Stream<Item = Result<SseEvent, Infallible>>>> {
    if user.impersonating {
        return Err(ApiError::Forbidden);
    }
    let mut subscription = state.hub.subscribe(&user.username, user.device_id);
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
    Ok(Sse::new(stream).keep_alive(KeepAlive::new().interval(Duration::from_secs(20))))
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
    if user.impersonating {
        return Err(ApiError::Forbidden);
    }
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
    if user.impersonating {
        return Err(ApiError::Forbidden);
    }
    sqlx::query("DELETE FROM push_subscriptions WHERE session_id = ?")
        .bind(user.session_id)
        .execute(&state.db)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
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
    options: Option<crate::push::NotificationOptions>,
    pub(crate) device_ids: Option<Vec<String>>,
    device_types: Option<Vec<crate::push::DeviceType>>,
}

impl NotifyRequest {
    /// A plain notification with a link, for one user (or everyone) and
    /// optionally one device.
    pub(crate) fn simple(
        users: Vec<String>,
        device_id: Option<String>,
        title: String,
        body: String,
        url: Option<String>,
        tag: Option<String>,
    ) -> Self {
        Self {
            users,
            title,
            body,
            tag,
            url,
            actions: Vec::new(),
            options: None,
            device_ids: device_id.map(|id| vec![id]),
            device_types: None,
        }
    }
}

async fn notification_devices(
    State(state): State<AppState>,
    _caller: ServiceCaller,
) -> ApiResult<Json<Vec<crate::push::NotificationDevice>>> {
    Ok(Json(crate::push::registered_devices(&state).await?))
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
    use crate::push::{record_for, registered_devices, valid_notification_url, validate_actions};

    validate_actions(&req.actions).map_err(ApiError::BadRequest)?;
    if let Some(options) = &req.options {
        options
            .validate(req.tag.as_deref())
            .map_err(ApiError::BadRequest)?;
    }
    if req
        .tag
        .as_ref()
        .is_some_and(|tag| tag.is_empty() || tag.len() > 100)
    {
        return Err(ApiError::BadRequest("Tag must be 1 to 100 bytes.".into()));
    }
    if req
        .url
        .as_ref()
        .is_some_and(|url| !valid_notification_url(url))
    {
        return Err(ApiError::BadRequest(
            "URL must use https:// or alles://.".into(),
        ));
    }
    let mut users = req.users;
    if users.is_empty() {
        users.extend(state.config.users.keys().cloned());
    }
    if users
        .iter()
        .any(|user| !state.config.users.contains_key(user))
    {
        return Err(ApiError::BadRequest("Unknown recipient.".into()));
    }
    users.sort_unstable();
    users.dedup();
    if req.device_ids.as_ref().is_some_and(Vec::is_empty)
        || req.device_types.as_ref().is_some_and(Vec::is_empty)
    {
        return Err(ApiError::BadRequest(
            "Omit a device selector to leave it unrestricted.".into(),
        ));
    }
    let ids = req.device_ids.unwrap_or_default();
    let types = req.device_types.unwrap_or_default();
    let mut targets = Vec::new();
    if ids.is_empty() && types.is_empty() {
        targets.extend(users.into_iter().map(|user| (user, None)));
    } else {
        let devices = registered_devices(state).await?;
        let mut selected_ids = std::collections::HashSet::new();
        for device in devices {
            if !users.contains(&device.username)
                || (!types.is_empty()
                    && !types.iter().any(|kind| kind.as_str() == device.device_type))
            {
                continue;
            }
            if ids.is_empty() || ids.contains(&device.id) {
                selected_ids.insert(device.id.clone());
                targets.push((device.username, Some(device.id)));
            }
        }
        if targets.is_empty() || ids.iter().any(|id| !selected_ids.contains(id)) {
            return Err(ApiError::BadRequest(
                "No matching device, or a selected device is unavailable.".into(),
            ));
        }
    }
    let event = Event::Notification {
        title: req.title.clone(),
        body: req.body.clone(),
        url: req.url.clone(),
        actions: req.actions.clone(),
        options: req.options.clone(),
    };
    let payload = Payload::notification(req.title, req.body, req.tag, req.url)
        .with_actions(req.actions)
        .with_options(req.options);
    if serde_json::to_vec(&payload)
        .map_err(anyhow::Error::from)?
        .len()
        > crate::push::MAX_PUSH_PAYLOAD
    {
        return Err(ApiError::BadRequest(
            "Notification exceeds the encrypted push size limit.".into(),
        ));
    }
    let mut tx = state.db.begin().await?;
    for (user, device_id) in &targets {
        record_for(&mut *tx, user, &payload, device_id.as_deref()).await?;
    }
    tx.commit().await?;
    for (user, device_id) in &targets {
        match device_id {
            Some(id) => state.hub.to_device(user, id, event.clone()),
            None => state.hub.to_user(user, event.clone()),
        }
    }
    for (user, device_id) in &targets {
        match device_id {
            Some(id) => state.push.send_to_device(user, &payload, id).await,
            None => state.push.send_to_user(user, &payload).await,
        }
    }
    Ok(StatusCode::ACCEPTED)
}
