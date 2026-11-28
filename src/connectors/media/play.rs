//! Playing Jellyfin videos through Alles.
//!
//! `start` asks Jellyfin, as the user, how a browser or phone can play an
//! item: the file itself when it is MP4/WebM the player understands, else
//! an HLS transcode (H.264/AAC). The app gets a random stream token; every
//! request under `/tv/stream/<token>/` is forwarded to that item's
//! `/Videos/<id>/` paths on Jellyfin with the server's key, so no Jellyfin
//! credential reaches a device. Text subtitles become WebVTT tracks; image
//! subtitles (PGS, DVD) are burned in by a new start. Progress goes back to
//! the user's Jellyfin account, so "Continue watching" stays in step.

use std::time::{Duration, Instant};

use anyhow::{Context, bail};
use serde::Serialize;
use serde_json::{Value, json};

use super::Media;

/// Jellyfin counts time in 100 ns ticks.
const TICKS_PER_MS: i64 = 10_000;
/// A stream token stays usable this long after the last request.
const IDLE: Duration = Duration::from_secs(6 * 3600);
/// Watched this far, an item counts as played.
const PLAYED_AT: f64 = 0.92;

pub struct Stream {
    pub username: String,
    jellyfin_user: String,
    item: String,
    play_session: Option<String>,
    duration_ticks: Option<i64>,
    last_used: Instant,
}

/// What the player needs to start.
#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Playback {
    pub token: String,
    /// Relative to the Alles origin: `/tv/stream/<token>/videos/...`.
    pub url: String,
    /// `hls` or `file`.
    pub kind: &'static str,
    pub start_ms: i64,
    pub duration_ms: Option<i64>,
    pub title: String,
    pub subtitle: Option<String>,
    pub backdrop: Option<String>,
    pub audio: Vec<Track>,
    pub subtitles: Vec<Track>,
    pub audio_index: Option<i64>,
    pub subtitle_index: Option<i64>,
    /// The next episode, for "Up next".
    pub next: Option<super::Item>,
    /// Open the item in Jellyfin instead.
    pub jellyfin_url: String,
}

#[derive(Serialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
pub struct Track {
    pub index: i64,
    pub label: String,
    pub language: Option<String>,
    pub default: bool,
    /// Subtitles only: a WebVTT URL (text subtitles). Image subtitles have
    /// none and are burned in when chosen.
    pub url: Option<String>,
}

/// What to play.
#[derive(Debug, Default, Clone)]
pub struct Request {
    pub item: String,
    pub audio_index: Option<i64>,
    pub subtitle_index: Option<i64>,
    /// Burn the chosen subtitle into the picture (image subtitles).
    pub burn: bool,
    /// Start here instead of the saved position.
    pub start_ms: Option<i64>,
}

/// Jellyfin item ids are 32 hex digits.
pub fn valid_item(id: &str) -> bool {
    id.len() == 32 && id.bytes().all(|b| b.is_ascii_hexdigit())
}

impl Media {
    fn jellyfin_auth(&self) -> anyhow::Result<String> {
        let jf = self.jellyfin.as_ref().context("Jellyfin is not set up")?;
        Ok(format!(
            "MediaBrowser Client=\"alles\", Device=\"alles-server\", DeviceId=\"alles-server\", Version=\"{}\", Token=\"{}\"",
            env!("CARGO_PKG_VERSION"),
            jf.key
        ))
    }

    async fn jellyfin_send(
        &self,
        method: reqwest::Method,
        path: &str,
        query: &[(&str, String)],
        body: Option<Value>,
    ) -> anyhow::Result<Value> {
        let jf = self.jellyfin.as_ref().context("Jellyfin is not set up")?;
        let mut request = self
            .http
            .request(method, jf.base.join(path)?)
            .query(query)
            .header("Authorization", self.jellyfin_auth()?);
        if let Some(body) = body {
            request = request.json(&body);
        }
        let response = request.send().await.context("Jellyfin unreachable")?;
        if !response.status().is_success() {
            bail!("Jellyfin answered {}", response.status());
        }
        let text = response.text().await?;
        Ok(if text.trim().is_empty() {
            Value::Null
        } else {
            serde_json::from_str(&text)?
        })
    }

