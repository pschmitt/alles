//! Background pushes: Web Push (RFC 8030), encrypted per RFC 8291, VAPID per
//! RFC 8292. The app registers through UnifiedPush, whose distributors (ntfy,
//! Sunup, the FCM distributor, ...) accept exactly these requests; the
//! connector library decrypts them on the device.

use std::time::Duration;

use anyhow::Context;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use p256::ecdsa::{Signature, SigningKey, signature::Signer};
use serde::{Deserialize, Serialize};
use sqlx::SqlitePool;
use tokio::sync::OnceCell;
use web_push_native::{Auth, WebPushBuilder};

use crate::config::PushConfig;
use crate::util::now_ms;

const DEFAULT_SUBJECT: &str = "https://github.com/pschmitt/alles";
const PUSH_TTL: Duration = Duration::from_secs(6 * 60 * 60);
const SEND_TIMEOUT: Duration = Duration::from_secs(10);
/// Maximum application payload after RFC 8291 encryption overhead.
pub const MAX_PUSH_PAYLOAD: usize = 3993;

/// What the device receives (after decryption).
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Payload {
    /// `notification` shows something; `sync` silently refreshes.
    #[serde(rename = "type")]
    pub kind: &'static str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub title: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub body: Option<String>,
    /// Same tag replaces an earlier notification.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tag: Option<String>,
    /// In-app destination, e.g. `alles://chat/<id>`.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub reason: Option<String>,
    /// Buttons on the notification; the apps run their `command`.
    #[serde(skip_serializing_if = "Vec::is_empty")]
    pub actions: Vec<NotificationAction>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub options: Option<NotificationOptions>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expires_at: Option<i64>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct NotificationOptions {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub channel: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub timeout_seconds: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub ttl_seconds: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub priority: Option<Priority>,
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    pub silent: bool,
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    pub sticky: bool,
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    pub renotify: bool,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Priority {
    Low,
    Normal,
    High,
}

impl NotificationOptions {
    pub fn validate(&self, tag: Option<&str>) -> Result<(), String> {
        if self
            .channel
            .as_ref()
            .is_some_and(|channel| !crate::config::valid_id(channel))
        {
            return Err("Channel must be a lowercase ID of up to 64 characters.".into());
        }
        if [self.timeout_seconds, self.ttl_seconds]
            .into_iter()
            .flatten()
            .any(|seconds| !(1..=86400).contains(&seconds))
        {
            return Err("Timeout and TTL must be between 1 and 86400 seconds.".into());
        }
        if self.renotify && tag.is_none_or(str::is_empty) {
            return Err("Repeat alerts require a tag.".into());
        }
        Ok(())
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum DeviceType {
    Android,
    Web,
}

#[derive(Debug, Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct NotificationDevice {
    pub id: String,
    pub username: String,
    pub name: String,
    pub last_seen_at: i64,
    #[serde(rename = "type")]
    pub device_type: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub browser: Option<String>,
}

impl DeviceType {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Android => "android",
            Self::Web => "web",
        }
    }
}

pub async fn registered_devices(
    state: &crate::state::AppState,
) -> crate::error::ApiResult<Vec<NotificationDevice>> {
    let mut devices: Vec<NotificationDevice> = sqlx::query_as(
        "SELECT notification_device_id AS id, username, device_name AS name, last_seen_at, browser,
                CASE WHEN device_name = 'Alles Web' THEN 'web' ELSE 'android' END AS device_type
         FROM sessions WHERE impersonator_session_id IS NULL ORDER BY last_seen_at DESC, id",
    )
    .fetch_all(&state.db)
    .await?;
    devices.retain(|device| state.config.users.contains_key(&device.username));
    Ok(devices)
}

pub fn valid_notification_url(value: &str) -> bool {
    (value.starts_with("https://") || value.starts_with("alles://"))
        && value.len() <= 2000
        && !value.chars().any(char::is_control)
        && url::Url::parse(value).is_ok_and(|url| {
            matches!(url.scheme(), "https" | "alles")
                && url.has_host()
                && url.username().is_empty()
                && url.password().is_none()
        })
}

/// A button on a notification. The apps only run the commands they know:
///
/// - `update_app`: Android installs the latest release (through Shizuku), the
///   web app reloads onto its newest version.
/// - `open_url` (`url`): an `https://` page or an `alles://` destination.
/// - `run_shortcut` (`shortcutId`): run one of the recipient's Home tiles.
/// - `complete_task` (`taskId`): complete a Todoist task.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct NotificationAction {
    pub id: String,
    pub title: String,
    pub command: String,
    #[serde(default, skip_serializing_if = "serde_json::Map::is_empty")]
    pub args: serde_json::Map<String, serde_json::Value>,
}

