# Web and admin

Open the configured HTTPS `public_url` to sign in. The browser uses the same
OIDC client and account allow list as Android. It shows your briefing, Home
Assistant shortcuts, Todoist tasks, and Hermes conversations. The browser
keeps the last dashboard and chat history locally and replays queued shortcuts
and task actions when connected. Signing out clears those caches. Home, Tasks,
Chat, individual conversations, and Admin have bookmarkable URLs.

On wide screens the sections sit in a side rail; **Collapse** at its foot (or
the `[` key) shrinks it to icons, and the browser remembers the choice. On
phones the sections move to a floating bar at the bottom. The pill next to
your avatar shows whether the dashboard is live, offline, or still sending
queued actions. In Chat, Enter sends and Shift+Enter starts a new line on a
keyboard.

Your avatar is your Gravatar when the email you sign in with has one, and your
initials otherwise; the server sends the browser only a SHA-256 hash of the
address. Open the menu behind your avatar and choose **Turn on notifications**
to subscribe through your browser's Web Push service. The server operator must
allow that service's endpoint hostname in `push.allowed_hosts`. Firefox and
Safari can deliver through their own push services. Android can use an ntfy
UnifiedPush distributor without Google Play.

Set `admin = true` in the intended account's table in the server-owned users
file to grant admin access. Admin access defaults to off and is checked on
every admin API request. The Admin tab can send notifications and request a
location from an Alles user. It remembers the last recipient you picked.
Android links to the same tab.

Location requests are answered by Alles for Android after the recipient
enables automatic sharing on their device. A request expires after 15 minutes.
Shared results display a map with the reported position and its accuracy
radius until the request expires. Drag to pan, pinch or scroll to zoom, and
use **Center on location** to return to the point. The browser fetches tiles
for the surrounding area from OpenStreetMap. Alles draws the reported point
locally. Location coordinates stay out of push payloads and live events.
