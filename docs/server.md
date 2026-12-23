# Server

`alles-server` is one binary with a TOML configuration and a SQLite database.
It listens on loopback; put a TLS reverse proxy in front of it.

## Chat uploads

Set `attachment_directory` on a Hermes connector to enable byte-for-byte
uploads up to 100 MiB. Use an absolute directory visible to both Alles and
the Hermes agent. Alles must be able to create files there. Hermes needs
traverse access to the shared directory and read access to the uploaded files.
Configure a file-reading tool for the profiles that need to inspect uploads.

The NixOS option `services.alles.hermesUploadReader` prepares
`/var/lib/alles-hermes-uploads` and grants the specified local account
read access by path. It also expires the originals after seven days.
Set custom proxies to allow at least 101 MiB at `/api/v1/chat/messages`.
The NixOS module configures its nginx location for streaming requests.

A connector without an attachment directory retains the 5 MiB inline mode.
It passes supported pictures to Hermes as images and extracts text from
searchable PDFs using Poppler's `pdftotext`. The Nix package includes it.
For a standalone Cargo build, install `pdftotext` on the server's `PATH`.

## Configuration

[`examples/config.toml`](../examples/config.toml) lists every key. Credentials
are never inline: each one is a `*_file` path, read at start.

Upstream connectors are named credential sets. Every user maps to the sets
they use, so each user gets their own briefing, tasks, shortcuts and chat,
and the app never holds or chooses an upstream credential.

| Section | Purpose |
| --- | --- |
| top level | `listen`, `public_url`, `database`, `timezone` |
| `[oidc]` | Issuer, client id, `client_secret_file`, allowed native redirect URIs |
| `[home_assistant.<set>]` | A Home Assistant connection: `url`, long-lived `token_file` |
| `[todoist.<set>]` | A Todoist account with `token_file` and optional `groceries_project_id` |
| `[hermes.<set>]` | An OpenAI-compatible endpoint: `base_url`, `api_key_file`, `model` (`briefing` and the `[briefing]` section are ignored: the briefing no longer asks Hermes) |
| `[media.<set>]` | A media stack for the TV tab: Jellyfin, Seerr, Sonarr, Radarr, Transmission and `headers_file`, see [tv.md](tv.md) |
| `[nextcloud.<set>]` | A Nextcloud server (`url`) for the Files tab; users bring their own accounts, see [files.md](files.md) |
| `[users.<name>]` | Who may sign in (matched on `preferred_username`): `display_name`, optional `admin`, the `home_assistant`, `todoist`, `hermes`, `media` and `nextcloud` sets they use, `jellyfin_user`, `nextcloud_user` and `nextcloud_password_file` (an app password of their own Nextcloud account), `home_assistant_token_file` (a token of their own Home Assistant user), their `person` entity, `weather_entity`, `highlights`, extra `people` |
| `users_file` | More `[<name>]` user tables from a separate file read at start, to keep names out of the main config |
| `[push]` | VAPID subject, `allowed_hosts` for push endpoints, `service_token_file` for `/notify` |
| `[[shortcuts]]` | Starting Home tiles: `id`, `title`, `icon`, `color`, `pinned`, `confirm` (ask before running), `users`, `state_entity`, `action` |

A user without a set for a connector simply has no such screen data; a
shortcut runs against the Home Assistant set of the user who taps it. Users
on the same Home Assistant set see each other's presence.

Shortcut actions are `script`, `scene`, `toggle` (an `entity_id`), `service`
(`domain`, `service`, `data`) and `todoist_quick_add` (`text`).

## Shared groceries

Set `groceries_project_id` to the Todoist project ID in the account's
`[todoist.<set>]` table, or use `groceries_project_id_file` to read it
from a runtime file. Point both users at that same account. The
Groceries section shows open items regardless of when they are due.

Set `todoist_groceries_only = true` in the user table of each person who
should only access Groceries. Alles scopes task lists, direct task links,
edits, comments, and completion to that project for those users. Their
quick-adds also go to Groceries. The Tasks tab's read and write settings
still apply.

## Profiles

Everything a user can configure about their app lives in their profile on the
server: their Home tiles, the settings their phones apply (notification
delivery and location sharing) and which tabs they get. New configurable features add a section to
the profile. The user edits their own profile in the app; admins can edit
anyone's from the Admin tab or page. Every save notifies the user's devices,
which pick up the change right away or at their next sync.

