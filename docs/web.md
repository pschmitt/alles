# Web and admin

Open the configured HTTPS `public_url` to sign in. The browser uses the same
OIDC client and account allow list as Android. It shows your briefing, Home
Assistant shortcuts, Todoist tasks, and Hermes conversations. The browser
keeps the last dashboard and chat history locally and replays queued shortcuts
and task actions when connected. Signing out clears those caches and the
stored session. Home, Tasks, Chat, TV, individual conversations, and Admin
have bookmarkable URLs. The TV tab is described in [tv.md](tv.md); in
Settings, **Tabs** hides the tabs you don't use.

## Appearance

In **Settings**, **Appearance** offers seven accent colors: lime (the
default), mint, sky, lilac, pink, coral and sun. Every one keeps dark text
readable on top of it. The choice is stored in your profile, so the Android
app uses it too. On Android 12 and later, **Use device colors** makes that
phone follow its Material You colors instead; that switch is per phone.

## Chat

A conversation has one slim header: the title, and a menu with **Archive**
and **Delete**. On a phone the app's own bar and tab pill step aside while a
conversation is open on the web; **Back** returns to the list. Hermes replies
in a bubble on the left, your messages sit in a bubble on the right. Code
blocks in a reply show their language and a **Copy** button, on web and
Android.
The pencil next to **Chats** starts a new conversation.

The message field is one line tall and grows as you type. As in Signal, an
empty field has a camera inside it (take a photo, or pick one on a computer)
and a round **+** beside it for a photo, the camera or a file. Once there is
text or an attachment, **+** moves into the field and the round button
becomes **Send**. On a
computer, Enter sends and Shift+Enter starts a new line; on a phone, Enter
starts a new line.

## Chat uploads

In **Chat** on web or Android, choose **+** inside the message field. On a connector with original-file uploads enabled, select up to four
files totaling 100 MiB per message. You can send files on their own or add a
message about them. Drafts and sent messages show a thumbnail or file icon.
Select an attachment to open its preview and download the original. Choose
**Remove** to take a file out of a draft. A message appears in the thread as
soon as you send it, with its upload progress in the bubble. Hermes replies
render Markdown, including code blocks.

Hermes gets the original files by path. What it can open depends on its
available tools. The NixOS deployment expires originals after seven days of inactivity.
Deleting the conversation removes its originals. History shows filenames.

## Home dashboard

Home brings together your briefing, tasks overview, Quick actions, Around
the house, bookmarks, and Home Assistant tiles. Existing `/home` links open the same dashboard.

