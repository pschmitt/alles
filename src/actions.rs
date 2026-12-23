//! `POST /api/v1/actions`: the app's offline outbox. Every action carries a
//! client-generated UUID; a retry of an action the server already ran gets
//! the stored outcome instead of running it twice, and so does one whose
//! answer was lost (see [`once`]).

use std::collections::HashMap;
use std::sync::{Arc, Mutex, PoisonError, Weak};

use axum::Json;
use axum::extract::State;
use serde::{Deserialize, Serialize};

use crate::auth::CurrentUser;
use crate::config::ShortcutAction;
use crate::connectors::AnswerLost;
use crate::connectors::home_assistant::{repeatable, shortcut_call, tile_control_entity};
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

/// Actions being worked on, so that a second upload of one waits for the first.
#[derive(Clone, Default)]
pub struct Running(Arc<Mutex<HashMap<uuid::Uuid, Weak<tokio::sync::Mutex<()>>>>>);

impl Running {
    fn lock_for(&self, id: uuid::Uuid) -> Arc<tokio::sync::Mutex<()>> {
        let mut locks = self.0.lock().unwrap_or_else(PoisonError::into_inner);
        locks.retain(|_, lock| lock.strong_count() > 0);
        if let Some(lock) = locks.get(&id).and_then(Weak::upgrade) {
            return lock;
        }
        let lock = Arc::default();
        locks.insert(id, Arc::downgrade(&lock));
        lock
    }
}

pub async fn handler(
    State(state): State<AppState>,
    user: CurrentUser,
    Json(req): Json<ActionRequest>,
) -> ApiResult<Json<ActionResult>> {
    // On its own task: an app that hangs up must not cut the action off
    // between the call and its outcome.
    let work = tokio::spawn(async move {
        let lock = state.running_actions.lock_for(req.id);
        let _running = lock.lock().await;
        process(&state, &user.username, &req).await
    });
    work.await
        .map_err(|error| ApiError::Internal(error.into()))?
        .map(Json)
}

async fn process(state: &AppState, username: &str, req: &ActionRequest) -> ApiResult<ActionResult> {
    let stored: Option<(String, String, Option<String>)> =
        sqlx::query_as("SELECT username, status, error FROM actions WHERE id = ?")
            .bind(req.id.to_string())
            .fetch_optional(&state.db)
            .await?;
    if let Some((owner, status, error)) = stored {
        if owner != username {
            return Err(ApiError::Forbidden);
        }
        return Ok(ActionResult {
            id: req.id,
            status: if status == "done" { "done" } else { "failed" },
            error,
            replayed: true,
        });
    }

    if now_ms() - req.created_at > MAX_AGE_MS {
        return Ok(ActionResult {
            id: req.id,
            status: "expired",
            error: Some("queued too long ago".into()),
            replayed: false,
        });
    }

    let outcome = run(state, username, req).await;
    // Upstream outages are transient: report them as errors so the app keeps
    // the action queued, and do not store them.
    let (status, error) = match &outcome {
        Ok(()) => ("done", None),
        Err(ApiError::Upstream(..)) => return Err(outcome.unwrap_err()),
        Err(other) => ("failed", Some(other.to_string())),
    };
    store(state, username, req, status, error.as_deref()).await?;

    if status == "done" {
        tracing::info!(kind = req.action.kind(), "action done");
        state.snapshot_changed(username, req.action.kind()).await;
    }
    Ok(ActionResult {
        id: req.id,
        status,
        error,
        replayed: false,
    })
}

async fn store(
    state: &AppState,
    username: &str,
    req: &ActionRequest,
    status: &str,
    error: Option<&str>,
) -> ApiResult<()> {
    sqlx::query(
        "INSERT INTO actions (id, username, kind, params, status, error, created_at, processed_at) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO UPDATE SET \
         status = excluded.status, error = excluded.error, processed_at = excluded.processed_at",
    )
    .bind(req.id.to_string())
    .bind(username)
    .bind(req.action.kind())
    .bind(serde_json::to_string(&req.action).unwrap_or_default())
    .bind(status)
    .bind(error)
    .bind(req.created_at)
    .bind(now_ms())
    .execute(&state.db)
    .await?;
    Ok(())
}

