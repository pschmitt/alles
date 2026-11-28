# Server

`alles-server` is one binary with a TOML configuration and a SQLite database.
It listens on loopback; put a TLS reverse proxy in front of it.

## Configuration

[`examples/config.toml`](../examples/config.toml) lists every key. Credentials
are never inline: each one is a `*_file` path, read at start.

| Section | Purpose |
| --- | --- |
| top level | `listen`, `public_url`, `database`, `timezone` |
| `[oidc]` | Issuer, client id, `client_secret_file`, allowed native redirect URIs |
| `[users.<name>]` | Who may sign in (matched on `preferred_username`), display name, personal `todoist_token_file`, `person` entity for presence |
| `users_file` | The same `[<name>]` tables from a separate file read at start, for user lists you keep out of the main config |
| `[push]` | VAPID subject, `allowed_hosts` for push endpoints, `service_token_file` for `/notify` |
| `[home_assistant]` | URL, long-lived `token_file`, weather and person entities, briefing highlights |
| `[hermes]` | OpenAI-compatible `base_url`, `api_key_file`, model, `briefing` |
| `[[shortcuts]]` | Tiles: `id`, `title`, `icon`, `color`, `pinned`, `users`, `state_entity`, `action` |

Shortcut actions are `script`, `scene`, `toggle` (an `entity_id`), `service`
(`domain`, `service`, `data`) and `todoist_quick_add` (`text`).

`alles-server check-config` validates the file and exits.

## OIDC client

Register a confidential client with the authorization code grant, PKCE S256
and the redirect URI `<public_url>/auth/callback`. Request the `openid`,
`profile`, `email` and `groups` scopes. With Authelia:

```yaml
- client_id: 'alles'
  client_name: 'alles'
  client_secret: '$pbkdf2-sha512$...'
  public: false
  authorization_policy: 'two_factor'
  require_pkce: true
  pkce_challenge_method: 'S256'
  redirect_uris: ['https://alles.example.org/auth/callback']
  scopes: ['openid', 'profile', 'email', 'groups']
  token_endpoint_auth_method: 'client_secret_basic'
```

The server reads `preferred_username` from the userinfo endpoint and admits
only usernames listed under `[users]`. A username stays bound to the first
subject that signed in with it.

## NixOS module

```nix
services.alles = {
  enable = true;
  settings = { /* the TOML above, as Nix */ };
  nginx = {
    enable = true;
    hostName = "alles.example.org";
  };
};
```

The unit runs as the `alles` user with a hardened sandbox and keeps its state
in `/var/lib/alles`. Secret files must be readable by `alles`. The nginx
virtual host disables proxy buffering so server-sent events flow.

## Data

The database holds users, device sessions (only token hashes), push
subscriptions, the VAPID key, processed outbox actions and chat history.
Upstream data (tasks, entity states) is cached in memory only.
