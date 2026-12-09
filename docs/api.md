# API

All `/api/v1` routes except `/auth/token` need `Authorization: Bearer
<device token>`. JSON uses camelCase. Errors are
`{"error": "<code>", "message": "..."}`.

| Method | Path | |
| --- | --- | --- |
| `GET` | `/auth/login` | Start sign-in: `redirect_uri`, `state`, `code_challenge` (S256) |
| `GET` | `/auth/callback` | OIDC redirect; ends at `alles://auth?code=…&state=…` |
| `POST` | `/api/v1/auth/token` | `{code, codeVerifier, deviceName}` → `{token, user}` |
| `POST` | `/api/v1/auth/logout` | Forget this device |
| `GET` | `/api/v1/me` | User, which connectors are set up, and their `avatar` URL |
| `GET` | `/api/v1/snapshot` | Briefing, shortcuts, bookmarks, tasks, shared groceries, their Todoist sections, and suggestions from completed groceries, health, profile `settings` and `profileVersion`, and `tabs` (`[{id, access, hidden}]`, in the user's order); honours `If-None-Match` |
| `GET` | `/api/v1/tasks/{id}` | The caller's Todoist task with `projectName`, `url`, open `subtasks` and `comments` |
| `PATCH` | `/api/v1/tasks/{id}` | Edit it: `{content?, description?, dueString?, priority?, labels?}`; `dueString` takes natural language, `"no date"` clears it |
| `POST` | `/api/v1/tasks/{id}/comments` | `{content}`: comment on the task |
| `GET` | `/api/v1/tasks/{id}/comments/{commentId}/file` | A comment's file, fetched with the caller's Todoist token; `?thumbnail=true` gives Todoist's thumbnail of an image. Raster images and PDFs show inline, anything else downloads. A comment's `attachment` has `image: true` for images |
| `GET` | `/api/v1/ha/entities?q=&kind=` | Home Assistant entities matching every word of `q` (by name or ID, names starting with it first, at most 60): `kind=actionable` (the default: lights, switches, fans, covers, locks, scenes, scripts, buttons, media players, ...) or `sensor` (sensors, binary sensors, counters, number helpers). Each is `{entityId, name, domain, state, unit, deviceClass, toggle, on, controls}`; `controls` are commands (no `min`/`max`) and sliders as on tiles |
| `GET` | `/api/v1/admin/services?fresh=` | Admins: whether each service alles talks to answers: `{services: [{name, connection, status, detail, latencyMs, icon}], checkedAt}` with `status` `ok`, `degraded` (reachable but refusing) or `down`, `detail` saying why when it isn't up, and `icon` its logo (`si:` names from Simple Icons, served by `/icons/mdi` like `mdi:` names). The last check (up to a minute old) answers at once; `fresh=true` probes now. Probes run live and in parallel (Home Assistant's API and socket, Todoist's tracked health, Hermes's model list, Jellyfin, Seerr, Sonarr, Radarr, Transmission, Stash) |
| `GET` | `/api/v1/ha/direct` | `{url, token}`: Home Assistant's address and the user's own token (`home_assistant_token_file`; admins without one get the connection's), so the apps call Home Assistant themselves. Needs Home write access; refused without a token |
| `GET` | `/api/v1/ha/entities/{id}` | One entity, as above |
| `GET` | `/api/v1/ha/entities/{id}/history?hours=` | The entity and its last `hours` (24 by default, at most 168): `points` (`[ms, value]`, averaged to at most 240) for numeric states, else every `states` change (`{at, state}`), and `activity` from the logbook (`{at, message}`, newest first, at most 50) |
| `GET` | `/api/v1/weather` | The user's weather entity now (`condition`, `temperature`, `apparentTemperature`, `humidity`, `windSpeed`, `pressure` with their units) and Home Assistant's `hourly` (12) and `daily` (7) forecasts |
| `POST` | `/api/v1/auth/impersonate` | Admin only, `{username}` issues a one-hour session for a configured non-admin account. Use `/auth/logout` with the temporary token to revoke it. |
| `GET` | `/api/v1/users/{username}/profile` | That user or an admin: `{username, version, updatedAt, updatedBy, shortcuts, bookmarks, dashboard, todayDashboard, mergedDashboard?, overviewCards, dashboardItems, homeLayout?, settings, tabs, availableTabs}` |
| `PUT` | `/api/v1/users/{username}/profile` | That user or an admin: `{version, shortcuts?, bookmarks?, dashboard?, todayDashboard?, mergedDashboard?, overviewCards?, dashboardItems?, homeLayout?, settings?, tabs?, tabOrder?}` replaces the given sections (`tabOrder`: tab ids for the tab bar, without touching access; a `tabs` without `order` keeps it); only admins may change `tabs.access`; a stale `version` answers 409 |
| `GET` | `/api/v1/users/{username}/avatar` | That user or an admin: `{url, uploaded}` |
| `PUT` | `/api/v1/users/{username}/avatar` | That user or an admin: the photo as the body (PNG, JPEG, WebP or GIF, up to 512 KB) |
| `DELETE` | `/api/v1/users/{username}/avatar` | That user or an admin: drop the photo; Gravatar or Home Assistant take over |
| `GET` | `/avatars/{key}` | No token: the picture behind an `avatar` URL, or 404 |
| `GET` | `/api/v1/users/{username}/entities` | That user or an admin: `[{entityId, name, state}]` from their Home Assistant, for tile editors |
| `POST` | `/api/v1/actions` | One outbox entry, see [sync.md](sync.md) |
| `GET` | `/api/v1/events` | Server-sent events, see [push.md](push.md) |
| `GET` | `/api/v1/chat/conversations` | Recent conversations; `?archived=true` lists the archived ones |
| `GET` | `/api/v1/chat/conversations/{id}/messages` | A conversation's messages |
| `DELETE` | `/api/v1/chat/conversations/{id}` | Delete a conversation |
| `POST` | `/api/v1/chat/conversations/{id}/archive` | `{archived}`: archive or bring back; a new reply also brings it back |
| `POST` | `/api/v1/chat/messages` | `{id, conversationId, content, attachments?}`; replies as SSE `delta` events, then `done` |
| `GET` | `/api/v1/tv` | TV read access: `{watching, requests, downloads, upcoming, unavailable, canRequest, jellyfinUrl, access}`, see [tv.md](tv.md) |
| `GET` | `/api/v1/tv/search?q=` | TV read access: Seerr search, `[{mediaType, tmdbId, title, year, overview, poster, availability}]` |
| `GET` | `/api/v1/tv/library?q=` | TV read access: movies, shows and episodes in the user's Jellyfin matching `q`, as TV items |
| `GET` | `/api/v1/tv/items/{id}` | TV read access: Jellyfin metadata, episodes and download availability |
| `POST` | `/api/v1/tv/items/{id}/download` | TV read access and Jellyfin download permission: `{url, filename}` for the original file |
| `GET` | `/tv/file/{token}` | Original file with range support. The link expires after two hours and requires a valid issuing session |
| `POST` | `/api/v1/tv/requests` | TV write access: `{mediaType, tmdbId}` requests it as the user; Seerr's refusals answer 409 with its message |
| `GET` | `/api/v1/tv/requests/{id}` | TV read access: the caller's Seerr request with seasons and synopsis |
| `DELETE` | `/api/v1/tv/requests/{id}` | TV write access: remove the caller's own pending Seerr request, or their own request in another state with Seerr Manage Requests or Admin permission |
| `GET` | `/api/v1/tv/downloads/{id}` | TV read access: labeled TV torrent details and file progress |
| `POST` | `/api/v1/tv/downloads/{id}/start` | TV write access: resume a labeled TV torrent (`/stop` pauses it) |
| `POST` | `/api/v1/tv/play` | TV read access: `{itemId, audioIndex?, subtitleIndex?, burn?, startMs?}` → `{token, url, kind, startMs, durationMs, title, subtitle, audio, subtitles, audioIndex, subtitleIndex, next, jellyfinUrl}`, see [tv.md](tv.md#playing) |
| `POST` | `/api/v1/tv/play/{token}/progress` | `{positionMs, stopped}`: save the position in Jellyfin; `stopped` ends the stream |
| `GET` | `/tv/stream/{token}/...` | No bearer token: the stream's video, playlists, segments and subtitles, with range requests |
| `DELETE` | `/api/v1/tv/downloads/{id}` | TV write access: remove a labeled TV torrent; `?deleteData=true` deletes its files too |
| `GET` | `/api/v1/files?path=/` | Files read access: a folder of the user's Nextcloud, `{path, writable, entries: [{name, path, dir, size, modified, mime, fileId, preview, favorite, writable}]}`, folders first |
| `GET` | `/api/v1/files/search?path=/&q=…` | Files read access: names containing every word of `q` (two or more letters each, any case) in the folder and all folders under it, `{path, entries, truncated}`; at most 200, most recently changed first |
| `GET` | `/api/v1/files/content?path=…` | Files read access: the file, with `Range` support; `&download=true` asks to save it |
| `PUT` | `/api/v1/files/content?path=…` | Files write access: the body becomes the file; 409 when one is there, unless `&overwrite=true` |
| `GET` | `/api/v1/files/preview?id=…&size=256` | Files read access: Nextcloud's square thumbnail of the file with that `fileId` |
| `POST` | `/api/v1/files/folder` | Files write access: `{path}` creates a folder |
| `POST` | `/api/v1/files/move` | Files write access: `{from, to}` renames or moves; never replaces |
| `DELETE` | `/api/v1/files?path=…` | Files write access: moves it to the user's Nextcloud trash bin |
| `GET` | `/api/v1/stash/downloads` | Stash read access: Whisparr-labeled Transmission transfers with labels and progress |
| `GET` | `/api/v1/stash/downloads/{id}` | Stash read access: Whisparr transfer details and file progress |
| `POST` | `/api/v1/stash/downloads/{id}/start` | Stash write access: resume a Whisparr transfer (`/stop` pauses it) |
| `DELETE` | `/api/v1/stash/downloads/{id}` | Stash write access: remove a Whisparr transfer. `?deleteData=true` also deletes its files |
| `GET` | `/api/v1/push/vapid` | The VAPID public key |
| `POST` | `/api/v1/push/subscriptions` | `{endpoint, p256dh, auth}` for this device |
| `DELETE` | `/api/v1/push/subscriptions` | Drop this device's subscription |
| `POST` | `/api/v1/notify` | Service token. [Notification payload and targeting](push.md#notifications-from-automations). |
| `GET` | `/api/v1/notify/devices` | Service token. Lists signed-in devices and their routing IDs. |
| `GET` | `/healthz` | `ok` |

The Home dashboard uses `mergedDashboard`, an ordered list of
`{section, visible, title?}` with one entry each for `briefing`, `nextUp`,
`overview`, `quickActions`, `aroundTheHouse`, `bookmarks`, and `shortcuts`.
The snapshot always includes the effective layout. Until the first save,
Alles uses the previous Today order and adds Home Assistant tiles with their
previous Home visibility. The earlier `dashboard` and `todayDashboard`
fields remain available to older clients. Titles are trimmed, limited to
80 characters, and reset to the default when empty.

`overviewCards` contains one `{section, visible}` entry for each of
`weather`, `tasks`, and `peopleAtHome`, in display order. All are visible by
default. `dashboardItems` is an ordered list of `{kind, id, group}` entries.
`kind` is `bookmark` or `shortcut`, and `group` is `bookmarks` or `shortcuts`.
Each existing item may appear once. Unlisted items follow the placed items
in their original group.

An explicitly saved `homeLayout` is an ordered list of
`{id, kind, title, visible, size?, cards}` sections. The section kind is
`briefing`, `nextUp`, `quickActions`, `aroundTheHouse`, or `cards`. `size` is
`compact` for small tiles; it is left out for regular ones. Each card is a
`{kind, id, visible, size?, wide?, cols?, rows?, title?, icon?, color?, confirm?, cards?}` object: `size` (`compact` or
`regular`) overrides the section's size for that tile (`mini` is a square half
of a compact tile, showing only the icon), and `wide: true` makes it span two
columns. `cols` and `rows` (1 to 4 each, in grid units: four across, a small
tile one row high) set the tile's span and win over `size` and `wide`, which
clients still write as the nearest preset for older apps. `title`, `icon` and
`color` are the user's own label, icon (an app icon, `auto`, or `mdi:name`)
and color for tiles without an editor of their own (overview, person,
highlight and sensor cards; not Next up); without them a tile shows its
defaults. `confirm: true` ("Ask first") makes the clients ask before the tile
acts: Next up's check, Resume watching's play, a bookmark's open (other kinds
ignore it). Home Assistant tiles keep their own `confirm` on the tile in
`shortcuts`: true asks before running it from anywhere (a tap, its sheet, the
palette, a launcher shortcut, the Quick Settings tile); the server stores both
and runs nothing differently. Home Assistant tiles take `auto` or `mdi:name` as their `icon` too:
`auto` shows the entity's icon as Home Assistant does. Card kinds are `bookmark`, `shortcut`,
`overview`, `person`, `highlight`, `sensor`, and `group`. For an overview card, the ID is
`briefing` (the old greeting card, no longer shown: clients drop it), `nextUp`, `weather`, `tasks`, `peopleAtHome`,
`overdue`, `groceries`, or `haSearch` (the Home Assistant search); for a
person, a `person.*` entity; for a highlight, the entity of one of the user's
highlights (the briefing's `people[].entityId` and `highlights[].entityId`);
for a sensor, any entity; for a `group`, the client's own ID (letters, digits
and `-`, such as `group-3fa9c2d1`). A group's `cards` are its tiles, in the
same card format and shown in a folder when it is tapped: one level deep (a
group holds no groups), and every tile still appears at most once on Home,
inside a group or not. A group's `title` is its name ("Group" without one);
inside the folder its tiles size as on Home (`size`, `cols`, `rows`, 1 to 4 units each), and a group's optional `memberSize` (`regular`, `compact`, `mini`) is their default, as a section's `size` (regular, 2×2, without one). The server keeps sensor entities live and sends their
state in the snapshot's `sensors` (`[{entityId, state, friendlyName, unit,
attributes}]`). Person and highlight cards
whose entity is no longer configured stay in the layout and are not shown.
Section IDs are unique, and a card can be placed once. The snapshot includes
the layout after the first save. Clients use the previous dashboard
preferences until then.

The `briefing` and `nextUp` section kinds are from before Next up was a tile:
clients show `nextUp` as a section holding that overview card, wide, and drop
`briefing` sections. The snapshot's `briefing.summary` is the plain facts
sentence (`summarySource` is always `facts`).

The `quickActions` and `aroundTheHouse` panels are from before everything on
Home was a tile. Clients show them as compact tile sections: Quick actions
with the pinned Home Assistant tiles (taken out of other sections), Around the
house with a tile per person and highlight. The next save stores them as
`cards` sections.

A profile's `settings.accent` is the accent color: `lime` (the default),
`mint`, `sky`, `lilac`, `pink`, `coral`, or `sun`. A settings update that
leaves it out keeps the current value, so older clients don't reset it.

`settings.taskSections`, `settings.tvSections` and `settings.adminSections` order the Tasks, media
and Admin pages' sections, each `{section, visible, collapsed?}` (`collapsed`
unset: the page's default, Admin's tools collapsed and the rest open); a
`homeLayout` section's `collapsed: true` starts it folded to its heading. `settings.hiddenGrocerySections`
lists Todoist section IDs of the grocery project that the Tasks page leaves
out; like the accent, an update without it keeps it.

A profile’s `bookmarks` is an ordered list of `{id, title, kind, target}`.
`website` targets are HTTP or HTTPS URLs. `androidApp` targets are Android
package names. `page` targets are `alles://` links to a page or dialog of the
app. A profile update replaces the list in one write and respects
the profile’s Home access level.

