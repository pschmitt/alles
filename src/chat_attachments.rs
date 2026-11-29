//! Convert uploaded files into content parts supported by the Hermes gateway.

use std::process::Stdio;
use std::time::Duration;

use base64::{Engine, engine::general_purpose::STANDARD};
use serde::Deserialize;
use serde_json::{Value, json};
use tokio::io::{AsyncReadExt, AsyncWriteExt};

use crate::error::{ApiError, ApiResult};

const MAX_FILES: usize = 4;
const MAX_BYTES: usize = 5 * 1024 * 1024;
const MAX_DOCUMENT_BYTES: usize = 24_000;

#[derive(Deserialize)]
pub(crate) struct Upload {
    name: String,
    data: String,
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
        if name.is_empty() || name.len() > 255 || name.chars().any(char::is_control) {
            return Err(ApiError::BadRequest("Invalid attachment name.".into()));
        }
        let bytes = STANDARD
            .decode(&upload.data)
            .map_err(|_| ApiError::BadRequest("Could not decode attachment.".into()))?;
        total += bytes.len();
        if total > MAX_BYTES {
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