/// Make a call that would do harm if it ran twice, and that `service` cannot
/// recognise when it comes again.
///
/// The action counts as unconfirmed from before the call until its answer: a
/// lost answer, or a server that stops in between, then leaves a failed action
/// that no retry runs again.
async fn once(
    state: &AppState,
    username: &str,
    req: &ActionRequest,
    service: &str,
    call: impl Future<Output = anyhow::Result<()>>,
) -> anyhow::Result<ApiResult<()>> {
    let unconfirmed = format!("{service} didn't confirm it. Check before you try again.");
    store(state, username, req, "failed", Some(&unconfirmed)).await?;
    match call.await {
        Ok(()) => Ok(Ok(())),
        Err(error) if error.is::<AnswerLost>() => {
            tracing::warn!(kind = req.action.kind(), error = %format!("{error:#}"), "action unconfirmed");
            Ok(Err(ApiError::BadRequest(unconfirmed)))
        }
        Err(error) => {
            // It did not run, so a retry may.
            sqlx::query("DELETE FROM actions WHERE id = ?")
                .bind(req.id.to_string())
                .execute(&state.db)
                .await?;
            Err(error)
        }
    }
}

/// Call Home Assistant, with the user's own token if there is one.
async fn call_home(
    state: &AppState,
    username: &str,
    req: &ActionRequest,
    domain: &str,
    service: &str,
    data: &serde_json::Value,
) -> ApiResult<()> {
    let token = state.home_assistant_token_for(username);
    let call = home_assistant(state, username)?.call_service(domain, service, data, token);
    let result = if repeatable(domain, service, data) {
        call.await.map(Ok)
    } else {
        once(state, username, req, "Home Assistant", call).await
    };
    result.map_err(|error| ApiError::Upstream("home_assistant", error))?
}

async fn run(state: &AppState, username: &str, req: &ActionRequest) -> ApiResult<()> {
    use crate::access::{Access, Tab};
    let action = &req.action;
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
                    add_task(state, username, req, text, false, None).await
                }
                other => {
                    let (domain, service, data) = shortcut_call(other).ok_or(ApiError::NotFound)?;
                    call_home(state, username, req, &domain, &service, &data).await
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
            call_home(state, username, req, domain, service, &data).await
        }
        Action::HomeToggle { entity_id } => {
            // Only entities the app shows may be toggled directly.
            if !crate::snapshot::user_watches(state, username, entity_id).await? {
                return Err(ApiError::Forbidden);
            }
            let data = serde_json::json!({ "entity_id": entity_id });
            call_home(state, username, req, "homeassistant", "toggle", &data).await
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
            call_home(state, username, req, domain, service, &data).await
        }
        Action::TaskClose { task_id } | Action::TaskReopen { task_id } => {
            let client = todoist(state, username)?;
            let project = crate::tasks::restricted_project(state, username, client)?;
            crate::tasks::require_task_project(client, task_id, project).await?;
            let result = if matches!(action, Action::TaskClose { .. }) {
                client.close(req.id, task_id).await
            } else {
                client.reopen(req.id, task_id).await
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
                    req.id,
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
        } => {
            add_task(
                state,
                username,
                req,
                text,
                *groceries,
                section_id.as_deref(),
            )
            .await
        }
    }
}

