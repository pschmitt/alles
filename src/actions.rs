//! `POST /api/v1/actions`: the app's offline outbox. Every action carries a
//! client-generated UUID; a retry of an action the server already ran gets
//! the stored outcome instead of running it twice.

use axum::Json;
use axum::extract::State;
use serde::{Deserialize, Serialize};

use crate::auth::CurrentUser;
use crate::config::ShortcutAction;
use crate::connectors::home_assistant::{shortcut_call, tile_control_entity};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;
use crate::util::now_ms;

/// Actions older than this are dropped rather than run late (a "turn the
/// lights on" queued last night should not fire this morning).
const MAX_AGE_MS: i64 = 6 * 60 * 60 * 1000;

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionRequest {
    pub id: uuid::Uuid,
    #[serde(flatten)]
    pub action: Action,
    /// When the user tapped it (Unix ms, device clock).
    pub created_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "kind", content = "params", rename_all = "snake_case")]
pub enum Action {
    RunShortcut {
        #[serde(rename = "shortcutId")]
        shortcut_id: String,
    },
    TaskClose {
        #[serde(rename = "taskId")]
        task_id: String,
    },
    TaskReopen {
        #[serde(rename = "taskId")]
        task_id: String,
    },
    GroceryPlace {
        #[serde(rename = "taskId")]
        task_id: String,
        #[serde(rename = "sectionId")]
        section_id: Option<String>,
        #[serde(rename = "beforeTaskId")]
        before_task_id: Option<String>,
    },
    TaskAdd {
        text: String,
        #[serde(default, skip_serializing_if = "std::ops::Not::not")]
        groceries: bool,
        #[serde(rename = "sectionId", default, skip_serializing_if = "Option::is_none")]
        section_id: Option<String>,
    },
    TileControl {
        #[serde(rename = "shortcutId")]
        shortcut_id: String,
        #[serde(rename = "entityId")]
        entity_id: String,
        control: String,
        value: Option<u64>,
    },
    HomeToggle {
        #[serde(rename = "entityId")]
        entity_id: String,
    },
    /// A control from an entity dialog (the Home Assistant search):
    /// `toggle`, a command or a slider of any actionable entity.
    EntityControl {
        #[serde(rename = "entityId")]
        entity_id: String,
        control: String,
        value: Option<u64>,
    },
}

impl Action {
    fn kind(&self) -> &'static str {
        match self {
            Self::RunShortcut { .. } => "run_shortcut",
            Self::TaskClose { .. } => "task_close",
            Self::TaskReopen { .. } => "task_reopen",
            Self::TaskAdd { .. } => "task_add",
            Self::GroceryPlace { .. } => "grocery_place",
            Self::TileControl { .. } => "tile_control",
            Self::HomeToggle { .. } => "home_toggle",
            Self::EntityControl { .. } => "entity_control",
        }
    }
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionResult {
    pub id: uuid::Uuid,
    /// `done`, `failed` (permanent: do not retry) or `expired`.
    pub status: &'static str,
    pub error: Option<String>,
    /// The action had already been processed; this is the stored outcome.
    pub replayed: bool,
}

pub async fn handler(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<ActionRequest>,
) -> ApiResult<Json<ActionResult>> {
    let stored: Option<(String, String, Option<String>)> =
        sqlx::query_as("SELECT username, status, error FROM actions WHERE id = ?")
            .bind(req.id.to_string())
            .fetch_optional(&state.db)
            .await?;
    if let Some((owner, status, error)) = stored {
        if owner != user.username {
            return Err(ApiError::Forbidden);
        }
        return Ok(Json(ActionResult {
            id: req.id,
            status: if status == "done" { "done" } else { "failed" },
            error,
            replayed: true,
        }));
    }

    if now_ms() - req.created_at > MAX_AGE_MS {
        return Ok(Json(ActionResult {
            id: req.id,
            status: "expired",
            error: Some("queued too long ago".into()),
            replayed: false,
        }));
    }

    let outcome = run(&state, &user.username, req.id, &req.action).await;
    // Upstream outages are transient: report them as errors so the app keeps
    // the action queued, and do not store them.
    let (status, error) = match &outcome {
        Ok(()) => ("done", None),
        Err(ApiError::Upstream(..)) => return Err(outcome.unwrap_err()),
        Err(other) => ("failed", Some(other.to_string())),
    };
    sqlx::query(
        "INSERT INTO actions (id, username, kind, params, status, error, created_at, processed_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO NOTHING",
    )
    .bind(req.id.to_string())
    .bind(&user.username)
    .bind(req.action.kind())
    .bind(serde_json::to_string(&req.action).unwrap_or_default())
    .bind(status)
    .bind(&error)
    .bind(req.created_at)
    .bind(now_ms())
    .execute(&state.db)
    .await?;

    if status == "done" {
        tracing::info!(kind = req.action.kind(), "action done");
        state
            .snapshot_changed(&user.username, req.action.kind())
            .await;
    }
    Ok(Json(ActionResult {
        id: req.id,
        status,
        error,
        replayed: false,
    }))
}

