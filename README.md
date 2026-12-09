<p align="center">
  <img src="assets/icon.svg" width="128" height="128" alt="alles icon: a white lowercase a and a lime full stop on near-black">
</p>

<p align="center">
  <a href="https://github.com/pschmitt/alles/actions/workflows/build.yaml"><img src="https://github.com/pschmitt/alles/actions/workflows/build.yaml/badge.svg?branch=main" alt="Build"></a>
  <a href="https://build.brkn.lol/badge/alles"><img src="https://build.brkn.lol/badge/alles.svg" alt="circus"></a>
</p>

<h1 align="center">alles</h1>

<p align="center">
  One app for the house, the day's tasks and Hermes, with Android and web
  clients backed by a Rust server.
</p>

The app talks to one server only. The server holds the credentials for every
upstream, signs people in through OpenID Connect, keeps a ready-made snapshot
of what the app shows and pushes changes to the phones. The app keeps that
snapshot and a queue of what you tapped, so it works offline and catches up
when the network returns.

## Features

- **Welcome briefing**: the weather, who is home and what is due, as Home
  tiles built from facts (no AI summary, so no tokens spent).
- **Shortcuts**: Home Assistant scripts, scenes, toggles, and Todoist quick adds
  as tiles, launcher shortcuts, and a Quick Settings tile. Press and hold a tile
  for supported [light and cover controls](docs/web.md#home-assistant-tile-controls).
  A tile set to **Ask first** asks before it runs, from wherever you start it;
  Next up, Resume watching and bookmark tiles can ask first too.
- **Bookmarks**: open websites and Android apps from Home, with the same
  bookmarks and order across devices; app tiles show the app's own icon, and
  the app picker searches installed apps. Page tiles open any page or dialog
  of Alles, Resume watching plays on the last Jellyfin movie or episode, and
  every tile takes its own icon and color. [Web and admin](docs/web.md#bookmarks)
- **Tasks**: today's and overdue Todoist tasks, plus a shared Groceries
  checklist with sortable Todoist sections, suggestions from grocery history, and optional grocery-only access. The Tasks view lets you reorder and hide its sections. [Server](docs/server.md#shared-groceries)
- **Chat with Hermes**: share, preview, and download original files up to 100 MiB.
  Replies stream as Markdown and can finish with a notification after you leave.
  [Chat uploads](docs/web.md#chat-uploads)
- **Offline first**: the app renders from its Room copy of the last snapshot
  and queues actions in an outbox with client-generated ids, so a retried
  upload never runs twice. Home can be rearranged offline; the layout syncs
  when the connection is back. See [docs/sync.md](docs/sync.md).
- **Server pushes**: live events over SSE while the app is open, encrypted
  Web Push through UnifiedPush or opt-in direct Android delivery in the
  background, plus `POST /api/v1/notify` for automations. [Push](docs/push.md)
- **Web app**: briefing, shortcuts, tasks, and chat at the server URL, styled
  like the Android app: a collapsible side rail on wide screens, a floating
  bar on phones; installable as an app that works offline, with browser
  notifications.
  [Web and admin](docs/web.md)
- **Avatars**: your own photo, else your Gravatar, else your Home Assistant
  picture, served by the server. [Server](docs/server.md#avatars)
- **Command palette and menus**: Ctrl+K (or a flick up on phones) searches
  pages, actions, tiles, tasks, chats and people; right-click or long-press
  for actions on them. [Web and admin](docs/web.md)
- **Task details**: open a Todoist task to edit it, tick off subtasks and
  read or add comments, with thumbnails of attached images, in both apps.
  [API](docs/api.md)
- **Editable dashboard**. Edit Home in place: drag tiles and sections, rename
  sections inline, add, change, hide or remove tiles, and mix small, large and
  wide tiles in one section. Group tiles into folders that open in a panel,
  as on an Android home screen. Your layout syncs
  between web and Android. A search tile finds and controls any Home
  Assistant entity; sensor tiles open a graph and recent activity. Tiles call
  Home Assistant directly, so they keep working while alles is down. Sections
  on every page (Home, Tasks, TV, Admin) can start collapsed to their heading;
  tap a heading to open or close it. Admin starts as a list of its tools.
  [Dashboards](docs/web.md#home-dashboard)
- **Accent color**: pick one of seven accents in Settings; it follows you
  between web and Android. On Android 12+ a phone can follow its Material You
  colors instead. [Appearance](docs/web.md#appearance)
- **TV**: play and download Jellyfin movies and episodes, browse episode
  thumbnails in show details, manage labeled TV torrents, remove eligible
  Seerr requests from their details, and see what Sonarr and Radarr expect next.
  Android downloads originals in the background, with a progress notification
  and resume, and keeps them in app storage for offline playback.
  [TV](docs/tv.md)
- **Files**: your own Nextcloud files in a tab of their own. Browse with
  thumbnails, search all subfolders, open, download or share, upload (drop
  files on the web), create folders, rename and delete to the trash bin. Every
  user signs in with their own Nextcloud account. [Files](docs/files.md)
- **Private Stash library**. Search, preview, play, and download scenes in a separate tab.
  Manage Whisparr transfers, arrange the sections, and use optional Android biometric locks. [Stash](docs/stash.md)
- **Tabs and access**: an admin decides per user which tabs they get and
  whether they are read only; users can hide the tabs they don't use and
  long-press a tab to drag it to a new place. Three taps on TV show a hidden
  Stash tab for now; three taps on Stash hide it again.
  [Server](docs/server.md#tabs-and-access)
- **Rich notifications**: target specific devices, search for Alles pages to
  link, add action buttons, and set delivery or display options. [Push](docs/push.md#notifications-from-automations)
- **Admin tools**: send a push to selected users, in the web Admin page or the
  Android Admin tab. [Web and admin](docs/web.md)
- **Announcements**: an admin puts a message on Home for everyone, one person
  or one device, as info, a warning or critical, optionally with a
  notification. People dismiss it for themselves; the admin clears it.
  [Web and admin](docs/web.md#announcements)
- **Ask a phone**: from the Admin page, ask all of someone's phones or
  one of them for its location, battery, network and Wi-Fi, sound and Do Not
  Disturb, screen and lock state, storage, phone and app version, debug data
  (permissions, limits, sync state, last crash), or everything at once. Phones whose owner allowed it reply within seconds,
  silently; a location shows on a map.
  [Web and admin](docs/web.md#ask-a-phone)
- **Admin impersonation**: open a non-admin account temporarily from Admin
  on web or Android, with a banner to return to your account.
  [Web and admin](docs/web.md#impersonation)
- **Android self-updates**: check for signed GitHub APKs and install them
  through Shizuku. [Android app](docs/android.md)
- **Sign-in through Authelia**: confidential OIDC code flow with PKCE on the
  server, a second PKCE pair bound to the app, and an allow list of users.

## Install

Server, on NixOS:

```nix
{
  inputs.alles.url = "github:pschmitt/alles";
  # in a NixOS module:
  imports = [ inputs.alles.nixosModules.default ];
  services.alles = {
    enable = true;
    settings = builtins.fromTOML (builtins.readFile ./alles.toml);
  };
}
```

App: signed APKs are attached to the
[GitHub releases](https://github.com/pschmitt/alles/releases). Server options
and other ways to run it are in [docs/server.md](docs/server.md).

## Quick start

```sh
cp examples/config.toml alles.toml                    # users, OIDC client, connectors
$EDITOR alles.toml                                    # point *_file at your secrets
nix run github:pschmitt/alles -- -c alles.toml check-config
nix run github:pschmitt/alles -- -c alles.toml        # listens on 127.0.0.1:7781
curl -s localhost:7781/healthz                        # ok
```

Then install the app and sign in; notifications arrive through Google Play
services, with no extra app or background service.

## Documentation

| Topic | |
| --- | --- |
| [Server](docs/server.md) | Configuration, NixOS module, OIDC client, shared groceries, deployment |
| [API](docs/api.md) | The `/api/v1` endpoints the app uses |
| [Sync](docs/sync.md) | Snapshot, outbox and how offline works |
| [Push](docs/push.md) | Live events, push delivery, rich notifications, device targeting, and deep links |
| [Web and admin](docs/web.md) | Browser app, dashboard customization, Home Assistant tile controls, bookmarks, chat previews and upload progress, admin access, impersonation, location requests, and Ask a phone |
| [TV](docs/tv.md) | Playback, downloads, episode thumbnails, Seerr request details, and labeled torrent controls |
| [Files](docs/files.md) | The Files tab: your own Nextcloud files, and the per-user Nextcloud setup |
| [Stash](docs/stash.md) | Private scene search, playback, Whisparr controls, layout editing, and Android biometric locks |
| [Android app](docs/android.md) | Building, signing, releases, F-Droid |

## License

[GPL-3.0-only](LICENSE). The bundled fonts (Bricolage Grotesque, Inter) are
under the SIL Open Font License 1.1.
