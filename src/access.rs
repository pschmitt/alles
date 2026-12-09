//! Which tabs a user gets, and whether they may change things there.
//!
//! A tab needs its service (Home Assistant for Home, Todoist for Tasks,
//! Hermes for Chat, a media stack for TV, Nextcloud for Files). On top of that an admin can set
//! each tab to `off`, `read` or `write` for a user (default: `write`), and
//! the user can hide tabs they don't use. The server enforces `off` and
//! `read`; hiding is only about what the app shows.

use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};

use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, PartialOrd, Ord, Hash)]
#[serde(rename_all = "lowercase")]
pub enum Tab {
    Home,
    Tasks,
    Chat,
    Tv,
    Files,
    Stash,
}

impl Tab {
    pub const ALL: [Tab; 6] = [
        Tab::Home,
        Tab::Tasks,
        Tab::Chat,
        Tab::Tv,
        Tab::Files,
        Tab::Stash,
    ];

    pub fn label(self) -> &'static str {
        match self {
            Tab::Home => "Home",
            Tab::Tasks => "Tasks",
            Tab::Chat => "Chat",
            Tab::Tv => "TV",
            Tab::Files => "Files",
            Tab::Stash => "Stash",
        }
    }
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, PartialOrd, Ord)]
#[serde(rename_all = "lowercase")]
pub enum Access {
    Off,
    Read,
    Write,
}

/// The profile section: admins set `access`, the user sets `hidden`.
#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Tabs {
    /// Per tab; a missing tab means `write`.
    #[serde(default)]
    pub access: BTreeMap<Tab, Access>,
    #[serde(default)]
    pub hidden: Vec<Tab>,
    /// The user's order for their tab bar; tabs not listed follow in the
    /// default order. Empty: the default order.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub order: Vec<Tab>,
}

/// A tab the app shows, with what the user may do there.
#[derive(Debug, Clone, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct TabView {
    pub id: Tab,
    pub access: Access,
    /// The user hid it from their navigation; it still opens from links.
    pub hidden: bool,
}

/// The user has the service the tab needs, or the tab works on its own.
pub fn connected(state: &AppState, username: &str, tab: Tab) -> bool {
    match tab {
        Tab::Home => true,
        Tab::Tasks => state.todoist_for(username).is_some(),
        Tab::Chat => state.hermes_for(username).is_some(),
        Tab::Tv => state.media_for(username).is_some(),
        Tab::Files => state.nextcloud_for(username).is_some(),
        Tab::Stash => crate::stash::enabled(state, username),
    }
}

/// Tabs the user could have with their current services.
pub fn available(state: &AppState, username: &str) -> Vec<Tab> {
    Tab::ALL
        .into_iter()
        .filter(|tab| connected(state, username, *tab))
        .collect()
}

pub fn level(state: &AppState, username: &str, tabs: &Tabs, tab: Tab) -> Access {
    if !connected(state, username, tab) {
        return Access::Off;
    }
    tabs.access.get(&tab).copied().unwrap_or(Access::Write)
}

/// Every tab in the user's order: theirs first, the rest in the default order.
pub fn ordered(order: &[Tab]) -> Vec<Tab> {
    let mut all: Vec<Tab> = Vec::with_capacity(Tab::ALL.len());
    for tab in order.iter().chain(Tab::ALL.iter()) {
        if !all.contains(tab) {
            all.push(*tab);
        }
    }
    all
}

/// The tabs the user has (not switched off), in their order.
pub fn visible(state: &AppState, username: &str, tabs: &Tabs) -> Vec<TabView> {
    ordered(&tabs.order)
        .into_iter()
        .map(|tab| TabView {
            id: tab,
            access: level(state, username, tabs, tab),
            hidden: tabs.hidden.contains(&tab),
        })
        .filter(|view| view.access != Access::Off)
        .collect()
}

/// The user's access to `tab`.
pub async fn of(state: &AppState, username: &str, tab: Tab) -> ApiResult<Access> {
    let profile = crate::profile::load(state, username).await?;
    Ok(level(state, username, &profile.profile.tabs, tab))
}

/// Fail unless the user has at least `need` on `tab`.
pub async fn require(state: &AppState, username: &str, tab: Tab, need: Access) -> ApiResult<()> {
    let have = of(state, username, tab).await?;
    if have >= need {
        return Ok(());
    }
    Err(ApiError::Denied(match have {
        Access::Off => format!("{} isn't available to you.", tab.label()),
        _ => format!("You can look at {} but not change anything.", tab.label()),
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tab_order_puts_the_users_first_then_the_rest() {
        assert_eq!(ordered(&[]), Tab::ALL.to_vec());
        assert_eq!(
            ordered(&[Tab::Tv, Tab::Home, Tab::Tv]),
            vec![
                Tab::Tv,
                Tab::Home,
                Tab::Tasks,
                Tab::Chat,
                Tab::Files,
                Tab::Stash
            ]
        );
    }

    #[test]
    fn levels_order_and_serialize() {
        assert!(Access::Off < Access::Read && Access::Read < Access::Write);
        let tabs: Tabs =
            serde_json::from_str(r#"{"access":{"tv":"read","home":"off"},"hidden":["chat"]}"#)
                .unwrap();
        assert_eq!(tabs.access.get(&Tab::Tv), Some(&Access::Read));
        assert_eq!(tabs.hidden, vec![Tab::Chat]);
        assert_eq!(
            serde_json::to_string(&TabView {
                id: Tab::Tv,
                access: Access::Read,
                hidden: false,
            })
            .unwrap(),
            r#"{"id":"tv","access":"read","hidden":false}"#
        );
    }
}
