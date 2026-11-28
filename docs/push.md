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

Omit `users` to reach everyone; pass `"users": ["bob"]` to pick.

## Direct delivery on Android

In **Settings**, under Notifications, select **Always-on delivery** to connect
directly to the Alles server. This mode needs only Alles and notification
permission. Android shows a persistent status notification with a **Turn off**
action. If Android suspends the connection, Alles retries and fetches missed
alerts, retained by the server for up to six hours. Opening Alles again starts
the service if it was stopped by Android. To return to a distributor, select
**UnifiedPush**.
