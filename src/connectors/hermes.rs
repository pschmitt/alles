//! Hermes through its OpenAI-compatible chat completions API.

use anyhow::{Context, bail};
use futures_util::{Stream, StreamExt};
use serde::{Deserialize, Serialize};
use serde_json::json;

use crate::config::HermesConfig;

#[derive(Debug, Clone, Serialize)]
pub struct ChatMessage<T = String> {
    pub role: &'static str,
    pub content: T,
}

pub struct Hermes {
    endpoint: url::Url,
    api_key: String,
    model: String,
    http: reqwest::Client,
    pub briefing: bool,
    pub attachment_directory: Option<std::path::PathBuf>,
}

#[derive(Deserialize)]
struct Chunk {
    choices: Vec<ChunkChoice>,
}

#[derive(Deserialize)]
struct ChunkChoice {
    #[serde(default)]
    delta: Delta,
}

#[derive(Deserialize, Default)]
struct Delta {
    #[serde(default)]
    content: Option<String>,
}

#[derive(Deserialize)]
struct Completion {
    choices: Vec<CompletionChoice>,
}

#[derive(Deserialize)]
struct CompletionChoice {
    message: CompletionMessage,
}

#[derive(Deserialize)]
struct CompletionMessage {
    content: Option<String>,
}

impl Hermes {
    pub fn new(config: &HermesConfig, api_key: String) -> anyhow::Result<Self> {
        let mut base = config.base_url.clone();
        if !base.path().ends_with('/') {
            base.set_path(&format!("{}/", base.path()));
        }
        Ok(Self {
            endpoint: base.join("chat/completions")?,
            api_key,
            model: config.model.clone(),
            // Agent turns can take minutes (tools, browsing).
            http: crate::util::http_client(|| {
                reqwest::Client::builder()
                    .connect_timeout(std::time::Duration::from_secs(5))
                    .timeout(std::time::Duration::from_secs(600))
            }),
            briefing: config.briefing,
            attachment_directory: config.attachment_directory.clone(),
        })
    }

    /// POST to the completions endpoint. Hermes answers 429 while all its
    /// concurrent runs (`gateway.api_server.max_concurrent_runs`) are busy
    /// with cron jobs, background reviews or other chats; that clears within
    /// seconds, so wait as long as `Retry-After` asks (up to about a minute)
    /// instead of failing the reply.
    async fn post(
        &self,
        body: serde_json::Value,
        timeout: Option<std::time::Duration>,
    ) -> anyhow::Result<reqwest::Response> {
        let deadline = tokio::time::Instant::now() + std::time::Duration::from_secs(60);
        loop {
            let mut request = self
                .http
                .post(self.endpoint.clone())
                .bearer_auth(&self.api_key)
                .json(&body);
            if let Some(timeout) = timeout {
                request = request.timeout(timeout);
            }
            let response = request.send().await.context("Hermes unreachable")?;
            if response.status() != reqwest::StatusCode::TOO_MANY_REQUESTS {
                return Ok(response);
            }
            let wait = response
                .headers()
                .get(reqwest::header::RETRY_AFTER)
                .and_then(|v| v.to_str().ok())
                .and_then(|v| v.trim().parse::<u64>().ok())
                .unwrap_or(2)
                .clamp(1, 10);
            let wait = std::time::Duration::from_secs(wait);
            if tokio::time::Instant::now() + wait > deadline {
                bail!("Hermes is busy (too many concurrent runs)");
            }
            tracing::debug!(wait_secs = wait.as_secs(), "Hermes busy, retrying");
            tokio::time::sleep(wait).await;
        }
    }

    /// Stream the reply's text deltas.
    pub async fn stream(
        &self,
        messages: Vec<ChatMessage<serde_json::Value>>,
        user: &str,
    ) -> anyhow::Result<impl Stream<Item = anyhow::Result<String>> + use<>> {
        let response = self
            .post(
                json!({
                    "model": self.model,
                    "messages": messages,
                    "stream": true,
                    "user": user,
                }),
                None,
            )
            .await?;
        if !response.status().is_success() {
            bail!("Hermes answered {}", response.status());
        }
        let mut bytes = response.bytes_stream();
        Ok(async_stream::try_stream! {
            let mut buffer = String::new();
            'outer: while let Some(chunk) = bytes.next().await {
                buffer.push_str(&String::from_utf8_lossy(&chunk?));
                while let Some(end) = buffer.find('\n') {
                    let line: String = buffer.drain(..=end).collect();
                    let line = line.trim();
                    let Some(data) = line.strip_prefix("data:") else { continue };
                    let data = data.trim();
                    if data == "[DONE]" {
                        break 'outer;
                    }
                    if let Ok(chunk) = serde_json::from_str::<Chunk>(data) {
                        for choice in chunk.choices {
                            if let Some(text) = choice.delta.content.filter(|t| !t.is_empty()) {
                                yield text;
                            }
                        }
                    }
                }
            }
        })
    }

    /// One non-streamed completion (briefing summaries).
    pub async fn complete(&self, messages: Vec<ChatMessage>, user: &str) -> anyhow::Result<String> {
        let completion: Completion = self
            .post(
                json!({ "model": self.model, "messages": messages, "user": user }),
                Some(std::time::Duration::from_secs(90)),
            )
            .await?
            .error_for_status()?
            .json()
            .await?;
        completion
            .choices
            .into_iter()
            .next()
            .and_then(|c| c.message.content)
            .map(|c| c.trim().to_owned())
            .filter(|c| !c.is_empty())
            .context("Hermes sent an empty reply")
    }
}
