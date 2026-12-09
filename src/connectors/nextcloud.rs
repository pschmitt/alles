//! Nextcloud Files over WebDAV. Every user signs in with their own Nextcloud
//! account (an app password from the users file), so they see their own
//! files and Nextcloud attributes every change to them.

use std::time::Duration;

use anyhow::{Context, anyhow, bail};
use reqwest::{Method, StatusCode};
use serde::Serialize;

use crate::config::NextcloudConfig;

const DAV: &str = "DAV:";
const OC: &str = "http://owncloud.org/ns";
const NC: &str = "http://nextcloud.org/ns";

const PROPFIND: &str = r#"<?xml version="1.0" encoding="UTF-8"?>
<d:propfind xmlns:d="DAV:" xmlns:oc="http://owncloud.org/ns" xmlns:nc="http://nextcloud.org/ns">
  <d:prop>
    <d:getlastmodified/><d:getcontentlength/><d:getcontenttype/><d:resourcetype/>
    <oc:fileid/><oc:size/><oc:favorite/><oc:permissions/><nc:has-preview/>
  </d:prop>
</d:propfind>"#;

/// The most search results returned at once.
pub const SEARCH_LIMIT: usize = 200;

pub struct Nextcloud {
    /// The server's base URL, ending in `/`.
    url: url::Url,
    client: reqwest::Client,
}

/// One user's Nextcloud account.
pub struct Login {
    pub user: String,
    pub password: String,
}

/// A file or folder.
#[derive(Debug, Clone, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Entry {
    pub name: String,
    /// From the user's root, starting with `/`.
    pub path: String,
    pub dir: bool,
    /// Bytes; a folder's is everything in it.
    pub size: u64,
    /// Last change, Unix milliseconds.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub modified: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub mime: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub file_id: Option<u64>,
    /// Nextcloud can draw a thumbnail of it.
    pub preview: bool,
    pub favorite: bool,
    /// The user may change or delete it (shared read-only files may not).
    pub writable: bool,
}

/// A folder and what is in it.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Listing {
    pub path: String,
    pub writable: bool,
    pub entries: Vec<Entry>,
}

/// Search results under a folder.
#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchResults {
    pub path: String,
    pub entries: Vec<Entry>,
    /// More matched than [`SEARCH_LIMIT`].
    pub truncated: bool,
}

/// What Nextcloud said no to, in words the app can show.
#[derive(Debug, thiserror::Error)]
pub enum Refused {
    #[error("That file or folder no longer exists.")]
    Missing,
    #[error("Something with that name is already there.")]
    Exists,
    #[error("Nextcloud doesn't let you change that.")]
    Forbidden,
    #[error("There isn't enough space left in your Nextcloud.")]
    Full,
}

impl Nextcloud {
    pub fn new(config: &NextcloudConfig) -> anyhow::Result<Self> {
        let mut url = config.url.clone();
        anyhow::ensure!(
            matches!(url.scheme(), "http" | "https")
                && url.host().is_some()
                && url.username().is_empty()
                && url.password().is_none()
                && url.query().is_none()
                && url.fragment().is_none(),
            "nextcloud url must be an HTTP(S) base URL"
        );
        if !url.path().ends_with('/') {
            url.set_path(&format!("{}/", url.path()));
        }
        Ok(Self {
            url,
            client: reqwest::Client::builder()
                .redirect(reqwest::redirect::Policy::none())
                .connect_timeout(Duration::from_secs(10))
                .read_timeout(Duration::from_secs(60))
                .user_agent(concat!("alles-server/", env!("CARGO_PKG_VERSION")))
                .build()?,
        })
    }

    /// For the Admin page: Nextcloud's status page answers.
    pub async fn probe(&self, name: &str) -> crate::services::ServiceStatus {
        crate::services::check(
            "Nextcloud",
            name,
            self.client
                .get(self.url.join("status.php").expect("fixed relative route")),
            &[],
        )
        .await
    }

