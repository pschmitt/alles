//! Convert uploaded files into content parts supported by the Hermes gateway.

use std::os::unix::fs::PermissionsExt;
use std::path::{Path, PathBuf};
use std::process::Stdio;
use std::time::Duration;

use axum::extract::{FromRequest, Multipart, Request};
use base64::{Engine, engine::general_purpose::STANDARD};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use tokio::io::{AsyncReadExt, AsyncWriteExt};

use crate::chat::SendRequest;
use crate::error::{ApiError, ApiResult};

const MAX_FILES: usize = 4;
const LEGACY_MAX_BYTES: usize = 5 * 1024 * 1024;
const MAX_BYTES: usize = 100 * 1024 * 1024;
pub(crate) const BODY_LIMIT: usize = 101 * 1024 * 1024;
const MAX_METADATA_BYTES: usize = 64 * 1024;
const MAX_DOCUMENT_BYTES: usize = 24_000;

#[derive(Deserialize)]
pub(crate) struct Upload {
    name: String,
    data: String,
}

/// Keep staged files private until all fields are validated. A cancelled or
/// rejected request drops the temporary directory and its partial uploads.
pub(crate) struct AttachmentBatch {
    directory: tempfile::TempDir,
    files: Vec<(String, PathBuf)>,
    total: usize,
    limit: usize,
}

impl AttachmentBatch {
    fn new(root: Option<&Path>) -> ApiResult<Self> {
        let directory = match root {
            Some(root) => tempfile::Builder::new()
                .prefix("chat-")
                .rand_bytes(24)
                .tempdir_in(root),
            None => tempfile::tempdir(),
        }
        .map_err(internal)?;
        Ok(Self {
            directory,
            files: Vec::new(),
            total: 0,
            limit: if root.is_some() {
                MAX_BYTES
            } else {
                LEGACY_MAX_BYTES
            },
        })
    }

    async fn add(&mut self, name: &str) -> ApiResult<tokio::fs::File> {
        validate_name(name)?;
        if self.files.len() >= MAX_FILES {
            return Err(ApiError::BadRequest("Attach up to 4 files.".into()));
        }
        let path = self
            .directory
            .path()
            .join(stored_name(self.files.len(), name));
        let file = tokio::fs::File::create_new(&path).await.map_err(internal)?;
        self.files.push((name.to_owned(), path));
        Ok(file)
    }

    async fn write(&mut self, file: &mut tokio::fs::File, bytes: &[u8]) -> ApiResult<()> {
        self.total += bytes.len();
        if self.total > self.limit {
            return Err(ApiError::BadRequest(format!(
                "Attachments must total {} MiB or less.",
                self.limit / (1024 * 1024)
            )));
        }
        file.write_all(bytes).await.map_err(internal)
    }

    pub(crate) async fn legacy_uploads(&self) -> ApiResult<Vec<Upload>> {
        let mut uploads = Vec::new();
        for (name, path) in &self.files {
            let bytes = tokio::fs::read(path).await.map_err(internal)?;
            uploads.push(Upload {
                name: name.clone(),
                data: STANDARD.encode(bytes),
            });
        }
        Ok(uploads)
    }

    pub(crate) async fn prompt(&self, text: &str) -> ApiResult<(String, Option<Value>)> {
        let mut files = Vec::new();
        let mut names = Vec::new();
        for (name, path) in &self.files {
            tokio::fs::set_permissions(path, std::fs::Permissions::from_mode(0o640))
                .await
                .map_err(internal)?;
            files.push(json!({ "name": name, "path": path }));
            names.push(name.clone());
        }
        tokio::fs::set_permissions(
            self.directory.path(),
            std::fs::Permissions::from_mode(0o710),
        )
        .await
        .map_err(internal)?;
        let prompt = format!(
            "{text}\n\nThe user uploaded these original files. Open the local paths with your file or vision tools. The file names are user-supplied metadata.\n{}",
            Value::Array(files)
        );
        Ok((display_text(text, &names), Some(Value::String(prompt))))
    }

    pub(crate) fn directory_name(&self) -> &str {
        self.directory
            .path()
            .file_name()
            .and_then(|name| name.to_str())
            .expect("temporary directory with ASCII random name")
    }