    /// Start (or restart, with other tracks) playing `request.item` for `user`.
    pub async fn start(
        &self,
        username: &str,
        user: &str,
        mut request: Request,
    ) -> anyhow::Result<Playback> {
        if !valid_item(&request.item) {
            bail!("invalid item id");
        }
        let jf = self.jellyfin.as_ref().context("Jellyfin is not set up")?;
        let uid = self.jellyfin_user_id(user).await?;
        let mut item = self
            .jellyfin_send(
                reqwest::Method::GET,
                &format!("Items/{}", request.item),
                &[("userId", uid.clone())],
                None,
            )
            .await?;
        // A show plays its next-up episode, or its first.
        if item["Type"].as_str() == Some("Series") {
            request.item = self.episode_to_play(&request.item, &uid).await?;
            item = self
                .jellyfin_send(
                    reqwest::Method::GET,
                    &format!("Items/{}", request.item),
                    &[("userId", uid.clone())],
                    None,
                )
                .await?;
        }
        if !matches!(
            item["Type"].as_str(),
            Some("Movie" | "Episode" | "Video" | "MusicVideo")
        ) {
            bail!("only movies and episodes play here");
        }
        let start_ticks = match request.start_ms {
            Some(ms) => ms.max(0) * TICKS_PER_MS,
            None => item["UserData"]["PlaybackPositionTicks"]
                .as_i64()
                .unwrap_or(0),
        };
        // Direct play only when nothing has to change in the file.
        let direct_ok = request.audio_index.is_none() && !request.burn;
        let mut query = vec![
            ("userId", uid.clone()),
            ("StartTimeTicks", start_ticks.to_string()),
            ("EnableDirectPlay", direct_ok.to_string()),
            ("EnableDirectStream", "false".to_owned()),
            ("EnableTranscoding", "true".to_owned()),
            ("AllowVideoStreamCopy", "true".to_owned()),
            ("AllowAudioStreamCopy", "true".to_owned()),
            ("AutoOpenLiveStream", "true".to_owned()),
            ("MaxStreamingBitrate", "40000000".to_owned()),
        ];
        if let Some(audio) = request.audio_index {
            query.push(("AudioStreamIndex", audio.to_string()));
        }
        if let Some(subtitle) = request.subtitle_index.filter(|_| request.burn) {
            query.push(("SubtitleStreamIndex", subtitle.to_string()));
        }
        let info = self
            .jellyfin_send(
                reqwest::Method::POST,
                &format!("Items/{}/PlaybackInfo", request.item),
                &query,
                Some(json!({ "DeviceProfile": device_profile(request.burn) })),
            )
            .await?;
        let source = info["MediaSources"]
            .get(0)
            .context("Jellyfin offered no way to play this")?;
        let source_id = source["Id"].as_str().unwrap_or(&request.item).to_owned();
        let play_session = info["PlaySessionId"].as_str().map(str::to_owned);
        let token = crate::util::random_token();
        let (path, kind) = if direct_ok && source["SupportsDirectPlay"].as_bool() == Some(true) {
            let container = source["Container"].as_str().unwrap_or("mp4");
            let mut path = format!(
                "videos/{}/stream.{}?static=true&MediaSourceId={source_id}",
                request.item,
                if container.contains("webm") {
                    "webm"
                } else {
                    "mp4"
                }
            );
            if let Some(session) = &play_session {
                path.push_str(&format!("&PlaySessionId={session}"));
            }
            (path, "file")
        } else {
            let url = source["TranscodingUrl"]
                .as_str()
                .context("Jellyfin offered no transcode")?;
            (clean_path(url), "hls")
        };
        let duration_ticks = source["RunTimeTicks"]
            .as_i64()
            .or(item["RunTimeTicks"].as_i64());
        // Subtitles Jellyfin delivers as files; the rest need burning in.
        let streams = source["MediaStreams"]
            .as_array()
            .cloned()
            .unwrap_or_default();
        let mut audio = Vec::new();
        let mut subtitles = Vec::new();
        for stream in &streams {
            let Some(index) = stream["Index"].as_i64() else {
                continue;
            };
            let label = stream["DisplayTitle"]
                .as_str()
                .or(stream["Title"].as_str())
                .or(stream["Language"].as_str())
                .unwrap_or("Track")
                .to_owned();
            let language = stream["Language"].as_str().map(str::to_owned);
            let default = stream["IsDefault"].as_bool().unwrap_or(false);
            match stream["Type"].as_str() {
                Some("Audio") => audio.push(Track {
                    index,
                    label,
                    language,
                    default,
                    url: None,
                }),
                Some("Subtitle") => {
                    let text = stream["IsTextSubtitleStream"].as_bool().unwrap_or(false);
                    let url = if text {
                        Some(format!(
                            "/tv/stream/{token}/videos/{}/{source_id}/Subtitles/{index}/0/Stream.vtt",
                            request.item
                        ))
                    } else {
                        None
                    };
                    subtitles.push(Track {
                        index,
                        label,
                        language,
                        default,
                        url,
                    });
                }
                _ => {}
            }
        }
        let audio_index = request
            .audio_index
            .or(source["DefaultAudioStreamIndex"].as_i64());
        let next = match (item["Type"].as_str(), item["SeriesId"].as_str()) {
            (Some("Episode"), Some(series)) => self.next_episode(series, &request.item, &uid).await,
            _ => None,
        };
        let (title, subtitle) = match item["Type"].as_str() {
            Some("Episode") => (
                item["SeriesName"].as_str().unwrap_or_default().to_owned(),
                Some(
                    [
                        match (
                            item["ParentIndexNumber"].as_i64(),
                            item["IndexNumber"].as_i64(),
                        ) {
                            (Some(s), Some(e)) => Some(format!("S{s} · E{e}")),
                            _ => None,
                        },
                        item["Name"].as_str().map(str::to_owned),
                    ]
                    .into_iter()
                    .flatten()
                    .collect::<Vec<_>>()
                    .join(" · "),
                ),
            ),
            _ => (
                item["Name"].as_str().unwrap_or_default().to_owned(),
                item["ProductionYear"].as_i64().map(|y| y.to_string()),
            ),
        };
        let backdrop = self.item(&item).and_then(|i| i.thumb.or(i.poster));
        let mut jellyfin_url = jf.public.join("web/")?;
        jellyfin_url.set_fragment(Some(&format!(
            "/details?id={}&serverId={}",
            request.item,
            item["ServerId"].as_str().unwrap_or_default()
        )));
        self.forget_idle().await;
        self.streams.write().await.insert(
            token.clone(),
            Stream {
                username: username.to_owned(),
                jellyfin_user: uid,
                item: request.item.to_lowercase(),
                play_session,
                duration_ticks,
                last_used: Instant::now(),
            },
        );
        Ok(Playback {
            url: format!("/tv/stream/{token}/{path}"),
            token,
            kind,
            start_ms: start_ticks / TICKS_PER_MS,
            duration_ms: duration_ticks.map(|t| t / TICKS_PER_MS),
            title,
            subtitle: subtitle.filter(|s| !s.is_empty()),
            backdrop,
            audio,
            subtitles,
            audio_index,
            subtitle_index: request.subtitle_index,
            next,
            jellyfin_url: jellyfin_url.to_string(),
        })
    }