pub const ACTION_COMMANDS: &[&str] = &["update_app", "open_url", "run_shortcut", "complete_task"];

/// At most three buttons (what Android shows), each with a known command and
/// the arguments it needs.
pub fn validate_actions(actions: &[NotificationAction]) -> Result<(), String> {
    if actions.len() > 3 {
        return Err("A notification can have at most three buttons.".into());
    }
    let mut ids = std::collections::HashSet::new();
    for action in actions {
        let valid_id = !action.id.is_empty()
            && action.id.len() <= 32
            && action
                .id
                .bytes()
                .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-' || b == b'_');
        if !valid_id || !ids.insert(action.id.as_str()) {
            return Err(format!(
                "Button id {:?} must be unique and match [a-z0-9_-]{{1,32}}.",
                action.id
            ));
        }
        let title = action.title.trim();
        if title.is_empty() || title.chars().count() > 40 {
            return Err("A button needs a label of up to 40 characters.".into());
        }
        let arg = |name: &str| action.args.get(name).and_then(serde_json::Value::as_str);
        if action.args.values().any(|value| !value.is_string()) {
            return Err("Button arguments must be strings.".into());
        }
        match action.command.as_str() {
            "update_app" => {}
            "open_url" => {
                let url = arg("url").unwrap_or_default();
                if !valid_notification_url(url) {
                    return Err("open_url needs an https:// or alles:// url.".into());
                }
            }
            "run_shortcut" => {
                if !arg("shortcutId").is_some_and(crate::config::valid_id) {
                    return Err("run_shortcut needs a shortcutId.".into());
                }
            }
            "complete_task" => {
                let id = arg("taskId").unwrap_or_default();
                if id.is_empty() || id.len() > 64 || !id.bytes().all(|b| b.is_ascii_alphanumeric())
                {
                    return Err("complete_task needs a taskId.".into());
                }
            }
            other => {
                return Err(format!(
                    "Unknown button command {other}; use one of {}.",
                    ACTION_COMMANDS.join(", ")
                ));
            }
        }
    }
    Ok(())
}

impl Payload {
    pub fn sync(reason: &str) -> Self {
        Self {
            kind: "sync",
            title: None,
            body: None,
            tag: None,
            url: None,
            reason: Some(reason.to_owned()),
            actions: Vec::new(),
            options: None,
            expires_at: None,
        }
    }

    pub fn notification(
        title: String,
        body: String,
        tag: Option<String>,
        url: Option<String>,
    ) -> Self {
        Self {
            kind: "notification",
            title: Some(title),
            body: Some(body),
            tag,
            url,
            reason: None,
            actions: Vec::new(),
            options: None,
            expires_at: None,
        }
    }

    pub fn with_options(mut self, options: Option<NotificationOptions>) -> Self {
        self.expires_at = options
            .as_ref()
            .and_then(|options| options.ttl_seconds)
            .map(|seconds| now_ms() + (seconds as i64) * 1000);
        self.options = options;
        self
    }

    fn delivery_ttl(&self) -> Duration {
        self.expires_at.map_or(PUSH_TTL, |expires| {
            Duration::from_millis(expires.saturating_sub(now_ms()).max(0) as u64)
        })
    }

    pub fn with_actions(mut self, actions: Vec<NotificationAction>) -> Self {
        self.actions = actions;
        self
    }
}

pub struct Pusher {
    db: SqlitePool,
    client: reqwest::Client,
    subject: String,
    allowed_hosts: Vec<String>,
    key: OnceCell<SigningKey>,
}

#[derive(Debug, PartialEq, Eq)]
pub enum Delivery {
    Sent,
    Gone,
    Failed,
}

impl Pusher {
    pub fn new(config: &PushConfig, db: SqlitePool) -> anyhow::Result<Self> {
        let client = crate::util::http_client(|| {
            reqwest::Client::builder()
                .redirect(reqwest::redirect::Policy::none())
                .timeout(SEND_TIMEOUT)
                .user_agent(concat!("alles-server/", env!("CARGO_PKG_VERSION")))
        });
        Ok(Self {
            db,
            client,
            subject: config
                .subject
                .clone()
                .unwrap_or_else(|| DEFAULT_SUBJECT.to_owned()),
            allowed_hosts: config.allowed_hosts.clone(),
            key: OnceCell::new(),
        })
    }