Tap the weather tile (or **Forecast** in its menu) for the forecast: how
it feels, humidity, wind and pressure, the next hours and the coming days
(from Home Assistant's `weather.get_forecasts`).

Choose **Edit** to arrange Home where it is. Each change saves on its own;
choose **Done** when you are finished.

- **Move**: drag a tile, inside its section or into another one. With a mouse,
  just drag it; on a touch screen, hold it for a moment until it lifts. Drag a
  section by the handle next to its name.
- **Rename**: tap a section's name and type. An empty name keeps the default.
- **Everything is a tile**: Next up too, so each can be
  moved, resized, removed and added back with **Add tile**. Tapping Next up
  opens the task's details, as in Tasks; its check completes the task. With
  nothing due it says **All caught up** and opens Tasks.
- **Size**: the resize badge in a tile's corner opens a 4×4 grid: tap a cell
  to make the tile that many units wide and high (a phone row is four units
  across, a small tile one row high), from a 1×1 icon to 4×4; 2×1 is small,
  2×2 large, and 1×3 or 2×3 tall. The tile editor's **Size on Home** does the
  same outside edit mode. One unit across shows just the icon, one row the
  compact layout. Tiles fill gaps in order, so small ones stack beside tall
  ones. The grid button
  next to a section's name makes all its tiles large or small. Quick actions
  and Around the house start with small tiles.
- **Hide**: the eye button hides a section and keeps its place. Hidden
  sections and tiles stay visible, dimmed, while editing.
- **Remove**: the minus badge takes a tile off Home; it stays available under
  **Add tile**. The trash button deletes a section; its tiles stay available.
- **Change**: tap a bookmark or Home Assistant tile to edit or delete it.
- **Add**: **Add tile** at the end of a section places an available card
  (bookmarks, Home Assistant tiles, people, highlights such as the power
  draw, and the Weather, Tasks, Overdue tasks, Groceries, People at home, or
  Search Home Assistant tiles) or creates a new bookmark, Home Assistant tile
  or sensor tile there. New ones come first, in the same rows as the rest.
- **Customize**: tap any tile without an editor of its own (the weather, Tasks,
  people, sensors, the search tile, ...) in edit mode to give it your own
  label, icon (the app's or any of Home Assistant's) and color, and its size;
  **Reset** brings back its defaults. Home Assistant tiles use the entity's
  own icon from Home Assistant unless you pick another one.
- **Ask first**: a switch in a Home Assistant tile's editor makes it ask
  ("Turn off Living room?") before it runs, wherever you start it: a tap, the
  palette, Android's launcher shortcuts and Quick Settings tile. Its hold menu
  and sheet don't ask: holding it was deliberate already. Next up (its check), Resume watching and bookmark tiles
  have the same switch in **Customize**.
- **Search Home Assistant**: the tile opens a search over the lights,
  switches, scenes, scripts, locks, covers and other things you can control.
  Pick one for its controls, as on a Home Assistant tile (on/off, sliders,
  colors, commands), and what happened to it today: the last 24 hours as a
  band of states, then a timeline of changes with each state as a colored pill
  (on, off, unavailable).
- **Groups**: **Add tile** → **New group** makes a folder of tiles, as on an
  Android home screen. The group tile shows its first four tiles' icons; tap
  it and its tiles open in a panel, where each works as on Home (tap to run,
  hold for its menu). Tap a group in edit mode, or the pencil in its panel
  (which opens only the group's editor, without putting Home in edit mode),
  to rename it, set its **Tile size** (Large, 2×2, or Small, as a section's;
  switching resets every tile to it), **Customize** a tile in it (its size there
  too, any width and height as on Home, such as 3×2), **Add tile** to it (a new bookmark, page, Home Assistant or
  sensor tile made right there, tiles not on Home yet, or ones already on
  Home, which move in; the search field filters them by name), reorder or take tiles out (they go back onto Home after the
  group), **Customize** its color and size, or **Ungroup** it. Removing a
  group with its minus badge also puts its tiles back on Home.
- **Sensor tiles** show one reading (temperature, power, a door, ...). Tap one
  for its graph over 24 hours or 7 days (a band of states for on/off sensors)
  and its recent activity. **Add
  section** adds a section at the end, or brings back Briefing or Next up
  after you deleted them.

With a keyboard, focus a tile and use the arrow keys: left and right move it
inside its section, up and down move it to the previous or next section.
Focus a section's handle and use up and down to move the section.

Every change is a step you can undo, many steps back: the undo and redo
buttons next to **Done**, or Ctrl/⌘+Z and Ctrl/⌘+Shift+Z (Ctrl+Y). This
includes deleting a bookmark or Home Assistant tile, which undo brings back.
The history lasts until you choose **Done**.

The layout syncs between web and Android. A Home Assistant tile can toggle an
entity, run a script, or activate a scene. Admins can also add tiles that call
any service.

### Home Assistant tile controls

Every Home tile has the same menu when you press and hold it (or right-click
it): what the tile does first (its action, **Toggle**, **Run** or **Activate**,
and **Controls** for a Home Assistant tile, **History** for a sensor, **Search**, **Forecast**, **Open Tasks**,
**Play**, **Open**...), then **Edit**, which opens its editor in edit mode,
and **Reorder**, which just switches to edit mode to drag tiles around.
Holding never runs a tile: a short press does. **Controls** opens a Home
Assistant tile's sheet (also Shift+F10 on a focused tile elsewhere). The sheet says what the tile does (for example
"Runs script.bedtime") and has a **Run** or **Activate** button for scripts
and scenes.

It also shows the tile's state and the controls the entity supports. A toggle
tile has an on/off switch in its header. Lights can offer a brightness slider,
color presets (and any other color), or a color temperature slider. A cover shows a
window whose blind follows its position: drag the blind (or tap where it should
stop, or use the arrow keys) and the position is sent when you let go. Open,
Stop and Close sit beside it and Closed / 25% / 50% / 75% / Open presets below.
On Home a cover tile shows how far it is open ("40%", "Open", "Closing…") and
**Up**, **Stop** and **Down** buttons along its bottom (small ones on the right of
a compact tile); tapping the rest of the tile opens this sheet. Drag anywhere on a slider; the value is sent when you let
go. **Edit tile** opens the tile's
settings. These controls require write access to Home.

## Undo in Tasks

Completing a task and moving a grocery item can be undone. The toast that
confirms it has an **Undo** button, and the undo button in the Tasks header
(or Ctrl/⌘+Z on the Tasks page) takes back one step at a time, newest first,
as far back as you like. A completion that has not synced yet is simply
dropped; one that has is reopened in Todoist.

## Bookmarks

On **Home**, choose **Edit**, then **Add tile** in a section and **New
bookmark** to save a named website
shortcut. A website link can also open its associated app when the device supports it. On Android,
**New app** (or **Choose app** in a bookmark) adds a shortcut to an installed
app: search by name or package, each with its own icon, and the tile shows the
app's icon too. App-only shortcuts appear on Android, and tapping one requires
that app to be installed. **New Home Assistant tile** carries the Home
Assistant logo. **Several Home Assistant tiles** lists every light, switch,
script and scene with a search field: tap the ones you want and **Add** makes a
tile of each, with its name and Home Assistant's icon (entities that already
have a tile are greyed out).

