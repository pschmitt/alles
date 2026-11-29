# Push

## Live events

While the app is in the foreground it holds `GET /api/v1/events` open, a
server-sent event stream:

| Event | Meaning |
| --- | --- |
| `snapshot_changed` | Tasks, briefing or an action result changed: refresh |
| `home_state` | A watched Home Assistant entity changed state |
| `chat_message` | A chat message was stored (from this or another device) |
| `notification` | An automation sent a notification |

## Background pushes

When none of a user's devices holds the event stream, the server sends Web
Push messages (RFC 8030), encrypted to the device's keys (RFC 8291) and signed
with the server's VAPID key (RFC 8292, created on first use and kept in the
database). The app registers through
[UnifiedPush](https://unifiedpush.org/), so any distributor works: ntfy,
Sunup, or the FCM distributor. The connector library decrypts the message on
the phone.

Payloads are JSON: `{"type": "sync", "reason": "tasks"}` refreshes silently,
`{"type": "notification", "title", "body", "tag", "url"}` shows a
notification that opens `url` (for example `alles://chat/<id>`).

The server only posts to endpoint hosts listed in `push.allowed_hosts`
(`ntfy.sh` and `fcm.googleapis.com` by default). Add the host of a self-hosted
ntfy there.

## Notifications from automations

Set `push.service_token_file`, then call `POST /api/v1/notify` with that
token. A Home Assistant `rest_command`:

```yaml
rest_command:
  alles_notify:
    url: https://alles.example.org/api/v1/notify
    method: POST
    headers:
      Authorization: !secret alles_service_token
    content_type: application/json
    payload: '{"title": "{{ title }}", "body": "{{ body }}"}'
```

Omit `users` to reach everyone or pass `"users": ["bob"]` to select users.
A notification needs a `title` and a `body` (which can be empty). An optional
`url` opens when the notification itself is tapped, and a `tag` replaces an
earlier notification with the same tag where the platform supports it.
Use an HTTPS URL or an `alles://` link.

### Target devices

- `deviceTypes` accepts `["android"]`, `["web"]`, or both.
- `deviceIds` accepts the opaque IDs returned by `GET /api/v1/notify/devices`
  with the same service token. Each entry has `id`, `username`, `name`,
  `type`, `lastSeenAt` (Unix milliseconds), and a `browser` family when known.
  IDs identify signed-in Alles
  sessions and change when the device signs out and signs back in.
- Selectors intersect. The server rejects unknown device IDs, IDs outside the
  other selectors, empty selector arrays, and requests that match no devices.
  Omitting both selectors
  keeps the default delivery to all devices of the selected users.

Admins can use `GET /api/v1/admin/notify/devices` and
`POST /api/v1/admin/notify` with their session token. In Admin on web and
Android, choose a **Recipient** and **Send to** in the notification form.
The location request form has its own **Recipient** picker.
**Notification options** contains the tap destination and URL buttons.
The picker shows browser logos for recognized web sessions and a last-seen
time and short ID for each device. Existing web sessions acquire a browser
family when they next use the API.
The Admin endpoint requires a user selection or at least one device ID.

### Link to Alles

Next to **Open URL on tap** or a **Button URL**, choose **Choose Alles page**.
Search pages, tasks, chats, or TV titles, then select a result to insert its
`alles://` link. External HTTPS URLs still work in those fields. A link opens
with the recipient’s own account and permissions.

### Delivery and display options

All fields in `options` are optional.

| Field | Behavior |
| --- | --- |
| `ttlSeconds` | How long the server and push relay can deliver the message. Defaults to six hours. |
| `timeoutSeconds` | How long the alert stays visible after display on Android and in Alles. A browser OS notification can remain visible, but its actions expire and Alles clears it on the next push. |
| `channel` | Android channel ID, using lowercase letters, digits, and hyphens. Alles creates the channel on first use. The user controls its sound and importance in Android Settings. |
| `priority` | `low`, `normal`, or `high`. Sets push urgency and the initial importance of a new Android channel. |
| `silent` | Requests no sound or vibration. |
| `sticky` | Keeps the in-app alert visible until dismissal unless a display timeout is set. Sets Android ongoing and browser require-interaction behavior where supported. |
| `renotify` | Requests another alert when replacing a notification. Requires a `tag`. |

Timeout and TTL accept 1 to 86,400 seconds. Browsers and operating systems can
limit how many action buttons they display.

```json
{
  "users": ["bob"],
  "deviceTypes": ["android"],
  "title": "Laundry finished",
  "body": "The washing machine is ready to unload.",
  "tag": "laundry",
  "options": {"channel": "laundry", "timeoutSeconds": 600, "ttlSeconds": 1800},
  "actions": [
    {"id": "open", "title": "Open dashboard", "command": "open_url",
     "args": {"url": "https://home.example.org/"}}
  ]
}
```

## Notification buttons

A notification can carry up to three buttons in `actions`, each with an `id`,
a `title` (up to 40 characters), a `command` and its `args`. The server
rejects unknown commands and missing arguments, and the apps only run these:

| Command | Arguments | Android | Web |
| --- | --- | --- | --- |
| `update_app` | none | Installs the latest signed release through Shizuku in the background; without Shizuku it opens the update dialog | Reloads onto the newest version |
| `open_url` | `url`: `https://…` or `alles://…` | Opens the page or app screen | Opens the page or app screen |
| `run_shortcut` | `shortcutId` | Runs the Home tile (queued when offline) | Opens Alles and runs it |
| `complete_task` | `taskId` | Completes the task (queued when offline) | Opens Alles and completes it |

```json
{"users": ["bob"], "title": "Update Alles", "body": "A new version is ready.",
 "actions": [{"id": "update", "title": "Update now", "command": "update_app"}]}
```

While the app is open, the same buttons appear on the in-app message.
Automations can send the `update_app` command through the API.

## Direct delivery on Android

In **Settings**, under Notifications, select **Always-on delivery** to connect
directly to the Alles server. This mode needs only Alles and notification
permission. Android shows a persistent status notification with a **Turn off**
action. If Android suspends the connection, Alles retries and fetches missed
alerts, retained by the server for up to six hours. Opening Alles again starts
the service if it was stopped by Android. To return to a distributor, select
**UnifiedPush**.
