//! Todoist (API v1): today's and overdue tasks, close/reopen, quick add, and
//! one task's details (project, subtasks, comments) with edits and comments.

use std::collections::{BTreeMap, HashSet};
use std::sync::Arc;
use std::time::{Duration, Instant};

use anyhow::{Context, bail};
use serde::{Deserialize, Serialize};
use serde_json::json;
use tokio::sync::{Mutex, RwLock};
use uuid::Uuid;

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
    #[serde(default)]
    pub section_id: Option<String>,
    #[serde(default)]
    pub parent_id: Option<String>,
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
    section_id: Option<String>,
    parent_id: Option<String>,
    order_key: Option<String>,
    #[serde(default)]
    child_order: i64,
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
struct Page<T> {
    #[serde(alias = "items")]
    results: Vec<T>,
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
            section_id: raw.section_id,
            parent_id: raw.parent_id,
            comment_count: raw.note_count,
        }
    }
}

#[derive(Clone, Serialize, PartialEq, Eq)]
pub struct Section {
    pub id: String,
    pub name: String,
}

#[derive(Deserialize)]
struct RawSection {
    id: String,
    name: String,
    project_id: String,
    section_order: u32,
    order_key: Option<String>,
    #[serde(default)]
    is_archived: bool,
    #[serde(default)]
    is_deleted: bool,
}

#[derive(Clone, Default, PartialEq)]
pub struct OpenTasks {
    pub tasks: Vec<Task>,
    pub grocery_sections: Vec<Section>,
}

#[derive(Deserialize)]
struct CompletedGrocery {
    content: String,
    project_id: String,
    completed_at: jiff::Timestamp,
}

struct GroceryHistory {
    names: Vec<String>,
    checked: Instant,
}

struct Cache {
    open: OpenTasks,
    fetched: Instant,
}

pub struct Todoist {
    api: String,
    token: String,
    groceries_project: Option<String>,
    http: reqwest::Client,
    cache: RwLock<Option<Cache>>,
    grocery_placement: Mutex<()>,
    grocery_history: Mutex<Option<GroceryHistory>>,
    health: RwLock<Health>,
}

impl Todoist {
    pub fn new(token: String, groceries_project: Option<String>) -> anyhow::Result<Self> {
        if let Some(id) = &groceries_project {
            task_id(id).context("invalid Todoist groceries project ID")?;
        }
        Ok(Self {
            api: API.to_owned(),
            token,
            groceries_project,
            http: super::http_client(),
            cache: RwLock::default(),
            grocery_placement: Mutex::default(),
            grocery_history: Mutex::default(),
            health: RwLock::new(Health::Down),
        })
    }

    #[cfg(test)]
    pub fn with_api(mut self, api: String) -> Self {
        self.api = api;
        self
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
    pub async fn open_tasks(&self) -> OpenTasks {
        if let Some(cache) = self.cache.read().await.as_ref()
            && cache.fetched.elapsed() < FRESH_FOR
        {
            return cache.open.clone();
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
                    .map(|c| c.open.clone())
                    .unwrap_or_default()
            }
        }
    }

    /// Fetch now; returns the list and stores it.
    async fn refresh(&self) -> anyhow::Result<OpenTasks> {
        let mut tasks = self
            .list::<RawTask>("tasks/filter", &[("query", "today | overdue")])
            .await?
            .into_iter()
            .map(Task::from)
            .collect::<Vec<_>>();
        let mut grocery_sections = Vec::new();
        let mut health = Health::Ok;
        tasks.sort_by(|a, b| {
            let due = |t: &Task| t.due.as_ref().map(|d| d.date.clone()).unwrap_or_default();
            due(a).cmp(&due(b)).then(b.priority.cmp(&a.priority))
        });
        if let Some(project) = self.groceries_project() {
            let (groceries, sections) =
                tokio::join!(self.grocery_tasks(project), self.grocery_sections(project),);
            grocery_sections = match sections {
                Ok(sections) => sections,
                Err(error) => {
                    tracing::warn!(error = %format!("{error:#}"), "Todoist sections refresh failed");
                    health = Health::Degraded;
                    self.cache
                        .read()
                        .await
                        .as_ref()
                        .map(|cache| cache.open.grocery_sections.clone())
                        .unwrap_or_default()
                }
            };
            tasks.retain(|task| !self.is_grocery(task));
            tasks.extend(groceries?.into_iter().map(Task::from));
        }
        let open = OpenTasks {
            tasks,
            grocery_sections,
        };
        *self.cache.write().await = Some(Cache {
            open: open.clone(),
            fetched: Instant::now(),
        });
        *self.health.write().await = health;
        Ok(open)
    }

