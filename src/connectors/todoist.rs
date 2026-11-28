//! Todoist (API v1): today's and overdue tasks, close/reopen, quick add.

use std::sync::Arc;
use std::time::{Duration, Instant};

use anyhow::{Context, bail};
use serde::{Deserialize, Serialize};
use serde_json::json;
use tokio::sync::RwLock;

use super::Health;
use crate::state::AppState;

const API: &str = "https://api.todoist.com/api/v1";
const FRESH_FOR: Duration = Duration::from_secs(60);
const POLL_EVERY: Duration = Duration::from_secs(120);

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Task {
    pub id: String,
    pub content: String,
    #[serde(default)]
    pub description: String,
    /// 1 (normal) to 4 (urgent), as Todoist counts.
    pub priority: u8,
    #[serde(default)]
    pub due: Option<Due>,
    #[serde(default)]
    pub labels: Vec<String>,
    pub project_id: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Due {
    /// `YYYY-MM-DD` or a local/UTC datetime.
    pub date: String,
    #[serde(default)]
    pub string: Option<String>,
    #[serde(default)]
    pub is_recurring: bool,
}

/// Todoist's wire format (snake_case) to our camelCase model.
#[derive(Deserialize)]
struct RawTask {
    id: String,
    content: String,
    #[serde(default)]
    description: String,
    priority: u8,
    due: Option<RawDue>,
    #[serde(default)]
    labels: Vec<String>,
    project_id: String,
}

#[derive(Deserialize)]
struct RawDue {
    date: String,
    string: Option<String>,
    #[serde(default)]
    is_recurring: bool,
}

#[derive(Deserialize)]
struct Page {
    results: Vec<RawTask>,
    next_cursor: Option<String>,
}

impl From<RawTask> for Task {
    fn from(raw: RawTask) -> Self {
        Self {
            id: raw.id,
            content: raw.content,
            description: raw.description,
            priority: raw.priority,
            due: raw.due.map(|d| Due {
                date: d.date,
                string: d.string,
                is_recurring: d.is_recurring,
            }),
            labels: raw.labels,
            project_id: raw.project_id,
        }
    }
}

struct Cache {
    tasks: Vec<Task>,
    fetched: Instant,
}

pub struct Todoist {
    token: String,
    http: reqwest::Client,
    cache: RwLock<Option<Cache>>,
    health: RwLock<Health>,
}

impl Todoist {
    pub fn new(token: String) -> anyhow::Result<Self> {
        Ok(Self {
            token,
            http: super::http_client(),
            cache: RwLock::default(),
            health: RwLock::new(Health::Down),
        })
    }

    pub async fn health(&self) -> Health {
        *self.health.read().await
    }

    /// Today's and overdue open tasks; cached for a minute, and the last
    /// good list is returned while Todoist is unreachable.
    pub async fn today(&self) -> Vec<Task> {
        if let Some(cache) = self.cache.read().await.as_ref()
            && cache.fetched.elapsed() < FRESH_FOR
        {
            return cache.tasks.clone();
        }
        match self.refresh().await {
            Ok(tasks) => tasks,
            Err(error) => {
                tracing::warn!(error = %format!("{error:#}"), "Todoist refresh failed");
                *self.health.write().await = Health::Degraded;
                self.cache
                    .read()
                    .await
                    .as_ref()
                    .map(|c| c.tasks.clone())
                    .unwrap_or_default()
            }
        }
    }

    /// Fetch now; returns the list and stores it.
    pub async fn refresh(&self) -> anyhow::Result<Vec<Task>> {
        let mut tasks = Vec::new();
        let mut cursor: Option<String> = None;
        for _ in 0..10 {
            let mut request = self
                .http
                .get(format!("{API}/tasks/filter"))
                .bearer_auth(&self.token)
                .query(&[("query", "today | overdue"), ("limit", "200")]);
            if let Some(cursor) = &cursor {
                request = request.query(&[("cursor", cursor)]);
            }
            let page: Page = request
                .send()
                .await
                .context("Todoist unreachable")?
                .error_for_status()?
                .json()
                .await?;
            tasks.extend(page.results.into_iter().map(Task::from));
            match page.next_cursor {
                Some(next) => cursor = Some(next),
                None => break,
            }
        }
        tasks.sort_by(|a, b| {
            let due = |t: &Task| t.due.as_ref().map(|d| d.date.clone()).unwrap_or_default();
            due(a).cmp(&due(b)).then(b.priority.cmp(&a.priority))
        });
        *self.cache.write().await = Some(Cache {
            tasks: tasks.clone(),
            fetched: Instant::now(),
        });
        *self.health.write().await = Health::Ok;
        Ok(tasks)
    }

    pub async fn invalidate(&self) {
        *self.cache.write().await = None;
    }

    pub async fn close(&self, id: &str) -> anyhow::Result<()> {
        self.post(&format!("tasks/{}/close", task_id(id)?), None)
            .await
    }

    pub async fn reopen(&self, id: &str) -> anyhow::Result<()> {
        self.post(&format!("tasks/{}/reopen", task_id(id)?), None)
            .await
    }

    /// Natural-language add ("Buy milk tomorrow 9am #Home").
    pub async fn quick_add(&self, text: &str) -> anyhow::Result<()> {
        if text.trim().is_empty() || text.len() > 2000 {
            bail!("task text must be 1-2000 characters");
        }
        self.post("tasks/quick", Some(json!({ "text": text })))
            .await
    }

    async fn post(&self, path: &str, body: Option<serde_json::Value>) -> anyhow::Result<()> {
        let mut request = self
            .http
            .post(format!("{API}/{path}"))
            .bearer_auth(&self.token);
        if let Some(body) = body {
            request = request.json(&body);
        }
        let response = request.send().await.context("Todoist unreachable")?;
        if !response.status().is_success() {
            bail!("Todoist answered {}", response.status());
        }
        self.invalidate().await;
        Ok(())
    }
}

fn task_id(id: &str) -> anyhow::Result<&str> {
    if id.is_empty() || id.len() > 64 || !id.bytes().all(|b| b.is_ascii_alphanumeric()) {
        bail!("invalid task id");
    }
    Ok(id)
}

/// Poll Todoist and tell the user's devices when the list changed upstream
/// (edits in Todoist's own apps, Bob assigning something).
pub async fn watch(account: String, client: Arc<Todoist>, app: AppState) {
    let mut last: Option<Vec<Task>> = None;
    let mut interval = tokio::time::interval(POLL_EVERY);
    loop {
        interval.tick().await;
        match client.refresh().await {
            Ok(tasks) => {
                if last.as_ref().is_some_and(|previous| previous != &tasks) {
                    let users: Vec<String> = app
                        .config
                        .users_of_todoist(&account)
                        .map(str::to_owned)
                        .collect();
                    for user in users {
                        app.snapshot_changed(&user, "tasks").await;
                    }
                }
                last = Some(tasks);
            }
            Err(error) => {
                *client.health.write().await = Health::Degraded;
                tracing::debug!(error = %format!("{error:#}"), "Todoist poll failed");
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn maps_api_tasks() {
        let page: Page = serde_json::from_str(
            r#"{"results":[{"id":"6X7rM8997g3RQmvh","content":"Call plumber","description":"","priority":4,
                "due":{"date":"2026-11-28T10:30:00","string":"today 10:30","is_recurring":false,"lang":"en"},
                "labels":["home"],"project_id":"6Jf8VQXxpwv56VQ7","checked":false}],"next_cursor":null}"#,
        )
        .unwrap();
        let task: Task = page.results.into_iter().next().unwrap().into();
        assert_eq!(task.priority, 4);
        assert_eq!(task.due.unwrap().date, "2026-11-28T10:30:00");
    }

    #[test]
    fn rejects_path_tricks_in_ids() {
        assert!(task_id("6X7rM8997g3RQmvh").is_ok());
        assert!(task_id("../projects").is_err());
    }
}