async fn add_task(
    state: &AppState,
    username: &str,
    req: &ActionRequest,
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
        client.add_grocery(req.id, project, text, section_id).await
    } else if section_id.is_some() {
        return Err(ApiError::BadRequest(
            "Choose a section from Groceries.".into(),
        ));
    } else {
        let added = once(state, username, req, "Todoist", client.quick_add(text)).await;
        return added.map_err(crate::tasks::upstream)?;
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

    use std::sync::atomic::{AtomicUsize, Ordering};
    use std::time::Duration;

    use axum::Router;
    use axum::http::{Method, StatusCode};
    use serde_json::{Value, json};
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpListener;

    use crate::admin::tests::{send, setup};
    use crate::connectors::{home_assistant::HomeAssistant, todoist::Todoist};

    /// Answers each request with the next status, then with the last one. A 0
    /// closes the connection without an answer.
    struct Upstream {
        calls: AtomicUsize,
        bodies: Mutex<Vec<String>>,
    }

    impl Upstream {
        fn calls(&self) -> usize {
            self.calls.load(Ordering::SeqCst)
        }
    }

    fn upstream(listener: TcpListener, statuses: &'static [u16], delay: Duration) -> Arc<Upstream> {
        let upstream = Arc::new(Upstream {
            calls: AtomicUsize::new(0),
            bodies: Mutex::default(),
        });
        let seen = upstream.clone();
        tokio::spawn(async move {
            while let Ok((mut socket, _)) = listener.accept().await {
                let seen = seen.clone();
                tokio::spawn(async move {
                    let mut request = Vec::new();
                    let body = loop {
                        let mut chunk = [0; 4096];
                        let read = socket.read(&mut chunk).await.unwrap_or(0);
                        if read == 0 {
                            return;
                        }
                        request.extend_from_slice(&chunk[..read]);
                        let text = String::from_utf8_lossy(&request);
                        let Some((head, body)) = text.split_once("\r\n\r\n") else {
                            continue;
                        };
                        let length: usize = head
                            .lines()
                            .filter_map(|line| line.split_once(':'))
                            .find(|(name, _)| name.eq_ignore_ascii_case("content-length"))
                            .map_or(0, |(_, value)| value.trim().parse().unwrap());
                        if body.len() >= length {
                            break body.to_owned();
                        }
                    };
                    let form: HashMap<String, String> =
                        url::form_urlencoded::parse(body.as_bytes())
                            .into_owned()
                            .collect();
                    let call = seen.calls.fetch_add(1, Ordering::SeqCst);
                    let commands = form.get("commands").cloned();
                    seen.bodies
                        .lock()
                        .unwrap()
                        .push(commands.clone().unwrap_or(body));
                    tokio::time::sleep(delay).await;
                    let status = statuses[call.min(statuses.len() - 1)];
                    if status == 0 {
                        return;
                    }
                    let reply = match commands {
                        Some(commands) => {
                            let commands: Value = serde_json::from_str(&commands).unwrap();
                            let id = commands[0]["uuid"].as_str().unwrap();
                            json!({ "sync_status": { id: "ok" } }).to_string()
                        }
                        None => "[]".to_owned(),
                    };
                    let reply = format!(
                        "HTTP/1.1 {status} X\r\nContent-Type: application/json\r\n\
                         Content-Length: {}\r\nConnection: close\r\n\r\n{reply}",
                        reply.len()
                    );
                    let _ = socket.write_all(reply.as_bytes()).await;
                });
            }
        });
        upstream
    }

    /// Alice with Home Assistant and Todoist at `address`, and three tiles.
    async fn server(address: std::net::SocketAddr) -> AppState {
        let mut state = setup().await;
        let alice = Arc::make_mut(&mut state.config)
            .users
            .get_mut("alice")
            .unwrap();
        alice.home_assistant = Some("home".into());
        alice.todoist = Some("tasks".into());
        let config = crate::config::HomeAssistantConfig {
            url: format!("http://{address}/").parse().unwrap(),
            token_file: "/unused".into(),
        };
        let home = HomeAssistant::new("home", &config, "token".into()).unwrap();
        state.home_assistants = Arc::new(HashMap::from([("home".into(), Arc::new(home))]));
        let tasks = Todoist::new("token".into(), Some("groceries1".into()))
            .unwrap()
            .with_api(format!("http://{address}"));
        state.todoists = Arc::new(HashMap::from([("tasks".into(), Arc::new(tasks))]));

        let tile = |id: &str, action: Value| json!({"id": id, "title": id, "icon": "bulb", "color": "lime", "action": action});
        let tiles = json!([
            tile(
                "script",
                json!({"kind": "script", "entity_id": "script.gate"})
            ),
            tile(
                "scene",
                json!({"kind": "scene", "entity_id": "scene.evening"})
            ),
            tile(
                "toggle",
                json!({"kind": "toggle", "entity_id": "cover.garage"})
            ),
        ]);
        let (status, saved) = send(
            &crate::api::router(state.clone()),
            Method::PUT,
            "/api/v1/users/alice/profile",
            "alice",
            json!({"version": 1, "shortcuts": tiles}),
        )
        .await;
        assert_eq!(status, StatusCode::OK, "{saved}");
        state
    }

    async fn listen() -> (TcpListener, std::net::SocketAddr) {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let address = listener.local_addr().unwrap();
        (listener, address)
    }

    fn tile(id: &str) -> Value {
        json!({"id": uuid::Uuid::now_v7(), "createdAt": now_ms(),
            "kind": "run_shortcut", "params": {"shortcutId": id}})
    }

    async fn post(app: &Router, action: &Value) -> (StatusCode, Value) {
        send(
            app,
            Method::POST,
            "/api/v1/actions",
            "alice",
            action.clone(),
        )
        .await
    }

    async fn until(condition: impl Fn() -> bool) {
        while !condition() {
            tokio::time::sleep(Duration::from_millis(5)).await;
        }
    }

    #[tokio::test]
    async fn a_lost_answer_is_not_a_reason_to_run_it_again() {
        // The connection breaks, the proxy gives up, Home Assistant fails.
        for statuses in [&[0, 200], &[504, 200], &[500, 200], &[400, 200]] as [&[u16]; 4] {
            for id in ["script", "toggle"] {
                let (listener, address) = listen().await;
                let home = upstream(listener, statuses, Duration::ZERO);
                let app = crate::api::router(server(address).await);
                let action = tile(id);
                let (status, first) = post(&app, &action).await;
                // What installed apps understand: 200, `failed` and a text.
                assert_eq!(status, StatusCode::OK, "{first}");
                assert_eq!(first["status"], "failed");
                assert!(first["error"].as_str().unwrap().contains("didn't confirm"));
                let (status, again) = post(&app, &action).await;
                assert_eq!(status, StatusCode::OK);
                assert_eq!(
                    (&again["status"], &again["replayed"]),
                    (&json!("failed"), &json!(true))
                );
                assert_eq!(home.calls(), 1, "{statuses:?} {id}");
            }
        }
    }

    #[tokio::test]
    async fn a_repeatable_call_is_retried() {
        let (listener, address) = listen().await;
        let home = upstream(listener, &[0, 200], Duration::ZERO);
        let app = crate::api::router(server(address).await);
        let action = tile("scene");
        assert_eq!(post(&app, &action).await.0, StatusCode::BAD_GATEWAY);
        assert_eq!(post(&app, &action).await.1["status"], "done");
        assert_eq!(home.calls(), 2);
    }

    #[tokio::test]
    async fn a_call_that_never_ran_stays_queued() {
        let (listener, address) = listen().await;
        drop(listener);
        let app = crate::api::router(server(address).await);
        let action = tile("toggle");
        assert_eq!(post(&app, &action).await.0, StatusCode::BAD_GATEWAY);
        let listener = TcpListener::bind(address).await.unwrap();
        let home = upstream(listener, &[503, 502, 401, 200], Duration::ZERO);
        for _ in 0..3 {
            assert_eq!(post(&app, &action).await.0, StatusCode::BAD_GATEWAY);
        }
        assert_eq!(post(&app, &action).await.1["status"], "done");
        assert_eq!(home.calls(), 4);
    }

    #[tokio::test]
    async fn the_same_action_twice_at_once_runs_once() {
        let (listener, address) = listen().await;
        let home = upstream(listener, &[200], Duration::from_millis(100));
        let app = crate::api::router(server(address).await);
        for id in ["toggle", "scene"] {
            let action = tile(id);
            let before = home.calls();
            let (first, second) = tokio::join!(post(&app, &action), post(&app, &action));
            assert_eq!(
                (&first.1["status"], &second.1["status"]),
                (&json!("done"), &json!("done"))
            );
            assert_ne!(first.1["replayed"], second.1["replayed"]);
            assert_eq!(home.calls(), before + 1);
        }
    }

    #[tokio::test]
    async fn an_app_that_hangs_up_gets_the_outcome_later() {
        let (listener, address) = listen().await;
        let home = upstream(listener, &[200], Duration::from_millis(100));
        let app = crate::api::router(server(address).await);
        let action = tile("toggle");
        let request = tokio::spawn({
            let (app, action) = (app.clone(), action.clone());
            async move { post(&app, &action).await }
        });
        until(|| home.calls() == 1).await;
        request.abort();
        assert_eq!(post(&app, &action).await.1["status"], "done");
        assert_eq!(home.calls(), 1);
    }

    #[tokio::test]
    async fn a_restart_during_the_call_leaves_it_unconfirmed() {
        let (listener, address) = listen().await;
        let home = upstream(listener, &[200], Duration::from_secs(60));
        let state = server(address).await;
        let action = tile("toggle");
        let request = tokio::spawn({
            let (app, action) = (crate::api::router(state.clone()), action.clone());
            async move { post(&app, &action).await }
        });
        until(|| home.calls() == 1).await;
        // The next process knows only the database.
        let restarted = AppState {
            running_actions: Running::default(),
            ..state
        };
        let (_, result) = post(&crate::api::router(restarted), &action).await;
        assert_eq!(result["status"], "failed");
        assert!(result["error"].as_str().unwrap().contains("didn't confirm"));
        assert_eq!(home.calls(), 1);
        request.abort();
    }

    #[tokio::test]
    async fn todoist_recognises_a_repeated_command() {
        for (kind, params, command) in [
            ("task_close", json!({"taskId": "t1"}), "item_close"),
            ("task_reopen", json!({"taskId": "t1"}), "item_uncomplete"),
            (
                "task_add",
                json!({"text": "Milk", "groceries": true}),
                "item_add",
            ),
        ] {
            let (listener, address) = listen().await;
            let todoist = upstream(listener, &[0, 200], Duration::ZERO);
            let app = crate::api::router(server(address).await);
            let action = json!({"id": uuid::Uuid::now_v7(), "createdAt": now_ms(),
                "kind": kind, "params": params});
            assert_eq!(post(&app, &action).await.0, StatusCode::BAD_GATEWAY);
            assert_eq!(post(&app, &action).await.1["status"], "done", "{kind}");
            let bodies = todoist.bodies.lock().unwrap();
            assert_eq!(bodies.len(), 2);
            assert_eq!(bodies[0], bodies[1]);
            let sent: Value = serde_json::from_str(&bodies[0]).unwrap();
            assert_eq!(sent[0]["type"], command);
            assert_eq!(sent[0]["uuid"], action["id"]);
        }
    }

    #[tokio::test]
    async fn a_quick_add_without_an_answer_is_not_sent_again() {
        let (listener, address) = listen().await;
        let todoist = upstream(listener, &[503, 0, 200], Duration::ZERO);
        let app = crate::api::router(server(address).await);
        let action = json!({"id": uuid::Uuid::now_v7(), "createdAt": now_ms(),
            "kind": "task_add", "params": {"text": "Call Bob tomorrow"}});
        assert_eq!(post(&app, &action).await.0, StatusCode::BAD_GATEWAY);
        for _ in 0..2 {
            let (_, result) = post(&app, &action).await;
            assert_eq!(result["status"], "failed");
            assert!(
                result["error"]
                    .as_str()
                    .unwrap()
                    .starts_with("Todoist didn't confirm")
            );
        }
        assert_eq!(todoist.calls(), 2);
    }
}