    async fn grocery_tasks(&self, project: &str) -> anyhow::Result<Vec<RawTask>> {
        let mut tasks = self
            .list::<RawTask>("tasks", &[("project_id", project)])
            .await?;
        tasks.retain(|task| task.project_id == project);
        let mut groups: BTreeMap<_, Vec<RawTask>> = BTreeMap::new();
        for task in tasks {
            groups
                .entry((task.section_id.clone(), task.parent_id.clone()))
                .or_default()
                .push(task);
        }
        let tasks = groups
            .into_values()
            .flat_map(|mut siblings| {
                if siblings.iter().all(|task| task.order_key.is_some()) {
                    siblings.sort_by(|a, b| a.order_key.cmp(&b.order_key));
                } else {
                    siblings.sort_by_key(|task| task.child_order);
                }
                siblings
            })
            .collect();
        Ok(tasks)
    }

    pub async fn place_grocery(
        &self,
        action_id: Uuid,
        project: &str,
        id: &str,
        section: Option<&str>,
        before: Option<&str>,
    ) -> anyhow::Result<()> {
        let _placement = self.grocery_placement.lock().await;
        let tasks = self.grocery_tasks(project).await?;
        let source = tasks
            .iter()
            .find(|task| task.id == id && task.parent_id.is_none())
            .ok_or(NotFound)?;
        if let Some(section) = section
            && !self
                .grocery_sections(project)
                .await?
                .iter()
                .any(|item| item.id == section)
        {
            return Err(PlacementChanged.into());
        }
        let mut siblings: Vec<_> = tasks
            .iter()
            .filter(|task| {
                task.id != id && task.parent_id.is_none() && task.section_id.as_deref() == section
            })
            .collect();
        let index = match before {
            Some(before) => siblings
                .iter()
                .position(|task| task.id == before)
                .ok_or(PlacementChanged)?,
            None => siblings.len(),
        };

        let moving = source.section_id.as_deref() != section;
        let (command, args) = if (moving || source.order_key.is_some())
            && siblings.iter().all(|task| task.order_key.is_some())
        {
            let lower = index
                .checked_sub(1)
                .and_then(|i| siblings[i].order_key.as_deref());
            let upper = siblings
                .get(index)
                .and_then(|task| task.order_key.as_deref());
            let key = grocery_order_key(lower, upper).ok_or(PlacementChanged)?;
            ("item_update", json!({ "id": id, "order_key": key }))
        } else {
            // Projects that have not migrated to fractional keys still use child_order.
            siblings.insert(index, source);
            let items: Vec<_> = siblings
                .iter()
                .enumerate()
                .map(|(i, task)| json!({ "id": task.id, "child_order": i + 1 }))
                .collect();
            ("item_reorder", json!({ "items": items }))
        };
        if moving {
            let move_id = Uuid::from_u128(action_id.as_u128() ^ (1 << 127));
            let args = match section {
                Some(section) => json!({ "id": id, "section_id": section }),
                None => json!({ "id": id, "project_id": project }),
            };
            self.grocery_command(move_id, "item_move", args).await?;
        }
        self.grocery_command(action_id, command, args).await
    }

    async fn grocery_command(
        &self,
        id: Uuid,
        command: &str,
        args: serde_json::Value,
    ) -> anyhow::Result<()> {
        match self.command(id, command, args).await? {
            Some(_) => Err(PlacementChanged.into()),
            None => Ok(()),
        }
    }

    /// Run one Sync command; returns Todoist's error when it refused it.
    /// Todoist runs a command once per `id`, so sending it again is safe.
    async fn command(
        &self,
        id: Uuid,
        command: &str,
        args: serde_json::Value,
    ) -> anyhow::Result<Option<CommandError>> {
        // Only commands that create something use the temporary id.
        let commands_json =
            json!([{ "type": command, "uuid": id, "temp_id": id, "args": args }]).to_string();
        let body: String = url::form_urlencoded::Serializer::new(String::new())
            .append_pair("commands", &commands_json)
            .finish();
        let mut response: serde_json::Value = self
            .http
            .post(format!("{}/sync", self.api))
            .bearer_auth(&self.token)
            .header(
                reqwest::header::CONTENT_TYPE,
                "application/x-www-form-urlencoded",
            )
            .body(body)
            .send()
            .await?
            .error_for_status()?
            .json()
            .await?;
        self.invalidate().await;
        let status = response["sync_status"][id.to_string()].take();
        if status == "ok" {
            return Ok(None);
        }
        Ok(Some(serde_json::from_value(status).unwrap_or_default()))
    }