The `[[shortcuts]]` in the config only seed a profile: the first time a
user's profile is read, the shortcuts visible to them are copied into it.
After that, the profile is the source of truth and editing `[[shortcuts]]`
changes nothing for that user.

Users can add toggle, script and scene tiles; only admins can add or change
tiles that call an arbitrary Home Assistant service. Only the user can turn
on location sharing; an admin can turn it off.

## Tabs and access

Home is always there. Its bookmarks and Home Assistant tiles use the
**Home controls** access level, stored under the existing `home` ID.
Tasks, Chat, TV and Files need Todoist, Hermes, a media stack and the user's
own Nextcloud account respectively.
The profile's `tabs` section holds:

- `access`, set only by admins: per tab `off`, `read` or `write` (the
  default). `off` removes the tab and its data from the user's snapshot.
  `read` allows opening saved bookmarks. Editing bookmarks, running automation
  tiles, and making changes in the other tabs require write access. Tasks can't
  be added, completed or edited, chat can't be sent, and on TV nothing can be
  requested or paused. The server enforces both; the apps hide the controls.
- `hidden`, set by the user: tabs they don't want in their navigation. A
  hidden tab still opens from links and the palette.

Admins set access on the Manage page (web) or in the Admin tab (Android);
users hide tabs in Settings.

## Avatars

A user's picture is the first of: a photo uploaded in Alles (by them or an
admin), their Gravatar for the email they sign in with, and the picture of
their Home Assistant `person` entity. The server fetches the last two itself
and caches them for a day. Apps load it from `/avatars/<key>`, a random key per
user that changes when the picture does, so no bearer token is needed and
neither the email hash nor Home Assistant reaches the client.

## Home Assistant users

Set `home_assistant_token_file` for a user to a long-lived token created by
that person's own Home Assistant account (Profile → Security → Long-lived
access tokens, signed in as them). Alles then makes that user's service
calls with their token, so Home Assistant's logbook and history show who did
what. Without it, their calls use the connection's `token_file`, and the
server logs a warning at start. The connection's token still reads states.

`alles-server check-config` validates the file and exits.

## OIDC client

Register a confidential client with the authorization code grant, PKCE S256
and the redirect URI `<public_url>/auth/callback`. Request the `openid`,
`profile`, `email` and `groups` scopes. With Kanidm, for a group of people who
may sign in:

```bash
kanidm system oauth2 create alles "Alles" https://alles.example.org
kanidm system oauth2 add-redirect-url alles https://alles.example.org/auth/callback
kanidm system oauth2 update-scope-map alles alles_users openid profile email groups
kanidm system oauth2 prefer-short-username alles
kanidm system oauth2 show-basic-secret alles
```

- The last command prints the secret for `client_secret_file`.
- The scope map needs all four scopes: Kanidm refuses a sign-in that asks for one
  the person doesn't have.
- `prefer-short-username` makes `preferred_username` the plain name (`alice`)
  instead of `alice@idm.example.org`, so that it matches `[users.alice]`.
- PKCE S256 is on by default.

```toml
[oidc]
issuer = "https://idm.example.org/oauth2/openid/alles"
client_id = "alles"
client_secret_file = "/run/secrets/alles/oidc-client-secret"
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


## Crash reporting

Sentry is optional for the Rust server, browser and Android app. Configure each
client with its own project DSN file. The web and Android DSNs are public
ingestion keys served at `/diagnostics`. The server DSN is read only by the
server. Use the public HTTPS DSN without a secret, and keep Sentry auth tokens
out of these files.

```toml
[sentry]
server_dsn_file = "/run/credentials/alles.service/sentry-server"
web_dsn_file = "/run/credentials/alles.service/sentry-web"
android_dsn_file = "/run/credentials/alles.service/sentry-android"
```

The browser SDK loads only when configured. Android release builds fetch the
public DSN from their configured server and cache it so the SDK can start
offline on later launches. Each browser and Android device can turn off Crash
reporting in Settings. To disable backend reporting, remove
`server_dsn_file` and restart the service. Tracing and session replay are disabled.


Crash traces are available locally even with Sentry switched off. On Android,
reopen Alles after a crash and choose **Copy stack trace**. On web, copy the
trace from the crash dialog. Both clients also let you reopen the latest local
report from Settings.
