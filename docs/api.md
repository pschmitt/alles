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
| `GET` | `/api/v1/me` | User and which connectors are set up |
| `GET` | `/api/v1/snapshot` | Briefing, shortcuts, tasks, health; honours `If-None-Match` |
| `POST` | `/api/v1/actions` | One outbox entry, see [sync.md](sync.md) |
| `GET` | `/api/v1/events` | Server-sent events, see [push.md](push.md) |
| `GET` | `/api/v1/chat/conversations` | Recent conversations |
| `GET` | `/api/v1/chat/conversations/{id}/messages` | A conversation's messages |
| `DELETE` | `/api/v1/chat/conversations/{id}` | Delete a conversation |
| `POST` | `/api/v1/chat/messages` | `{id, conversationId, content}`; replies as SSE `delta` events, then `done` |
| `GET` | `/api/v1/push/vapid` | The VAPID public key |
| `POST` | `/api/v1/push/subscriptions` | `{endpoint, p256dh, auth}` for this device |
| `DELETE` | `/api/v1/push/subscriptions` | Drop this device's subscription |
| `POST` | `/api/v1/notify` | Service token: `{users?, title, body, tag?, url?}` |
| `GET` | `/healthz` | `ok` |
