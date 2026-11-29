# Web and admin

Open the configured HTTPS `public_url` to sign in. The browser uses the same
OIDC client and account allow list as Android. It shows your briefing, Home
Assistant shortcuts, Todoist tasks, and Hermes conversations. The browser
keeps the last dashboard and chat history locally and replays queued shortcuts
and task actions when connected. Signing out clears those caches and the
stored session. Home, Tasks, Chat, TV, individual conversations, and Admin
have bookmarkable URLs. The TV tab is described in [tv.md](tv.md); in
Settings, **Tabs** hides the tabs you don't use.

## Chat uploads

In **Chat** on web or Android, choose **Attach files** next to the message
field. On a connector with original-file uploads enabled, select up to four
files totaling 100 MiB per message. You can send files on their own or add a
message about them. Drafts show image thumbnails and icons for other file
types. On web, the composer shows upload progress and stays editable. Choose
**Remove** next to a file to take it out of the draft. Sent messages show
the same previews. Select an attachment to open the original. Hermes replies
render Markdown, including code blocks.

Hermes gets the original files by path. What it can open depends on its
available tools. The NixOS deployment expires originals after seven days of inactivity.
Deleting the conversation removes its originals. History shows filenames.

## Home dashboard

Home brings together your briefing, tasks overview, Quick actions, Around
the house, bookmarks, and Home Assistant tiles. Existing `/home` links open the same dashboard.

Choose **Edit**, then **Edit dashboard** to edit the layout on Home.
Add a section and give it a title, or rename or hide an existing one. Drag
the handles to rearrange sections or move cards inside or between sections.
The arrows and **Move to section** controls provide the same options with
a keyboard or touch.

Any section can contain bookmarks, Home Assistant tiles, and the Weather,
Tasks, or People at home cards. Use **Add card** to place an available card,
**Unplace** to take it off the dashboard, or the checkbox to hide it and
keep its place. You can keep People at home while hiding Around the house.
Removing a custom section makes its cards available for other sections.

**Save layout** syncs the layout between web and Android. New bookmarks and
Home Assistant tiles start in their original sections. If you hide a section,
its cards stay there until you move them or show the section again.

In edit mode, choose **Edit tiles** to add, change, reorder, or remove Home
Assistant tiles. A tile can toggle an entity, run a script, or activate a
scene. Admins can also add tiles that call any service.

### Home Assistant tile controls

Press and hold a light or cover tile to open its controls. On the web, you can
also right-click the tile or focus it and press Shift+F10. A short press runs
the tile's configured action.

The dialog shows the controls the entity supports. Lights can offer brightness,
color, or color temperature. Covers can offer Open, Stop, Close, or a position
slider. These controls require write access to Home.

## Bookmarks

On **Home**, choose **Edit**, then **Add bookmark** to save a named website
shortcut. A website link can also open its associated app when the device supports it. On Android,
**Choose app** adds a shortcut to an installed app by name. App-only shortcuts
appear on Android, and tapping one requires that app to be installed.

Open a bookmark’s menu to edit it, move it earlier or later, or remove it.
Bookmarks and their order sync through your Alles profile. You can open saved
shortcuts while offline and make changes when connected.

## Browser app

Alles is an installable web app: choose **Install Alles** in Settings (or your
browser's Install or Add to Home Screen item) to get its own window, icon and
shortcuts to Home, Tasks and Chat. It stays signed in until you sign out and
works offline: the app shell, fonts, icons and avatars are cached, the last
dashboard, tasks and chats are kept on the device, and taps on tiles and tasks
are queued until the connection returns. Pages that need the server, such as
Admin and phone settings, say so while offline. A server that is restarting
or down counts as offline too: you get the saved copy instead of a proxy
error, the sync indicator says **Reconnecting**, and the app catches up by itself once
the server answers again. Before anything is cached (a first visit), nginx
shows a page that reloads by itself. When a new version is out, Alles offers
to reload into it.

On wide screens the sections sit in a side rail; **Collapse** at its foot (or
the `[` key) shrinks it to icons, and the browser remembers the choice. On
phones the sections move to a floating bar at the bottom. The sync indicator
is in the sidebar on wide screens and the top bar on phones. It shows
**Up to date** with a green dot after a successful sync with no pending changes.
In Chat, Enter sends and Shift+Enter starts a new line on a keyboard.

Press Ctrl+K (⌘K on a Mac), the search button, or swipe up on the bar at the
bottom of a phone for the command palette: one search over pages, actions,
Home Assistant tiles, tasks, chats and people, each marked with its own icon and colour.
Typing also offers to add the text to Todoist or ask Hermes about it. Arrow
keys move, Enter opens, Shift+Enter completes a task (or, for admins, asks a
person for their location), Tab switches between kinds, and a pull down closes
it on a phone.

Right-click, or long-press on a touch screen, for actions on a thing: run,
edit, pin, move or remove a Home tile; complete a task, change its priority or
due date; archive or delete a chat (archived chats are under **Archived** in
the chat list); manage a person or ask for their location (admins).

Tap a task to open it like in Todoist: edit its title, due date (in words,
such as "tomorrow 9am"), priority and description, tick off subtasks, read and
add comments, or open it in Todoist. Each task has its own address
(`/tasks/<id>`). Editing and comments need a connection; offline, the sheet
shows the saved copy.

**Settings** (in the menu behind your avatar) holds this browser's notifications and the
compact sidebar, plus the settings your phones apply, such as notification
delivery and location sharing. Changes are stored on the server and reach your
other devices right away.

Your avatar is the photo you set under **Settings** (or an admin set for you);
without one it is your Gravatar, then your Home Assistant person picture, then
your initials. The server fetches Gravatar and Home Assistant pictures itself,
so the browser never contacts either. Open the menu behind your avatar and
choose **Turn on notifications** to subscribe through your browser's Web Push
service. The server operator must allow that service's endpoint hostname in
`push.allowed_hosts`. Firefox and Safari can deliver through their own push
services. Android can use an ntfy UnifiedPush distributor without Google Play.

Set `admin = true` in the intended account's table in the server-owned users
file to grant admin access. Admin access defaults to off and is checked on
every admin API request. The Admin tab can send notifications and request a
location from an Alles user. It remembers the last recipient you picked.
**Manage apps** opens a person's Home Assistant tiles and phone settings in the same
editors you use for your own, and **Access**, where you set each of their
tabs to Off, Read only or Read & write; Alles for Android has the same Admin
tab.

Location requests are answered by Alles for Android after the recipient
enables automatic sharing on their device. A request expires after 15 minutes.
Shared results display a map with the reported position and its accuracy
radius until the request expires. Drag to pan, pinch or scroll to zoom, and
use **Center on location** to return to the point. The browser fetches tiles
for the surrounding area from OpenStreetMap. Alles draws the reported point
locally. Location coordinates stay out of push payloads and live events.

## Impersonation

In **Admin**, choose **Impersonate a user**, select a non-admin user, and confirm. Web and Android show an **Impersonating**
banner across the app. Changes you make apply to the account shown in the
banner. Use **Stop impersonating** to return to your own account. A session
expires after one hour. Android also ends the session if the app process
stops. The session does not register your device for the other user's push
notifications.