async fn run(
    state: &AppState,
    username: &str,
    action_id: uuid::Uuid,
    action: &Action,
) -> Result<(), ApiError> {
    use crate::access::{Access, Tab};
    let tab = match action {
        Action::RunShortcut { .. }
        | Action::HomeToggle { .. }
        | Action::TileControl { .. }
        | Action::EntityControl { .. } => Tab::Home,
        Action::TaskClose { .. }
        | Action::TaskReopen { .. }
        | Action::TaskAdd { .. }
        | Action::GroceryPlace { .. } => Tab::Tasks,
    };
    if tab == Tab::Home && state.home_assistant_for(username).is_none() {
        return Err(ApiError::Denied("Home isn't available to you.".into()));
    }
    crate::access::require(state, username, tab, Access::Write).await?;
    match action {
        Action::RunShortcut { shortcut_id } => {
            let shortcut = crate::profile::load(state, username)
                .await?
                .profile
                .shortcuts
                .into_iter()
                .find(|s| &s.id == shortcut_id)
                .ok_or(ApiError::NotFound)?;
            match &shortcut.action {
                ShortcutAction::TodoistQuickAdd { text } => {
                    crate::access::require(state, username, Tab::Tasks, Access::Write).await?;
                    add_task(state, username, text, false, None).await
                }
                other => {
                    let (domain, service, data) = shortcut_call(other).ok_or(ApiError::NotFound)?;
                    home_assistant(state, username)?
                        .call_service(
                            &domain,
                            &service,
                            &data,
                            state.home_assistant_token_for(username),
                        )
                        .await
                        .map_err(|e| ApiError::Upstream("home_assistant", e))
                }
            }
        }
        Action::TileControl {
            shortcut_id,
            entity_id,
            control,
            value,
        } => {
            let shortcut = crate::profile::load(state, username)
                .await?
                .profile
                .shortcuts
                .into_iter()
                .find(|tile| &tile.id == shortcut_id)
                .ok_or(ApiError::NotFound)?;
            let entity = tile_control_entity(&shortcut)
                .filter(|entity| *entity == entity_id.as_str())
                .ok_or(ApiError::NotFound)?;
            let ha = home_assistant(state, username)?;
            let (domain, service, data) = ha
                .state(entity)
                .await
                .and_then(|entity| entity.tile_control_call(control, *value))
                .ok_or_else(|| {
                    ApiError::BadRequest(
                        "This tile control is unavailable or its value is invalid".into(),
                    )
                })?;
            ha.call_service(
                domain,
                service,
                &data,
                state.home_assistant_token_for(username),
            )
            .await
            .map_err(|e| ApiError::Upstream("home_assistant", e))
        }
        Action::HomeToggle { entity_id } => {
            // Only entities the app shows may be toggled directly.
            if !crate::snapshot::user_watches(state, username, entity_id).await? {
                return Err(ApiError::Forbidden);
            }
            home_assistant(state, username)?
                .call_service(
                    "homeassistant",
                    "toggle",
                    &serde_json::json!({ "entity_id": entity_id }),
                    state.home_assistant_token_for(username),
                )
                .await
                .map_err(|e| ApiError::Upstream("home_assistant", e))
        }
        Action::EntityControl {
            entity_id,
            control,
            value,
        } => {
            // The search offers actionable domains only; anything a user may
            // already put on a toggle tile, nothing beyond.
            let ha = home_assistant(state, username)?;
            let entity = ha
                .state(entity_id)
                .await
                .filter(|entity| {
                    crate::connectors::home_assistant::ACTIONABLE_DOMAINS.contains(&entity.domain())
                })
                .ok_or(ApiError::NotFound)?;
            let (domain, service, data) =
                entity.entity_control_call(control, *value).ok_or_else(|| {
                    ApiError::BadRequest(
                        "This control is unavailable or its value is invalid".into(),
                    )
                })?;
            ha.call_service(
                domain,
                service,
                &data,
                state.home_assistant_token_for(username),
            )
            .await
            .map_err(|e| ApiError::Upstream("home_assistant", e))
        }
        Action::TaskClose { task_id } | Action::TaskReopen { task_id } => {
            let client = todoist(state, username)?;
            let project = crate::tasks::restricted_project(state, username, client)?;
            crate::tasks::require_task_project(client, task_id, project).await?;
            let result = if matches!(action, Action::TaskClose { .. }) {
                client.close(task_id).await
            } else {
                client.reopen(task_id).await
            };
            result.map_err(crate::tasks::upstream)
        }
        Action::GroceryPlace {
            task_id,
            section_id,
            before_task_id,
        } => {
            let client = todoist(state, username)?;
            let project = client
                .groceries_project()
                .ok_or(ApiError::NotConfigured("groceries"))?;
            client
                .place_grocery(
                    action_id,
                    project,
                    task_id,
                    section_id.as_deref(),
                    before_task_id.as_deref(),
                )
                .await
                .map_err(|error| {
                    if error.is::<crate::connectors::todoist::PlacementChanged>() {
                        ApiError::BadRequest(error.to_string())
                    } else {
                        crate::tasks::upstream(error)
                    }
                })
        }
        Action::TaskAdd {
            text,
            groceries,
            section_id,
        } => add_task(state, username, text, *groceries, section_id.as_deref()).await,
    }
}