    /// A command on tasks, whose refusal is worth showing.
    async fn task_command(
        &self,
        id: Uuid,
        command: &str,
        args: serde_json::Value,
    ) -> anyhow::Result<()> {
        match self.command(id, command, args).await? {
            None => Ok(()),
            Some(error) => match error.http_code {
                Some(404) => Err(NotFound.into()),
                Some(code @ (429 | 500..)) => bail!("Todoist answered {code}"),
                _ => Err(Refused(error.error).into()),
            },
        }
    }

    pub async fn grocery_history(&self) -> Vec<String> {
        let Some(project) = self.groceries_project() else {
            return Vec::new();
        };
        let mut cache = self.grocery_history.lock().await;
        if let Some(history) = cache.as_ref()
            && history.checked.elapsed() < Duration::from_secs(600)
        {
            return history.names.clone();
        }
        let until = jiff::Timestamp::now();
        let since = until
            .saturating_sub(Duration::from_secs(84 * 24 * 60 * 60))
            .unwrap_or(jiff::Timestamp::MIN);
        let items = self
            .list::<CompletedGrocery>(
                "tasks/completed/by_completion_date",
                &[
                    ("project_id", project),
                    ("since", &since.to_string()),
                    ("until", &until.to_string()),
                ],
            )
            .await;
        let names = match items {
            Ok(mut items) => {
                items.sort_by_key(|item| std::cmp::Reverse(item.completed_at));
                let mut seen = HashSet::new();
                items
                    .iter()
                    .filter(|item| item.project_id == project)
                    .map(|item| item.content.trim())
                    .filter(|name| {
                        !name.is_empty()
                            && name.chars().count() <= 500
                            && seen.insert(name.to_lowercase())
                    })
                    .take(200)
                    .map(str::to_owned)
                    .collect()
            }
            Err(error) => {
                tracing::debug!(%error, "Todoist grocery history refresh failed");
                cache
                    .take()
                    .map(|history| history.names)
                    .unwrap_or_default()
            }
        };
        *cache = Some(GroceryHistory {
            names: names.clone(),
            checked: Instant::now(),
        });
        names
    }

    pub async fn grocery_sections(&self, project: &str) -> anyhow::Result<Vec<Section>> {
        let mut sections = self
            .list::<RawSection>("sections", &[("project_id", project)])
            .await?;
        sections.retain(|section| {
            section.project_id == project && !section.is_archived && !section.is_deleted
        });
        if sections.iter().all(|section| section.order_key.is_some()) {
            sections.sort_by(|a, b| a.order_key.cmp(&b.order_key));
        } else {
            sections.sort_by_key(|section| section.section_order);
        }
        Ok(sections
            .into_iter()
            .map(|section| Section {
                id: section.id,
                name: section.name,
            })
            .collect())
    }

    async fn list<T: serde::de::DeserializeOwned>(
        &self,
        path: &str,
        filters: &[(&str, &str)],
    ) -> anyhow::Result<Vec<T>> {
        let mut results = Vec::new();
        let mut cursor: Option<String> = None;
        for _ in 0..10 {
            let mut request = self
                .http
                .get(format!("{}/{path}", self.api))
                .bearer_auth(&self.token)
                .query(filters)
                .query(&[("limit", "200")]);
            if let Some(cursor) = &cursor {
                request = request.query(&[("cursor", cursor)]);
            }
            let page: Page<T> = request
                .send()
                .await
                .context("Todoist unreachable")?
                .error_for_status()?
                .json()
                .await?;
            results.extend(page.results);
            match page.next_cursor {
                Some(next) => cursor = Some(next),
                None => break,
            }
        }
        Ok(results)
    }

    pub async fn invalidate(&self) {
        *self.cache.write().await = None;
    }

    pub async fn close(&self, action: Uuid, id: &str) -> anyhow::Result<()> {
        self.task_command(action, "item_close", json!({ "id": task_id(id)? }))
            .await
    }

    pub async fn reopen(&self, action: Uuid, id: &str) -> anyhow::Result<()> {
        self.task_command(action, "item_uncomplete", json!({ "id": task_id(id)? }))
            .await
    }