    /// The WebDAV URL of `path` in the user's files.
    fn dav(&self, login: &Login, path: &str) -> url::Url {
        let mut url = self
            .url
            .join("remote.php/dav/files/")
            .expect("fixed relative route");
        {
            let mut segments = url.path_segments_mut().expect("HTTP URL");
            segments.pop_if_empty().push(&login.user);
            for segment in path.split('/').filter(|segment| !segment.is_empty()) {
                segments.push(segment);
            }
        }
        url
    }

    fn request(&self, login: &Login, method: Method, path: &str) -> reqwest::RequestBuilder {
        self.client
            .request(method, self.dav(login, path))
            .basic_auth(&login.user, Some(&login.password))
            // Nextcloud asks for this on WebDAV writes from non-browser clients.
            .header("OCS-APIRequest", "true")
    }

    /// The folder at `path`: folders first, then files, by name.
    pub async fn list(&self, login: &Login, path: &str) -> anyhow::Result<Listing> {
        let response = self
            .request(
                login,
                Method::from_bytes(b"PROPFIND").expect("valid method"),
                path,
            )
            .header("Depth", "1")
            .header(
                reqwest::header::CONTENT_TYPE,
                "application/xml; charset=utf-8",
            )
            .body(PROPFIND)
            .timeout(Duration::from_secs(30))
            .send()
            .await
            .map_err(|e| e.without_url())?;
        let response = checked(response)?;
        let body = response.text().await.map_err(|e| e.without_url())?;
        let root = self.dav(login, "/");
        let mut entries = parse_multistatus(&body, root.path())?;
        let Some(index) = entries.iter().position(|entry| entry.path == path) else {
            bail!("Nextcloud's listing does not include the folder itself");
        };
        let folder = entries.swap_remove(index);
        if !folder.dir {
            return Err(Refused::Missing.into());
        }
        entries.sort_by(|a, b| {
            b.dir
                .cmp(&a.dir)
                .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
        });
        Ok(Listing {
            path: folder.path,
            writable: folder.writable,
            entries,
        })
    }

    /// Files and folders under `folder`, at any depth, whose name contains
    /// every one of `words` (ignoring case); recently changed ones first.
    pub async fn search(
        &self,
        login: &Login,
        folder: &str,
        words: &[String],
    ) -> anyhow::Result<SearchResults> {
        let response = self
            .client
            .request(
                Method::from_bytes(b"SEARCH").expect("valid method"),
                self.url
                    .join("remote.php/dav/")
                    .expect("fixed relative route"),
            )
            .basic_auth(&login.user, Some(&login.password))
            .header(reqwest::header::CONTENT_TYPE, "text/xml; charset=utf-8")
            .body(search_request(&login.user, folder, words, SEARCH_LIMIT + 1))
            .timeout(Duration::from_secs(30))
            .send()
            .await
            .map_err(|e| e.without_url())?;
        let response = checked(response)?;
        let body = response.text().await.map_err(|e| e.without_url())?;
        let root = self.dav(login, "/");
        let mut entries = parse_multistatus(&body, root.path())?;
        entries.retain(|entry| entry.path != folder);
        let truncated = entries.len() > SEARCH_LIMIT;
        entries.truncate(SEARCH_LIMIT);
        Ok(SearchResults {
            path: folder.to_owned(),
            entries,
            truncated,
        })
    }

    /// The file's content, passing a `Range` through.
    pub async fn download(
        &self,
        login: &Login,
        path: &str,
        range: Option<&str>,
    ) -> anyhow::Result<reqwest::Response> {
        let mut request = self.request(login, Method::GET, path);
        if let Some(range) = range {
            request = request.header(reqwest::header::RANGE, range);
        }
        checked(request.send().await.map_err(|e| e.without_url())?)
    }

    /// Writes a file; fails when one is there and `overwrite` is false.
    pub async fn upload(
        &self,
        login: &Login,
        path: &str,
        body: reqwest::Body,
        length: Option<u64>,
        overwrite: bool,
    ) -> anyhow::Result<()> {
        let mut request = self
            .request(login, Method::PUT, path)
            .timeout(Duration::from_secs(60 * 60))
            .body(body);
        if !overwrite {
            request = request.header(reqwest::header::IF_NONE_MATCH, "*");
        }
        if let Some(length) = length {
            request = request
                .header(reqwest::header::CONTENT_LENGTH, length)
                .header("OC-Total-Length", length);
        }
        checked(request.send().await.map_err(|e| e.without_url())?)?;
        Ok(())
    }

