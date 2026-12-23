# Sync

The app never waits for the network to draw a screen.

## Snapshot

`GET /api/v1/snapshot` returns everything the four screens show. The app
stores the raw JSON and its ETag in Room and renders from that copy. A refresh
sends `If-None-Match`; an unchanged snapshot costs a 304. The server builds it
from in-memory caches: Home Assistant entity states (kept live over the
WebSocket API), Todoist tasks (refreshed every two minutes and after every
change) and the briefing.

## Outbox

Every tap that changes something (run a shortcut, complete or add a task) is a
row in the `pending_actions` table first:

1. The screens apply it at once (a completed task shows as done, a queued
   shortcut is marked "Queued").
2. `SyncWorker` uploads rows in order with WorkManager once there is a network,
   with exponential backoff.
3. Each row has a client-generated UUID. The server stores the outcome under
   that id, so an upload retried after a lost response returns the stored
   result instead of running the action again.
4. A row is dropped when the server reports `done`. Actions queued more than
   six hours ago expire rather than run late.
5. After a permanent failure or `expired`, the Android app keeps the row until
   the person taps Retry (a new row with a new UUID) or Discard. The sync pill
   shows how many there are, and a notification reports a failure while the app
   is closed. The web app only syncs while its page is open and reports the
   failure there.

A task added while offline shows under "Waiting to send" until it is sent.

Upstream outages (Home Assistant or Todoist unreachable, or 502/503 from a proxy
in front of it) answer 502, are not stored, and the row stays queued.

It is different when the server sent the call but the answer was lost: a timeout,
a broken connection, a 500 or 504, or a 400 from Home Assistant, which a script
that ran halfway can also cause. The call may have run, so:

- Home Assistant calls that are harmless to repeat (the same list as in the apps)
  stay queued and run again.
- Any other Home Assistant call, and a Todoist quick add, is stored as `failed`
  with "… didn't confirm it. Check before you try again.". A retry with the same
  UUID gets that outcome. Todoist has no way to recognise a repeated quick add.
- Other task changes are Todoist Sync commands that carry the row's UUID. Todoist
  runs a UUID only once, so they stay queued and are sent again.

The server stores the unconfirmed outcome before it makes the call and replaces it
with the answer, so a restart in between does not run the action again either. A
second upload that arrives while the first is still running waits for its outcome.

A `task_add` action can include `groceries: true` in its parameters. The
server selects the configured Groceries project and also uses it for any
task added by a grocery-only user. Grocery additions can also include a
`sectionId` belonging to the configured grocery project. Omit it to add
an unsectioned item. `grocery_place` moves a top-level item in that project.
Its parameters are `taskId`, destination `sectionId` (null for No section),
and `beforeTaskId` (null to append). A placement with a stale destination
or anchor fails so the user can refresh and try again.

A `tile_control` action takes `shortcutId`, `entityId`, `control` and an
optional integer `value`. The server requires Home write access and checks that
the tile still targets the same entity and that the entity supports the
requested control and value. Brightness and position use percentages, color
temperature uses kelvin, and color uses a packed RGB integer. Cover movement
buttons omit `value`.

Home Assistant actions (`run_shortcut` for Home Assistant tiles,
`tile_control`, `entity_control`, `home_toggle`) go to Home Assistant directly
first: the apps keep its address and the user's token from `/ha/direct` and
call its REST API (`POST /api/services/<domain>/<service>`) with the same
service calls the server would make. Only when Home Assistant did not run it
(unreachable, refused, or no token) does the action go to `/actions`, so tiles
keep working while alles is down.

The apps judge the answer as the server does (above): after a timeout, a 400, 500
or 504 the call may have run; after any other refusal, 502 or 503 it did not.
Home Assistant does not know the row's UUID, so a call whose answer was lost may
have run. The app sends it again only if repeating it changes nothing (lock,
open, a brightness). A toggle, script or button is reported as unconfirmed
instead. The row remembers where it may already have run (`route`): after a lost
answer from alles only alles is asked again. Actions older than six hours never
take the direct path; alles expires them.

The web app needs the alles origin in Home Assistant's allowed CORS origins
(Settings > System > Network > HTTP Server); without it, the browser
blocks the call and the server takes the action as before.

An `entity_control` action takes `entityId`, `control` and an optional
`value`, from an entity found with the Home Assistant search. `control` is
`toggle`, a command (`run` for scenes, scripts, automations and buttons;
`lock` and `unlock`; `play_pause`; `start` and `return` for vacuums; `open`,
`stop` and `close` for covers) or a slider as for `tile_control`. The server
requires Home write access and an actionable domain, the same entities a user
may already put on a toggle tile.

## When the app refreshes

- On start and whenever it comes to the foreground.
- On every live event while it is open (see [push.md](push.md)). State changes
  of Home entities (`home_state`) refresh at most every five seconds.
- Chat: when the app comes to the foreground or its event stream reconnects.
- On a background push of type `sync`.
- Every 30 minutes through WorkManager, in case a push was missed.
