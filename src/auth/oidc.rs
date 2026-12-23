//! Confidential authorization-code + PKCE client for the OIDC provider
//! (Kanidm). Discovery is lazy and retried, so the server starts even when
//! the provider is briefly down.

use std::future::Future;
use std::io;
use std::pin::Pin;
use std::time::Duration;

use anyhow::{Context, anyhow};
use openidconnect::core::{CoreClient, CoreProviderMetadata, CoreResponseType};
use openidconnect::{
    AsyncHttpClient, AuthType, AuthenticationFlow, AuthorizationCode, ClientId, ClientSecret,
    CsrfToken, EndpointMaybeSet, EndpointNotSet, EndpointSet, HttpRequest, HttpResponse, IssuerUrl,
    Nonce, OAuth2TokenResponse, PkceCodeChallenge, PkceCodeVerifier, RedirectUrl, Scope,
    TokenResponse,
};
use tokio::sync::OnceCell;

use crate::config::OidcConfig;

const HTTP_TIMEOUT: Duration = Duration::from_secs(10);
const MAX_RESPONSE_BYTES: usize = 1024 * 1024;

type DiscoveredClient = CoreClient<
    EndpointSet,
    EndpointNotSet,
    EndpointNotSet,
    EndpointNotSet,
    EndpointMaybeSet,
    EndpointMaybeSet,
>;

/// Who signed in, as the provider vouched for it.
#[derive(Debug, Clone)]
pub struct Identity {
    pub subject: String,
    pub username: String,
    pub email: Option<String>,
}

/// Values to keep until the callback.
pub struct Started {
    pub url: url::Url,
    pub state: String,
    pub nonce: String,
    pub verifier: String,
}

pub struct Provider {
    issuer: IssuerUrl,
    client_id: String,
    client_secret: String,
    redirect: RedirectUrl,
    http: Http,
    client: OnceCell<DiscoveredClient>,
}

impl Provider {
    pub fn new(
        config: &OidcConfig,
        client_secret: String,
        callback: String,
    ) -> anyhow::Result<Self> {
        Ok(Self {
            issuer: IssuerUrl::new(config.issuer.clone()).context("oidc issuer URL")?,
            client_id: config.client_id.clone(),
            client_secret,
            redirect: RedirectUrl::new(callback).context("oidc callback URL")?,
            http: Http::new()?,
            client: OnceCell::new(),
        })
    }

    async fn client(&self) -> anyhow::Result<&DiscoveredClient> {
        self.client
            .get_or_try_init(|| async {
                let metadata =
                    CoreProviderMetadata::discover_async(self.issuer.clone(), &self.http)
                        .await
                        .map_err(|e| anyhow!("OIDC discovery failed: {e}"))?;
                Ok::<_, anyhow::Error>(
                    CoreClient::from_provider_metadata(
                        metadata,
                        ClientId::new(self.client_id.clone()),
                        Some(ClientSecret::new(self.client_secret.clone())),
                    )
                    .set_auth_type(AuthType::BasicAuth)
                    .set_redirect_uri(self.redirect.clone()),
                )
            })
            .await
    }

    pub async fn start(&self) -> anyhow::Result<Started> {
        let client = self.client().await?;
        let (challenge, verifier) = PkceCodeChallenge::new_random_sha256();
        let (url, state, nonce) = client
            .authorize_url(
                AuthenticationFlow::<CoreResponseType>::AuthorizationCode,
                CsrfToken::new_random,
                Nonce::new_random,
            )
            .add_scope(Scope::new("email".into()))
            .add_scope(Scope::new("profile".into()))
            .add_scope(Scope::new("groups".into()))
            .set_pkce_challenge(challenge)
            .url();
        Ok(Started {
            url,
            state: state.secret().clone(),
            nonce: nonce.secret().clone(),
            verifier: verifier.secret().clone(),
        })
    }

    pub async fn finish(
        &self,
        code: &str,
        nonce: &str,
        verifier: &str,
    ) -> anyhow::Result<Identity> {
        let client = self.client().await?;
        let token = client
            .exchange_code(AuthorizationCode::new(code.to_owned()))
            .context("token endpoint missing")?
            .set_pkce_verifier(PkceCodeVerifier::new(verifier.to_owned()))
            .request_async(&self.http)
            .await
            .map_err(|e| anyhow!("code exchange failed: {e}"))?;
        let id_token = token.id_token().context("provider returned no ID token")?;
        let claims = id_token
            .claims(&client.id_token_verifier(), &Nonce::new(nonce.to_owned()))
            .map_err(|e| anyhow!("ID token rejected: {e}"))?;
        let subject = claims.subject().clone();

        // Kanidm sends the same claims in the ID token and in the userinfo
        // response; other providers may leave the profile out of the ID token.
        let userinfo: openidconnect::core::CoreUserInfoClaims = client
            .user_info(token.access_token().clone(), Some(subject.clone()))
            .context("userinfo endpoint missing")?
            .request_async(&self.http)
            .await
            .map_err(|e| anyhow!("userinfo failed: {e}"))?;
        let username = userinfo
            .preferred_username()
            .or(claims.preferred_username())
            .map(|u| u.as_str().to_owned())
            .context("provider sent no preferred_username")?;
        let email = userinfo
            .email()
            .or(claims.email())
            .map(|e| e.as_str().to_owned());
        Ok(Identity {
            subject: subject.as_str().to_owned(),
            username,
            email,
        })
    }
}

/// reqwest behind openidconnect's HTTP trait: no redirects, bounded bodies.
struct Http {
    client: reqwest::Client,
}

impl Http {
    fn new() -> anyhow::Result<Self> {
        Ok(Self {
            client: crate::util::http_client(|| {
                reqwest::Client::builder()
                    .redirect(reqwest::redirect::Policy::none())
                    .timeout(HTTP_TIMEOUT)
            }),
        })
    }
}

impl<'c> AsyncHttpClient<'c> for Http {
    type Error = io::Error;
    type Future = Pin<Box<dyn Future<Output = Result<HttpResponse, Self::Error>> + Send + 'c>>;

    fn call(&'c self, request: HttpRequest) -> Self::Future {
        Box::pin(async move {
            let request = reqwest::Request::try_from(request).map_err(io::Error::other)?;
            let mut response = self
                .client
                .execute(request)
                .await
                .map_err(io::Error::other)?;
            let mut builder = http::Response::builder()
                .status(response.status())
                .version(response.version());
            for (name, value) in response.headers() {
                builder = builder.header(name, value);
            }
            let mut body = Vec::new();
            while let Some(chunk) = response.chunk().await.map_err(io::Error::other)? {
                if body.len() + chunk.len() > MAX_RESPONSE_BYTES {
                    return Err(io::Error::other("OIDC response too large"));
                }
                body.extend_from_slice(&chunk);
            }
            builder.body(body).map_err(io::Error::other)
        })
    }
}
