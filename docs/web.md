# Web and admin

Open the configured HTTPS `public_url` to sign in. The browser uses the same
OIDC client and account allow list as Android. It shows your briefing, Home
Assistant shortcuts, Todoist tasks, and Hermes conversations. The browser
keeps the last dashboard and chat history locally and replays queued shortcuts
and task actions when connected. Signing out clears those caches.

Use **Enable notifications** to subscribe through your browser's Web Push
service. The server operator must allow that service's endpoint hostname in
`push.allowed_hosts`. Firefox and Safari can deliver through their own push
services. Android can use an ntfy UnifiedPush distributor without Google Play.

Set `admin = true` in the intended account's table in the server-owned users
file to grant admin access. Admin access defaults to off and is checked on
every admin API request. The Admin tab can send notifications and request a
location from an Alles user. Android links to the same tab.

Location requests are answered by Alles for Android after the recipient
enables automatic sharing on their device. A request expires after 15 minutes.
The requesting administrator can see the result until expiration. Location
coordinates are kept out of push payloads and live events.
