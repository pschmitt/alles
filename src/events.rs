//! In-process fan-out of live events to connected apps (SSE), plus a count
//! of live connections per user so background pushes are only sent when no
//! device is listening live.

use std::collections::HashMap;
use std::sync::{Arc, Mutex};

use serde::Serialize;
use tokio::sync::broadcast;

/// What the app reacts to. Serialized as the SSE `event:` name plus JSON data.
#[derive(Debug, Clone, Serialize)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum Event {
    /// Fetch `/api/v1/snapshot` again (tasks or briefing changed).
    SnapshotChanged { reason: String },
    /// A watched Home Assistant entity changed.
    HomeState {
        #[serde(rename = "entityId")]
        entity_id: String,
        state: String,
    },
    /// A chat message was stored (from this or another device).
    ChatMessage {
        #[serde(rename = "conversationId")]
        conversation_id: String,
        #[serde(rename = "messageId")]
        message_id: String,
    },
    /// A notification an automation sent.
    Notification {
        title: String,
        body: String,
        #[serde(skip_serializing_if = "Option::is_none")]
        url: Option<String>,
        #[serde(skip_serializing_if = "Vec::is_empty")]
        actions: Vec<crate::push::NotificationAction>,
        #[serde(skip_serializing_if = "Option::is_none")]
        options: Option<crate::push::NotificationOptions>,
    },
    /// A background chat reply is available in the device inbox.
    NotificationQueued,
}

impl Event {
    pub fn name(&self) -> &'static str {
        match self {
            Self::SnapshotChanged { .. } => "snapshot_changed",
            Self::HomeState { .. } => "home_state",
            Self::ChatMessage { .. } => "chat_message",
            Self::Notification { .. } => "notification",
            Self::NotificationQueued => "notification_queued",
        }
    }
}

#[derive(Debug, Clone)]
pub struct Envelope {
    /// `None` reaches every user.
    pub user: Option<String>,
    pub device_id: Option<String>,
    pub event: Event,
}

#[derive(Clone)]
pub struct Hub {
    sender: broadcast::Sender<Envelope>,
    live: Arc<Mutex<HashMap<String, usize>>>,
}

impl Default for Hub {
    fn default() -> Self {
        let (sender, _) = broadcast::channel(256);
        Self {
            sender,
            live: Arc::default(),
        }
    }
}

impl Hub {
    pub fn to_user(&self, user: &str, event: Event) {
        let _ = self.sender.send(Envelope {
            user: Some(user.to_owned()),
            device_id: None,
            event,
        });
    }

    pub fn to_device(&self, user: &str, device_id: &str, event: Event) {
        let _ = self.sender.send(Envelope {
            user: Some(user.to_owned()),
            device_id: Some(device_id.to_owned()),
            event,
        });
    }

    pub fn subscribe(&self, user: &str, device_id: String) -> Subscription {
        *self
            .live
            .lock()
            .expect("hub lock")
            .entry(user.to_owned())
            .or_default() += 1;
        Subscription {
            receiver: self.sender.subscribe(),
            user: user.to_owned(),
            device_id,
            live: self.live.clone(),
        }
    }

    /// Whether `user` has at least one live event stream open.
    pub fn is_live(&self, user: &str) -> bool {
        self.live
            .lock()
            .expect("hub lock")
            .get(user)
            .is_some_and(|count| *count > 0)
    }
}

pub struct Subscription {
    pub receiver: broadcast::Receiver<Envelope>,
    pub user: String,
    device_id: String,
    live: Arc<Mutex<HashMap<String, usize>>>,
}

impl Subscription {
    pub fn wants(&self, envelope: &Envelope) -> bool {
        envelope.user.as_deref().is_none_or(|u| u == self.user)
            && envelope
                .device_id
                .as_ref()
                .is_none_or(|id| id == &self.device_id)
    }
}

impl Drop for Subscription {
    fn drop(&mut self) {
        if let Ok(mut live) = self.live.lock()
            && let Some(count) = live.get_mut(&self.user)
        {
            *count = count.saturating_sub(1);
            if *count == 0 {
                live.remove(&self.user);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn routes_events_and_tracks_liveness() {
        let hub = Hub::default();
        assert!(!hub.is_live("alice"));
        let mut sub = hub.subscribe("alice", "alices-phone".into());
        assert!(hub.is_live("alice"));
        hub.to_user("bob", Event::SnapshotChanged { reason: "x".into() });
        hub.to_user("alice", Event::SnapshotChanged { reason: "y".into() });
        let first = sub.receiver.recv().await.unwrap();
        assert!(!sub.wants(&first));
        let second = sub.receiver.recv().await.unwrap();
        assert!(sub.wants(&second));
        drop(sub);
        assert!(!hub.is_live("alice"));
    }
}
