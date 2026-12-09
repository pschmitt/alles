//! Server configuration: one TOML file. Secrets are never inline; every
//! credential is a `*_file` path (systemd credentials, SOPS secrets).
//!
//! Connectors are named credential sets (`[home_assistant.<name>]`,
//! `[todoist.<name>]`, `[hermes.<name>]`, `[media.<name>]`, `[nextcloud.<name>]`). Each user maps to the sets they
//! use, so every user gets their own experience and the app never holds or
//! chooses upstream credentials.

use std::collections::BTreeMap;
use std::net::SocketAddr;
use std::path::{Path, PathBuf};

use anyhow::{Context, bail};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Config {
    /// Socket the HTTP server binds.
    #[serde(default = "default_listen")]
    pub listen: SocketAddr,
    /// Public base URL, e.g. `https://alles.example.org`. Used for the OIDC
    /// callback.
    pub public_url: url::Url,
    /// SQLite database file.
    #[serde(default = "default_database")]
    pub database: PathBuf,
    /// IANA time zone for "today" in briefings and task lists.
    #[serde(default = "default_timezone")]
    pub timezone: String,
    pub oidc: OidcConfig,
    /// Who may sign in, keyed by the OIDC `preferred_username`.
    #[serde(default)]
    pub users: BTreeMap<String, UserConfig>,
    /// More users from a TOML file of `[<username>]` tables, read at start.
    /// Keeps names and token paths out of a world-readable config.
    pub users_file: Option<PathBuf>,
    #[serde(default)]
    pub push: PushConfig,
    #[serde(default)]
    pub sentry: SentryConfig,
    /// Named Home Assistant connections.
    #[serde(default)]
    pub home_assistant: BTreeMap<String, HomeAssistantConfig>,
    /// Named Todoist accounts.
    #[serde(default)]
    pub todoist: BTreeMap<String, TodoistConfig>,
    /// Named Hermes (OpenAI-compatible) endpoints.
    #[serde(default)]
    pub hermes: BTreeMap<String, HermesConfig>,
    /// Named media stacks for the TV tab (Jellyfin, Seerr, Transmission,
    /// Sonarr, Radarr; each optional).
    #[serde(default)]
    pub media: BTreeMap<String, MediaConfig>,
    /// Named Nextcloud servers for the Files tab; every user signs in with
    /// their own account.
    #[serde(default)]
    pub nextcloud: BTreeMap<String, NextcloudConfig>,
    pub stash: Option<StashConfig>,
    #[serde(default)]
    pub shortcuts: Vec<Shortcut>,
    /// Ignored (see [`BriefingConfig`]); kept so existing configs still load.
    #[serde(default)]
    #[allow(dead_code)]
    pub briefing: BriefingConfig,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct SentryConfig {
    pub server_dsn_file: Option<PathBuf>,
    pub web_dsn_file: Option<PathBuf>,
    pub android_dsn_file: Option<PathBuf>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct StashConfig {
    pub url: url::Url,
    pub api_key_file: PathBuf,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct OidcConfig {
    pub issuer: String,
    pub client_id: String,
    pub client_secret_file: PathBuf,
    /// Native redirect URIs the app may ask to return to.
    #[serde(default = "default_native_redirects")]
    pub native_redirect_uris: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct UserConfig {
    pub display_name: String,
    #[serde(default)]
    pub admin: bool,
    /// Name of the `[home_assistant.<name>]` connection this user acts through.
    pub home_assistant: Option<String>,
    /// A long-lived token of this user's own Home Assistant account. Service
    /// calls made for them use it, so Home Assistant attributes them to that
    /// person; without it they use the connection's token.
    pub home_assistant_token_file: Option<PathBuf>,
    /// Name of the user's `[todoist.<name>]` account.
    pub todoist: Option<String>,
    #[serde(default)]
    pub todoist_groceries_only: bool,
    /// Name of the `[hermes.<name>]` endpoint the user chats with.
    pub hermes: Option<String>,
    /// Name of the `[media.<name>]` stack behind the user's TV tab.
    pub media: Option<String>,
    /// The user's Jellyfin (and Seerr) account name; defaults to the
    /// username. What they watch and request is theirs.
    pub jellyfin_user: Option<String>,
    /// Name of the `[nextcloud.<name>]` server behind the user's Files tab.
    pub nextcloud: Option<String>,
    /// The user's Nextcloud account name; defaults to the username.
    pub nextcloud_user: Option<String>,
    /// An app password of the user's own Nextcloud account (Settings →
    /// Security → Devices & sessions). Required with `nextcloud`.
    pub nextcloud_password_file: Option<PathBuf>,
    /// The user's own `person.*` entity, for presence in briefings.
    pub person: Option<String>,
    /// `weather.*` entity for this user's briefing.
    pub weather_entity: Option<String>,
    /// Entities shown in this user's briefing, with a label.
    #[serde(default)]
    pub highlights: Vec<Highlight>,
    /// More `person.*` entities for this user's briefing (people without an
    /// alles account).
    #[serde(default)]
    pub people: Vec<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct PushConfig {
    /// VAPID `sub` claim (`mailto:` or `https:`).
    pub subject: Option<String>,
    /// Hosts (and their subdomains) push endpoints may live on. UnifiedPush
    /// distributors register arbitrary URLs, so the server only ever posts
    /// to these.
    #[serde(default = "default_push_hosts")]
    pub allowed_hosts: Vec<String>,
    /// Bearer token that lets automations (Home Assistant, Hermes) send
    /// notifications through `POST /api/v1/notify`.
    pub service_token_file: Option<PathBuf>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct HomeAssistantConfig {
    pub url: url::Url,
    pub token_file: PathBuf,
}

/// One media stack. The API keys stay on the server; apps only ever talk to
/// alles.
#[derive(Debug, Clone, Default, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct MediaConfig {
    /// A file of `Name: value` lines sent as headers to every service of
    /// this stack, for example the secret header that lets server-to-server
    /// calls past an authenticating proxy.
    pub headers_file: Option<PathBuf>,
    /// JSON file with `username` and `password` for a personal Jellyfin login.
    /// Jellyfin and Seerr use their own sessions for this account.
    pub user_login_file: Option<PathBuf>,
    pub jellyfin: Option<MediaService>,
    pub seerr: Option<MediaService>,
    pub sonarr: Option<MediaService>,
    pub radarr: Option<MediaService>,
    pub transmission: Option<TransmissionConfig>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct MediaService {
    /// Where alles reaches the service.
    pub url: url::Url,
    pub api_key_file: PathBuf,
    /// Where people's browsers and phones reach it, for links and images
    /// (defaults to `url`).
    pub public_url: Option<url::Url>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct TransmissionConfig {
    /// The RPC endpoint, e.g. `https://torrents.example.org/transmission/rpc`.
    pub url: url::Url,
    pub username_file: Option<PathBuf>,
    pub password_file: Option<PathBuf>,
}

/// A Nextcloud server. It holds no credentials: users bring their own.
#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct NextcloudConfig {
    /// Where alles reaches it, e.g. `https://cloud.example.org`.
    pub url: url::Url,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct TodoistConfig {
    pub token_file: PathBuf,
    pub groceries_project_id: Option<String>,
    pub groceries_project_id_file: Option<PathBuf>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Highlight {
    pub entity_id: String,
    pub label: String,
    #[serde(default)]
    pub icon: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct HermesConfig {
    /// OpenAI-compatible base URL, e.g. `http://127.0.0.1:8642/v1`.
    pub base_url: url::Url,
    /// Absolute directory shared with the Hermes agent for original chat uploads.
    pub attachment_directory: Option<PathBuf>,
    pub api_key_file: PathBuf,
    #[serde(default = "default_hermes_model")]
    pub model: String,
    /// Ignored: Hermes no longer phrases the briefing summary. Kept so
    /// existing configs still load.
    #[serde(default)]
    #[allow(dead_code)]
    pub briefing: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct BriefingConfig {
    /// Ignored since the briefing summary is plain facts. Kept so existing
    /// configs still load.
    #[serde(default = "default_summary_minutes")]
    #[allow(dead_code)]
    pub summary_minutes: u32,
}

// Not derived: a config without a `[briefing]` section must get the same
// defaults as an empty one (a derived Default gave 0 minutes, so every
// snapshot asked Hermes again, and each answer triggered another snapshot).
impl Default for BriefingConfig {
    fn default() -> Self {
        Self {
            summary_minutes: default_summary_minutes(),
        }
    }
}

/// A one-tap action shown in the app and published as an Android shortcut.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(deny_unknown_fields, rename_all(serialize = "camelCase"))]
pub struct Shortcut {
    pub id: String,
    pub title: String,
    #[serde(default)]
    pub subtitle: Option<String>,
    /// Icon name the app maps to a glyph (`moon`, `bulb`, `coffee`, ...).
    #[serde(default = "default_icon")]
    pub icon: String,
    /// Palette slot: `lime`, `coral`, `sky`, `sun` or `surface`.
    #[serde(default = "default_color")]
    pub color: String,
    /// Shown in the Today screen's quick row.
    #[serde(default)]
    pub pinned: bool,
    /// Asks before running it (a tap, a launcher shortcut, Quick Settings).
    #[serde(default)]
    pub confirm: bool,
    /// Only these users see it; empty = everyone.
    #[serde(default)]
    pub users: Vec<String>,
    /// Entity whose state the tile shows (for example the light it toggles).
    #[serde(default)]
    pub state_entity: Option<String>,
    pub action: ShortcutAction,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(tag = "kind", rename_all = "snake_case", deny_unknown_fields)]
pub enum ShortcutAction {
    /// `script.turn_on` for a script entity.
    Script { entity_id: String },
    /// `scene.turn_on`.
    Scene { entity_id: String },
    /// `homeassistant.toggle` for any toggleable entity.
    Toggle { entity_id: String },
    /// Any Home Assistant service call.
    Service {
        domain: String,
        service: String,
        #[serde(default)]
        data: serde_json::Value,
    },
    /// Todoist quick add with natural-language text.
    TodoistQuickAdd { text: String },
}

fn default_listen() -> SocketAddr {
    SocketAddr::from(([127, 0, 0, 1], 7781))
}
fn default_database() -> PathBuf {
    PathBuf::from("/var/lib/alles/alles.sqlite3")
}
fn default_timezone() -> String {
    "Europe/Berlin".into()
}
fn default_native_redirects() -> Vec<String> {
    vec!["alles://auth".into()]
}
fn default_push_hosts() -> Vec<String> {
    [
        "ntfy.sh",
        "fcm.googleapis.com",
        "push.services.mozilla.com",
        "push.apple.com",
    ]
    .into_iter()
    .map(str::to_owned)
    .collect()
}
fn default_hermes_model() -> String {
    "hermes-agent".into()
}
fn default_summary_minutes() -> u32 {
    30
}
fn default_icon() -> String {
    "bolt".into()
}
fn default_color() -> String {
    "surface".into()
}

impl Config {
    pub fn load(path: &Path) -> anyhow::Result<Self> {
        let text = std::fs::read_to_string(path)
            .with_context(|| format!("reading config {}", path.display()))?;
        let mut config: Config =
            toml::from_str(&text).with_context(|| format!("parsing config {}", path.display()))?;
        if let Some(users_file) = &config.users_file {
            let text = std::fs::read_to_string(users_file)
                .with_context(|| format!("reading users file {}", users_file.display()))?;
            let users: BTreeMap<String, UserConfig> = toml::from_str(&text)
                .with_context(|| format!("parsing users file {}", users_file.display()))?;
            config.users.extend(users);
        }
        config.validate()?;
        Ok(config)
    }

    pub fn validate(&self) -> anyhow::Result<()> {
        for connector in self.hermes.values() {
            if let Some(root) = &connector.attachment_directory
                && (!root.is_absolute() || root.to_str().is_none())
            {
                bail!("Hermes attachment_directory must be an absolute UTF-8 path");
            }
        }

        for (name, account) in &self.todoist {
            if account.groceries_project_id.is_some() && account.groceries_project_id_file.is_some()
            {
                bail!("config: Todoist account {name} has two groceries project ID sources");
            }
        }
        if self.users.is_empty() {
            bail!("config: at least one user is required");
        }
        jiff::tz::TimeZone::get(&self.timezone)
            .with_context(|| format!("config: unknown timezone {}", self.timezone))?;
        let mut seen = std::collections::HashSet::new();
        for shortcut in &self.shortcuts {
            if !seen.insert(&shortcut.id) {
                bail!("config: duplicate shortcut id {}", shortcut.id);
            }
            if !valid_id(&shortcut.id) {
                bail!(
                    "config: shortcut id {} must match [a-z0-9-]{{1,64}}",
                    shortcut.id
                );
            }
            for user in &shortcut.users {
                if !self.users.contains_key(user) {
                    bail!("config: shortcut {} names unknown user {user}", shortcut.id);
                }
            }
        }
        for (name, user) in &self.users {
            let check = |kind: &str, set: Option<&String>, known: bool| match set {
                Some(set) if !known => bail!("config: user {name} uses unknown {kind} {set}"),
                _ => Ok(()),
            };
            check(
                "home_assistant",
                user.home_assistant.as_ref(),
                user.home_assistant
                    .as_ref()
                    .is_some_and(|n| self.home_assistant.contains_key(n)),
            )?;
            check(
                "todoist",
                user.todoist.as_ref(),
                user.todoist
                    .as_ref()
                    .is_some_and(|n| self.todoist.contains_key(n)),
            )?;
            let groceries = user
                .todoist
                .as_ref()
                .and_then(|account| self.todoist.get(account))
                .is_some_and(|account| {
                    account.groceries_project_id.is_some()
                        || account.groceries_project_id_file.is_some()
                });
            if user.todoist_groceries_only && !groceries {
                bail!("config: user {name} needs a Todoist groceries project");
            }
            check(
                "hermes",
                user.hermes.as_ref(),
                user.hermes
                    .as_ref()
                    .is_some_and(|n| self.hermes.contains_key(n)),
            )?;
            check(
                "media",
                user.media.as_ref(),
                user.media
                    .as_ref()
                    .is_some_and(|n| self.media.contains_key(n)),
            )?;
        }
        for uri in &self.oidc.native_redirect_uris {
            url::Url::parse(uri).with_context(|| format!("config: bad redirect URI {uri}"))?;
        }
        Ok(())
    }

    pub fn callback_url(&self) -> String {
        let mut url = self.public_url.clone();
        url.set_path("/auth/callback");
        url.to_string()
    }

    /// Users mapped to the Home Assistant connection `name`.
    pub fn users_of_home_assistant<'a>(
        &'a self,
        name: &'a str,
    ) -> impl Iterator<Item = &'a str> + 'a {
        self.users
            .iter()
            .filter(move |(_, u)| u.home_assistant.as_deref() == Some(name))
            .map(|(n, _)| n.as_str())
    }

    /// Users mapped to the Todoist account `name`.
    pub fn users_of_todoist<'a>(&'a self, name: &'a str) -> impl Iterator<Item = &'a str> + 'a {
        self.users
            .iter()
            .filter(move |(_, u)| u.todoist.as_deref() == Some(name))
            .map(|(n, _)| n.as_str())
    }

    pub fn shortcuts_for(&self, username: &str) -> Vec<Shortcut> {
        self.shortcuts
            .iter()
            .filter(|s| s.users.is_empty() || s.users.iter().any(|u| u == username))
            .cloned()
            .collect()
    }
}

pub fn valid_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 64
        && id
            .bytes()
            .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-')
}

/// Read a secret file, trimming the trailing newline editors and SOPS add.
pub fn read_secret(path: &Path) -> anyhow::Result<String> {
    let value = std::fs::read_to_string(path)
        .with_context(|| format!("reading secret {}", path.display()))?;
    let value = value.trim().to_owned();
    if value.is_empty() {
        bail!("secret {} is empty", path.display());
    }
    Ok(value)
}

#[cfg(test)]
mod tests {
    #[test]
    fn briefing_defaults_without_a_section() {
        assert_eq!(BriefingConfig::default().summary_minutes, 30);
        let parsed: BriefingConfig = toml::from_str("").unwrap();
        assert_eq!(parsed.summary_minutes, 30);
    }

    use super::*;

    pub const EXAMPLE: &str = include_str!("../examples/config.toml");

    #[test]
    fn example_config_parses() {
        let config: Config = toml::from_str(EXAMPLE).expect("example parses");
        config.validate().expect("example validates");
        assert_eq!(
            config.callback_url(),
            "https://alles.example.org/auth/callback"
        );
        assert!(!config.shortcuts_for("bob").is_empty());
        assert_eq!(config.users_of_home_assistant("home").count(), 2);
        assert_eq!(
            config.users_of_todoist("alice").collect::<Vec<_>>(),
            ["alice"]
        );
    }

    #[test]
    fn rejects_unknown_credential_sets() {
        let broken = EXAMPLE.replace("todoist = \"alice\"", "todoist = \"nobody\"");
        let config: Config = toml::from_str(&broken).unwrap();
        assert!(config.validate().is_err());
    }

    #[test]
    fn rejects_bad_shortcut_ids() {
        assert!(valid_id("good-night"));
        assert!(!valid_id("Good Night"));
        assert!(!valid_id(""));
    }
}