The **Resume watching** tile (Add tile) shows what Jellyfin would resume, the
latest started movie or episode with its still and progress; tap it to play
on.

**New page** adds a tile that opens a page or dialog of Alles itself (an
`alles://` link: Tasks, a task, a chat, a TV item, Admin, Settings), chosen with
**Choose Alles page** like a notification link.

Every tile can have its own label, icon and color: tap it while editing Home
(for a bookmark, **Icon and color** in its editor; Home Assistant tiles set them
in their own editor). Next up takes a color and an icon before its label.

While editing Home, tap a bookmark to change or delete it and drag it to move
it. Bookmarks and their places sync through your Alles profile. You can open saved
shortcuts while offline. **Edit** works offline too: moving, resizing, hiding
and styling tiles and editing sections save on this device (**Saved on this
device**) and reach the server once it is back; the latest edit wins. New or
changed bookmarks and Home Assistant tiles need a connection.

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

On a phone, slide left or right along the bar at the bottom to switch tabs
quickly: every half tab of sliding moves to the next tab at once, and a short
flick switches one tab. Long-press a tab (in the sidebar or the bottom bar) and
drag it to reorder the tabs; the order is saved to your profile, so the Android
app follows. Tap TV three times to show a hidden Stash tab until you tap Stash
three times or reload.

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

On a wide screen, the arrows next to **Chats** fold the chat list away for a
wider conversation; the arrows at the top of the conversation bring it back.
The browser remembers the choice.

**Edit** on Tasks works like Home's: drag a section by its handle to move it,
use its eye to hide it, and its arrow to have it start collapsed (only its
heading shows until you tap it; tapping any heading opens or closes its section
until you reload). TV, Admin and Home's tile sections work the same way; Admin's
tools start collapsed, so the page is a list. Inside Groceries, each store section (such as one
per shop) has an eye too, which hides it along with its items. Changes save as
you go and sync to every device; **Done** leaves.