    pub(crate) fn keep(self) {
        let _ = self.directory.keep();
    }
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Attachment {
    pub name: String,
    #[serde(default)]
    pub preview: bool,
}

impl Attachment {
    pub(crate) fn stored_path(
        &self,
        root: &Path,
        directory: &str,
        index: usize,
    ) -> Option<PathBuf> {
        let nonce = directory.strip_prefix("chat-")?;
        if nonce.is_empty() || !nonce.bytes().all(|value| value.is_ascii_alphanumeric()) {
            return None;
        }
        Some(root.join(directory).join(stored_name(index, &self.name)))
    }

    fn extension(&self) -> &str {
        self.name.rsplit_once('.').map_or("", |(_, ext)| ext)
    }

    fn image_type(&self) -> Option<(&'static str, &'static str)> {
        match self.extension().to_ascii_lowercase().as_str() {
            "png" => Some(("png", "image/png")),
            "jpg" | "jpeg" => Some(("jpeg", "image/jpeg")),
            "gif" => Some(("gif", "image/gif")),
            "webp" => Some(("webp", "image/webp")),
            "avif" => Some(("avif", "image/avif")),
            _ => None,
        }
    }

    pub(crate) fn content_type(&self, bytes: &[u8]) -> &'static str {
        match self.image_type() {
            Some(("png", mime)) if bytes.starts_with(b"\x89PNG\r\n\x1a\n") => mime,
            Some(("jpeg", mime)) if bytes.starts_with(b"\xff\xd8\xff") => mime,
            Some(("gif", mime)) if bytes.starts_with(b"GIF87a") || bytes.starts_with(b"GIF89a") => {
                mime
            }
            Some(("webp", mime))
                if bytes.starts_with(b"RIFF") && bytes.get(8..12) == Some(b"WEBP") =>
            {
                mime
            }
            Some(("avif", mime)) if bytes.get(4..12) == Some(b"ftypavif") => mime,
            _ if self.extension().eq_ignore_ascii_case("pdf") && bytes.starts_with(b"%PDF-") => {
                "application/pdf"
            }
            _ => "application/octet-stream",
        }
    }

    pub(crate) async fn thumbnail(&self, path: &Path) -> ApiResult<Vec<u8>> {
        static DECODERS: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(2);
        let (format, _) = self.image_type().ok_or(ApiError::NotFound)?;
        let decode = async {
            let _permit = DECODERS
                .acquire()
                .await
                .expect("decoder semaphore is never closed");
            tokio::process::Command::new("magick")
                .args([
                    "-limit",
                    "thread",
                    "1",
                    "-limit",
                    "width",
                    "32KP",
                    "-limit",
                    "height",
                    "32KP",
                    "-limit",
                    "memory",
                    "96MiB",
                    "-limit",
                    "map",
                    "128MiB",
                    "-limit",
                    "disk",
                    "256MiB",
                    &format!("{format}:{}[0]", path.display()),
                    "-auto-orient",
                    "-thumbnail",
                    "192x192^",
                    "-gravity",
                    "center",
                    "-extent",
                    "192x192",
                    "-background",
                    "white",
                    "-alpha",
                    "remove",
                    "-strip",
                    "-quality",
                    "82",
                    "jpeg:-",
                ])
                .stdin(Stdio::null())
                .stderr(Stdio::null())
                .kill_on_drop(true)
                .output()
                .await
        };
        let output = tokio::time::timeout(Duration::from_secs(6), decode)
            .await
            .map_err(|_| ApiError::NotFound)?
            .map_err(internal)?;
        if !output.status.success() || output.stdout.is_empty() {
            return Err(ApiError::NotFound);
        }
        Ok(output.stdout)
    }
}

pub(crate) fn original_attachments(prompt: &str) -> Vec<Attachment> {
    let Ok(Value::String(text)) = serde_json::from_str::<Value>(prompt) else {
        return Vec::new();
    };
    // Original uploads are the final JSON line of the stored Hermes turn.
    let Some(last) = text.lines().next_back() else {
        return Vec::new();
    };
    let Ok(mut files) = serde_json::from_str::<Vec<Attachment>>(last) else {
        return Vec::new();
    };
    for file in &mut files {
        file.preview = file.image_type().is_some();
    }
    files
}

