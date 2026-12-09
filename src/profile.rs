//! Per-user profiles: everything a user can configure about their app (Home
//! tiles, settings, and future sections) as one versioned document.
//!
//! The user edits their own profile; admins can edit anyone's. Devices get
//! the profile in the snapshot, and a save tells the user's devices to
//! refresh (live over SSE, or with a silent push). The first read seeds the
//! profile from the TOML `[[shortcuts]]`; after that the database is the
//! source of truth.

use std::collections::HashSet;

use axum::extract::{Path, State};
use axum::routing::get;
use axum::{Json, Router};
use serde::{Deserialize, Serialize};

use crate::auth::CurrentUser;
use crate::config::{Shortcut, ShortcutAction, valid_id};
use crate::connectors::home_assistant::{is_identifier, valid_entity_id};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;
use crate::util::now_ms;

const MAX_TILES: usize = 100;
const COLORS: &[&str] = &["lime", "coral", "sky", "sun", "surface"];

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Profile {
    /// Home tiles, in display order.
    #[serde(default)]
    pub shortcuts: Vec<Tile>,
    #[serde(default)]
    pub bookmarks: Vec<Bookmark>,
    #[serde(default)]
    pub dashboard: Dashboard,
    #[serde(default)]
    pub today_dashboard: TodayDashboard,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub merged_dashboard: Option<MergedDashboard>,
    #[serde(default)]
    pub overview_cards: OverviewCards,
    #[serde(default)]
    pub dashboard_items: Vec<DashboardItem>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub home_layout: Option<HomeLayout>,
    #[serde(default)]
    pub settings: Settings,
    /// Which tabs the user gets and may change (see `access.rs`).
    #[serde(default)]
    pub tabs: crate::access::Tabs,
}