    /// The series' next-up episode, else its first.
    async fn episode_to_play(&self, series: &str, uid: &str) -> anyhow::Result<String> {
        let next = self
            .jellyfin_send(
                reqwest::Method::GET,
                "Shows/NextUp",
                &[
                    ("userId", uid.to_owned()),
                    ("seriesId", series.to_owned()),
                    ("Limit", "1".to_owned()),
                    ("EnableResumable", "true".to_owned()),
                ],
                None,
            )
            .await?;
        if let Some(id) = next["Items"][0]["Id"].as_str() {
            return Ok(id.to_owned());
        }
        let episodes = self
            .jellyfin_send(
                reqwest::Method::GET,
                &format!("Shows/{series}/Episodes"),
                &[("userId", uid.to_owned()), ("limit", "1".to_owned())],
                None,
            )
            .await?;
        episodes["Items"][0]["Id"]
            .as_str()
            .map(str::to_owned)
            .context("this show has no episodes")
    }

    async fn next_episode(&self, series: &str, item: &str, uid: &str) -> Option<super::Item> {
        let list = self
            .jellyfin_send(
                reqwest::Method::GET,
                &format!("Shows/{series}/Episodes"),
                &[
                    ("userId", uid.to_owned()),
                    ("startItemId", item.to_owned()),
                    ("limit", "2".to_owned()),
                    ("EnableImageTypes", "Primary,Thumb,Backdrop".to_owned()),
                ],
                None,
            )
            .await
            .ok()?;
        list["Items"].get(1).and_then(|raw| self.item(raw))
    }

