use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use std::fmt::Write as _;

use sha2::{Digest, Sha256};

/// Build an HTTP client. Without system CA certificates (the Nix build
/// sandbox, minimal containers) reqwest refuses to build one; fall back to a
/// client without TLS roots so the server still starts (HTTPS calls then fail
/// and are reported as upstream errors).
pub fn http_client(builder: impl Fn() -> reqwest::ClientBuilder) -> reqwest::Client {
    builder()
        .build()
        .or_else(|_| builder().tls_certs_only(Vec::new()).build())
        .expect("HTTP client")
}

/// Current time in Unix milliseconds.
pub fn now_ms() -> i64 {
    jiff::Timestamp::now().as_millisecond()
}

/// 32 random bytes, base64url: bearer tokens and one-time codes.
pub fn random_token() -> String {
    let bytes: [u8; 32] = rand::random();
    URL_SAFE_NO_PAD.encode(bytes)
}

pub fn sha256(value: &[u8]) -> [u8; 32] {
    Sha256::digest(value).into()
}

/// Gravatar URL for an email address: SHA-256 of the trimmed, lowercased
/// address, so the email itself never leaves the server. `d=404` lets the
/// client fall back to initials when there is no Gravatar.
pub fn gravatar_url(email: &str) -> String {
    let digest = sha256(email.trim().to_lowercase().as_bytes());
    let mut url = String::from("https://gravatar.com/avatar/");
    for byte in digest {
        let _ = write!(url, "{byte:02x}");
    }
    url.push_str("?s=160&d=404");
    url
}

/// base64url(SHA-256(verifier)): the PKCE S256 transform (RFC 7636).
pub fn pkce_s256(verifier: &str) -> String {
    URL_SAFE_NO_PAD.encode(sha256(verifier.as_bytes()))
}

/// A short weak ETag over a response body.
pub fn etag(body: &[u8]) -> String {
    let digest = sha256(body);
    format!("W/\"{}\"", URL_SAFE_NO_PAD.encode(&digest[..12]))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pkce_matches_rfc7636_example() {
        assert_eq!(
            pkce_s256("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        );
    }

    #[test]
    fn tokens_are_unique() {
        assert_ne!(random_token(), random_token());
        assert_eq!(random_token().len(), 43);
    }
}
