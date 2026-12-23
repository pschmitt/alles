//! One Todoist task in detail: `GET /api/v1/tasks/{id}` (project, subtasks,
//! comments), `PATCH` to edit it, `POST .../comments` to comment. Always the
//! signed-in user's own Todoist account; these need a connection (the list
//! and completing tasks work offline through the outbox).

use crate::access::{Access, Tab};
use axum::extract::{Path, State};
use axum::routing::{get, post};
use axum::{Json, Router};
use serde::Deserialize;

use crate::auth::CurrentUser;
use crate::connectors::todoist::{Comment, NotFound, Refused, TaskDetail, TaskUpdate, Todoist};
use crate::error::{ApiError, ApiResult};
use crate::state::AppState;

pub fn routes() -> Router<AppState> {
    Router::new()
        .route("/tasks/{id}", get(detail).patch(update))
        .route("/tasks/{id}/comments", post(comment))
        .route("/tasks/{id}/comments/{comment}/file", get(comment_file))
}

fn todoist<'a>(state: &'a AppState, user: &CurrentUser) -> ApiResult<&'a Todoist> {
    state
        .todoist_for(&user.username)
        .map(|t| t.as_ref())
        .ok_or(ApiError::NotConfigured("todoist"))
}

pub(crate) fn upstream(error: anyhow::Error) -> ApiError {
    if error.is::<NotFound>() {
        ApiError::NotFound
    } else if error.is::<Refused>() {
        ApiError::BadRequest(error.to_string())
    } else if error.to_string() == "invalid task id" {
        ApiError::BadRequest("Invalid task id.".into())
    } else {
        ApiError::Upstream("todoist", error)
    }
}

pub(crate) fn restricted_project<'a>(
    state: &AppState,
    username: &str,
    client: &'a Todoist,
) -> ApiResult<Option<&'a str>> {
    if state.groceries_only(username) {
        return client
            .groceries_project()
            .map(Some)
            .ok_or(ApiError::Forbidden);
    }
    Ok(None)
}

pub(crate) async fn require_task_project(
    client: &Todoist,
    id: &str,
    project: Option<&str>,
) -> ApiResult<()> {
    if let Some(project) = project {
        client.check_project(id, project).await.map_err(upstream)?;
    }
    Ok(())
}

async fn detail(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
) -> ApiResult<Json<TaskDetail>> {
    crate::access::require(&state, &user.username, Tab::Tasks, Access::Read).await?;
    let client = todoist(&state, &user)?;
    let project = restricted_project(&state, &user.username, client)?;
    Ok(Json(client.task(&id, project).await.map_err(upstream)?))
}

#[derive(Deserialize)]
struct FileQuery {
    #[serde(default)]
    thumbnail: bool,
}

/// A comment's file through alles, as Todoist's file links need the account's
/// token. Images and PDFs show inline; anything else downloads.
async fn comment_file(
    State(state): State<AppState>,
    user: CurrentUser,
    Path((id, comment)): Path<(String, String)>,
    axum::extract::Query(query): axum::extract::Query<FileQuery>,
) -> ApiResult<axum::response::Response> {
    use axum::http::header;

    crate::access::require(&state, &user.username, Tab::Tasks, Access::Read).await?;
    let client = todoist(&state, &user)?;
    let project = restricted_project(&state, &user.username, client)?;
    let file = client
        .comment_file(&id, &comment, project, query.thumbnail)
        .await
        .map_err(upstream)?;
    let content_type = file
        .content_type
        .as_deref()
        .and_then(|t| t.split(';').next())
        .map(str::trim)
        .filter(|t| inline_type(t))
        .unwrap_or("application/octet-stream");
    let name: String = url::form_urlencoded::byte_serialize(
        file.name.as_deref().unwrap_or("attachment").as_bytes(),
    )
    .collect();
    let disposition = if content_type == "application/octet-stream" {
        "attachment"
    } else {
        "inline"
    };
    axum::http::Response::builder()
        .header(header::CONTENT_TYPE, content_type)
        .header(header::CACHE_CONTROL, "private, max-age=3600")
        .header(header::X_CONTENT_TYPE_OPTIONS, "nosniff")
        .header(header::CONTENT_SECURITY_POLICY, "sandbox")
        .header(
            header::CONTENT_DISPOSITION,
            format!(
                "{disposition}; filename*=UTF-8''{}",
                name.replace('+', "%20")
            ),
        )
        .body(axum::body::Body::from(file.bytes))
        .map_err(|error| ApiError::Internal(error.into()))
}

