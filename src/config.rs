//! Server configuration: one TOML file. Secrets are never inline; every
//! credential is a `*_file` path (systemd credentials, SOPS secrets).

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
    pub home_assistant: Option<HomeAssistantConfig>,
    pub hermes: Option<HermesConfig>,
    #[serde(default)]
    pub shortcuts: Vec<Shortcut>,
    #[serde(default)]
    pub briefing: BriefingConfig,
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
    /// Personal Todoist API token; without it the user has no task connector.
    pub todoist_token_file: Option<PathBuf>,
    /// The user's Home Assistant `person.*` entity, for presence in briefings.
    pub person: Option<String>,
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
    /// `weather.*` entity for the briefing.
    pub weather_entity: Option<String>,
    /// Extra entities shown as briefing highlights, with a label.
    #[serde(default)]
    pub highlights: Vec<Highlight>,
    /// `person.*` entities for presence in the briefing.
    #[serde(default)]
    pub people: Vec<String>,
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
    pub api_key_file: PathBuf,
    #[serde(default = "default_hermes_model")]
    pub model: String,
    /// Let Hermes phrase the briefing summary (cached).
    #[serde(default)]
    pub briefing: bool,
}

#[derive(Debug, Clone, Deserialize, Default)]
#[serde(deny_unknown_fields)]
pub struct BriefingConfig {
    /// Minutes a Hermes-written summary stays valid.
    #[serde(default = "default_summary_minutes")]
    pub summary_minutes: u32,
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
    vec!["ntfy.sh".into(), "fcm.googleapis.com".into()]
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

    pub fn shortcuts_for(&self, username: &str) -> Vec<Shortcut> {
        self.shortcuts
            .iter()
            .filter(|s| s.users.is_empty() || s.users.iter().any(|u| u == username))
            .cloned()
            .collect()
    }
}

fn valid_id(id: &str) -> bool {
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
        assert!(!config.shortcuts_for("anika").is_empty());
    }

    #[test]
    fn rejects_bad_shortcut_ids() {
        assert!(valid_id("good-night"));
        assert!(!valid_id("Good Night"));
        assert!(!valid_id(""));
    }
}