/// The order of Home sections and whether each appears on the dashboard.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(transparent)]
pub struct Dashboard([DashboardSection<HomeSection>; 2]);

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
struct DashboardSection<S> {
    section: S,
    visible: bool,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
enum HomeSection {
    Bookmarks,
    Shortcuts,
}

impl Default for Dashboard {
    fn default() -> Self {
        Self(
            [HomeSection::Bookmarks, HomeSection::Shortcuts].map(|section| DashboardSection {
                section,
                visible: true,
            }),
        )
    }
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(transparent)]
pub struct TodayDashboard([DashboardSection<TodaySection>; 6]);

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
enum TodaySection {
    Briefing,
    NextUp,
    Overview,
    QuickActions,
    AroundTheHouse,
    Bookmarks,
}

impl Default for TodayDashboard {
    fn default() -> Self {
        use TodaySection::*;
        Self(
            [
                Briefing,
                NextUp,
                Overview,
                QuickActions,
                AroundTheHouse,
                Bookmarks,
            ]
            .map(|section| DashboardSection {
                section,
                visible: true,
            }),
        )
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(transparent)]
pub struct MergedDashboard([MergedDashboardSection; 7]);

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
struct MergedDashboardSection {
    section: MergedSection,
    visible: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    title: Option<String>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(transparent)]
pub struct OverviewCards([DashboardSection<OverviewCard>; 3]);

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
enum OverviewCard {
    Weather,
    Tasks,
    PeopleAtHome,
}

impl Default for OverviewCards {
    fn default() -> Self {
        use OverviewCard::*;
        Self(
            [Weather, Tasks, PeopleAtHome].map(|section| DashboardSection {
                section,
                visible: true,
            }),
        )
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DashboardItem {
    kind: DashboardItemKind,
    id: String,
    group: HomeSection,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
enum DashboardItemKind {
    Bookmark,
    Shortcut,
}

/// The ordered dashboard sections and their independently placed cards.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(transparent)]
pub struct HomeLayout(Vec<HomeLayoutSection>);

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
struct HomeLayoutSection {
    id: String,
    kind: HomeSectionKind,
    title: String,
    visible: bool,
    /// Starts collapsed to its heading on Home.
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    collapsed: bool,
    /// How big the section's tiles are.
    #[serde(default, skip_serializing_if = "TileSize::is_regular")]
    size: TileSize,
    cards: Vec<HomeLayoutCard>,
}

#[derive(Debug, Clone, Copy, Default, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
enum TileSize {
    #[default]
    Regular,
    Compact,
    /// A square half of a compact tile: just the icon.
    Mini,
}

impl TileSize {
    fn is_regular(&self) -> bool {
        *self == Self::Regular
    }
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
enum HomeSectionKind {
    Briefing,
    NextUp,
    QuickActions,
    AroundTheHouse,
    Cards,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
struct HomeLayoutCard {
    kind: HomeCardKind,
    id: String,
    visible: bool,
    /// The tile's own size; without one it takes the section's.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    size: Option<TileSize>,
    /// Spans two columns.
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    wide: bool,
    /// Width and height in grid units (a phone row is four units across, a
    /// small tile one row high), 1 to 4 each. Newer than `size` and `wide`,
    /// which clients still write as the nearest preset for older apps.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    cols: Option<u8>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    rows: Option<u8>,
    /// The user's own label, icon and color for the tile; without them it
    /// shows its defaults (bookmarks and Home Assistant tiles keep theirs in
    /// their own editors).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    title: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    icon: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    color: Option<String>,
    /// Asks before the tile acts: Next up's check, Resume's play, a
    /// bookmark's open. Home Assistant tiles keep theirs on the tile.
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    confirm: bool,
    /// A group's tiles, shown in a folder when it is tapped. One level deep:
    /// a group holds no groups, and every tile is still placed once on Home.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    cards: Vec<HomeLayoutCard>,
    /// A group's tile size for its members, as a section's `size`: members
    /// without their own size take it. Without one they are regular (2×2).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    member_size: Option<TileSize>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
enum HomeCardKind {
    Bookmark,
    Shortcut,
    Overview,
    /// A `person.*` entity from the briefing: who is home.
    Person,
    /// A highlight entity from the briefing, such as the power draw.
    Highlight,
    /// Any Home Assistant sensor the user picked; it opens its history.
    Sensor,
    /// A folder of other tiles; the ID is the client's own (`group-…`).
    Group,
}

impl HomeLayoutCard {
    fn exists(&self, bookmarks: &[Bookmark], shortcuts: &[Tile]) -> bool {
        match self.kind {
            HomeCardKind::Bookmark => bookmarks.iter().any(|item| item.id == self.id),
            HomeCardKind::Shortcut => shortcuts.iter().any(|item| item.id == self.id),
            HomeCardKind::Overview => {
                matches!(
                    self.id.as_str(),
                    "briefing"
                        | "nextUp"
                        | "weather"
                        | "tasks"
                        | "peopleAtHome"
                        | "overdue"
                        | "groceries"
                        | "haSearch"
                        | "announcements"
                        | "resume"
                )
            }
            // People and highlights come from the server config, which can
            // change: keep any well-formed entity, clients skip missing ones.
            HomeCardKind::Person => self.id.starts_with("person.") && is_entity_id(&self.id),
            HomeCardKind::Highlight | HomeCardKind::Sensor => is_entity_id(&self.id),
            HomeCardKind::Group => {
                !self.id.is_empty()
                    && self.id.len() <= 80
                    && self
                        .id
                        .bytes()
                        .all(|byte| byte.is_ascii_alphanumeric() || byte == b'-')
            }
        }
    }

    /// Its label trimmed (an empty one is none), its icon and color known ones.
    fn validate_look(&mut self) -> ApiResult<()> {
        if let Some(title) = &mut self.title {
            *title = title.trim().to_owned();
            if title.chars().count() > 80 {
                return Err(ApiError::BadRequest(
                    "A tile label can have up to 80 characters.".into(),
                ));
            }
        }
        if self.title.as_deref() == Some("") {
            self.title = None;
        }
        if self.icon.as_deref().is_some_and(|icon| !valid_icon(icon)) {
            return Err(ApiError::BadRequest("Unknown tile icon.".into()));
        }
        if self
            .color
            .as_deref()
            .is_some_and(|color| !COLORS.contains(&color))
        {
            return Err(ApiError::BadRequest("Unknown tile color.".into()));
        }
        Ok(())
    }

    /// Drops the tiles that no longer exist, here and in a group.
    fn retain_existing(cards: &mut Vec<Self>, bookmarks: &[Bookmark], shortcuts: &[Tile]) {
        cards.retain(|card| card.exists(bookmarks, shortcuts));
        for card in cards {
            Self::retain_existing(&mut card.cards, bookmarks, shortcuts);
        }
    }
}

/// An app icon (`bulb`), `auto` (Home Assistant's icon for the entity) or
/// any Material Design Icon Home Assistant knows (`mdi:ceiling-light`).
fn valid_icon(icon: &str) -> bool {
    let mdi = icon.strip_prefix("mdi:");
    !icon.is_empty()
        && icon.len() <= 64
        && mdi.is_none_or(|name| crate::icons::path(name).is_some())
        && mdi
            .unwrap_or(icon)
            .bytes()
            .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'_' || b == b'-')
}

fn is_entity_id(id: &str) -> bool {
    id.len() <= 255
        && id.split_once('.').is_some_and(|(domain, object)| {
            !domain.is_empty()
                && !object.is_empty()
                && id.bytes().all(|byte| {
                    byte.is_ascii_lowercase()
                        || byte.is_ascii_digit()
                        || byte == b'_'
                        || byte == b'.'
                })
        })
}

impl HomeLayout {
    /// Every card on Home: the sections' and those inside groups.
    fn all_cards(&self) -> impl Iterator<Item = &HomeLayoutCard> {
        self.0
            .iter()
            .flat_map(|section| &section.cards)
            .flat_map(|card| std::iter::once(card).chain(&card.cards))
    }

    /// The entities of the sensor tiles, which Home Assistant must keep live.
    pub fn sensor_entities(&self) -> impl Iterator<Item = &str> {
        self.all_cards()
            .filter(|card| card.kind == HomeCardKind::Sensor)
            .map(|card| card.id.as_str())
    }

    fn validate(&mut self, bookmarks: &[Bookmark], shortcuts: &[Tile]) -> ApiResult<()> {
        // Custom looks first: labels trimmed (an empty one is none), known icons and colors.
        for card in self.0.iter_mut().flat_map(|section| &mut section.cards) {
            card.validate_look()?;
            for member in &mut card.cards {
                member.validate_look()?;
            }
        }
        let mut ids = HashSet::new();
        let mut panels = HashSet::new();
        let mut cards = HashSet::new();
        if self.0.len() > MAX_TILES {
            return Err(ApiError::BadRequest("Too many dashboard sections.".into()));
        }
        for section in &mut self.0 {
            section.title = section.title.trim().to_owned();
            if section.title.chars().count() > 80 {
                return Err(ApiError::BadRequest(
                    "Section titles must be 80 characters or fewer.".into(),
                ));
            }
            if section.id.is_empty()
                || section.id.len() > 80
                || !section
                    .id
                    .bytes()
                    .all(|byte| byte.is_ascii_alphanumeric() || byte == b'-')
                || !ids.insert(section.id.as_str())
                || (section.kind != HomeSectionKind::Cards && !panels.insert(section.kind))
            {
                return Err(ApiError::BadRequest(
                    "Use a unique ID for each dashboard section.".into(),
                ));
            }
            // A group holds tiles but no groups; other tiles hold nothing.
            if section.cards.iter().any(|card| {
                (card.kind != HomeCardKind::Group
                    && (!card.cards.is_empty() || card.member_size.is_some()))
                    || card.cards.len() > MAX_TILES
                    || card.cards.iter().any(|member| {
                        member.kind == HomeCardKind::Group || !member.cards.is_empty()
                    })
            }) {
                return Err(ApiError::BadRequest(
                    "A group holds tiles, not other groups.".into(),
                ));
            }
            if section
                .cards
                .iter()
                .flat_map(|card| std::iter::once(card).chain(&card.cards))
                .any(|card| {
                    !card.exists(bookmarks, shortcuts)
                        || !cards.insert((card.kind, card.id.as_str()))
                })
            {
                return Err(ApiError::BadRequest(
                    "Use each existing dashboard card at most once.".into(),
                ));
            }
            // A group's members too: they size in its folder as tiles on Home.
            if section
                .cards
                .iter()
                .flat_map(|card| std::iter::once(card).chain(&card.cards))
                .any(|card| {
                    [card.cols, card.rows]
                        .iter()
                        .flatten()
                        .any(|units| !(1..=4).contains(units))
                })
            {
                return Err(ApiError::BadRequest(
                    "Tiles are 1 to 4 units wide and high.".into(),
                ));
            }
        }
        Ok(())
    }
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
enum MergedSection {
    Briefing,
    NextUp,
    Overview,
    QuickActions,
    AroundTheHouse,
    Bookmarks,
    Shortcuts,
}

impl Profile {
    pub fn merged_dashboard(&self) -> MergedDashboard {
        self.merged_dashboard.clone().unwrap_or_else(|| {
            let [a, b, c, d, e, f] = self.today_dashboard.0.map(|entry| MergedDashboardSection {
                section: match entry.section {
                    TodaySection::Briefing => MergedSection::Briefing,
                    TodaySection::NextUp => MergedSection::NextUp,
                    TodaySection::Overview => MergedSection::Overview,
                    TodaySection::QuickActions => MergedSection::QuickActions,
                    TodaySection::AroundTheHouse => MergedSection::AroundTheHouse,
                    TodaySection::Bookmarks => MergedSection::Bookmarks,
                },
                visible: entry.visible,
                title: None,
            });
            MergedDashboard([
                a,
                b,
                c,
                d,
                e,
                f,
                MergedDashboardSection {
                    section: MergedSection::Shortcuts,
                    title: None,
                    visible: self
                        .dashboard
                        .0
                        .iter()
                        .any(|entry| entry.section == HomeSection::Shortcuts && entry.visible)
                        && !self.tabs.hidden.contains(&crate::access::Tab::Home),
                },
            ])
        })
    }
}

/// A Home shortcut to a website or an installed Android app.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct Bookmark {
    pub id: String,
    pub title: String,
    pub kind: BookmarkKind,
    pub target: String,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub enum BookmarkKind {
    Website,
    AndroidApp,
    /// A page or dialog of the app itself (`alles://tasks`, `alles://tv/items/…`).
    Page,
}

/// A Home tile. Same shape as a TOML shortcut, minus the `users` filter.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Tile {
    pub id: String,
    pub title: String,
    #[serde(default)]
    pub subtitle: Option<String>,
    pub icon: String,
    pub color: String,
    #[serde(default)]
    pub pinned: bool,
    /// Asks before running it, wherever it runs from.
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    pub confirm: bool,
    #[serde(default)]
    pub state_entity: Option<String>,
    pub action: ShortcutAction,
}

impl From<Shortcut> for Tile {
    fn from(shortcut: Shortcut) -> Self {
        Self {
            id: shortcut.id,
            title: shortcut.title,
            subtitle: shortcut.subtitle,
            icon: shortcut.icon,
            color: shortcut.color,
            pinned: shortcut.pinned,
            confirm: shortcut.confirm,
            state_entity: shortcut.state_entity,
            action: shortcut.action,
        }
    }
}

/// App settings that follow the user to every device.
#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Settings {
    /// How Android used to receive notifications. The apps no longer read or
    /// set it (Android always uses its built-in FCM distributor); kept so
    /// stored profiles and older apps keep working.
    #[serde(default)]
    pub notification_mode: Option<NotificationMode>,
    /// Answer location requests automatically. Only the user can turn it on.
    #[serde(default)]
    pub location_sharing: bool,
    /// Answer "Ask a phone" status requests (battery, network, ...)
    /// automatically. Only the user can turn it on.
    #[serde(default)]
    pub device_sharing: bool,
    /// Optional so older clients can save other settings without resetting the layout.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub task_sections: Option<Vec<TaskSectionPreference>>,
    /// The media page's sections in order, each shown or hidden; optional like
    /// `task_sections`.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub tv_sections: Option<Vec<TvSectionPreference>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub stash_sections: Option<Vec<StashSectionPreference>>,
    /// The Admin page's panels in order, each shown or hidden; optional like
    /// `task_sections`.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub admin_sections: Option<Vec<AdminSectionPreference>>,
    /// Todoist sections of the grocery project to leave off the Tasks page.
    /// Left out of an update, it stays as it is.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub hidden_grocery_sections: Option<Vec<String>>,
    /// The accent color on web and Android; unset means the default lime. Left
    /// out of an update, it stays as it is.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub accent: Option<Accent>,
}

/// Accent colors that keep dark text readable on top of them.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Accent {
    Lime,
    Mint,
    Sky,
    Lilac,
    Pink,
    Coral,
    Sun,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "lowercase")]
pub enum TaskSection {
    Groceries,
    Overdue,
    Today,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TaskSectionPreference {
    pub section: TaskSection,
    pub visible: bool,
    /// Starts collapsed to its header; unset means the page's default
    /// (Admin's tools collapsed, the rest open).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub collapsed: Option<bool>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
pub enum TvSection {
    ContinueWatching,
    NextUp,
    RecentlyAdded,
    Downloads,
    Requests,
    Upcoming,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TvSectionPreference {
    pub section: TvSection,
    pub visible: bool,
    /// Starts collapsed to its header; unset means the page's default
    /// (Admin's tools collapsed, the rest open).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub collapsed: Option<bool>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
pub enum StashSection {
    RecentlyAdded,
    Downloads,
    Library,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct StashSectionPreference {
    pub section: StashSection,
    pub visible: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub collapsed: Option<bool>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "camelCase")]
pub enum AdminSection {
    Services,
    Notify,
    Location,
    Announcements,
    Manage,
    Impersonate,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AdminSectionPreference {
    pub section: AdminSection,
    pub visible: bool,
    /// Starts collapsed to its header; unset means the page's default
    /// (Admin's tools collapsed, the rest open).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub collapsed: Option<bool>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum NotificationMode {
    /// Always-on delivery straight from Alles.
    Direct,
    /// Through a UnifiedPush distributor.
    Unifiedpush,
}

/// A stored profile with its version, as the API returns it.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Stored {
    pub username: String,
    pub version: i64,
    pub updated_at: i64,
    pub updated_by: String,
    #[serde(flatten)]
    pub profile: Profile,
    /// Tabs whose services this user has, for the admin's access editor.
    pub available_tabs: Vec<crate::access::Tab>,
}

/// A change: send the version you read and the sections you change.
#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Update {
    pub version: i64,
    #[serde(default)]
    pub shortcuts: Option<Vec<Tile>>,
    #[serde(default)]
    pub bookmarks: Option<Vec<Bookmark>>,
    #[serde(default)]
    pub dashboard: Option<Dashboard>,
    #[serde(default)]
    pub today_dashboard: Option<TodayDashboard>,
    #[serde(default)]
    pub merged_dashboard: Option<MergedDashboard>,
    #[serde(default)]
    pub overview_cards: Option<OverviewCards>,
    #[serde(default)]
    pub dashboard_items: Option<Vec<DashboardItem>>,
    #[serde(default)]
    pub home_layout: Option<HomeLayout>,
    #[serde(default)]
    pub settings: Option<Settings>,
    #[serde(default)]
    pub tabs: Option<crate::access::Tabs>,
    /// Just the order of the tab bar (long-press and drag in the apps), so
    /// the user needn't send the access an admin set.
    #[serde(default)]
    pub tab_order: Option<Vec<crate::access::Tab>>,
}

pub fn routes() -> Router<AppState> {
    Router::new()
        .route(
            "/users/{username}/profile",
            get(get_profile).put(put_profile),
        )
        .route("/users/{username}/entities", get(entities))
}

pub(crate) fn is_admin(state: &AppState, username: &str) -> bool {
    state.config.users.get(username).is_some_and(|u| u.admin)
}

/// The user themself or an admin; the target must be a configured user.
fn authorize(state: &AppState, actor: &str, target: &str) -> ApiResult<()> {
    if !state.config.users.contains_key(target) {
        return Err(ApiError::NotFound);
    }
    if actor == target || is_admin(state, actor) {
        Ok(())
    } else {
        Err(ApiError::Forbidden)
    }
}

/// The user's profile, seeded from the TOML on first use.
pub async fn load(state: &AppState, username: &str) -> ApiResult<Stored> {
    if let Some(stored) = fetch(state, username).await? {
        return Ok(stored);
    }
    let seed = Profile {
        shortcuts: state
            .config
            .shortcuts_for(username)
            .into_iter()
            .map(Tile::from)
            .collect(),
        bookmarks: Vec::new(),
        dashboard: Dashboard::default(),
        today_dashboard: TodayDashboard::default(),
        merged_dashboard: None,
        overview_cards: OverviewCards::default(),
        dashboard_items: Vec::new(),
        home_layout: None,
        settings: Settings::default(),
        tabs: Default::default(),
    };
    sqlx::query(
        "INSERT OR IGNORE INTO profiles (username, document, version, updated_at, updated_by) VALUES (?, ?, 1, ?, 'config')",
    )
    .bind(username)
    .bind(serde_json::to_string(&seed).map_err(anyhow::Error::from)?)
    .bind(now_ms())
    .execute(&state.db)
    .await?;
    fetch(state, username)
        .await?
        .ok_or_else(|| anyhow::anyhow!("profile for {username} vanished").into())
}

async fn fetch(state: &AppState, username: &str) -> ApiResult<Option<Stored>> {
    let row: Option<(String, i64, i64, String)> = sqlx::query_as(
        "SELECT document, version, updated_at, updated_by FROM profiles WHERE username = ?",
    )
    .bind(username)
    .fetch_optional(&state.db)
    .await?;
    row.map(|(document, version, updated_at, updated_by)| {
        Ok(Stored {
            username: username.to_owned(),
            version,
            updated_at,
            updated_by,
            profile: serde_json::from_str(&document).map_err(anyhow::Error::from)?,
            available_tabs: crate::access::available(state, username),
        })
    })
    .transpose()
}

/// Apply `update` to `target`'s profile on behalf of `actor`.
pub async fn save(
    state: &AppState,
    actor: &str,
    target: &str,
    update: Update,
) -> ApiResult<Stored> {
    authorize(state, actor, target)?;
    let current = load(state, target).await?;
    if current.version != update.version {
        return Err(ApiError::Conflict(
            "This profile changed in the meantime. Reload it and try again.".into(),
        ));
    }
    let admin = is_admin(state, actor);
    let mut next = current.profile.clone();
    // An admin made Home read-only (or switched it off) for this user.
    let locked = current
        .profile
        .tabs
        .access
        .get(&crate::access::Tab::Home)
        .is_some_and(|access| *access < crate::access::Access::Write);
    if let Some(tiles) = update.shortcuts {
        validate_tiles(&tiles, &current.profile.shortcuts, admin)?;
        if !admin && locked && tiles != current.profile.shortcuts {
            return Err(ApiError::Denied(
                "You can look at Home but not change anything.".into(),
            ));
        }
        next.shortcuts = tiles;
    }
    if let Some(mut bookmarks) = update.bookmarks {
        if !admin && locked && bookmarks != current.profile.bookmarks {
            return Err(ApiError::Denied(
                "You can look at Home but not change anything.".into(),
            ));
        }
        validate_bookmarks(&mut bookmarks)?;
        next.bookmarks = bookmarks;
    }
    if let Some(dashboard) = update.dashboard {
        if !admin && locked && dashboard != current.profile.dashboard {
            return Err(ApiError::Denied(
                "You can look at Home but not change anything.".into(),
            ));
        }
        let [first, second] = dashboard.0;
        if first.section == second.section {
            return Err(ApiError::BadRequest(
                "Include each Home section exactly once.".into(),
            ));
        }
        next.dashboard = dashboard;
    }
    if let Some(dashboard) = update.today_dashboard {
        let mut sections = HashSet::new();
        if !dashboard
            .0
            .iter()
            .all(|entry| sections.insert(entry.section))
        {
            return Err(ApiError::BadRequest(
                "Include each Today section exactly once.".into(),
            ));
        }
        next.today_dashboard = dashboard;
    }
    if let Some(mut dashboard) = update.merged_dashboard {
        let mut sections = HashSet::new();
        if !dashboard
            .0
            .iter()
            .all(|entry| sections.insert(entry.section))
        {
            return Err(ApiError::BadRequest(
                "Include each dashboard section exactly once.".into(),
            ));
        }
        for entry in &mut dashboard.0 {
            if let Some(title) = entry.title.take() {
                let title = title.trim();
                if title.chars().count() > 80 {
                    return Err(ApiError::BadRequest(
                        "Section titles must be 80 characters or fewer.".into(),
                    ));
                }
                entry.title = (!title.is_empty()).then(|| title.to_owned());
            }
        }
        next.merged_dashboard = Some(dashboard);
    }
    if let Some(cards) = update.overview_cards {
        let mut seen = HashSet::new();
        if !cards.0.iter().all(|entry| seen.insert(entry.section)) {
            return Err(ApiError::BadRequest(
                "Include each overview card exactly once.".into(),
            ));
        }
        next.overview_cards = cards;
    }
    if let Some(items) = update.dashboard_items {
        let mut seen = HashSet::new();
        if items.len() > 2 * MAX_TILES
            || !items.iter().all(|item| {
                seen.insert((item.kind, &item.id))
                    && match item.kind {
                        DashboardItemKind::Bookmark => {
                            next.bookmarks.iter().any(|b| b.id == item.id)
                        }
                        DashboardItemKind::Shortcut => {
                            next.shortcuts.iter().any(|s| s.id == item.id)
                        }
                    }
            })
        {
            return Err(ApiError::BadRequest(
                "Use each existing dashboard item at most once.".into(),
            ));
        }
        next.dashboard_items = items;
    }
    next.dashboard_items.retain(|item| match item.kind {
        DashboardItemKind::Bookmark => next.bookmarks.iter().any(|b| b.id == item.id),
        DashboardItemKind::Shortcut => next.shortcuts.iter().any(|s| s.id == item.id),
    });
    if let Some(mut layout) = update.home_layout {
        layout.validate(&next.bookmarks, &next.shortcuts)?;
        next.home_layout = Some(layout);
    }
    if let Some(layout) = &mut next.home_layout {
        for section in &mut layout.0 {
            HomeLayoutCard::retain_existing(&mut section.cards, &next.bookmarks, &next.shortcuts);
        }
        let newly_added = next
            .bookmarks
            .iter()
            .filter(|item| {
                !current
                    .profile
                    .bookmarks
                    .iter()
                    .any(|old| old.id == item.id)
            })
            .map(|item| (HomeCardKind::Bookmark, &item.id, "bookmarks"))
            .chain(
                next.shortcuts
                    .iter()
                    .filter(|item| {
                        !current
                            .profile
                            .shortcuts
                            .iter()
                            .any(|old| old.id == item.id)
                    })
                    .map(|item| (HomeCardKind::Shortcut, &item.id, "shortcuts")),
            );
        for (kind, id, default_section) in newly_added {
            if layout
                .all_cards()
                .any(|card| card.kind == kind && card.id == *id)
            {
                continue;
            }
            if let Some(section) = layout
                .0
                .iter_mut()
                .find(|section| section.id == default_section)
            {
                section.cards.push(HomeLayoutCard {
                    kind,
                    id: id.clone(),
                    visible: true,
                    size: None,
                    wide: false,
                    cols: None,
                    rows: None,
                    title: None,
                    icon: None,
                    color: None,
                    confirm: false,
                    cards: Vec::new(),
                    member_size: None,
                });
            }
        }
    }
    if let Some(mut tabs) = update.tabs {
        if !admin && tabs.access != current.profile.tabs.access {
            return Err(ApiError::Denied(
                "Only an admin can change what someone may use.".into(),
            ));
        }
        tabs.hidden.sort();
        tabs.hidden.dedup();
        // Older apps don't send the order: keep it.
        if tabs.order.is_empty() {
            tabs.order = current.profile.tabs.order.clone();
        }
        next.tabs = tabs;
    }
    if let Some(order) = update.tab_order {
        next.tabs.order = crate::access::ordered(&order);
    }
    if let Some(mut settings) = update.settings {
        // Location sharing is consent: nobody else may switch it on.
        if actor != target
            && settings.location_sharing
            && !current.profile.settings.location_sharing
        {
            return Err(ApiError::BadRequest(format!(
                "Only {target} can turn on location sharing."
            )));
        }
        if actor != target && settings.device_sharing && !current.profile.settings.device_sharing {
            return Err(ApiError::BadRequest(format!(
                "Only {target} can turn on status sharing."
            )));
        }
        if let Some(sections) = &mut settings.task_sections {
            let mut seen = std::collections::HashSet::new();
            sections.retain(|entry| seen.insert(entry.section));
        } else {
            settings.task_sections = current.profile.settings.task_sections.clone();
        }
        if let Some(sections) = &mut settings.tv_sections {
            let mut seen = std::collections::HashSet::new();
            sections.retain(|entry| seen.insert(entry.section));
        } else {
            settings.tv_sections = current.profile.settings.tv_sections.clone();
        }
        if let Some(sections) = &mut settings.stash_sections {
            let mut seen = std::collections::HashSet::new();
            sections.retain(|entry| seen.insert(entry.section));
        } else {
            settings.stash_sections = current.profile.settings.stash_sections.clone();
        }
        if let Some(sections) = &mut settings.admin_sections {
            let mut seen = std::collections::HashSet::new();
            sections.retain(|entry| seen.insert(entry.section));
        } else {
            settings.admin_sections = current.profile.settings.admin_sections.clone();
        }
        if settings.accent.is_none() {
            settings.accent = current.profile.settings.accent;
        }
        match &mut settings.hidden_grocery_sections {
            Some(hidden) => {
                if hidden.len() > 200 || hidden.iter().any(|id| id.is_empty() || id.len() > 64) {
                    return Err(ApiError::BadRequest(
                        "Hidden grocery sections must be up to 200 section ids.".into(),
                    ));
                }
                hidden.sort();
                hidden.dedup();
            }
            None => {
                settings.hidden_grocery_sections =
                    current.profile.settings.hidden_grocery_sections.clone();
            }
        }
        next.settings = settings;
    }
    if next == current.profile {
        return Ok(current);
    }
    let written = sqlx::query(
        "UPDATE profiles SET document = ?, version = version + 1, updated_at = ?, updated_by = ? WHERE username = ? AND version = ?",
    )
    .bind(serde_json::to_string(&next).map_err(anyhow::Error::from)?)
    .bind(now_ms())
    .bind(actor)
    .bind(target)
    .bind(current.version)
    .execute(&state.db)
    .await?;
    if written.rows_affected() == 0 {
        return Err(ApiError::Conflict(
            "This profile changed in the meantime. Reload it and try again.".into(),
        ));
    }
    tracing::info!(user = target, by = actor, "profile updated");
    refresh_watched(state, target).await?;
    state.snapshot_changed(target, "profile").await;
    load(state, target).await
}

/// Home Assistant keeps live state for what profiles show; update that set.
pub async fn refresh_watched(state: &AppState, username: &str) -> ApiResult<()> {
    let Some(name) = state
        .config
        .users
        .get(username)
        .and_then(|u| u.home_assistant.clone())
    else {
        return Ok(());
    };
    if let Some(ha) = state.home_assistants.get(&name) {
        let watched = crate::snapshot::watched_entities(state, &name).await?;
        ha.set_watched(watched).await;
    }
    Ok(())
}

fn validate_bookmarks(bookmarks: &mut [Bookmark]) -> ApiResult<()> {
    if bookmarks.len() > 100 {
        return Err(ApiError::BadRequest(
            "You can save up to 100 bookmarks.".into(),
        ));
    }
    let mut ids = HashSet::new();
    for bookmark in bookmarks {
        if !valid_id(&bookmark.id) || !ids.insert(bookmark.id.clone()) {
            return Err(ApiError::BadRequest(
                "Bookmark IDs must be valid and unique.".into(),
            ));
        }
        bookmark.title = bookmark.title.trim().to_owned();
        if bookmark.title.is_empty() || bookmark.title.chars().count() > 80 {
            return Err(ApiError::BadRequest(
                "Enter a bookmark name of 1 to 80 characters.".into(),
            ));
        }
        let target = bookmark.target.trim();
        if target.len() > 4096 || target.chars().any(char::is_control) {
            return Err(ApiError::BadRequest("Invalid bookmark destination.".into()));
        }
        bookmark.target = match bookmark.kind {
            BookmarkKind::Website => {
                let url = url::Url::parse(target).ok().filter(|url| {
                    matches!(url.scheme(), "http" | "https")
                        && url.has_host()
                        && url.username().is_empty()
                        && url.password().is_none()
                });
                url.ok_or_else(|| {
                    ApiError::BadRequest("Enter an HTTP or HTTPS URL without login details.".into())
                })?
                .into()
            }
            BookmarkKind::AndroidApp => {
                let valid_part = |part: &str| {
                    part.starts_with(|ch: char| ch.is_ascii_alphabetic())
                        && part
                            .bytes()
                            .all(|byte| byte.is_ascii_alphanumeric() || byte == b'_')
                };
                if target.len() > 255 || !target.contains('.') || !target.split('.').all(valid_part)
                {
                    return Err(ApiError::BadRequest("Invalid Android app package.".into()));
                }
                target.to_owned()
            }
            BookmarkKind::Page => {
                if !target.starts_with("alles://") || !crate::push::valid_notification_url(target) {
                    return Err(ApiError::BadRequest(
                        "Choose an Alles page (alles://...).".into(),
                    ));
                }
                target.to_owned()
            }
        };
    }
    Ok(())
}

fn validate_tiles(tiles: &[Tile], current: &[Tile], admin: bool) -> ApiResult<()> {
    let bad = |message: String| Err(ApiError::BadRequest(message));
    if tiles.len() > MAX_TILES {
        return bad(format!("A Home holds at most {MAX_TILES} tiles."));
    }
    let mut ids = HashSet::new();
    for tile in tiles {
        if !valid_id(&tile.id) {
            return bad(format!("Tile id {} must match [a-z0-9-]{{1,64}}.", tile.id));
        }
        if !ids.insert(tile.id.as_str()) {
            return bad(format!("Two tiles use the id {}.", tile.id));
        }
        let title = tile.title.trim();
        if title.is_empty() || title.chars().count() > 80 {
            return bad("A tile needs a title of up to 80 characters.".into());
        }
        if tile
            .subtitle
            .as_ref()
            .is_some_and(|s| s.chars().count() > 120)
        {
            return bad("A subtitle can have up to 120 characters.".into());
        }
        if !valid_icon(&tile.icon) {
            return bad(format!("Unknown icon {}.", tile.icon));
        }
        if !COLORS.contains(&tile.color.as_str()) {
            return bad(format!("Unknown color {}.", tile.color));
        }
        if let Some(entity) = tile.state_entity.as_deref().filter(|e| !valid_entity_id(e)) {
            return bad(format!("{entity} is not a Home Assistant entity id."));
        }
        match &tile.action {
            ShortcutAction::Toggle { entity_id } if !valid_entity_id(entity_id) => {
                return bad(format!("{entity_id} is not a Home Assistant entity id."));
            }
            ShortcutAction::Script { entity_id }
                if !(valid_entity_id(entity_id) && entity_id.starts_with("script.")) =>
            {
                return bad(format!("{entity_id} is not a script."));
            }
            ShortcutAction::Scene { entity_id }
                if !(valid_entity_id(entity_id) && entity_id.starts_with("scene.")) =>
            {
                return bad(format!("{entity_id} is not a scene."));
            }
            ShortcutAction::Service {
                domain,
                service,
                data,
            } => {
                // Arbitrary service calls stay an admin tool; users may keep
                // the ones an admin gave them.
                if !admin && !current.contains(tile) {
                    return Err(ApiError::Forbidden);
                }
                if !is_identifier(domain) || !is_identifier(service) {
                    return bad(format!("{domain}.{service} is not a service."));
                }
                if !(data.is_object() || data.is_null()) || data.to_string().len() > 4096 {
                    return bad("Service data must be a JSON object under 4 KB.".into());
                }
            }
            ShortcutAction::TodoistQuickAdd { text }
                if text.trim().is_empty() || text.chars().count() > 500 =>
            {
                return bad("A Todoist tile needs a task text of up to 500 characters.".into());
            }
            _ => {}
        }
    }
    Ok(())
}

/// `GET /api/v1/users/{username}/profile`
async fn get_profile(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(username): Path<String>,
) -> ApiResult<Json<Stored>> {
    authorize(&state, &user.username, &username)?;
    Ok(Json(load(&state, &username).await?))
}

/// `PUT /api/v1/users/{username}/profile`
async fn put_profile(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(username): Path<String>,
    Json(update): Json<Update>,
) -> ApiResult<Json<Stored>> {
    Ok(Json(save(&state, &user.username, &username, update).await?))
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Entity {
    entity_id: String,
    name: Option<String>,
    state: String,
}

/// `GET /api/v1/users/{username}/entities`: the picker for tile editors.
async fn entities(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(username): Path<String>,
) -> ApiResult<Json<Vec<Entity>>> {
    authorize(&state, &user.username, &username)?;
    let ha = state
        .home_assistant_for(&username)
        .ok_or(ApiError::NotConfigured("home_assistant"))?;
    let mut list: Vec<Entity> = ha
        .entities()
        .await
        .into_iter()
        .map(|e| Entity {
            entity_id: e.entity_id,
            name: e.friendly_name,
            state: e.state,
        })
        .collect();
    list.sort_by(|a, b| a.entity_id.cmp(&b.entity_id));
    Ok(Json(list))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tile(action: ShortcutAction) -> Tile {
        Tile {
            id: "t".into(),
            title: "T".into(),
            subtitle: None,
            icon: "bolt".into(),
            color: "lime".into(),
            pinned: false,
            confirm: false,
            state_entity: None,
            action,
        }
    }

    #[test]
    fn users_cannot_add_service_calls() {
        let call = tile(ShortcutAction::Service {
            domain: "lock".into(),
            service: "unlock".into(),
            data: serde_json::json!({}),
        });
        assert!(validate_tiles(std::slice::from_ref(&call), &[], false).is_err());
        assert!(validate_tiles(std::slice::from_ref(&call), &[], true).is_ok());
        // An admin-made call survives the user's own edits.
        assert!(
            validate_tiles(
                std::slice::from_ref(&call),
                std::slice::from_ref(&call),
                false
            )
            .is_ok()
        );
    }

    #[test]
    fn scripts_must_be_scripts() {
        let wrong = tile(ShortcutAction::Script {
            entity_id: "light.kitchen".into(),
        });
        assert!(validate_tiles(&[wrong], &[], true).is_err());
    }

    #[test]
    fn bookmarks_accept_links_and_apps_but_reject_unsafe_destinations() {
        let website = Bookmark {
            id: "website".into(),
            title: " Example ".into(),
            kind: BookmarkKind::Website,
            target: "https://example.com".into(),
        };
        let app = Bookmark {
            id: "android-app".into(),
            title: "App".into(),
            kind: BookmarkKind::AndroidApp,
            target: "com.example.android_app".into(),
        };
        let mut bookmarks = [website.clone(), app];
        assert!(validate_bookmarks(&mut bookmarks).is_ok());
        assert_eq!(bookmarks[0].title, "Example");
        assert_eq!(bookmarks[0].target, "https://example.com/");
        for target in [
            "javascript:alert(1)",
            "file:///tmp/example",
            "https://user:pass@example.com/",
        ] {
            assert!(
                validate_bookmarks(&mut [Bookmark {
                    target: target.into(),
                    ..website.clone()
                }])
                .is_err()
            );
        }
        assert!(validate_bookmarks(&mut [website.clone(), website]).is_err());
    }

    #[test]
    fn existing_profiles_get_the_default_dashboard() {
        let profile: Profile = serde_json::from_str(r#"{"shortcuts":[],"settings":{}}"#).unwrap();
        assert!(profile.bookmarks.is_empty());
        assert!(profile.dashboard_items.is_empty());
        assert_eq!(
            serde_json::to_value(profile.overview_cards).unwrap(),
            serde_json::json!([
                {"section": "weather", "visible": true},
                {"section": "tasks", "visible": true},
                {"section": "peopleAtHome", "visible": true}
            ]),
        );
        assert_eq!(
            serde_json::to_value(profile.dashboard).unwrap(),
            serde_json::json!([
                {"section": "bookmarks", "visible": true},
                {"section": "shortcuts", "visible": true}
            ]),
        );
        assert_eq!(
            serde_json::to_value(profile.today_dashboard).unwrap(),
            serde_json::json!([
                {"section": "briefing", "visible": true},
                {"section": "nextUp", "visible": true},
                {"section": "overview", "visible": true},
                {"section": "quickActions", "visible": true},
                {"section": "aroundTheHouse", "visible": true},
                {"section": "bookmarks", "visible": true}
            ]),
        );
    }

    #[test]
    fn profile_round_trips() {
        let mut today_dashboard = TodayDashboard::default();
        today_dashboard.0.reverse();
        today_dashboard.0[1].visible = false;
        let shortcut = tile(ShortcutAction::Toggle {
            entity_id: "light.kitchen".into(),
        });
        let mut profile = Profile {
            dashboard_items: vec![DashboardItem {
                kind: DashboardItemKind::Shortcut,
                id: shortcut.id.clone(),
                group: HomeSection::Bookmarks,
            }],
            shortcuts: vec![shortcut],
            bookmarks: Vec::new(),
            dashboard: serde_json::from_value(serde_json::json!([
                {"section": "shortcuts", "visible": false},
                {"section": "bookmarks", "visible": true}
            ]))
            .unwrap(),
            today_dashboard,
            merged_dashboard: None,
            overview_cards: OverviewCards::default(),
            home_layout: None,
            settings: Settings {
                notification_mode: Some(NotificationMode::Unifiedpush),
                location_sharing: true,
                device_sharing: false,
                task_sections: None,
                tv_sections: None,
                stash_sections: None,
                admin_sections: None,
                hidden_grocery_sections: None,
                accent: Some(Accent::Sky),
            },
            tabs: Default::default(),
        };
        let mut merged = profile.merged_dashboard();
        merged.0[0].title = Some("Daily essentials".into());
        profile.merged_dashboard = Some(merged);
        profile.overview_cards.0.swap(0, 2);
        profile.overview_cards.0[0].visible = false;
        let json = serde_json::to_string(&profile).unwrap();
        assert!(json.contains("\"notificationMode\":\"unifiedpush\""));
        assert_eq!(serde_json::from_str::<Profile>(&json).unwrap(), profile);
    }

    #[test]
    fn home_layout_accepts_mixed_groups_and_rejects_duplicates() {
        let bookmark = Bookmark {
            id: "docs".into(),
            title: "Documentation".into(),
            kind: BookmarkKind::Website,
            target: "https://example.com/".into(),
        };
        let shortcut = tile(ShortcutAction::Script {
            entity_id: "script.bedtime".into(),
        });
        let mut layout: HomeLayout = serde_json::from_value(serde_json::json!([
            {"id":"evening","kind":"cards","title":"  Evening  ","visible":true,"cards":[
                {"kind":"shortcut","id":shortcut.id,"visible":true},
                {"kind":"overview","id":"peopleAtHome","visible":false}
            ]},
            {"id":"briefing","kind":"briefing","title":"","visible":true,"cards":[
                {"kind":"bookmark","id":"docs","visible":true}
            ]}
        ]))
        .unwrap();
        let bookmarks = [bookmark];
        let shortcuts = [shortcut];
        assert!(layout.validate(&bookmarks, &shortcuts).is_ok());
        assert_eq!(layout.0[0].title, "Evening");
        let json = serde_json::to_string(&layout).unwrap();
        assert_eq!(layout, serde_json::from_str::<HomeLayout>(&json).unwrap());
        let duplicate = layout.0[0].cards[0].clone();
        layout.0[1].cards.push(duplicate);
        assert!(layout.validate(&bookmarks, &shortcuts).is_err());
    }

    #[test]
    fn home_layout_groups_size_their_tiles_as_home() {
        let mut group: HomeLayoutCard = serde_json::from_value(serde_json::json!({
            "kind": "group", "id": "group-test", "visible": true, "memberSize": "compact",
            "cards": [{"kind": "overview", "id": "tasks", "visible": true, "cols": 3, "rows": 2}]
        }))
        .unwrap();
        assert_eq!(group.member_size, Some(TileSize::Compact));
        let json = serde_json::to_value(&group).unwrap();
        assert_eq!(json["memberSize"], "compact");
        assert_eq!(json["cards"][0]["cols"], 3);
        group.member_size = None;
        assert!(
            serde_json::to_value(&group)
                .unwrap()
                .get("memberSize")
                .is_none()
        );
    }

    #[test]
    fn home_layout_groups_hold_tiles_once_and_no_groups() {
        let bookmark = Bookmark {
            id: "docs".into(),
            title: "Documentation".into(),
            kind: BookmarkKind::Website,
            target: "https://example.com/".into(),
        };
        let shortcut = tile(ShortcutAction::Script {
            entity_id: "script.bedtime".into(),
        });
        let group = |cards: serde_json::Value| {
            serde_json::from_value::<HomeLayout>(serde_json::json!([
                {"id":"main","kind":"cards","title":"","visible":true,"cards":[
                    {"kind":"group","id":"group-1a2b","visible":true,"title":" Evening ","cards":cards},
                    {"kind":"overview","id":"weather","visible":true}
                ]}
            ]))
            .unwrap()
        };
        let bookmarks = [bookmark];
        let shortcuts = [shortcut.clone()];
        let mut layout = group(serde_json::json!([
            {"kind":"shortcut","id":shortcut.id,"visible":true},
            {"kind":"bookmark","id":"docs","visible":true,"title":"  Docs "},
            {"kind":"sensor","id":"sensor.power","visible":true}
        ]));
        assert!(layout.validate(&bookmarks, &shortcuts).is_ok());
        assert_eq!(layout.0[0].cards[0].title.as_deref(), Some("Evening"));
        assert_eq!(layout.0[0].cards[0].cards[1].title.as_deref(), Some("Docs"));
        assert_eq!(
            layout.sensor_entities().collect::<Vec<_>>(),
            ["sensor.power"]
        );
        let json = serde_json::to_string(&layout).unwrap();
        assert_eq!(layout, serde_json::from_str::<HomeLayout>(&json).unwrap());
        // A member placed twice (in the group and beside it) is a duplicate.
        assert!(
            group(serde_json::json!([{"kind":"overview","id":"weather","visible":true}]))
                .validate(&bookmarks, &shortcuts)
                .is_err()
        );
        // No groups in groups.
        assert!(
            group(serde_json::json!([
                {"kind":"group","id":"group-2","visible":true,"cards":[]}
            ]))
            .validate(&bookmarks, &shortcuts)
            .is_err()
        );
        // Members that are gone drop out with the rest.
        let mut gone = layout.0[0].cards.clone();
        HomeLayoutCard::retain_existing(&mut gone, &bookmarks, &[]);
        assert_eq!(gone[0].cards.len(), 2);
    }

    #[test]
    fn home_layout_keeps_people_highlights_and_compact_sections() {
        let mut layout: HomeLayout = serde_json::from_value(serde_json::json!([
            {"id":"house","kind":"cards","title":"","visible":true,"size":"compact","cards":[
                {"kind":"person","id":"person.alice","visible":true},
                {"kind":"highlight","id":"sensor.power","visible":true}
            ]},
            {"id":"tiles","kind":"cards","title":"","visible":true,"cards":[]}
        ]))
        .unwrap();
        assert!(layout.validate(&[], &[]).is_ok());
        let json = serde_json::to_value(&layout).unwrap();
        assert_eq!(json[0]["size"], "compact");
        assert!(json[1].get("size").is_none());
        assert!(json[0]["cards"][0].get("size").is_none());
        assert!(json[0]["cards"][0].get("wide").is_none());
        layout.0[1].cards.push(HomeLayoutCard {
            kind: HomeCardKind::Person,
            id: "sensor.power".into(),
            visible: true,
            size: None,
            wide: false,
            cols: None,
            rows: None,
            title: None,
            icon: None,
            color: None,
            confirm: false,
            cards: Vec::new(),
            member_size: None,
        });
        assert!(layout.validate(&[], &[]).is_err());
    }

    #[test]
    fn home_layout_keeps_tile_sizes_and_spans() {
        let mut layout: HomeLayout = serde_json::from_value(serde_json::json!([
            {"id":"tiles","kind":"cards","title":"","visible":true,"size":"compact","cards":[
                {"kind":"overview","id":"weather","visible":true,"size":"regular","wide":true},
                {"kind":"overview","id":"overdue","visible":true},
                {"kind":"overview","id":"tasks","visible":true,"size":"mini"}
            ]}
        ]))
        .unwrap();
        assert!(layout.validate(&[], &[]).is_ok());
        let json = serde_json::to_value(&layout).unwrap();
        assert_eq!(json[0]["cards"][2]["size"], "mini");
        assert_eq!(json[0]["cards"][0]["size"], "regular");
        assert_eq!(json[0]["cards"][0]["wide"], true);
        assert!(json[0]["cards"][1].get("size").is_none());
        assert!(json[0]["cards"][1].get("wide").is_none());
        assert!(json[0]["cards"][1].get("cols").is_none());
        // Free spans: 1 to 4 units each way.
        layout.0[0].cards[1].cols = Some(2);
        layout.0[0].cards[1].rows = Some(3);
        assert!(layout.validate(&[], &[]).is_ok());
        let json = serde_json::to_value(&layout).unwrap();
        assert_eq!(json[0]["cards"][1]["cols"], 2);
        assert_eq!(json[0]["cards"][1]["rows"], 3);
        layout.0[0].cards[1].rows = Some(5);
        assert!(layout.validate(&[], &[]).is_err());
        layout.0[0].cards[1].rows = Some(0);
        assert!(layout.validate(&[], &[]).is_err());
        layout.0[0].cards[1].rows = Some(1);
        // Custom looks: a trimmed label (empty drops it), known icons and colors.
        layout.0[0].cards[1].title = Some("  ".into());
        layout.0[0].cards[1].icon = Some("mdi:lightbulb".into());
        layout.0[0].cards[1].color = Some("sky".into());
        assert!(layout.validate(&[], &[]).is_ok());
        assert!(layout.0[0].cards[1].title.is_none());
        layout.0[0].cards[1].icon = Some("mdi:nope-nope".into());
        assert!(layout.validate(&[], &[]).is_err());
        layout.0[0].cards[1].icon = None;
        layout.0[0].cards[1].color = Some("plaid".into());
        assert!(layout.validate(&[], &[]).is_err());
    }

    #[test]
    fn tv_sections_round_trip_in_settings() {
        let settings: Settings = serde_json::from_value(serde_json::json!({
            "tvSections": [
                {"section": "requests", "visible": true},
                {"section": "continueWatching", "visible": false}
            ]
        }))
        .unwrap();
        let sections = settings.tv_sections.as_ref().unwrap();
        assert_eq!(sections[0].section, TvSection::Requests);
        assert!(!sections[1].visible);
        let json = serde_json::to_value(&settings).unwrap();
        assert_eq!(json["tvSections"][1]["section"], "continueWatching");
        assert!(
            serde_json::to_value(Settings::default())
                .unwrap()
                .get("tvSections")
                .is_none()
        );
    }

    #[test]
    fn merged_dashboard_keeps_today_order_and_home_tiles_visibility() {
        let mut profile = Profile::default();
        profile.today_dashboard.0.rotate_right(1);
        profile.today_dashboard.0[2].visible = false;
        profile.dashboard.0[1].visible = false;
        let dashboard = profile.merged_dashboard();
        assert_eq!(dashboard.0[0].section, MergedSection::Bookmarks);
        assert!(!dashboard.0[2].visible);
        assert_eq!(dashboard.0[6].section, MergedSection::Shortcuts);
        assert!(!dashboard.0[6].visible);
    }
}