async fn add_task(
    state: &AppState,
    username: &str,
    text: &str,
    groceries: bool,
    section_id: Option<&str>,
) -> ApiResult<()> {
    let client = todoist(state, username)?;
    let result = if groceries || state.groceries_only(username) {
        let project = client
            .groceries_project()
            .ok_or(ApiError::NotConfigured("groceries"))?;
        let text = text.trim();
        if text.is_empty() || text.chars().count() > 500 {
            return Err(ApiError::BadRequest(
                "A grocery item needs a title of up to 500 characters.".into(),
            ));
        }
        if let Some(id) = section_id
            && !client
                .grocery_sections(project)
                .await
                .map_err(crate::tasks::upstream)?
                .iter()
                .any(|section| section.id == id)
        {
            return Err(ApiError::BadRequest(
                "This grocery section is no longer available.".into(),
            ));
        }
        client.add_grocery(project, text, section_id).await
    } else if section_id.is_some() {
        return Err(ApiError::BadRequest(
            "Choose a section from Groceries.".into(),
        ));
    } else {
        client.quick_add(text).await
    };
    result.map_err(crate::tasks::upstream)
}

fn todoist<'a>(
    state: &'a AppState,
    username: &str,
) -> Result<&'a crate::connectors::todoist::Todoist, ApiError> {
    state
        .todoist_for(username)
        .map(AsRef::as_ref)
        .ok_or(ApiError::NotConfigured("todoist"))
}

fn home_assistant<'a>(
    state: &'a AppState,
    username: &str,
) -> Result<&'a crate::connectors::home_assistant::HomeAssistant, ApiError> {
    state
        .home_assistant_for(username)
        .map(AsRef::as_ref)
        .ok_or(ApiError::NotConfigured("home_assistant"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_outbox_entries() {
        let req: ActionRequest = serde_json::from_str(
            r#"{"id":"0192f0c4-7c1e-7b4a-9d43-2b8e4f6a1c00","kind":"task_close","params":{"taskId":"abc"},"createdAt":1}"#,
        )
        .unwrap();
        assert!(matches!(req.action, Action::TaskClose { ref task_id } if task_id == "abc"));
        let req: ActionRequest = serde_json::from_str(
            r#"{"id":"0192f0c4-7c1e-7b4a-9d43-2b8e4f6a1c01","kind":"run_shortcut","params":{"shortcutId":"good-night"},"createdAt":1}"#,
        )
        .unwrap();
        assert_eq!(req.action.kind(), "run_shortcut");
    }
}