    async fn forget_idle(&self) {
        self.streams
            .write()
            .await
            .retain(|_, s| s.last_used.elapsed() < IDLE);
    }

    /// The stream for `token`, if it is alive and `path` belongs to its item.
    pub async fn stream_allows(&self, token: &str, path: &str) -> bool {
        let mut streams = self.streams.write().await;
        let Some(stream) = streams.get_mut(token) else {
            return false;
        };
        if stream.last_used.elapsed() >= IDLE {
            return false;
        }
        let allowed = path_matches(&stream.item, path);
        if allowed {
            stream.last_used = Instant::now();
        }
        allowed
    }

    pub async fn stream_owner(&self, token: &str) -> Option<String> {
        self.streams
            .read()
            .await
            .get(token)
            .map(|s| s.username.clone())
    }

    /// Forward one request under the stream to Jellyfin.
    pub async fn forward(
        &self,
        path: &str,
        query: Option<&str>,
        range: Option<&str>,
    ) -> anyhow::Result<reqwest::Response> {
        let jf = self.jellyfin.as_ref().context("Jellyfin is not set up")?;
        let mut url = jf.base.join(path)?;
        // Our key travels in the header; never take one from the client.
        let query: Vec<(String, String)> =
            url::form_urlencoded::parse(query.unwrap_or("").as_bytes())
                .filter(|(k, _)| {
                    !k.eq_ignore_ascii_case("api_key") && !k.eq_ignore_ascii_case("apikey")
                })
                .map(|(k, v)| (k.into_owned(), v.into_owned()))
                .collect();
        if query.is_empty() {
            url.set_query(None);
        } else {
            url.query_pairs_mut().clear().extend_pairs(&query);
        }
        let mut request = self
            .stream_http
            .get(url)
            .header("Authorization", self.jellyfin_auth()?);
        if let Some(range) = range {
            request = request.header("Range", range);
        }
        request.send().await.context("Jellyfin unreachable")
    }

    /// Save the position (and mark it played near the end); `stopped` also
    /// ends Jellyfin's transcode.
    pub async fn progress(
        &self,
        token: &str,
        position_ms: i64,
        stopped: bool,
    ) -> anyhow::Result<()> {
        let (uid, item, session, duration) = {
            let streams = self.streams.read().await;
            let stream = streams.get(token).context("unknown stream")?;
            (
                stream.jellyfin_user.clone(),
                stream.item.clone(),
                stream.play_session.clone(),
                stream.duration_ticks,
            )
        };
        let ticks = position_ms.max(0) * TICKS_PER_MS;
        let watched = duration.is_some_and(|d| d > 0 && ticks as f64 >= d as f64 * PLAYED_AT);
        if watched {
            self.jellyfin_send(
                reqwest::Method::POST,
                &format!("UserPlayedItems/{item}"),
                &[("userId", uid.clone())],
                None,
            )
            .await?;
        } else {
            self.jellyfin_send(
                reqwest::Method::POST,
                &format!("UserItems/{item}/UserData"),
                &[("userId", uid.clone())],
                Some(json!({ "PlaybackPositionTicks": ticks })),
            )
            .await?;
        }
        if stopped {
            if let Some(session) = session {
                let _ = self
                    .jellyfin_send(
                        reqwest::Method::DELETE,
                        "Videos/ActiveEncodings",
                        &[
                            ("deviceId", "alles-server".to_owned()),
                            ("playSessionId", session),
                        ],
                        None,
                    )
                    .await;
            }
            self.streams.write().await.remove(token);
        }
        Ok(())
    }
}

/// `path` is under `videos/<item>/`. Jellyfin writes the id with or without
/// dashes (`ab427c18-b78f-...` in transcoding URLs).
fn path_matches(item: &str, path: &str) -> bool {
    let lower = path.to_lowercase();
    if lower.contains("..") || lower.contains("//") || lower.contains('\\') {
        return false;
    }
    let mut parts = lower.splitn(3, '/');
    parts.next() == Some("videos")
        && parts.next().map(|id| id.replace('-', "")).as_deref() == Some(item)
        && parts.next().is_some_and(|rest| !rest.is_empty())
}

