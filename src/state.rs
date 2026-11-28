use std::collections::HashMap;
use std::sync::Arc;

use sqlx::SqlitePool;

use crate::auth::{HandoffStore, oidc::Provider};
use crate::briefing::SummaryCache;
use crate::config::{Config, read_secret};
use crate::connectors::{hermes::Hermes, home_assistant::HomeAssistant, todoist::Todoist};
use crate::events::Hub;
use crate::push::Pusher;

#[derive(Clone)]
pub struct AppState {
    pub config: Arc<Config>,
    pub timezone: jiff::tz::TimeZone,
    pub db: SqlitePool,
    pub hub: Hub,
    pub oidc: Arc<Provider>,
    pub handoffs: HandoffStore,
    pub push: Arc<Pusher>,
    pub home_assistant: Option<Arc<HomeAssistant>>,
    pub hermes: Option<Arc<Hermes>>,
    /// Per-user Todoist clients.
    pub todoist: Arc<HashMap<String, Arc<Todoist>>>,
    pub summaries: SummaryCache,
    pub service_token: Option<Arc<str>>,
}

impl AppState {
    pub async fn build(config: Config) -> anyhow::Result<Self> {
        let timezone = jiff::tz::TimeZone::get(&config.timezone)?;
        let db = crate::db::connect(&config.database).await?;
        let hub = Hub::default();
        let oidc = Arc::new(Provider::new(
            &config.oidc,
            read_secret(&config.oidc.client_secret_file)?,
            config.callback_url(),
        )?);
        let push = Arc::new(Pusher::new(&config.push, db.clone())?);
        let home_assistant = match &config.home_assistant {
            Some(ha) => Some(Arc::new(HomeAssistant::new(
                ha,
                read_secret(&ha.token_file)?,
            )?)),
            None => None,
        };
        let hermes = match &config.hermes {
            Some(h) => Some(Arc::new(Hermes::new(h, read_secret(&h.api_key_file)?)?)),
            None => None,
        };
        let mut todoist = HashMap::new();
        for (username, user) in &config.users {
            if let Some(path) = &user.todoist_token_file {
                todoist.insert(
                    username.clone(),
                    Arc::new(Todoist::new(read_secret(path)?)?),
                );
            }
        }
        let service_token = config
            .push
            .service_token_file
            .as_deref()
            .map(read_secret)
            .transpose()?
            .map(Arc::from);
        Ok(Self {
            config: Arc::new(config),
            timezone,
            db,
            hub,
            oidc,
            handoffs: HandoffStore::default(),
            push,
            home_assistant,
            hermes,
            todoist: Arc::new(todoist),
            summaries: SummaryCache::default(),
            service_token,
        })
    }

    /// Home Assistant's live subscription and the periodic Todoist refresh
    /// that turns upstream changes into events and background pushes.
    pub fn spawn_background_tasks(&self) {
        if let Some(ha) = &self.home_assistant {
            let watched = crate::snapshot::watched_entities(&self.config);
            tokio::spawn(ha.clone().run(watched, self.clone()));
        }
        for (username, client) in self.todoist.iter() {
            tokio::spawn(crate::connectors::todoist::watch(
                username.clone(),
                client.clone(),
                self.clone(),
            ));
        }
        tokio::spawn(crate::auth::prune_sessions(self.db.clone()));
    }

    /// Tell a user's devices that their snapshot changed: live over SSE, and
    /// as a silent background push when none of them is connected.
    pub async fn snapshot_changed(&self, username: &str, reason: &str) {
        self.hub.to_user(
            username,
            crate::events::Event::SnapshotChanged {
                reason: reason.to_owned(),
            },
        );
        if !self.hub.is_live(username) {
            self.push
                .send_to_user(username, &crate::push::Payload::sync(reason))
                .await;
        }
    }
}