    pub async fn create_folder(&self, login: &Login, path: &str) -> anyhow::Result<()> {
        let request = self.request(
            login,
            Method::from_bytes(b"MKCOL").expect("valid method"),
            path,
        );
        checked(request.send().await.map_err(|e| e.without_url())?)?;
        Ok(())
    }

    /// Moves or renames; never replaces what is at `to`.
    pub async fn rename(&self, login: &Login, from: &str, to: &str) -> anyhow::Result<()> {
        let request = self
            .request(
                login,
                Method::from_bytes(b"MOVE").expect("valid method"),
                from,
            )
            .header("Destination", self.dav(login, to).as_str())
            .header("Overwrite", "F");
        checked(request.send().await.map_err(|e| e.without_url())?)?;
        Ok(())
    }

    /// Moves it to the user's Nextcloud trash bin.
    pub async fn delete(&self, login: &Login, path: &str) -> anyhow::Result<()> {
        let request = self.request(login, Method::DELETE, path);
        checked(request.send().await.map_err(|e| e.without_url())?)?;
        Ok(())
    }

    /// A square thumbnail of the file, `size` pixels across.
    pub async fn preview(
        &self,
        login: &Login,
        file_id: u64,
        size: u32,
    ) -> anyhow::Result<reqwest::Response> {
        let mut url = self
            .url
            .join("index.php/core/preview")
            .expect("fixed relative route");
        url.query_pairs_mut()
            .append_pair("fileId", &file_id.to_string())
            .append_pair("x", &size.to_string())
            .append_pair("y", &size.to_string())
            .append_pair("a", "0")
            .append_pair("mode", "cover");
        let response = self
            .client
            .get(url)
            .basic_auth(&login.user, Some(&login.password))
            .timeout(Duration::from_secs(30))
            .send()
            .await
            .map_err(|e| e.without_url())?;
        checked(response)
    }
}

/// The response when it succeeded, else what went wrong.
fn checked(response: reqwest::Response) -> anyhow::Result<reqwest::Response> {
    let status = response.status();
    if status.is_success() {
        return Ok(response);
    }
    Err(match status {
        StatusCode::NOT_FOUND | StatusCode::CONFLICT => Refused::Missing.into(),
        StatusCode::PRECONDITION_FAILED | StatusCode::METHOD_NOT_ALLOWED => Refused::Exists.into(),
        StatusCode::FORBIDDEN | StatusCode::LOCKED => Refused::Forbidden.into(),
        StatusCode::INSUFFICIENT_STORAGE => Refused::Full.into(),
        StatusCode::UNAUTHORIZED => anyhow!("Nextcloud refused the user's app password"),
        _ => anyhow!("Nextcloud answered {status}"),
    })
}

/// A WebDAV SEARCH (RFC 5323) for names containing every word, as Nextcloud
/// understands it: the scope is the unencoded path of the folder.
fn search_request(user: &str, folder: &str, words: &[String], limit: usize) -> String {
    let likes: String = words
        .iter()
        .map(|word| {
            format!(
                "<d:like><d:prop><d:displayname/></d:prop><d:literal>%{}%</d:literal></d:like>",
                escape_xml(word)
            )
        })
        .collect();
    let condition = if words.len() > 1 {
        format!("<d:and>{likes}</d:and>")
    } else {
        likes
    };
    let scope = escape_xml(&format!("/files/{user}{}", folder.trim_end_matches('/')));
    format!(
        r#"<?xml version="1.0" encoding="UTF-8"?>
<d:searchrequest xmlns:d="DAV:" xmlns:oc="http://owncloud.org/ns" xmlns:nc="http://nextcloud.org/ns">
 <d:basicsearch>
  <d:select><d:prop>
   <d:getlastmodified/><d:getcontentlength/><d:getcontenttype/><d:resourcetype/>
   <oc:fileid/><oc:size/><oc:favorite/><oc:permissions/><nc:has-preview/>
  </d:prop></d:select>
  <d:from><d:scope><d:href>{scope}</d:href><d:depth>infinity</d:depth></d:scope></d:from>
  <d:where>{condition}</d:where>
  <d:orderby><d:order><d:prop><d:getlastmodified/></d:prop><d:descending/></d:order></d:orderby>
  <d:limit><d:nresults>{limit}</d:nresults></d:limit>
 </d:basicsearch>
</d:searchrequest>"#
    )
}

