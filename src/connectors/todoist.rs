//! Todoist (API v1): today's and overdue tasks, close/reopen, quick add, and
//! one task's details (project, subtasks, comments) with edits and comments.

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
    /// Comments on the task, for a marker in lists.
    #[serde(default)]
    pub comment_count: u32,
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
    #[serde(default)]
    note_count: u32,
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
            comment_count: raw.note_count,
        }
    }
}

struct Cache {
    tasks: Vec<Task>,
    fetched: Instant,
}

pub struct Todoist {
    token: String,
    groceries_project: Option<String>,
    http: reqwest::Client,
    cache: RwLock<Option<Cache>>,
    health: RwLock<Health>,
}

impl Todoist {
    pub fn new(token: String, groceries_project: Option<String>) -> anyhow::Result<Self> {
        if let Some(id) = &groceries_project {
            task_id(id).context("invalid Todoist groceries project ID")?;
        }
        Ok(Self {
            token,
            groceries_project,
            http: super::http_client(),
            cache: RwLock::default(),
            health: RwLock::new(Health::Down),
        })
    }

    pub async fn health(&self) -> Health {
        *self.health.read().await
    }

    pub fn groceries_project(&self) -> Option<&str> {
        self.groceries_project.as_deref()
    }

    pub fn is_grocery(&self, task: &Task) -> bool {
        self.groceries_project() == Some(task.project_id.as_str())
    }

