//! Background pushes: Web Push (RFC 8030), encrypted per RFC 8291, VAPID per
//! RFC 8292. The app registers through UnifiedPush, whose distributors (ntfy,
//! Sunup, the FCM distributor, ...) accept exactly these requests; the
//! connector library decrypts them on the device.

use std::time::Duration;

use anyhow::Context;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use p256::ecdsa::{Signature, SigningKey, signature::Signer};
use serde::Serialize;
use sqlx::SqlitePool;
use tokio::sync::OnceCell;
use web_push_native::{Auth, WebPushBuilder};

use crate::config::PushConfig;
use crate::util::now_ms;

const DEFAULT_SUBJECT: &str = "https://github.com/pschmitt/alles";
const PUSH_TTL: Duration = Duration::from_secs(6 * 60 * 60);
const SEND_TIMEOUT: Duration = Duration::from_secs(10);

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
        }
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
        let rows: Vec<(i64, String, Vec<u8>, Vec<u8>)> = match sqlx::query_as(
            "SELECT id, endpoint, p256dh, auth FROM push_subscriptions WHERE username = ?",
        )
        .bind(username)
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
            match self.send(&endpoint, &p256dh, &auth, &body).await {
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

    async fn send(&self, endpoint: &str, p256dh: &[u8], auth: &[u8], body: &[u8]) -> Delivery {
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
            .with_valid_duration(PUSH_TTL)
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
            .header("Urgency", "high")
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