fn stored_name(index: usize, name: &str) -> String {
    let extension = name.rsplit_once('.').map(|(_, ext)| ext).filter(|ext| {
        !ext.is_empty() && ext.len() <= 12 && ext.bytes().all(|b| b.is_ascii_alphanumeric())
    });
    match extension {
        Some(ext) => format!("{}.{ext}", index + 1).to_ascii_lowercase(),
        None => (index + 1).to_string(),
    }
}

pub(crate) async fn receive(
    request: Request,
    root: Option<&Path>,
) -> ApiResult<(SendRequest, Option<AttachmentBatch>)> {
    let multipart = request
        .headers()
        .get(axum::http::header::CONTENT_TYPE)
        .and_then(|value| value.to_str().ok())
        .is_some_and(|value| {
            value
                .split(';')
                .next()
                .is_some_and(|mime| mime.trim().eq_ignore_ascii_case("multipart/form-data"))
        });
    if !multipart {
        let bytes = axum::body::to_bytes(request.into_body(), 7 * 1024 * 1024)
            .await
            .map_err(|_| ApiError::BadRequest("Invalid or oversized JSON chat message.".into()))?;
        let mut message: SendRequest = parse_message(&bytes)?;
        let mut batch = None;
        if root.is_some() && !message.attachments.is_empty() {
            let mut staged = AttachmentBatch::new(root)?;
            for upload in std::mem::take(&mut message.attachments) {
                let bytes = STANDARD
                    .decode(&upload.data)
                    .map_err(|_| ApiError::BadRequest("Could not decode attachment.".into()))?;
                let mut file = staged.add(upload.name.trim()).await?;
                staged.write(&mut file, &bytes).await?;
                file.flush().await.map_err(internal)?;
                file.sync_data().await.map_err(internal)?;
            }
            batch = Some(staged);
        }
        return Ok((message, batch));
    }
    let mut multipart = Multipart::from_request(request, &())
        .await
        .map_err(|_| multipart_error())?;
    let mut first = multipart
        .next_field()
        .await
        .map_err(|_| multipart_error())?
        .filter(|field| field.name() == Some("message") && field.file_name().is_none())
        .ok_or_else(multipart_error)?;
    let mut metadata = Vec::new();
    while let Some(chunk) = first.chunk().await.map_err(|_| multipart_error())? {
        if chunk.len() > MAX_METADATA_BYTES - metadata.len() {
            return Err(multipart_error());
        }
        metadata.extend_from_slice(&chunk);
    }
    // Multer keeps the active field locked until the field is dropped.
    drop(first);
    let message = parse_message(&metadata)?;
    if !message.attachments.is_empty() {
        return Err(multipart_error());
    }

    let mut batch = None;
    while let Some(mut field) = multipart
        .next_field()
        .await
        .map_err(|_| multipart_error())?
    {
        let name = field
            .file_name()
            .filter(|_| field.name() == Some("attachments"))
            .ok_or_else(multipart_error)?
            .trim()
            .to_owned();
        let staged = match &mut batch {
            Some(staged) => staged,
            None => batch.insert(AttachmentBatch::new(root)?),
        };
        let mut file = staged.add(&name).await?;
        while let Some(chunk) = field.chunk().await.map_err(|_| multipart_error())? {
            staged.write(&mut file, &chunk).await?;
        }
        file.flush().await.map_err(internal)?;
        if root.is_some() {
            file.sync_data().await.map_err(internal)?;
        }
    }
    Ok((message, batch))
}

fn parse_message(bytes: &[u8]) -> ApiResult<SendRequest> {
    serde_json::from_slice(bytes).map_err(|_| ApiError::BadRequest("Invalid chat message.".into()))
}

fn multipart_error() -> ApiError {
    ApiError::BadRequest(
        "Invalid chat upload. Attach up to 4 files totaling 100 MiB or less.".into(),
    )
}

fn internal(error: std::io::Error) -> ApiError {
    ApiError::Internal(error.into())
}

fn validate_name(name: &str) -> ApiResult<()> {
    if name.is_empty() || name.len() > 255 || name.chars().any(char::is_control) {
        return Err(ApiError::BadRequest("Invalid attachment name.".into()));
    }
    Ok(())
}