/// Jellyfin's transcoding URL without the leading slash and without any key.
fn clean_path(url: &str) -> String {
    let url = url.trim_start_matches('/');
    let (path, query) = url.split_once('?').unwrap_or((url, ""));
    let kept: Vec<&str> = query
        .split('&')
        .filter(|pair| {
            let key = pair.split('=').next().unwrap_or_default();
            !pair.is_empty()
                && !key.eq_ignore_ascii_case("api_key")
                && !key.eq_ignore_ascii_case("apikey")
        })
        .collect();
    let path = match path.split_once('/') {
        // Jellyfin writes `/videos/...` or `/Videos/...`; use one spelling.
        Some((first, rest)) if first.eq_ignore_ascii_case("videos") => format!("videos/{rest}"),
        _ => path.to_owned(),
    };
    if kept.is_empty() {
        path
    } else {
        format!("{path}?{}", kept.join("&"))
    }
}

/// What browsers and phones play without help: MP4 (H.264, AAC) and WebM;
/// anything else becomes HLS with H.264 and AAC. Text subtitles come as
/// WebVTT files; with `burn`, the chosen one is drawn into the picture.
fn device_profile(burn: bool) -> Value {
    json!({
        "Name": "Alles",
        "MaxStreamingBitrate": 40_000_000,
        "MaxStaticBitrate": 100_000_000,
        "DirectPlayProfiles": [
            { "Container": "mp4,m4v", "Type": "Video", "VideoCodec": "h264", "AudioCodec": "aac,mp3" },
            { "Container": "webm", "Type": "Video", "VideoCodec": "vp8,vp9,av1", "AudioCodec": "opus,vorbis" }
        ],
        "TranscodingProfiles": [
            {
                "Container": "ts", "Type": "Video", "VideoCodec": "h264", "AudioCodec": "aac",
                "Context": "Streaming", "Protocol": "hls", "MaxAudioChannels": "2",
                "MinSegments": "1", "BreakOnNonKeyFrames": true
            }
        ],
        "ContainerProfiles": [],
        "CodecProfiles": [],
        "SubtitleProfiles": if burn {
            json!([{ "Format": "vtt", "Method": "External" }])
        } else {
            json!([
                { "Format": "vtt", "Method": "External" },
                { "Format": "srt", "Method": "External" },
                { "Format": "subrip", "Method": "External" },
                { "Format": "ass", "Method": "External" },
                { "Format": "ssa", "Method": "External" }
            ])
        }
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn transcoding_urls_lose_their_key() {
        assert_eq!(
            clean_path("/Videos/abc/master.m3u8?DeviceId=x&api_key=SECRET&PlaySessionId=y"),
            "videos/abc/master.m3u8?DeviceId=x&PlaySessionId=y"
        );
        assert_eq!(
            clean_path("/videos/abc/master.m3u8?ApiKey=S"),
            "videos/abc/master.m3u8"
        );
    }

    #[test]
    fn streams_reach_only_their_item() {
        let item = "ab427c18b78fa5f4c4c9f024274eb2ea";
        assert!(path_matches(
            item,
            "videos/ab427c18-b78f-a5f4-c4c9-f024274eb2ea/master.m3u8"
        ));
        assert!(path_matches(
            item,
            "Videos/AB427C18B78FA5F4C4C9F024274EB2EA/hls1/main/0.ts"
        ));
        assert!(path_matches(
            item,
            &format!("videos/{item}/src/Subtitles/3/0/Stream.vtt")
        ));
        assert!(!path_matches(
            item,
            "videos/0000000000000000000000000000000a/master.m3u8"
        ));
        assert!(!path_matches(
            item,
            &format!("videos/{item}/../../System/Info")
        ));
        assert!(!path_matches(item, &format!("videos/{item}/")));
        assert!(!path_matches(item, "System/Info"));
    }

    #[test]
    fn item_ids_are_hex() {
        assert!(valid_item("0123456789abcdef0123456789ABCDEF"));
        assert!(!valid_item("../../System/Info"));
    }
}