    /// Whether `endpoint` is HTTPS on an allowed push service.
    pub fn endpoint_allowed(&self, endpoint: &str) -> bool {
        let Ok(url) = url::Url::parse(endpoint) else {
            return false;
        };
        let Some(host) = url.host_str() else {
            return false;
        };
        url.scheme() == "https"
            && url.username().is_empty()
            && url.password().is_none()
            && endpoint.len() <= 2048
            && self
                .allowed_hosts
                .iter()
                .any(|allowed| host == allowed || host.ends_with(&format!(".{allowed}")))
    }

    async fn key(&self) -> anyhow::Result<&SigningKey> {
        self.key
            .get_or_try_init(|| async {
                let stored: Option<Vec<u8>> =
                    sqlx::query_scalar("SELECT private_key FROM vapid_key WHERE singleton = 1")
                        .fetch_optional(&self.db)
                        .await?;
                if let Some(bytes) = stored {
                    return SigningKey::from_slice(&bytes).context("stored VAPID key is invalid");
                }
                let key = loop {
                    let bytes: [u8; 32] = rand::random();
                    if let Ok(key) = SigningKey::from_slice(&bytes) {
                        break key;
                    }
                };
                sqlx::query(
                    "INSERT OR IGNORE INTO vapid_key (singleton, private_key, created_at) VALUES (1, ?, ?)",
                )
                .bind(key.to_bytes().to_vec())
                .bind(now_ms())
                .execute(&self.db)
                .await?;
                let bytes: Vec<u8> =
                    sqlx::query_scalar("SELECT private_key FROM vapid_key WHERE singleton = 1")
                        .fetch_one(&self.db)
                        .await?;
                SigningKey::from_slice(&bytes).context("stored VAPID key is invalid")
            })
            .await
    }

    /// The VAPID application server key the app hands to its distributor.
    pub async fn public_key(&self) -> anyhow::Result<String> {
        Ok(URL_SAFE_NO_PAD.encode(
            self.key()
                .await?
                .verifying_key()
                .to_encoded_point(false)
                .as_bytes(),
        ))
    }

    /// Push to every registered device of `username`. Failures are logged;
    /// subscriptions the push service reports gone are deleted.
    pub async fn send_to_user(&self, username: &str, payload: &Payload) {
        self.deliver(username, payload, false, None).await;
    }

    pub async fn send_to_android(&self, username: &str, payload: &Payload) {
        self.deliver(username, payload, true, None).await;
    }

    pub async fn send_to_device(&self, username: &str, payload: &Payload, device_id: &str) {
        self.deliver(username, payload, false, Some(device_id))
            .await;
    }

    async fn deliver(
        &self,
        username: &str,
        payload: &Payload,
        android_only: bool,
        device_id: Option<&str>,
    ) {
        let rows: Vec<(i64, String, Vec<u8>, Vec<u8>)> = match sqlx::query_as(
            "SELECT p.id, p.endpoint, p.p256dh, p.auth FROM push_subscriptions p
             JOIN sessions s ON s.id = p.session_id
             WHERE p.username = ? AND (NOT ? OR s.device_name != 'Alles Web')
               AND (? IS NULL OR s.notification_device_id = ?)",
        )
        .bind(username)
        .bind(android_only)
        .bind(device_id)
        .bind(device_id)
        .fetch_all(&self.db)
        .await
        {
            Ok(rows) => rows,
            Err(error) => {
                tracing::warn!(%error, "loading push subscriptions failed");
                return;
            }
        };
        if rows.is_empty() {
            return;
        }
        let body = match serde_json::to_vec(payload) {
            Ok(body) => body,
            Err(_) => return,
        };
        for (id, endpoint, p256dh, auth) in rows {
            let ttl = payload.delivery_ttl();
            if ttl.is_zero() {
                break;
            }
            let urgency = match payload
                .options
                .as_ref()
                .and_then(|options| options.priority)
            {
                Some(Priority::Low) => "low",
                Some(Priority::Normal) => "normal",
                _ => "high",
            };
            match self
                .send(&endpoint, &p256dh, &auth, &body, (ttl, urgency))
                .await
            {
                Delivery::Sent => {}
                Delivery::Gone => {
                    tracing::info!(subscription = id, "push subscription gone, removing");
                    let _ = sqlx::query("DELETE FROM push_subscriptions WHERE id = ?")
                        .bind(id)
                        .execute(&self.db)
                        .await;
                }
                Delivery::Failed => tracing::warn!(subscription = id, "push delivery failed"),
            }
        }
    }

