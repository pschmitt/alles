//! Chat with Hermes. History lives on the server (both devices see it, the
//! app caches it for offline reading). A reply keeps generating when the app
//! disconnects; it is stored, and the user is pushed if no device is live.

use crate::access::{Access, Tab};
use std::convert::Infallible;
use std::time::Duration;

use axum::Json;
use axum::extract::{Path, Request, State};
use axum::response::sse::{Event as SseEvent, KeepAlive, Sse};
use futures_util::{Stream, StreamExt};
use serde::{Deserialize, Serialize};
use tokio::sync::mpsc;
use tokio_stream::wrappers::ReceiverStream;

use crate::auth::CurrentUser;
use crate::chat_attachments::{Attachment, Upload, original_attachments, prepare, receive};
use crate::connectors::hermes::ChatMessage;
use crate::error::{ApiError, ApiResult};
use crate::events::Event;
use crate::push::Payload;
use crate::state::AppState;
use crate::util::now_ms;
use tokio::io::{AsyncReadExt, AsyncSeekExt};

const HISTORY: i64 = 40;
const MAX_MESSAGE: usize = 8000;

#[derive(Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct Conversation {
    pub id: String,
    pub title: String,
    pub created_at: i64,
    pub updated_at: i64,
    pub archived: bool,
}

#[derive(Deserialize, Default)]
pub struct ListQuery {
    /// `true` lists the archived conversations instead.
    #[serde(default)]
    archived: bool,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct ArchiveRequest {
    archived: bool,
}

#[derive(Serialize, Clone, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct Message {
    pub id: String,
    pub conversation_id: String,
    pub role: String,
    pub content: String,
    pub created_at: i64,
    #[sqlx(skip)]
    #[serde(skip_serializing_if = "Vec::is_empty")]
    pub attachments: Vec<Attachment>,
}

pub async fn conversations(
    State(state): State<AppState>,
    user: CurrentUser,
    axum::extract::Query(query): axum::extract::Query<ListQuery>,
) -> ApiResult<Json<Vec<Conversation>>> {
    crate::access::require(&state, &user.username, Tab::Chat, Access::Read).await?;
    let rows = sqlx::query_as::<_, Conversation>(
        "SELECT id, title, created_at, updated_at, archived != 0 AS archived FROM conversations \
         WHERE username = ? AND archived = ? ORDER BY updated_at DESC LIMIT 100",
    )
    .bind(&user.username)
    .bind(query.archived)
    .fetch_all(&state.db)
    .await?;
    Ok(Json(rows))
}

pub async fn messages(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<uuid::Uuid>,
) -> ApiResult<Json<Vec<Message>>> {
    crate::access::require(&state, &user.username, Tab::Chat, Access::Read).await?;
    owned(&state, &user.username, &id.to_string()).await?;
    let mut rows = sqlx::query_as::<_, Message>(
        "SELECT id, conversation_id, role, content, created_at FROM messages WHERE conversation_id = ? ORDER BY created_at, id",
    )
    .bind(id.to_string())
    .fetch_all(&state.db)
    .await?;
    let originals = sqlx::query_as::<_, (String, String)>(
        "SELECT id, attachment_prompt FROM messages
         WHERE conversation_id = ? AND attachment_directory IS NOT NULL AND attachment_prompt IS NOT NULL",
    )
    .bind(id.to_string())
    .fetch_all(&state.db)
    .await?;
    let mut by_id: std::collections::HashMap<_, _> = originals.into_iter().collect();
    for row in &mut rows {
        if let Some(prompt) = by_id.remove(&row.id) {
            row.attachments = original_attachments(&prompt);
        }
    }
    Ok(Json(rows))
}

#[derive(Deserialize, Default)]
pub struct AttachmentQuery {
    #[serde(default)]
    thumbnail: bool,
}