    /// Today's and overdue tasks plus open groceries, cached for a minute. The last
    /// good list is returned while Todoist is unreachable.
    pub async fn open_tasks(&self) -> Vec<Task> {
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
        let mut tasks = self
            .list("tasks/filter", ("query", "today | overdue"))
            .await?;
        if let Some(project) = self.groceries_project() {
            let groceries = self.list("tasks", ("project_id", project)).await?;
            tasks.retain(|task| !self.is_grocery(task));
            tasks.extend(groceries.into_iter().filter(|task| self.is_grocery(task)));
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

    async fn list(&self, path: &str, filter: (&str, &str)) -> anyhow::Result<Vec<Task>> {
        let mut tasks = Vec::new();
        let mut cursor: Option<String> = None;
        for _ in 0..10 {
            let mut request = self
                .http
                .get(format!("{API}/{path}"))
                .bearer_auth(&self.token)
                .query(&[filter, ("limit", "200")]);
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

    pub async fn add_grocery(&self, project: &str, content: &str) -> anyhow::Result<()> {
        self.post(
            "tasks",
            Some(json!({ "project_id": project, "content": content })),
        )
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

/// One task with what its detail view shows.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TaskDetail {
    #[serde(flatten)]
    pub task: Task,
    pub project_name: Option<String>,
    pub added_at: Option<String>,
    /// Open in Todoist.
    pub url: String,
    pub subtasks: Vec<Task>,
    pub comments: Vec<Comment>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Comment {
    pub id: String,
    pub content: String,
    pub posted_at: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub attachment: Option<Attachment>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Attachment {
    pub file_name: Option<String>,
    pub file_url: Option<String>,
}

#[derive(Deserialize)]
struct RawComment {
    id: String,
    #[serde(default)]
    content: String,
    posted_at: Option<String>,
    #[serde(default)]
    is_deleted: bool,
    file_attachment: Option<RawAttachment>,
}

#[derive(Deserialize)]
struct RawAttachment {
    file_name: Option<String>,
    file_url: Option<String>,
}

impl From<RawComment> for Comment {
    fn from(raw: RawComment) -> Self {
        Self {
            id: raw.id,
            content: raw.content,
            posted_at: raw.posted_at,
            attachment: raw.file_attachment.map(|a| Attachment {
                file_name: a.file_name,
                file_url: a.file_url,
            }),
        }
    }
}

#[derive(Deserialize)]
struct RawTaskWithDate {
    #[serde(flatten)]
    task: RawTask,
    added_at: Option<String>,
}

#[derive(Deserialize)]
struct Paged<T> {
    results: Vec<T>,
}

#[derive(Deserialize)]
struct Project {
    name: String,
}

/// Fields of a task edit; `None` leaves a field as it is.
#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct TaskUpdate {
    pub content: Option<String>,
    pub description: Option<String>,
    /// Natural language ("tomorrow 9am", "every monday"); "no date" clears it.
    pub due_string: Option<String>,
    /// 1 (normal) to 4 (urgent).
    pub priority: Option<u8>,
    pub labels: Option<Vec<String>>,
}

impl Todoist {
    async fn get<T: serde::de::DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, &str)],
    ) -> anyhow::Result<T> {
        let response = self
            .http
            .get(format!("{API}/{path}"))
            .bearer_auth(&self.token)
            .query(query)
            .send()
            .await
            .context("Todoist unreachable")?;
        if response.status() == reqwest::StatusCode::NOT_FOUND {
            bail!(NotFound);
        }
        Ok(response.error_for_status()?.json().await?)
    }

    /// A task with its project, open subtasks and comments.
    pub async fn task(
        &self,
        id: &str,
        allowed_project: Option<&str>,
    ) -> anyhow::Result<TaskDetail> {
        let id = task_id(id)?;
        let raw: RawTaskWithDate = self.get(&format!("tasks/{id}"), &[]).await?;
        require_project(&raw.task, allowed_project)?;
        let project_path = format!("projects/{}", raw.task.project_id);
        let parent = [("parent_id", id)];
        let of_task = [("task_id", id)];
        let project = self.get::<Project>(&project_path, &[]);
        let subtasks = self.get::<Paged<RawTask>>("tasks", &parent);
        let comments = self.get::<Paged<RawComment>>("comments", &of_task);
        let (project, subtasks, comments) = tokio::join!(project, subtasks, comments);
        Ok(TaskDetail {
            task: raw.task.into(),
            project_name: project.ok().map(|p| p.name),
            added_at: raw.added_at,
            url: format!("https://app.todoist.com/app/task/{id}"),
            subtasks: subtasks
                .map(|p| {
                    p.results
                        .into_iter()
                        .filter(|task| require_project(task, allowed_project).is_ok())
                        .map(Task::from)
                        .collect()
                })
                .unwrap_or_default(),
            comments: comments?
                .results
                .into_iter()
                .filter(|c| !c.is_deleted)
                .map(Comment::from)
                .collect(),
        })
    }

    pub async fn check_project(&self, id: &str, project: &str) -> anyhow::Result<()> {
        let id = task_id(id)?;
        let task: RawTask = self.get(&format!("tasks/{id}"), &[]).await?;
        require_project(&task, Some(project))
    }

    pub async fn update(&self, id: &str, update: &TaskUpdate) -> anyhow::Result<()> {
        let id = task_id(id)?;
        let mut body = serde_json::Map::new();
        if let Some(content) = &update.content {
            body.insert("content".into(), json!(content));
        }
        if let Some(description) = &update.description {
            body.insert("description".into(), json!(description));
        }
        if let Some(due) = &update.due_string {
            body.insert("due_string".into(), json!(due));
        }
        if let Some(priority) = update.priority {
            body.insert("priority".into(), json!(priority));
        }
        if let Some(labels) = &update.labels {
            body.insert("labels".into(), json!(labels));
        }
        self.post(&format!("tasks/{id}"), Some(body.into())).await
    }

    pub async fn add_comment(&self, id: &str, content: &str) -> anyhow::Result<Comment> {
        let id = task_id(id)?;
        let response = self
            .http
            .post(format!("{API}/comments"))
            .bearer_auth(&self.token)
            .json(&json!({ "task_id": id, "content": content }))
            .send()
            .await
            .context("Todoist unreachable")?
            .error_for_status()?;
        self.invalidate().await;
        Ok(response.json::<RawComment>().await?.into())
    }
}

fn require_project(task: &RawTask, project: Option<&str>) -> anyhow::Result<()> {
    if project.is_some_and(|id| id != task.project_id) {
        bail!(NotFound);
    }
    Ok(())
}

/// Todoist answered 404: the task is gone or not this user's.
#[derive(Debug, thiserror::Error)]
#[error("not found in Todoist")]
pub struct NotFound;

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
                        if app.groceries_only(&user)
                            && last.as_ref().is_some_and(|previous| {
                                previous
                                    .iter()
                                    .filter(|task| client.is_grocery(task))
                                    .eq(tasks.iter().filter(|task| client.is_grocery(task)))
                            })
                        {
                            continue;
                        }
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

    #[test]
    fn project_scope_is_exact_and_private_tasks_return_not_found() {
        let task: RawTask = serde_json::from_value(json!({
            "id": "abc",
            "content": "Milk",
            "priority": 1,
            "project_id": "groceries",
        }))
        .unwrap();
        assert!(require_project(&task, None).is_ok());
        assert!(require_project(&task, Some("groceries")).is_ok());
        assert!(
            require_project(&task, Some("private"))
                .unwrap_err()
                .is::<NotFound>()
        );
    }
}
