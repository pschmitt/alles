# Web and admin

Open the configured HTTPS `public_url` to sign in. The browser uses the same
OIDC client and account allow list as Android. It shows your briefing, Home
Assistant shortcuts, Todoist tasks, and Hermes conversations. The browser
keeps the last dashboard and chat history locally and replays queued shortcuts
and task actions when connected. Signing out clears those caches. Home,
Tasks, Chat, individual conversations, and Admin have bookmarkable URLs.

On wide screens the sections sit in a side rail; on phones they move to a
floating bar at the bottom. The pill next to your initials shows whether the
dashboard is live, offline, or still sending queued actions. In Chat, Enter
sends and Shift+Enter starts a new line on a keyboard.

Open the menu behind your initials and choose **Turn on notifications** to
subscribe through your browser's Web Push
service. The server operator must allow that service's endpoint hostname in
`push.allowed_hosts`. Firefox and Safari can deliver through their own push
services. Android can use an ntfy UnifiedPush distributor without Google Play.

Set `admin = true` in the intended account's table in the server-owned users
file to grant admin access. Admin access defaults to off and is checked on
every admin API request. The Admin tab can send notifications and request a
location from an Alles user. Android links to the same tab.

Location requests are answered by Alles for Android after the recipient
enables automatic sharing on their device. A request expires after 15 minutes.
Shared results display a map with the reported position and its accuracy radius
until the request expires. Drag to pan, pinch or scroll to zoom, and use **Center
on location** to return to the point. The browser fetches tiles for the
surrounding area from OpenStreetMap. Alles draws the reported point locally.
Location coordinates stay out of push payloads and live events.