Tap a task to open it like in Todoist: edit its title, due date (in words,
such as "tomorrow 9am"), priority and description, tick off subtasks, read and
add comments, or open it in Todoist. Comments show their Markdown, and images
on them show as thumbnails; tap one to view it. Each task has its own address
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
services. The Android app receives pushes through Google Play services.

Set `admin = true` in the intended account's table in the server-owned users
file to grant admin access. Admin access defaults to off and is checked on
every admin API request. The Admin tab starts with **Services**: one status
line ("All good", "2 services are down"); tap it for each service (Home
Assistant, Todoist, Hermes, Jellyfin, Seerr, Sonarr, Radarr, Transmission,
Stash) with its logo colored by state, the latency or why it fails, and
**Check again** (or pull down on Android). **Edit** reorders and hides the
Admin panels, as on Tasks and TV. Home Assistant tiles and sensors take their
states live from Home Assistant's websocket while the app is open, so they stay
right even while alles is down. It can also send notifications and request a
location or other phone status from an Alles user (**Ask a phone**). It remembers the last recipient you picked.
**Send to** lists the selected recipient’s devices. Platform options without
a registered device are disabled.
**Manage apps** opens a person's Home Assistant tiles and phone settings in the same
editors you use for your own, and **Access**, where you set each of their
tabs to Off, Read only or Read & write; Alles for Android has the same Admin
tab.

A shared location shows a map with the reported position and its accuracy
radius until the request expires. Drag to pan, pinch or scroll to zoom, and
use **Center on location** to return to the point. The browser fetches tiles
for the surrounding area from OpenStreetMap. Alles draws the reported point
locally. Location coordinates stay out of push payloads and live events.

### Announcements

**Announcements** on the Admin page puts a message on Home: for **Everyone**,
one person, or one of their devices, as **Info**, **Warning** or
**Critical**, with an optional title. **Also send a notification** (off by
default) sends it as a notification too. Home shows the most urgent one as a
tile (with **+n** for more) where the **Announcements** tile is placed (Add
tile), else at the top of Home; tap it for all of them, each with **Dismiss**,
which hides it for that person on all their devices. The admin's list shows
who dismissed what, and **Clear** removes one for everyone.

### Ask a phone

The **Ask a phone** panel asks a person's phone for its location or other
status: pick the person, **All phones** or one of their phones under
**Device**, and what to ask for (Location, Battery, Network and Wi-Fi, Sound
and Do Not Disturb, Screen and lock, Storage, Phone and app, Debug data, or
Everything), then choose **Ask**. **Debug data** is for troubleshooting: the
app's build and revision, which permissions Android granted (notifications,
location, background location), battery and background limits, Shizuku,
the phone's sharing settings, push registration, the last sync, the outbox,
and the last crash with its first Alles frames. A location is one more answer of the same kind, with a
map. Alles for Android answers on its own when the person allowed it:
**Answer location requests** for the location, **Answer status requests**
for the rest (Settings, or **On your phones** on the web; only they can turn
these on, an admin can turn them off). Everything includes the location when
both are on. Otherwise they get a notification pointing them to the setting.
A request for one phone goes only to that phone, and only it can answer. The answer appears in the panel as
a list (for example *Battery 82 %*, *Wi-Fi Home*, *Ringer Vibrate*) until the
request expires after 15 minutes. Android shows the Wi-Fi name only when Alles
has location access; without it the answer says the name is hidden.

## Impersonation

At the bottom of **Admin**, choose **Impersonate a user**, select a non-admin
user, and confirm. Web and Android show an **Impersonating** banner across
the app. Everything works as it does for that person, their Files, Stash,
settings and live updates included, and changes you make apply to the account
shown in the banner. Use **Stop impersonating** to return to your own account. A session
expires after one hour. Android also ends the session if the app process
stops. The session does not register your device for the other user's push
notifications.