    /// Natural-language add ("Buy milk tomorrow 9am #Home"). Todoist has no
    /// Sync command for it and ignores request ids, so this is the one write
    /// that must not be sent again on a guess (see [`super::AnswerLost`]).
    pub async fn quick_add(&self, text: &str) -> anyhow::Result<()> {
        if text.trim().is_empty() || text.len() > 2000 {
            bail!("task text must be 1-2000 characters");
        }
        self.post("tasks/quick", json!({ "text": text })).await
    }

    pub async fn add_grocery(
        &self,
        action: Uuid,
        project: &str,
        content: &str,
        section: Option<&str>,
    ) -> anyhow::Result<()> {
        let mut args =
            json!({ "project_id": project, "content": content, "auto_parse_labels": false });
        if let Some(section) = section {
            args["section_id"] = json!(section);
        }
        self.task_command(action, "item_add", args).await
    }

    async fn post(&self, path: &str, body: serde_json::Value) -> anyhow::Result<()> {
        let response = self
            .http
            .post(format!("{}/{path}", self.api))
            .bearer_auth(&self.token)
            .json(&body)
            .send()
            .await
            .map_err(super::write_error)?;
        if !response.status().is_success() {
            return Err(super::write_refused(response.status()));
        }
        self.invalidate().await;
        Ok(())
    }
}

/// How Todoist refuses a Sync command.
#[derive(Debug, Default, Deserialize)]
struct CommandError {
    #[serde(default)]
    error: String,
    http_code: Option<u16>,
}

/// Todoist understood the request and said no; asking again won't help.
#[derive(Debug, thiserror::Error)]
#[error("Todoist refused it: {0}")]
pub struct Refused(String);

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
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub file_type: Option<String>,
    /// An image: clients show a thumbnail through `GET .../comments/{id}/file`.
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    pub image: bool,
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
    file_type: Option<String>,
    resource_type: Option<String>,
    /// Todoist's thumbnails of an image: `[url, width, height]`.
    tn_m: Option<serde_json::Value>,
    tn_l: Option<serde_json::Value>,
    tn_s: Option<serde_json::Value>,
    /// Todoist's preview of an image, when there are no `tn_*` thumbnails.
    image: Option<String>,
}

impl RawAttachment {
    fn is_image(&self) -> bool {
        self.resource_type.as_deref() == Some("image")
            || self
                .file_type
                .as_deref()
                .is_some_and(|t| t.starts_with("image/"))
    }

    fn thumbnail(&self) -> Option<String> {
        [&self.tn_m, &self.tn_l, &self.tn_s]
            .into_iter()
            .flatten()
            .find_map(|tn| tn.get(0)?.as_str().map(str::to_owned))
            .or_else(|| self.image.clone())
    }
}

/// A comment's file as fetched from Todoist.
pub struct CommentFile {
    pub name: Option<String>,
    pub content_type: Option<String>,
    pub bytes: Vec<u8>,
}

/// The largest comment file alles passes on.
const COMMENT_FILE_LIMIT: usize = 25 * 1024 * 1024;