fn escape_xml(text: &str) -> String {
    let mut escaped = String::with_capacity(text.len());
    for c in text.chars() {
        match c {
            '&' => escaped.push_str("&amp;"),
            '<' => escaped.push_str("&lt;"),
            '>' => escaped.push_str("&gt;"),
            '"' => escaped.push_str("&quot;"),
            '\'' => escaped.push_str("&apos;"),
            c => escaped.push(c),
        }
    }
    escaped
}

/// The entries of a PROPFIND answer; `root` is the encoded URL path of the
/// user's files, which every `href` starts with.
fn parse_multistatus(body: &str, root: &str) -> anyhow::Result<Vec<Entry>> {
    let document = roxmltree::Document::parse(body).context("parsing Nextcloud's listing")?;
    let root = root.trim_end_matches('/');
    let mut entries = Vec::new();
    for response in document
        .descendants()
        .filter(|node| node.has_tag_name((DAV, "response")))
    {
        let Some(href) = child(response, DAV, "href").and_then(|node| node.text()) else {
            continue;
        };
        let href = href.trim();
        // Some servers send absolute URLs.
        let href = match href.find("://") {
            Some(scheme) => href[scheme + 3..]
                .find('/')
                .map_or("/", |at| &href[scheme + 3 + at..]),
            None => href,
        };
        let Some(relative) = href.strip_prefix(root) else {
            continue;
        };
        let decoded: Vec<String> = relative
            .split('/')
            .filter(|segment| !segment.is_empty())
            .map(|segment| {
                percent_encoding::percent_decode_str(segment)
                    .decode_utf8_lossy()
                    .into_owned()
            })
            .collect();
        let path = format!("/{}", decoded.join("/"));
        let name = decoded.last().cloned().unwrap_or_default();
        let Some(prop) = response
            .children()
            .filter(|node| node.has_tag_name((DAV, "propstat")))
            .find(|propstat| {
                child(*propstat, DAV, "status")
                    .and_then(|node| node.text())
                    .is_some_and(|status| status.contains(" 200 "))
            })
            .and_then(|propstat| child(propstat, DAV, "prop"))
        else {
            continue;
        };
        let text = |ns: &str, name: &str| {
            child(prop, ns, name)
                .and_then(|node| node.text())
                .map(str::trim)
                .filter(|text| !text.is_empty())
        };
        let dir = child(prop, DAV, "resourcetype")
            .is_some_and(|node| child(node, DAV, "collection").is_some());
        let size = text(OC, "size")
            .or_else(|| text(DAV, "getcontentlength"))
            .and_then(|size| size.parse().ok())
            .unwrap_or(0);
        let modified = text(DAV, "getlastmodified")
            .and_then(|date| jiff::fmt::rfc2822::parse(date).ok())
            .map(|time| time.timestamp().as_millisecond());
        // Without permissions (an older server) assume the user may write.
        let writable = text(OC, "permissions").is_none_or(|permissions| {
            permissions.contains('W') || permissions.contains('C') || permissions.contains('K')
        });
        entries.push(Entry {
            name,
            path,
            dir,
            size,
            modified,
            mime: (!dir)
                .then(|| text(DAV, "getcontenttype").map(str::to_owned))
                .flatten(),
            file_id: text(OC, "fileid").and_then(|id| id.parse().ok()),
            preview: text(NC, "has-preview") == Some("true"),
            favorite: text(OC, "favorite") == Some("1"),
            writable,
        });
    }
    Ok(entries)
}

fn child<'a, 'input>(
    node: roxmltree::Node<'a, 'input>,
    ns: &str,
    name: &str,
) -> Option<roxmltree::Node<'a, 'input>> {
    node.children().find(|child| child.has_tag_name((ns, name)))
}

#[cfg(test)]
mod tests {
    use super::*;