pub async fn attachment(
    State(state): State<AppState>,
    user: CurrentUser,
    Path((conversation, message, index)): Path<(uuid::Uuid, uuid::Uuid, usize)>,
    axum::extract::Query(query): axum::extract::Query<AttachmentQuery>,
) -> ApiResult<axum::response::Response> {
    use axum::body::Body;
    use axum::http::header;

    crate::access::require(&state, &user.username, Tab::Chat, Access::Read).await?;
    owned(&state, &user.username, &conversation.to_string()).await?;
    let root = state
        .hermes_for(&user.username)
        .and_then(|hermes| hermes.attachment_directory.as_deref())
        .ok_or(ApiError::NotFound)?;
    let (directory, prompt) = sqlx::query_as::<_, (String, String)>(
        "SELECT attachment_directory, attachment_prompt FROM messages
         WHERE id = ? AND conversation_id = ? AND attachment_directory IS NOT NULL AND attachment_prompt IS NOT NULL",
    )
    .bind(message.to_string()).bind(conversation.to_string())
    .fetch_optional(&state.db).await?.ok_or(ApiError::NotFound)?;
    let files = original_attachments(&prompt);
    let attachment = files.get(index).ok_or(ApiError::NotFound)?;
    let path = attachment
        .stored_path(root, &directory, index)
        .ok_or(ApiError::NotFound)?;
    let mut response = axum::http::Response::builder()
        .header(header::CACHE_CONTROL, "private, no-store")
        .header(header::X_CONTENT_TYPE_OPTIONS, "nosniff");
    if query.thumbnail {
        let bytes = attachment.thumbnail(&path).await?;
        return response
            .header(header::CONTENT_TYPE, "image/jpeg")
            .body(Body::from(bytes))
            .map_err(|error| ApiError::Internal(error.into()));
    }

    let io_error = |error: std::io::Error| match error.kind() {
        std::io::ErrorKind::NotFound => ApiError::NotFound,
        _ => ApiError::Internal(error.into()),
    };
    let mut file = tokio::fs::File::open(path).await.map_err(io_error)?;
    let size = file.metadata().await.map_err(io_error)?.len();
    let mut prefix = Vec::new();
    (&mut file)
        .take(16)
        .read_to_end(&mut prefix)
        .await
        .map_err(io_error)?;
    file.rewind().await.map_err(io_error)?;
    let mime = attachment.content_type(&prefix);
    let name: String = url::form_urlencoded::byte_serialize(attachment.name.as_bytes()).collect();
    response = response
        .header(header::CONTENT_TYPE, mime)
        .header(header::CONTENT_LENGTH, size)
        .header(
            header::CONTENT_DISPOSITION,
            format!("attachment; filename*=UTF-8''{}", name.replace('+', "%20")),
        );
    let stream = futures_util::stream::try_unfold(file, |mut file| async move {
        let mut chunk = vec![0; 64 * 1024];
        let count = file.read(&mut chunk).await?;
        chunk.truncate(count);
        Ok::<_, std::io::Error>((count > 0).then_some((chunk, file)))
    });
    response
        .body(Body::from_stream(stream))
        .map_err(|error| ApiError::Internal(error.into()))
}

/// `POST /api/v1/chat/conversations/{id}/archive`: `{archived}`.
pub async fn archive_conversation(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<uuid::Uuid>,
    Json(req): Json<ArchiveRequest>,
) -> ApiResult<axum::http::StatusCode> {
    crate::access::require(&state, &user.username, Tab::Chat, Access::Write).await?;
    owned(&state, &user.username, &id.to_string()).await?;
    sqlx::query("UPDATE conversations SET archived = ? WHERE id = ?")
        .bind(req.archived)
        .bind(id.to_string())
        .execute(&state.db)
        .await?;
    Ok(axum::http::StatusCode::NO_CONTENT)
}

pub async fn delete_conversation(
    State(state): State<AppState>,
    user: CurrentUser,
    Path(id): Path<uuid::Uuid>,
) -> ApiResult<axum::http::StatusCode> {
    crate::access::require(&state, &user.username, Tab::Chat, Access::Write).await?;
    owned(&state, &user.username, &id.to_string()).await?;
    let mut transaction = state.db.begin().await?;
    let directories = sqlx::query_scalar::<_, String>(
        "SELECT attachment_directory FROM messages
         WHERE conversation_id = ? AND attachment_directory IS NOT NULL",
    )
    .bind(id.to_string())
    .fetch_all(&mut *transaction)
    .await?;
    sqlx::query("DELETE FROM conversations WHERE id = ?")
        .bind(id.to_string())
        .execute(&mut *transaction)
        .await?;
    transaction.commit().await?;
    if let Some(root) = state
        .hermes_for(&user.username)
        .and_then(|hermes| hermes.attachment_directory.as_ref())
    {
        for name in directories {
            if let Err(error) = tokio::fs::remove_dir_all(root.join(name)).await
                && error.kind() != std::io::ErrorKind::NotFound
            {
                tracing::warn!(%error, "could not delete original chat attachments");
            }
        }
    }
    Ok(axum::http::StatusCode::NO_CONTENT)
}

