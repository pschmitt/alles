use std::collections::HashMap;
use std::sync::Arc;

use anyhow::Context as _;
use sqlx::SqlitePool;

use crate::auth::{HandoffStore, oidc::Provider};
use crate::config::{Config, read_secret};
use crate::connectors::{
    hermes::Hermes,
    home_assistant::HomeAssistant,
    media::Media,
    nextcloud::{Login, Nextcloud},
    todoist::Todoist,
};
use crate::events::Hub;
use crate::push::Pusher;

#[derive(Clone)]
pub struct AppState {
    pub config: Arc<Config>,
    pub timezone: jiff::tz::TimeZone,
    pub db: SqlitePool,
    pub running_actions: crate::actions::Running,
    pub hub: Hub,
    pub oidc: Arc<Provider>,
    pub handoffs: HandoffStore,
    pub push: Arc<Pusher>,
    /// One client per named credential set; users are mapped to them.
    pub home_assistants: Arc<HashMap<String, Arc<HomeAssistant>>>,
    /// Users' own Home Assistant tokens, so calls are attributed to them.
    pub home_assistant_tokens: Arc<HashMap<String, String>>,
    pub hermeses: Arc<HashMap<String, Arc<Hermes>>>,
    pub todoists: Arc<HashMap<String, Arc<Todoist>>>,
    pub medias: Arc<HashMap<String, Arc<Media>>>,
    pub nextclouds: Arc<HashMap<String, Arc<Nextcloud>>>,
    /// Users' own Nextcloud accounts.
    pub nextcloud_logins: Arc<HashMap<String, Arc<Login>>>,
    pub stash: Option<Arc<crate::stash::Stash>>,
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
        let mut home_assistant_tokens = HashMap::new();
        for (username, user) in &config.users {
            match (&user.home_assistant, &user.home_assistant_token_file) {
                (Some(_), Some(file)) => {
                    home_assistant_tokens.insert(username.clone(), read_secret(file)?);
                }
                (Some(connection), None) => tracing::warn!(
                    user = %username,
                    connection = %connection,
                    "no home_assistant_token_file: Home Assistant attributes this user's actions to the connection's account"
                ),
                _ => {}
            }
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
            let groceries_project = match &t.groceries_project_id_file {
                Some(path) => Some(read_secret(path)?),
                None => t.groceries_project_id.clone(),
            };
            todoists.insert(
                name.clone(),
                Arc::new(Todoist::new(
                    read_secret(&t.token_file)?,
                    groceries_project,
                )?),
            );
        }
        let mut medias = HashMap::new();
        for (name, m) in &config.media {
            medias.insert(
                name.clone(),
                Arc::new(Media::new(m).with_context(|| format!("media.{name}"))?),
            );
        }
        for (username, user) in &config.users {
            let Some(media) = user.media.as_ref().and_then(|name| medias.get(name)) else {
                continue;
            };
            anyhow::ensure!(
                media.allows_user(user.jellyfin_user.as_deref().unwrap_or(username)),
                "users.{username}: Jellyfin username does not match the media stack login"
            );
        }
        let mut nextclouds = HashMap::new();
        for (name, n) in &config.nextcloud {
            nextclouds.insert(
                name.clone(),
                Arc::new(Nextcloud::new(n).with_context(|| format!("nextcloud.{name}"))?),
            );
        }
        let mut nextcloud_logins = HashMap::new();
        for (username, user) in &config.users {
            let Some(name) = &user.nextcloud else {
                continue;
            };
            anyhow::ensure!(
                nextclouds.contains_key(name),
                "users.{username}: no [nextcloud.{name}]"
            );
            let file = user.nextcloud_password_file.as_ref().with_context(|| {
                format!("users.{username}: nextcloud needs nextcloud_password_file")
            })?;
            nextcloud_logins.insert(
                username.clone(),
                Arc::new(Login {
                    user: user
                        .nextcloud_user
                        .clone()
                        .unwrap_or_else(|| username.clone()),
                    password: read_secret(file)?,
                }),
            );
        }
        let service_token = config
            .push
            .service_token_file
            .as_deref()
            .map(read_secret)
            .transpose()?
            .map(Arc::from);
        let stash = config
            .stash
            .as_ref()
            .map(crate::stash::Stash::new)
            .transpose()?;
        Ok(Self {
            stash: stash.map(Arc::new),
            config: Arc::new(config),
            timezone,
            db,
            running_actions: Default::default(),
            hub,
            oidc,
            handoffs: HandoffStore::default(),
            push,
            home_assistants: Arc::new(home_assistants),
            home_assistant_tokens: Arc::new(home_assistant_tokens),
            hermeses: Arc::new(hermeses),
            todoists: Arc::new(todoists),
            medias: Arc::new(medias),
            nextclouds: Arc::new(nextclouds),
            nextcloud_logins: Arc::new(nextcloud_logins),
            service_token,
        })
    }

    /// Home Assistant's live subscription and the periodic Todoist refresh
    /// that turns upstream changes into events and background pushes.
    pub fn spawn_background_tasks(&self) {
        for (name, ha) in self.home_assistants.iter() {
            let (name, ha, app) = (name.clone(), ha.clone(), self.clone());
            tokio::spawn(async move {
                match crate::snapshot::watched_entities(&app, &name).await {
                    Ok(watched) => ha.set_watched(watched).await,
                    Err(error) => {
                        tracing::error!(connection = %name, error = %error, "could not load watched entities")
                    }
                }
                ha.run(app).await;
            });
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

    /// The user's own Home Assistant token, if one is configured.
    pub fn home_assistant_token_for(&self, username: &str) -> Option<&str> {
        self.home_assistant_tokens.get(username).map(String::as_str)
    }

    pub fn todoist_for(&self, username: &str) -> Option<&Arc<Todoist>> {
        let name = self.config.users.get(username)?.todoist.as_ref()?;
        self.todoists.get(name)
    }

    pub fn groceries_only(&self, username: &str) -> bool {
        self.config
            .users
            .get(username)
            .is_some_and(|user| user.todoist_groceries_only)
    }

    /// The user's Nextcloud server and their own login there.
    pub fn nextcloud_for(&self, username: &str) -> Option<(&Arc<Nextcloud>, &Arc<Login>)> {
        let name = self.config.users.get(username)?.nextcloud.as_ref()?;
        Some((
            self.nextclouds.get(name)?,
            self.nextcloud_logins.get(username)?,
        ))
    }

    pub fn media_for(&self, username: &str) -> Option<&Arc<Media>> {
        let name = self.config.users.get(username)?.media.as_ref()?;
        self.medias.get(name)
    }

    /// The user's Jellyfin and Seerr account name.
    pub fn jellyfin_user<'a>(&'a self, username: &'a str) -> &'a str {
        self.config
            .users
            .get(username)
            .and_then(|u| u.jellyfin_user.as_deref())
            .unwrap_or(username)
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