    async fn send(
        &self,
        endpoint: &str,
        p256dh: &[u8],
        auth: &[u8],
        body: &[u8],
        (ttl, urgency): (Duration, &str),
    ) -> Delivery {
        if !self.endpoint_allowed(endpoint) {
            return Delivery::Gone;
        }
        let Ok(key) = self.key().await else {
            return Delivery::Failed;
        };
        let (Ok(url), Ok(uri), Ok(ua_public)) = (
            reqwest::Url::parse(endpoint),
            endpoint.parse::<http::Uri>(),
            web_push_native::p256::PublicKey::from_sec1_bytes(p256dh),
        ) else {
            return Delivery::Gone;
        };
        if auth.len() != 16 {
            return Delivery::Gone;
        }
        let Ok(request) = WebPushBuilder::new(uri, ua_public, Auth::clone_from_slice(auth))
            .with_valid_duration(ttl)
            .build(body.to_vec())
        else {
            return Delivery::Failed;
        };
        let (parts, encrypted) = request.into_parts();
        let mut builder = self
            .client
            .post(url.clone())
            .header(
                reqwest::header::AUTHORIZATION,
                vapid_authorization(key, &url, &self.subject),
            )
            .header("Urgency", urgency)
            .body(encrypted);
        for (name, value) in &parts.headers {
            builder = builder.header(name, value);
        }
        match builder.send().await {
            Ok(response) if response.status().is_success() => Delivery::Sent,
            Ok(response) if matches!(response.status().as_u16(), 404 | 410) => Delivery::Gone,
            Ok(response) => {
                tracing::debug!(status = %response.status(), "push service rejected");
                Delivery::Failed
            }
            Err(_) => Delivery::Failed,
        }
    }
}

/// Persist a short-lived copy before notifying any connected clients.
pub async fn record<'e>(
    executor: impl sqlx::Executor<'e, Database = sqlx::Sqlite>,
    username: &str,
    payload: &Payload,
) -> anyhow::Result<()> {
    record_for(executor, username, payload, None).await
}

pub async fn record_for<'e>(
    executor: impl sqlx::Executor<'e, Database = sqlx::Sqlite>,
    username: &str,
    payload: &Payload,
    device_id: Option<&str>,
) -> anyhow::Result<()> {
    let now = now_ms();
    // The allow list can contain users who have not signed in yet.
    sqlx::query(
        "INSERT INTO notifications (username, payload, expires_at, device_id)
                     SELECT username, ?, ?, ? FROM users WHERE username = ?",
    )
    .bind(serde_json::to_string(payload)?)
    .bind(
        payload
            .expires_at
            .unwrap_or(now + PUSH_TTL.as_millis() as i64),
    )
    .bind(device_id)
    .bind(username)
    .execute(executor)
    .await?;
    Ok(())
}

#[derive(Deserialize)]
pub struct InboxQuery {
    #[serde(default)]
    after: i64,
}

#[derive(Serialize)]
pub struct InboxEntry {
    id: i64,
    payload: serde_json::Value,
}

pub async fn inbox(
    axum::extract::State(state): axum::extract::State<crate::state::AppState>,
    user: crate::auth::CurrentUser,
    axum::extract::Query(query): axum::extract::Query<InboxQuery>,
) -> crate::error::ApiResult<impl axum::response::IntoResponse> {
    let rows: Vec<(i64, String)> = sqlx::query_as(
        "SELECT id, payload FROM notifications
         WHERE username = ? AND id > ? AND expires_at > ?
           AND (device_id IS NULL OR device_id = ?) ORDER BY id LIMIT 100",
    )
    .bind(user.username)
    .bind(query.after)
    .bind(now_ms())
    .bind(user.device_id)
    .fetch_all(&state.db)
    .await?;
    let entries = rows
        .into_iter()
        .map(|(id, payload)| {
            Ok(InboxEntry {
                id,
                payload: serde_json::from_str(&payload)?,
            })
        })
        .collect::<Result<Vec<_>, serde_json::Error>>()
        .map_err(anyhow::Error::from)?;
    Ok((
        [(axum::http::header::CACHE_CONTROL, "no-store")],
        axum::Json(entries),
    ))
}

