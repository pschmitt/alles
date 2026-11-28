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
    /// One client per named credential set; users are mapped to them.
    pub home_assistants: Arc<HashMap<String, Arc<HomeAssistant>>>,
    pub hermeses: Arc<HashMap<String, Arc<Hermes>>>,
    pub todoists: Arc<HashMap<String, Arc<Todoist>>>,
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
        let mut home_assistants = HashMap::new();
        for (name, ha) in &config.home_assistant {
            home_assistants.insert(
                name.clone(),
                Arc::new(HomeAssistant::new(name, ha, read_secret(&ha.token_file)?)?),
            );
        }
        let mut hermeses = HashMap::new();
        for (name, h) in &config.hermes {
            hermeses.insert(
                name.clone(),
                Arc::new(Hermes::new(h, read_secret(&h.api_key_file)?)?),
            );
        }
        let mut todoists = HashMap::new();
        for (name, t) in &config.todoist {
            todoists.insert(
                name.clone(),
                Arc::new(Todoist::new(read_secret(&t.token_file)?)?),
            );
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
            home_assistants: Arc::new(home_assistants),
            hermeses: Arc::new(hermeses),
            todoists: Arc::new(todoists),
            summaries: SummaryCache::default(),
            service_token,
        })
    }

    /// Home Assistant's live subscription and the periodic Todoist refresh
    /// that turns upstream changes into events and background pushes.
    pub fn spawn_background_tasks(&self) {
        for (name, ha) in self.home_assistants.iter() {
            let watched = crate::snapshot::watched_entities(&self.config, name);
            tokio::spawn(ha.clone().run(watched, self.clone()));
        }
        for (name, client) in self.todoists.iter() {
            tokio::spawn(crate::connectors::todoist::watch(
                name.clone(),
                client.clone(),
                self.clone(),
            ));
        }
        tokio::spawn(crate::auth::prune_sessions(self.db.clone()));
        tokio::spawn(crate::admin::prune_expired(self.db.clone()));
        tokio::spawn(crate::push::prune_notifications(self.db.clone()));
    }

    pub fn home_assistant_for(&self, username: &str) -> Option<&Arc<HomeAssistant>> {
        let name = self.config.users.get(username)?.home_assistant.as_ref()?;
        self.home_assistants.get(name)
    }

    pub fn todoist_for(&self, username: &str) -> Option<&Arc<Todoist>> {
        let name = self.config.users.get(username)?.todoist.as_ref()?;
        self.todoists.get(name)
    }

    pub fn hermes_for(&self, username: &str) -> Option<&Arc<Hermes>> {
        let name = self.config.users.get(username)?.hermes.as_ref()?;
        self.hermeses.get(name)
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