    const LISTING: &str = r#"<?xml version="1.0"?>
<d:multistatus xmlns:d="DAV:" xmlns:s="http://sabredav.org/ns" xmlns:oc="http://owncloud.org/ns" xmlns:nc="http://nextcloud.org/ns">
 <d:response><d:href>/remote.php/dav/files/anna%20b/Photos/</d:href>
  <d:propstat><d:prop><d:getlastmodified>Wed, 09 Dec 2026 10:00:00 GMT</d:getlastmodified>
   <d:resourcetype><d:collection/></d:resourcetype><oc:fileid>7</oc:fileid><oc:size>2048</oc:size>
   <oc:permissions>RGDNVCK</oc:permissions></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
  <d:propstat><d:prop><d:getcontentlength/><d:getcontenttype/></d:prop><d:status>HTTP/1.1 404 Not Found</d:status></d:propstat>
 </d:response>
 <d:response><d:href>/remote.php/dav/files/anna%20b/Photos/Beach%20%C3%A4.jpg</d:href>
  <d:propstat><d:prop><d:getlastmodified>Tue, 08 Dec 2026 09:30:00 GMT</d:getlastmodified>
   <d:getcontentlength>2048</d:getcontentlength><d:getcontenttype>image/jpeg</d:getcontenttype>
   <d:resourcetype/><oc:fileid>8</oc:fileid><oc:size>2048</oc:size><oc:favorite>1</oc:favorite>
   <oc:permissions>RG</oc:permissions><nc:has-preview>true</nc:has-preview></d:prop>
   <d:status>HTTP/1.1 200 OK</d:status></d:propstat>
 </d:response>
 <d:response><d:href>/remote.php/dav/files/anna%20b/Photos/Trips/</d:href>
  <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype><oc:size>0</oc:size>
   <oc:permissions>RGDNVCK</oc:permissions></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
 </d:response>
</d:multistatus>"#;

    #[test]
    fn builds_search_requests() {
        let body = search_request(
            "anna b",
            "/Tax & Bills/",
            &["inv<".into(), "2026".into()],
            201,
        );
        assert!(body.contains("<d:href>/files/anna b/Tax &amp; Bills</d:href>"));
        assert!(body.contains("<d:and><d:like>"));
        assert!(body.contains("<d:literal>%inv&lt;%</d:literal>"));
        assert!(body.contains("<d:nresults>201</d:nresults>"));
        let single = search_request("anna", "/", &["x".into()], 5);
        assert!(single.contains("<d:href>/files/anna</d:href>"));
        assert!(!single.contains("<d:and>"));
        roxmltree::Document::parse(&body).unwrap();
    }

    #[test]
    fn parses_listings() {
        let entries = parse_multistatus(LISTING, "/remote.php/dav/files/anna%20b/").unwrap();
        assert_eq!(entries.len(), 3);
        assert_eq!(entries[0].path, "/Photos");
        assert!(entries[0].dir && entries[0].writable);
        let photo = &entries[1];
        assert_eq!(photo.name, "Beach ä.jpg");
        assert_eq!(photo.path, "/Photos/Beach ä.jpg");
        assert_eq!(photo.mime.as_deref(), Some("image/jpeg"));
        assert_eq!(photo.file_id, Some(8));
        assert!(photo.preview && photo.favorite && !photo.writable && !photo.dir);
        assert_eq!(photo.modified, Some(1796722200000));
        assert!(entries[2].dir);
    }

    #[test]
    fn encodes_dav_paths() {
        let nextcloud = Nextcloud::new(&NextcloudConfig {
            url: "https://cloud.example.org/nc".parse().unwrap(),
        })
        .unwrap();
        let login = Login {
            user: "anna b".into(),
            password: String::new(),
        };
        assert_eq!(
            nextcloud.dav(&login, "/Photos/a#b?c.jpg").as_str(),
            "https://cloud.example.org/nc/remote.php/dav/files/anna%20b/Photos/a%23b%3Fc.jpg"
        );
        assert_eq!(
            nextcloud.dav(&login, "/").as_str(),
            "https://cloud.example.org/nc/remote.php/dav/files/anna%20b"
        );
    }
}