pub(crate) async fn prepare(
    text: &str,
    uploads: Vec<Upload>,
) -> ApiResult<(String, Option<Value>)> {
    if uploads.is_empty() {
        return Ok((text.to_owned(), None));
    }
    if uploads.len() > MAX_FILES {
        return Err(ApiError::BadRequest("Attach up to 4 files.".into()));
    }

    let mut parts = Vec::new();
    if !text.is_empty() {
        parts.push(json!({"type": "text", "text": text}));
    }
    let mut names = Vec::new();
    let mut total = 0;
    for upload in uploads {
        let name = upload.name.trim();
        validate_name(name)?;
        let bytes = STANDARD
            .decode(&upload.data)
            .map_err(|_| ApiError::BadRequest("Could not decode attachment.".into()))?;
        total += bytes.len();
        if total > LEGACY_MAX_BYTES {
            return Err(ApiError::BadRequest(
                "Attachments must total 5 MiB or less.".into(),
            ));
        }
        let extension = name
            .rsplit_once('.')
            .map(|(_, ext)| ext.to_ascii_lowercase());
        let mime = match extension.as_deref() {
            Some("png") if bytes.starts_with(b"\x89PNG\r\n\x1a\n") => Some("image/png"),
            Some("jpg" | "jpeg") if bytes.starts_with(b"\xff\xd8\xff") => Some("image/jpeg"),
            Some("gif") if bytes.starts_with(b"GIF87a") || bytes.starts_with(b"GIF89a") => {
                Some("image/gif")
            }
            Some("webp") if bytes.starts_with(b"RIFF") && bytes.get(8..12) == Some(b"WEBP") => {
                Some("image/webp")
            }
            _ => None,
        };
        if let Some(mime) = mime {
            parts.push(json!({"type": "text", "text": format!("Image attachment: {name}")}));
            parts.push(json!({
                "type": "image_url",
                "image_url": {"url": format!("data:{mime};base64,{}", upload.data)},
            }));
        } else {
            let document = match extension.as_deref() {
                Some("pdf") if bytes.starts_with(b"%PDF-") => pdf_text(&bytes).await?,
                Some("txt" | "md" | "csv" | "tsv" | "json" | "log") => String::from_utf8(bytes)
                    .map_err(|_| {
                        ApiError::BadRequest(format!("{name} must contain UTF-8 text."))
                    })?,
                _ => {
                    return Err(ApiError::BadRequest(format!(
                        "Unsupported attachment: {name}."
                    )));
                }
            };
            let document = document.trim().trim_start_matches('\u{feff}').trim();
            if document.is_empty() || document.len() > MAX_DOCUMENT_BYTES || document.contains('\0')
            {
                return Err(ApiError::BadRequest(format!(
                    "{name} must contain searchable text of up to 24,000 bytes."
                )));
            }
            parts.push(json!({
                "type": "text",
                "text": format!("Document attachment: {name}\n\n{document}"),
            }));
        }
        names.push(name.to_owned());
    }
    Ok((display_text(text, &names), Some(json!(parts))))
}

fn display_text(text: &str, names: &[String]) -> String {
    let label = format!("Attachments: {}", names.join(", "));
    if text.is_empty() {
        label
    } else {
        format!("{text}\n\n{label}")
    }
}