## Admin and Ask a phone

| Method | Endpoint | Access and request |
| --- | --- | --- |
| GET | `/api/v1/admin/users` | Admin. Lists recipient usernames, display names and `avatar` URLs. |
| POST | `/api/v1/admin/notify` | Admin. Same payload as `/notify`, with a user or device ID required. |
| GET | `/api/v1/admin/notify/devices` | Admin. Lists signed-in devices and their routing IDs. |
| POST | `/api/v1/admin/device` | Admin. "Ask a phone": takes `recipient`, `property` (`location`, `battery`, `network`, `sound`, `screen`, `storage`, `phone`, `debug` or `everything`) and optionally `deviceId`, one of the recipient's Android devices from `/admin/notify/devices` (all of their phones when left out). With the matching consent (`settings.locationSharing` for `location`, `settings.deviceSharing` for the rest) the phones get a silent `sync` push (reason `device_requests`), otherwise the person gets a notification. |
| GET | `/api/v1/admin/device` | Admin. `properties` (the picker's choices: `id`, `label`, `icon`) and `requests`: the caller's unexpired requests with `label`, `icon`, `status`, the targeted `deviceId` and `deviceName` if any, and once answered `device` (the phone that answered), `facts`, `answeredAt`, and for a location `latitude`, `longitude` and `accuracy` in meters. |
| GET | `/api/v1/device/requests` | Recipient. The caller's pending, unexpired requests meant for this device (for all of their phones, or for this one): `id`, `requester`, `property`, `expiresAt`. |
| POST | `/api/v1/device/requests/{id}` | Recipient, from the targeted device. Takes `decision` as `decline` or `share`. Sharing takes `facts` (up to 60 of `{label, value, icon?}`, an `mdi:` icon) and/or `location` (`{latitude, longitude, accuracy}`), and an optional `device` name; at least one fact or a location. |
| GET, POST | `/api/v1/location/requests`, `/api/v1/location/requests/{id}` | Older Alles for Android: the pending location requests (`id`, `requester`, `expiresAt`) and the answer (`decision`, then `latitude`, `longitude`, `accuracy`). |

| GET, POST | `/api/v1/admin/announcements` | Admin. Lists announcements (with `recipient`, `deviceId`, `deviceName`, `dismissedBy`) or creates one: `level` (`info`, `warning`, `critical`), `message` (1-2000), optional `title` (up to 120), `recipient` (a username; everyone when left out), `deviceId` (one of the recipient's devices) and `notify` (also send a notification, default false). |
| DELETE | `/api/v1/admin/announcements/{id}` | Admin. Clears an announcement for everyone. |
| POST | `/api/v1/announcements/{id}/dismiss` | Hides an announcement for the caller. The snapshot's `announcements` lists the active ones for the caller's device, most urgent first. |

Send rich notifications with `POST /api/v1/notify` (service token) or
`POST /api/v1/admin/notify` (admin session). The matching `/notify/devices`
endpoints list device IDs. See [Push](push.md#notifications-from-automations)
for selectors, properties, and action commands.

`GET /api/v1/notifications?after=<id>` returns pending notifications for the current signed-in device
in batches of up to 100, ordered by id. Each entry contains
an `id` and a `payload` with the same shape as a push notification. Pass the
last processed id as the next cursor. Entries expire after six hours by default.

## Chat attachments

Send uploads as `multipart/form-data`. The first part is a text field named
`message` containing `{id, conversationId, content}` as JSON. Follow it with
one `attachments` file part per file. Use an empty `content` string for an
attachment-only message. The [chat upload limits](web.md#chat-uploads) apply.

The endpoint still accepts JSON from older clients. Its optional
`attachments` items are `{"name":"notes.txt","data":"…"}`, where `data` is
standard padded base64. History responses show filenames in the message text.

Chat history lists original files in `attachments`. Request an original with
`GET /api/v1/chat/conversations/{id}/messages/{messageId}/attachments/{index}`
using the zero-based index. Add `?thumbnail=true` for a small image preview.
Both requests require access to the conversation.