/// Types safe to show from alles's own origin: raster images and PDFs.
fn inline_type(content_type: &str) -> bool {
    matches!(
        content_type,
        "image/png" | "image/jpeg" | "image/gif" | "image/webp" | "image/avif" | "application/pdf"
    )
}

async fn update(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
    Json(update): Json<TaskUpdate>,
) -> ApiResult<Json<TaskDetail>> {
    validate(&update).map_err(ApiError::BadRequest)?;
    crate::access::require(&state, &user.username, Tab::Tasks, Access::Write).await?;
    let client = todoist(&state, &user)?;
    let project = restricted_project(&state, &user.username, client)?;
    require_task_project(client, &id, project).await?;
    client.update(&id, &update).await.map_err(upstream)?;
    state.snapshot_changed(&user.username, "tasks").await;
    Ok(Json(client.task(&id, project).await.map_err(upstream)?))
}

fn validate(update: &TaskUpdate) -> Result<(), String> {
    if let Some(content) = &update.content
        && (content.trim().is_empty() || content.chars().count() > 500)
    {
        return Err("A task needs a title of up to 500 characters.".into());
    }
    if update
        .description
        .as_ref()
        .is_some_and(|d| d.chars().count() > 16_000)
    {
        return Err("The description is too long.".into());
    }
    if update
        .due_string
        .as_ref()
        .is_some_and(|d| d.chars().count() > 200)
    {
        return Err("The due date is too long.".into());
    }
    if update.priority.is_some_and(|p| !(1..=4).contains(&p)) {
        return Err("Priority is 1 (normal) to 4 (urgent).".into());
    }
    if update
        .labels
        .as_ref()
        .is_some_and(|l| l.len() > 20 || l.iter().any(|l| l.is_empty() || l.chars().count() > 60))
    {
        return Err("Up to 20 labels of up to 60 characters.".into());
    }
    Ok(())
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct NewComment {
    content: String,
}

async fn comment(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<String>,
    Json(new): Json<NewComment>,
) -> ApiResult<Json<Comment>> {
    crate::access::require(&state, &user.username, Tab::Tasks, Access::Write).await?;
    let content = new.content.trim();
    if content.is_empty() || content.chars().count() > 15_000 {
        return Err(ApiError::BadRequest(
            "A comment needs 1 to 15000 characters.".into(),
        ));
    }
    let client = todoist(&state, &user)?;
    require_task_project(
        client,
        &id,
        restricted_project(&state, &user.username, client)?,
    )
    .await?;
    let saved = client.add_comment(&id, content).await.map_err(upstream)?;
    state.snapshot_changed(&user.username, "tasks").await;
    Ok(Json(saved))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn edits_are_validated() {
        assert!(
            validate(&TaskUpdate {
                priority: Some(4),
                ..Default::default()
            })
            .is_ok()
        );
        assert!(
            validate(&TaskUpdate {
                priority: Some(5),
                ..Default::default()
            })
            .is_err()
        );
        assert!(
            validate(&TaskUpdate {
                content: Some("  ".into()),
                ..Default::default()
            })
            .is_err()
        );
        assert!(
            validate(&TaskUpdate {
                due_string: Some("tomorrow 9am".into()),
                ..Default::default()
            })
            .is_ok()
        );
    }
}