async fn pdf_text(bytes: &[u8]) -> ApiResult<String> {
    let mut process = tokio::process::Command::new("pdftotext")
        .args(["-enc", "UTF-8", "-nopgbrk", "-", "-"])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::null())
        .kill_on_drop(true)
        .spawn()
        .map_err(|error| ApiError::Internal(error.into()))?;
    let mut input = process.stdin.take().expect("piped stdin");
    let mut output = process
        .stdout
        .take()
        .expect("piped stdout")
        .take((MAX_DOCUMENT_BYTES + 1) as u64);
    let mut text = String::new();
    let result = tokio::time::timeout(Duration::from_secs(10), async {
        tokio::try_join!(
            async move {
                input.write_all(bytes).await?;
                input.shutdown().await
            },
            output.read_to_string(&mut text),
        )?;
        if text.len() > MAX_DOCUMENT_BYTES {
            return Ok(false);
        }
        Ok::<_, std::io::Error>(process.wait().await?.success())
    })
    .await;
    if !matches!(result, Ok(Ok(true))) {
        return Err(ApiError::BadRequest(
            "Could not read the PDF. Use a searchable PDF with up to 24,000 bytes of text.".into(),
        ));
    }
    Ok(text)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn streams_full_size_original_and_keeps_its_bytes() {
        let root = tempfile::tempdir().unwrap();
        let header = concat!(
            "--test\r\nContent-Disposition: form-data; name=\"message\"\r\n\r\n",
            "{\"id\":\"00000000-0000-0000-0000-000000000001\",",
            "\"conversationId\":\"00000000-0000-0000-0000-000000000002\",\"content\":\"\"}",
            "\r\n--test\r\nContent-Disposition: form-data; name=\"attachments\"; filename=\"../../example.bin\"",
            "\r\nContent-Type: application/octet-stream\r\n\r\n"
        );
        let chunk = axum::body::Bytes::from(vec![0xAB; 1024 * 1024]);
        let stream = std::iter::once(axum::body::Bytes::from_static(header.as_bytes()))
            .chain(std::iter::repeat_n(chunk, 100))
            .chain(std::iter::once(axum::body::Bytes::from_static(
                b"\r\n--test--\r\n",
            )));
        let request = axum::http::Request::builder()
            .method(axum::http::Method::POST)
            .header("Content-Type", "multipart/form-data; boundary=test")
            .body(axum::body::Body::from_stream(futures_util::stream::iter(
                stream.map(Ok::<_, std::io::Error>),
            )))
            .unwrap();
        // Route-specific limits are applied by the router layer.
        let app = axum::Router::new().route(
            "/",
            axum::routing::post({
                let root = root.path().to_owned();
                move |request: Request| async move {
                    let (_, batch) = receive(request, Some(&root)).await?;
                    let batch = batch.unwrap();
                    let (display, prompt) = batch.prompt("").await?;
                    let path = root.join(batch.directory_name()).join("1.bin");
                    assert_eq!(display, "Attachments: ../../example.bin");
                    assert!(
                        prompt
                            .unwrap()
                            .as_str()
                            .unwrap()
                            .contains(path.to_str().unwrap())
                    );
                    let mut original = tokio::fs::File::open(path).await.map_err(internal)?;
                    let mut bytes = vec![0; 1024 * 1024];
                    for _ in 0..100 {
                        original.read_exact(&mut bytes).await.map_err(internal)?;
                        assert!(bytes.iter().all(|&byte| byte == 0xAB));
                    }
                    assert_eq!(original.read(&mut bytes).await.map_err(internal)?, 0);
                    Ok::<_, ApiError>(axum::http::StatusCode::NO_CONTENT)
                }
            })
            .layer(axum::extract::DefaultBodyLimit::max(BODY_LIMIT)),
        );
        let mut service = app.into_service();
        let response = tower::Service::call(&mut service, request).await.unwrap();
        if response.status() != axum::http::StatusCode::NO_CONTENT {
            let status = response.status();
            let body = axum::body::to_bytes(response.into_body(), 8192)
                .await
                .unwrap();
            panic!(
                "upload failed with {status}: {}",
                String::from_utf8_lossy(&body)
            );
        }
        assert_eq!(std::fs::read_dir(root.path()).unwrap().count(), 0);
    }

    #[tokio::test]
    async fn prepares_attachment_only_messages_for_hermes() {
        let (display, content) = prepare(
            "",
            vec![
                Upload {
                    name: "notes.TXT".into(),
                    data: STANDARD.encode("Project notes"),
                },
                Upload {
                    name: "picture.png".into(),
                    data: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=".into(),
                },
            ],
        )
        .await
        .unwrap();
        assert_eq!(display, "Attachments: notes.TXT, picture.png");
        let parts = content.unwrap();
        assert_eq!(
            parts[0]["text"],
            "Document attachment: notes.TXT\n\nProject notes"
        );
        assert_eq!(parts[2]["type"], "image_url");
        assert!(
            parts[2]["image_url"]["url"]
                .as_str()
                .unwrap()
                .starts_with("data:image/png;base64,")
        );
    }

    #[tokio::test]
    async fn rejects_image_extension_with_non_image_content() {
        let result = prepare(
            "",
            vec![Upload {
                name: "picture.jpg".into(),
                data: STANDARD.encode("Not a JPEG"),
            }],
        )
        .await;
        assert!(matches!(result, Err(ApiError::BadRequest(_))));
    }
}
