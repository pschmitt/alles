use std::path::Path;

use anyhow::{Context, bail, ensure};
use reqwest::header::{AUTHORIZATION, COOKIE, HeaderName, HeaderValue, SET_COOKIE};
use reqwest::{RequestBuilder, Response, StatusCode};
use serde::Deserialize;
use serde_json::json;
use sha2::{Digest, Sha256};
use tokio::sync::Mutex;

use super::{Media, read_secret};

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Login {
    username: String,
    password: String,
}

#[derive(Clone)]
struct Session<T> {
    identity: T,
    header: HeaderValue,
}

#[derive(Clone)]
struct SeerrIdentity {
    id: i64,
    jellyfin_id: String,
}

pub(super) struct PersonalMedia {
    login: Login,
    device_id: String,
    jellyfin: Mutex<Option<Session<String>>>,
    seerr: Mutex<Option<Session<SeerrIdentity>>>,
}

impl PersonalMedia {
    pub(super) fn new(path: &Path) -> anyhow::Result<Self> {
        let login: Login = serde_json::from_str(&read_secret(path)?)
            .ok()
            .context("invalid media login file")?;
        ensure!(
            !login.username.trim().is_empty() && !login.password.is_empty(),
            "media login requires a username and password"
        );
        use std::fmt::Write as _;

        let mut device_id = String::from("alles-");
        for byte in Sha256::digest(login.username.as_bytes()) {
            write!(device_id, "{byte:02x}").expect("writing to a String is infallible");
        }
        Ok(Self {
            login,
            device_id,
            jellyfin: Mutex::default(),
            seerr: Mutex::default(),
        })
    }

    pub(super) fn matches(&self, username: &str) -> bool {
        self.login.username.eq_ignore_ascii_case(username)
    }

    pub(super) async fn jellyfin_user_id(
        &self,
        media: &Media,
        username: &str,
    ) -> anyhow::Result<String> {
        ensure!(
            self.matches(username),
            "Jellyfin user does not match the account configured for this media stack"
        );
        Ok(self.jellyfin_session(media, None).await?.identity)
    }

    async fn jellyfin_session(
        &self,
        media: &Media,
        rejected: Option<HeaderValue>,
    ) -> anyhow::Result<Session<String>> {
        cached_session(&self.jellyfin, rejected, async {
            let jf = media.jellyfin.as_ref().context("Jellyfin is not set up")?;
            let response = media
                .http
                .post(jf.base.join("Users/AuthenticateByName")?)
                .header(AUTHORIZATION, jellyfin_header(&self.device_id, None)?)
                .json(&json!({"Username": self.login.username, "Pw": self.login.password}))
                .send()
                .await
                .context("Jellyfin sign-in failed")?;
            ensure!(
                response.status().is_success(),
                "Jellyfin sign-in answered {}",
                response.status()
            );
            #[derive(Deserialize)]
            #[serde(rename_all = "PascalCase")]
            struct User {
                id: String,
                name: String,
            }
            #[derive(Deserialize)]
            #[serde(rename_all = "PascalCase")]
            struct LoginResult {
                user: User,
                access_token: String,
            }
            let result: LoginResult = response
                .json()
                .await
                .ok()
                .context("invalid Jellyfin sign-in response")?;
            ensure!(
                result.user.name.eq_ignore_ascii_case(&self.login.username)
                    && super::play::valid_item(&result.user.id)
                    && !result.access_token.is_empty(),
                "Jellyfin sign-in returned an unexpected identity"
            );
            Ok(Session {
                identity: result.user.id,
                header: jellyfin_header(&self.device_id, Some(&result.access_token))?,
            })
        })
        .await
    }

    async fn seerr_session(
        &self,
        media: &Media,
        rejected: Option<HeaderValue>,
    ) -> anyhow::Result<Session<SeerrIdentity>> {
        let jellyfin_id = self.jellyfin_session(media, None).await?.identity;
        cached_session(&self.seerr, rejected, async {
            let seerr = media.seerr.as_ref().context("Seerr is not set up")?;
            let response = media
                .http
                .post(seerr.base.join("api/v1/auth/jellyfin")?)
                .json(&json!({"username":self.login.username, "password":self.login.password}))
                .send()
                .await
                .context("Seerr sign-in failed")?;
            ensure!(
                response.status().is_success(),
                "Seerr sign-in answered {}",
                response.status()
            );
            let cookie = response
                .headers()
                .get_all(SET_COOKIE)
                .iter()
                .find_map(|value| {
                    let field = value.to_str().ok()?.split(';').next()?;
                    field
                        .strip_prefix("connect.sid=")
                        .filter(|value| !value.is_empty())?;
                    Some(field)
                })
                .context("Seerr did not return a session cookie")?;
            let header = sensitive_header(cookie)?;
            #[derive(Deserialize)]
            #[serde(rename_all = "camelCase")]
            struct LoginResult {
                id: i64,
                jellyfin_user_id: String,
            }
            let result: LoginResult = response
                .json()
                .await
                .ok()
                .context("invalid Seerr sign-in response")?;
            ensure!(
                result.jellyfin_user_id == jellyfin_id && result.id > 0,
                "Seerr sign-in returned an unexpected identity"
            );
            Ok(Session {
                identity: SeerrIdentity {
                    id: result.id,
                    jellyfin_id: result.jellyfin_user_id,
                },
                header,
            })
        })
        .await
    }