impl From<RawComment> for Comment {
    fn from(raw: RawComment) -> Self {
        Self {
            id: raw.id,
            content: raw.content,
            posted_at: raw.posted_at,
            attachment: raw.file_attachment.map(|a| Attachment {
                image: a.is_image(),
                file_name: a.file_name,
                file_url: a.file_url,
                file_type: a.file_type,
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
            .get(format!("{}/{path}", self.api))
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

    /// A comment's file, fetched with this account's token: Todoist's thumbnail
    /// of an image, or the file itself. Only from Todoist's own hosts, so the
    /// token never goes elsewhere.
    pub async fn comment_file(
        &self,
        task: &str,
        comment: &str,
        allowed_project: Option<&str>,
        thumbnail: bool,
    ) -> anyhow::Result<CommentFile> {
        let task = task_id(task)?;
        let comment = task_id(comment)?;
        let raw: RawTask = self.get(&format!("tasks/{task}"), &[]).await?;
        require_project(&raw, allowed_project)?;
        let comments: Paged<RawComment> = self.get("comments", &[("task_id", task)]).await?;
        let file = comments
            .results
            .into_iter()
            .find(|c| c.id == comment && !c.is_deleted)
            .and_then(|c| c.file_attachment)
            .ok_or(NotFound)?;
        let url = thumbnail
            .then(|| file.thumbnail())
            .flatten()
            .or_else(|| file.file_url.clone())
            .ok_or(NotFound)?;
        let mut url = reqwest::Url::parse(&url).context("invalid Todoist file URL")?;
        if !todoist_host(&url) {
            // A file linked from elsewhere, such as a shop's product photo:
            // Todoist's image proxy fetches it, so alles never requests
            // arbitrary URLs itself.
            if !file.is_image() {
                bail!(NotFound);
            }
            url = image_proxy(&url, if thumbnail { 528 } else { 2048 });
        }
        let response = self
            .http
            .get(url)
            .bearer_auth(&self.token)
            .send()
            .await
            .context("Todoist unreachable")?;
        if response.status() == reqwest::StatusCode::NOT_FOUND {
            bail!(NotFound);
        }
        let response = response.error_for_status()?;
        if response
            .content_length()
            .is_some_and(|length| length > COMMENT_FILE_LIMIT as u64)
        {
            bail!("Todoist file too large");
        }
        let content_type = response
            .headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|value| value.to_str().ok())
            .map(str::to_owned)
            .or(file.file_type);
        let bytes = response.bytes().await?;
        if bytes.len() > COMMENT_FILE_LIMIT {
            bail!("Todoist file too large");
        }
        Ok(CommentFile {
            name: file.file_name,
            content_type,
            bytes: bytes.to_vec(),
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
        self.post(&format!("tasks/{id}"), body.into()).await
    }

    pub async fn add_comment(&self, id: &str, content: &str) -> anyhow::Result<Comment> {
        let id = task_id(id)?;
        let response = self
            .http
            .post(format!("{}/comments", self.api))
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

/// An external image through Todoist's resizer, at most `height` pixels high.
fn image_proxy(url: &reqwest::Url, height: u32) -> reqwest::Url {
    let mut proxy = reqwest::Url::parse("https://image-resize.todoist.com/").expect("valid URL");
    proxy
        .query_pairs_mut()
        .append_pair("maxheight", &height.to_string())
        .append_pair("url", url.as_str());
    proxy
}

/// Todoist's own hosts over HTTPS: the only ones that get the account's token.
fn todoist_host(url: &reqwest::Url) -> bool {
    let host = url.host_str().unwrap_or_default();
    url.scheme() == "https"
        && (host == "todoist.com"
            || host.ends_with(".todoist.com")
            || host.ends_with(".todoist.net"))
}

fn task_id(id: &str) -> anyhow::Result<&str> {
    if id.is_empty() || id.len() > 64 || !id.bytes().all(|b| b.is_ascii_alphanumeric()) {
        bail!("invalid task id");
    }
    Ok(id)
}

#[derive(Debug, thiserror::Error)]
#[error("The grocery list changed. Try moving the item again.")]
pub struct PlacementChanged;

const ORDER_DIGITS: &[u8] = b"0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

/// Todoist keys use a variable-length integer prefix followed by base-62 fractional digits.
fn grocery_order_key(lower: Option<&str>, upper: Option<&str>) -> Option<String> {
    match (lower, upper) {
        (None, None) => Some("a0".into()),
        (Some(lower), None) => Some(format!("{lower}V")),
        (Some(lower), Some(upper)) => {
            if lower >= upper {
                return None;
            }
            let Some(suffix) = upper.strip_prefix(lower) else {
                return Some(format!("{lower}V"));
            };
            let digit = suffix.bytes().position(|byte| byte != b'0')?;
            let value = ORDER_DIGITS
                .iter()
                .position(|byte| *byte == suffix.as_bytes()[digit])?;
            let fraction = if value == 1 {
                "0V".into()
            } else {
                char::from(ORDER_DIGITS[value / 2]).to_string()
            };
            Some(format!("{lower}{}{fraction}", "0".repeat(digit)))
        }
        (None, Some(upper)) => {
            let head = *upper.as_bytes().first()?;
            let len = match head {
                b'A'..=b'Z' => usize::from(b'Z' - head) + 2,
                b'a'..=b'z' => usize::from(head - b'a') + 2,
                _ => return None,
            };
            let integer = upper.get(..len)?;
            if integer.len() < upper.len() {
                return Some(integer.into());
            }
            let mut digits = integer.as_bytes().to_vec();
            for digit in digits.get_mut(1..)?.iter_mut().rev() {
                let index = ORDER_DIGITS.iter().position(|byte| *byte == *digit)?;
                if index > 0 {
                    *digit = ORDER_DIGITS[index - 1];
                    return String::from_utf8(digits).ok();
                }
                *digit = b'z';
            }
            match head {
                b'a' => Some("Zz".into()),
                b'b'..=b'z' => {
                    digits[0] -= 1;
                    digits.pop();
                    String::from_utf8(digits).ok()
                }
                b'B'..=b'Z' => {
                    digits[0] -= 1;
                    digits.push(b'z');
                    String::from_utf8(digits).ok()
                }
                _ => None,
            }
        }
    }
}

/// Poll Todoist and tell the user's devices when the list changed upstream
/// (edits in Todoist's own apps, Bob assigning something).
pub async fn watch(account: String, client: Arc<Todoist>, app: AppState) {
    let mut last: Option<OpenTasks> = None;
    let mut interval = tokio::time::interval(POLL_EVERY);
    loop {
        interval.tick().await;
        match client.refresh().await {
            Ok(open) => {
                if last.as_ref().is_some_and(|previous| previous != &open) {
                    let users: Vec<String> = app
                        .config
                        .users_of_todoist(&account)
                        .map(str::to_owned)
                        .collect();
                    for user in users {
                        if app.groceries_only(&user)
                            && last.as_ref().is_some_and(|previous| {
                                previous.grocery_sections == open.grocery_sections
                                    && previous
                                        .tasks
                                        .iter()
                                        .filter(|task| client.is_grocery(task))
                                        .eq(open
                                            .tasks
                                            .iter()
                                            .filter(|task| client.is_grocery(task)))
                            })
                        {
                            continue;
                        }
                        app.snapshot_changed(&user, "tasks").await;
                    }
                }
                last = Some(open);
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
    fn comment_images_and_their_thumbnails() {
        let raw: RawComment = serde_json::from_value(json!({
            "id": "1",
            "content": "",
            "file_attachment": {
                "file_name": "product.jpg",
                "file_type": "image/jpeg",
                "file_url": "https://files.todoist.com/abc/product.jpg",
                "resource_type": "image",
                "tn_m": ["https://files.todoist.com/abc/tn_m.jpg", 400, 300]
            }
        }))
        .unwrap();
        let file = raw.file_attachment.as_ref().unwrap();
        assert_eq!(
            file.thumbnail().as_deref(),
            Some("https://files.todoist.com/abc/tn_m.jpg")
        );
        let comment = Comment::from(raw);
        assert!(comment.attachment.unwrap().image);
    }

    #[test]
    fn external_images_go_through_todoist() {
        let shop = reqwest::Url::parse("https://shop.example/a b.jpg").unwrap();
        let proxied = image_proxy(&shop, 2048);
        assert!(todoist_host(&proxied));
        assert_eq!(
            proxied.as_str(),
            "https://image-resize.todoist.com/?maxheight=2048&url=https%3A%2F%2Fshop.example%2Fa%2520b.jpg"
        );
    }

    #[test]
    fn only_todoist_hosts_get_the_token() {
        let ok = |url: &str| todoist_host(&reqwest::Url::parse(url).unwrap());
        assert!(ok("https://files.todoist.com/a.jpg"));
        assert!(ok("https://todoist.com/a.jpg"));
        assert!(!ok("http://files.todoist.com/a.jpg"));
        assert!(!ok("https://todoist.com.evil.example/a.jpg"));
        assert!(!ok("https://eviltodoist.com/a.jpg"));
    }

    #[test]
    fn grocery_keys_fit_between_neighbors() {
        for (lower, upper) in [
            (None, None),
            (None, Some("a0")),
            (None, Some("b00")),
            (None, Some("Z0")),
            (None, Some("a0V")),
            (Some("a0"), Some("a00V")),
            (Some("a0"), Some("a01")),
            (Some("Zz"), Some("a0")),
            (Some("a0"), None),
        ] {
            let key = grocery_order_key(lower, upper).unwrap();
            assert!(lower.is_none_or(|lower| lower < key.as_str()));
            assert!(upper.is_none_or(|upper| key.as_str() < upper));
        }
    }

    #[test]
    fn maps_api_tasks() {
        let page: Page<RawTask> = serde_json::from_str(
            r#"{"results":[{"id":"6X7rM8997g3RQmvh","content":"Call plumber","description":"","priority":4,
                "due":{"date":"2026-11-28T10:30:00","string":"today 10:30","is_recurring":false,"lang":"en"},
                "labels":["home"],"project_id":"6Jf8VQXxpwv56VQ7","section_id":"section1","checked":false}],"next_cursor":null}"#,
        )
        .unwrap();
        let task: Task = page.results.into_iter().next().unwrap().into();
        assert_eq!(task.priority, 4);
        assert_eq!(task.section_id.as_deref(), Some("section1"));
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