pub async fn prune_notifications(db: SqlitePool) {
    let mut timer = tokio::time::interval(Duration::from_secs(60));
    loop {
        timer.tick().await;
        if let Err(error) = sqlx::query("DELETE FROM notifications WHERE expires_at <= ?")
            .bind(now_ms())
            .execute(&db)
            .await
        {
            tracing::warn!(%error, "pruning notifications failed");
        }
    }
}

/// `Authorization: vapid t=<JWT>, k=<public key>`.
fn vapid_authorization(key: &SigningKey, endpoint: &reqwest::Url, subject: &str) -> String {
    #[derive(Serialize)]
    struct Claims<'a> {
        aud: String,
        exp: i64,
        sub: &'a str,
    }
    let header = URL_SAFE_NO_PAD.encode(br#"{"typ":"JWT","alg":"ES256"}"#);
    let claims = Claims {
        aud: endpoint.origin().ascii_serialization(),
        exp: now_ms() / 1000 + 12 * 60 * 60,
        sub: subject,
    };
    let claims = URL_SAFE_NO_PAD.encode(serde_json::to_vec(&claims).unwrap_or_default());
    let signing_input = format!("{header}.{claims}");
    let signature: Signature = key.sign(signing_input.as_bytes());
    format!(
        "vapid t={signing_input}.{}, k={}",
        URL_SAFE_NO_PAD.encode(signature.to_bytes()),
        URL_SAFE_NO_PAD.encode(key.verifying_key().to_encoded_point(false).as_bytes())
    )
}

#[cfg(test)]
mod tests {

    fn action(command: &str, args: serde_json::Value) -> NotificationAction {
        NotificationAction {
            id: "go".into(),
            title: "Go".into(),
            command: command.into(),
            args: args.as_object().cloned().unwrap_or_default(),
        }
    }

    #[test]
    fn notification_actions_are_allowlisted() {
        use serde_json::json;
        assert!(validate_actions(&[action("update_app", json!({}))]).is_ok());
        assert!(validate_actions(&[action("open_url", json!({"url": "alles://tasks"}))]).is_ok());
        assert!(
            validate_actions(&[action("open_url", json!({"url": "javascript:alert(1)"}))]).is_err()
        );
        assert!(
            validate_actions(&[action("run_shortcut", json!({"shortcutId": "bedtime"}))]).is_ok()
        );
        assert!(validate_actions(&[action("run_shortcut", json!({}))]).is_err());
        assert!(validate_actions(&[action("rm_rf", json!({}))]).is_err());
        let four: Vec<_> = (0..4)
            .map(|i| NotificationAction {
                id: format!("a{i}"),
                ..action("update_app", json!({}))
            })
            .collect();
        assert!(validate_actions(&four).is_err());
        let twins = [
            action("update_app", json!({})),
            action("update_app", json!({})),
        ];
        assert!(validate_actions(&twins).is_err());
    }

    use super::*;

    #[tokio::test]
    async fn endpoint_allow_list() {
        let pusher = Pusher::new(
            &PushConfig {
                subject: None,
                allowed_hosts: vec!["ntfy.sh".into()],
                service_token_file: None,
            },
            crate::db::memory().await,
        )
        .unwrap();
        assert!(pusher.endpoint_allowed("https://ntfy.sh/upABC"));
        assert!(pusher.endpoint_allowed("https://eu.ntfy.sh/upABC"));
        assert!(!pusher.endpoint_allowed("http://ntfy.sh/upABC"));
        assert!(!pusher.endpoint_allowed("https://evil.example/upABC"));
        assert!(!pusher.endpoint_allowed("https://user@ntfy.sh/upABC"));
    }

    #[tokio::test]
    async fn vapid_key_is_stable() {
        let db = crate::db::memory().await;
        let config = PushConfig::default();
        let first = Pusher::new(&config, db.clone())
            .unwrap()
            .public_key()
            .await
            .unwrap();
        let second = Pusher::new(&config, db)
            .unwrap()
            .public_key()
            .await
            .unwrap();
        assert_eq!(first, second);
        assert_eq!(URL_SAFE_NO_PAD.decode(first).unwrap().len(), 65);
    }
}