async fn owned(state: &AppState, username: &str, id: &str) -> ApiResult<()> {
    let owner: Option<String> =
        sqlx::query_scalar("SELECT username FROM conversations WHERE id = ?")
            .bind(id)
            .fetch_optional(&state.db)
            .await?;
    match owner {
        Some(owner) if owner == username => Ok(()),
        Some(_) => Err(ApiError::Forbidden),
        None => Err(ApiError::NotFound),
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SendRequest {
    pub id: uuid::Uuid,
    pub conversation_id: uuid::Uuid,
    pub content: String,
    #[serde(default)]
    pub(crate) attachments: Vec<Upload>,
}

#[derive(Serialize)]
#[serde(tag = "type", rename_all = "snake_case")]
enum StreamEvent {
    Delta { text: String },
    Done { message: Message },
    Error { error: String },
}

/// `POST /api/v1/chat/messages`: store the user's message and stream the
/// reply as SSE (`delta` events, then `done` with the stored message).
pub async fn send(
    State(state): State<AppState>,
    user: CurrentUser,
    request: Request,
) -> ApiResult<Sse<impl Stream<Item = Result<SseEvent, Infallible>>>> {
    crate::access::require(&state, &user.username, Tab::Chat, Access::Write).await?;
    let hermes = state
        .hermes_for(&user.username)
        .cloned()
        .ok_or(ApiError::NotConfigured("hermes"))?;
    let (req, batch) = receive(request, hermes.attachment_directory.as_deref()).await?;
    let text = req.content.trim();
    if (text.is_empty() && req.attachments.is_empty() && batch.is_none())
        || text.len() > MAX_MESSAGE
    {
        return Err(ApiError::BadRequest(
            "Add a message of up to 8000 bytes or attach a file.".into(),
        ));
    }
    let conversation_id = req.conversation_id.to_string();
    let message_id = req.id.to_string();
    let now = now_ms();

    let exists: Option<String> =
        sqlx::query_scalar("SELECT username FROM conversations WHERE id = ?")
            .bind(&conversation_id)
            .fetch_optional(&state.db)
            .await?;
    if exists.as_ref().is_some_and(|owner| owner != &user.username) {
        return Err(ApiError::Forbidden);
    }
    let (content, attachment_prompt) = match &batch {
        Some(batch) if hermes.attachment_directory.is_some() => batch.prompt(text).await?,
        Some(batch) => prepare(text, batch.legacy_uploads().await?).await?,
        None => prepare(text, req.attachments).await?,
    };
    match exists {
        Some(_) => {}
        None => {
            let title: String = content.chars().take(60).collect();
            sqlx::query(
                "INSERT INTO conversations (id, username, title, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            )
            .bind(&conversation_id)
            .bind(&user.username)
            .bind(title)
            .bind(now)
            .bind(now)
            .execute(&state.db)
            .await?;
        }
    }

    let directory = hermes
        .attachment_directory
        .as_ref()
        .and_then(|_| batch.as_ref().map(|batch| batch.directory_name()));
    let inserted = sqlx::query(
        "INSERT INTO messages (id, conversation_id, role, content, created_at, attachment_prompt, attachment_directory)
         VALUES (?, ?, 'user', ?, ?, ?, ?) ON CONFLICT(id) DO NOTHING",
    )
    .bind(&message_id)
    .bind(&conversation_id)
    .bind(&content)
    .bind(now)
    .bind(attachment_prompt.map(|parts| parts.to_string()))
    .bind(directory)
    .execute(&state.db)
    .await?
    .rows_affected();

    if inserted != 0
        && hermes.attachment_directory.is_some()
        && let Some(batch) = batch
    {
        batch.keep();
    }

    let (tx, rx) = mpsc::channel::<StreamEvent>(256);
    if inserted == 0 {
        // A retry of a message already sent: hand back the latest reply.
        let latest = sqlx::query_as::<_, Message>(
            "SELECT id, conversation_id, role, content, created_at FROM messages \
             WHERE conversation_id = ? AND role = 'assistant' ORDER BY created_at DESC LIMIT 1",
        )
        .bind(&conversation_id)
        .fetch_optional(&state.db)
        .await?;
        let event = match latest {
            Some(message) => StreamEvent::Done { message },
            None => StreamEvent::Error {
                error: "the reply is still being written".into(),
            },
        };
        let _ = tx.send(event).await;
    } else {
        let history = sqlx::query_as::<_, Message>(
            "SELECT * FROM (SELECT id, conversation_id, role, content, created_at FROM messages \
             WHERE conversation_id = ? ORDER BY created_at DESC, id DESC LIMIT ?) ORDER BY created_at, id",
        )
        .bind(&conversation_id)
        .bind(HISTORY)
        .fetch_all(&state.db)
        .await?;
        // Forward one attachment turn at a time to bound upstream requests.
        let attachment = sqlx::query_as::<_, (String, String)>(
            "SELECT id, attachment_prompt FROM messages
             WHERE conversation_id = ? AND attachment_prompt IS NOT NULL
               AND (created_at, id) <= (?, ?)
             ORDER BY created_at DESC, id DESC LIMIT 1",
        )
        .bind(&conversation_id)
        .bind(now)
        .bind(&message_id)
        .fetch_optional(&state.db)
        .await?;
        let mut attachment = attachment
            .map(|(id, parts)| {
                serde_json::from_str::<serde_json::Value>(&parts).map(|parts| (id, parts))
            })
            .transpose()
            .map_err(|error| ApiError::Internal(error.into()))?;
        let display_name = state
            .config
            .users
            .get(&user.username)
            .map(|u| u.display_name.clone())
            .unwrap_or_default();
        let mut prompt = vec![ChatMessage {
            role: "system",
            content: serde_json::json!(format!(
                "You are Hermes, answering inside the alles app on {display_name}'s phone. \
                 Keep replies short and mobile friendly; use Markdown sparingly."
            )),
        }];
        prompt.extend(history.into_iter().map(|m| ChatMessage {
            role: if m.role == "assistant" {
                "assistant"
            } else {
                "user"
            },
            content: if attachment.as_ref().is_some_and(|(id, _)| *id == m.id) {
                attachment.take().expect("matching attachment").1
            } else {
                serde_json::Value::String(m.content)
            },
        }));
        tokio::spawn(generate(
            state.clone(),
            hermes,
            user.username.clone(),
            conversation_id,
            prompt,
            tx,
        ));
    }

    let stream = ReceiverStream::new(rx).map(|event| {
        let name = match &event {
            StreamEvent::Delta { .. } => "delta",
            StreamEvent::Done { .. } => "done",
            StreamEvent::Error { .. } => "error",
        };
        Ok(SseEvent::default()
            .event(name)
            .json_data(&event)
            .unwrap_or_else(|_| SseEvent::default().event("error")))
    });
    Ok(Sse::new(stream).keep_alive(KeepAlive::new().interval(Duration::from_secs(15))))
}

async fn generate(
    state: AppState,
    hermes: std::sync::Arc<crate::connectors::hermes::Hermes>,
    username: String,
    conversation_id: String,
    prompt: Vec<ChatMessage<serde_json::Value>>,
    tx: mpsc::Sender<StreamEvent>,
) {
    let mut text = String::new();
    let result = async {
        let mut stream = std::pin::pin!(hermes.stream(prompt, &username).await?);
        while let Some(delta) = stream.next().await {
            let delta = delta?;
            text.push_str(&delta);
            // The app may have gone away; the reply is still finished and stored.
            let _ = tx.try_send(StreamEvent::Delta { text: delta });
        }
        anyhow::Ok(())
    }
    .await;

    if let Err(error) = result {
        tracing::warn!(error = %format!("{error:#}"), "Hermes reply failed");
        if text.is_empty() {
            let _ = tx
                .send(StreamEvent::Error {
                    error: "Hermes is unavailable right now.".into(),
                })
                .await;
            return;
        }
    }

    let message = Message {
        id: uuid::Uuid::now_v7().to_string(),
        conversation_id: conversation_id.clone(),
        role: "assistant".into(),
        content: text,
        created_at: now_ms(),
        attachments: Vec::new(),
    };
    let stored = sqlx::query(
        "INSERT INTO messages (id, conversation_id, role, content, created_at) VALUES (?, ?, 'assistant', ?, ?)",
    )
    .bind(&message.id)
    .bind(&message.conversation_id)
    .bind(&message.content)
    .bind(message.created_at)
    .execute(&state.db)
    .await;
    // A new reply brings an archived conversation back.
    let _ = sqlx::query("UPDATE conversations SET updated_at = ?, archived = 0 WHERE id = ?")
        .bind(message.created_at)
        .bind(&conversation_id)
        .execute(&state.db)
        .await;
    if let Err(error) = stored {
        tracing::error!(%error, "storing Hermes reply failed");
    }

    state.hub.to_user(
        &username,
        Event::ChatMessage {
            conversation_id: conversation_id.clone(),
            message_id: message.id.clone(),
        },
    );
    let delivered = tx
        .send(StreamEvent::Done {
            message: message.clone(),
        })
        .await
        .is_ok();
    if !delivered {
        let preview: String = message.content.chars().take(140).collect();
        let payload = Payload::notification(
            "Hermes".into(),
            preview,
            Some(format!("chat-{conversation_id}")),
            Some(format!("alles://chat/{conversation_id}")),
        );
        match crate::push::record(&state.db, &username, &payload).await {
            Ok(()) => state.hub.to_user(&username, Event::NotificationQueued),
            Err(error) => tracing::warn!(%error, "queuing Hermes notification failed"),
        }
        if !state.hub.is_live(&username) {
            state.push.send_to_user(&username, &payload).await;
        }
    }
}