    pub(super) async fn seerr_user_id(
        &self,
        media: &Media,
        jellyfin_id: &str,
    ) -> anyhow::Result<i64> {
        let session = self.seerr_session(media, None).await?;
        ensure!(
            session.identity.jellyfin_id == jellyfin_id,
            "Seerr account does not match Jellyfin"
        );
        Ok(session.identity.id)
    }

    pub(super) async fn seerr_request(
        &self,
        media: &Media,
        request: RequestBuilder,
        acting_as: Option<i64>,
    ) -> anyhow::Result<Response> {
        send_with_session(request, COOKIE, |rejected| async move {
            let session = self.seerr_session(media, rejected).await?;
            ensure!(
                acting_as.is_none_or(|user| user == session.identity.id),
                "Seerr request does not match the signed-in account"
            );
            Ok(session.header)
        })
        .await
        .context("Seerr request failed")
    }
}

impl Media {
    pub(super) fn jellyfin_device_id(&self) -> &str {
        self.personal
            .as_ref()
            .map_or("alles-server", |personal| personal.device_id.as_str())
    }

    pub(super) async fn jellyfin_request(
        &self,
        request: RequestBuilder,
    ) -> anyhow::Result<Response> {
        if let Some(personal) = &self.personal {
            return send_with_session(request, AUTHORIZATION, |rejected| async move {
                Ok(personal.jellyfin_session(self, rejected).await?.header)
            })
            .await
            .context("Jellyfin request failed");
        }
        let key = self
            .jellyfin
            .as_ref()
            .and_then(|service| service.key.as_deref())
            .context("missing Jellyfin API key")?;
        request
            .header(
                AUTHORIZATION,
                jellyfin_header(self.jellyfin_device_id(), Some(key))?,
            )
            .send()
            .await
            .context("Jellyfin unreachable")
    }
}

/// Only the caller that used the current rejected session replaces it.
async fn cached_session<T: Clone>(
    cache: &Mutex<Option<Session<T>>>,
    rejected: Option<HeaderValue>,
    login: impl Future<Output = anyhow::Result<Session<T>>>,
) -> anyhow::Result<Session<T>> {
    let mut current = cache.lock().await;
    if let Some(session) = current.as_ref()
        && rejected.as_ref() != Some(&session.header)
    {
        return Ok(session.clone());
    }
    *current = None;
    let session = login.await?;
    *current = Some(session.clone());
    Ok(session)
}

async fn send_with_session<F>(
    request: RequestBuilder,
    name: HeaderName,
    session: impl Fn(Option<HeaderValue>) -> F,
) -> anyhow::Result<Response>
where
    F: Future<Output = anyhow::Result<HeaderValue>>,
{
    let retry = request.try_clone().context("cannot retry media request")?;
    let header = session(None).await?;
    let response = request.header(name.clone(), header.clone()).send().await?;
    if response.status() != StatusCode::UNAUTHORIZED {
        return Ok(response);
    }
    drop(response);
    let header = session(Some(header)).await?;
    Ok(retry.header(name, header).send().await?)
}

fn jellyfin_header(device: &str, token: Option<&str>) -> anyhow::Result<HeaderValue> {
    let mut value = format!(
        "MediaBrowser Client=\"alles\", Device=\"alles-server\", DeviceId=\"{device}\", Version=\"{}\"",
        env!("CARGO_PKG_VERSION")
    );
    if let Some(token) = token {
        if token.contains(['"', '\\']) {
            bail!("invalid Jellyfin token");
        }
        value.push_str(", Token=\"");
        value.push_str(token);
        value.push('"');
    }
    sensitive_header(&value)
}

fn sensitive_header(value: &str) -> anyhow::Result<HeaderValue> {
    let mut header = HeaderValue::from_str(value).context("invalid media authentication header")?;
    header.set_sensitive(true);
    Ok(header)
}
