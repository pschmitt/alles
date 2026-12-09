# Android app

See [Chat uploads](web.md#chat-uploads) for supported files and upload limits.
In another Android app, choose **Share**, then **Alles** to attach the files
to a new Hermes draft. Tap **Send** in Alles when the draft is ready.

The app lives in [`android/`](../android): Kotlin, Jetpack Compose with
Material 3, Room, WorkManager, OkHttp (SSE) and the UnifiedPush connector.
`minSdk` is 29.

## Building

Gradle runs inside the Android dev shell of `android/flake.nix`, on a build
host or in CI, not on a workstation:

```sh
cd android
nix develop -c ./gradlew :app:assembleDebug :app:testDebugUnitTest
```

`-PallesServerUrl=https://alles.example.org` changes the default server the
app talks to.

## Signing and releases

Every CI build is signed with the persistent alles keystore (repository
secrets `CI_KEYSTORE_BASE64`, `CI_KEYSTORE_PASSWORD`, `CI_KEY_ALIAS`,
`CI_KEY_PASSWORD`), so builds update each other in place. A push to `main`
moves the rolling `latest` prerelease; a `v*` tag publishes a release. Both
carry signed per-ABI APKs, checksums and an SLSA attestation
(`pschmitt/ci-workflows` `release.yaml`).

## F-Droid

The private F-Droid repository picks up the APKs of the `latest` release.

## Design

The palette (near-black, lime, coral, sky, sun) and type (Bricolage
Grotesque display, Inter text) are defined in
[`ui/theme/Theme.kt`](../android/app/src/main/java/dev/pschmitt/alles/ui/theme/Theme.kt).
The launcher icon is an adaptive icon with a monochrome layer for themed
icons; [`assets/icon.svg`](../assets/icon.svg) is the same artwork as SVG.

## Settings

Tap your avatar on Home and choose **Settings**. **Set photo** picks your
picture (otherwise Alles uses your Gravatar, then your Home Assistant picture,
then your initial). Settings also holds the accent color (synced with the
web; on Android 12+ **Use device colors** follows this phone's Material You
colors instead), notification delivery, location sharing, app updates,
sign-out and the version. The `alles://settings` and
`alles://location` links open it. Notification delivery and location sharing
are stored in your profile on the server: the web Settings page shows them
too, an admin can change them, and the phone applies changes at its next sync.
A change made on the phone while offline is sent when it is back online.
A server that is restarting or down counts as offline: the app keeps showing
its saved copy, the pill on Home says **Reconnecting**, and it catches up on
its own.

## Player

Movies and episodes from the TV tab play in a full-screen Media3 player with
the same controls as the web app: double-tap the left or right half to skip
10 seconds, menus for subtitles, audio tracks and speed, picture-in-picture
when you leave the app, and Up next at the end of an episode. See
[tv.md](tv.md#playing) for how streams and subtitles work.

## Palette and menus

Tap the weather tile (or **Forecast** in its menu) for the forecast, as on the web.
Flick up on the tab bar, or tap the search button on Home, for the same
command palette as the web app. Slide left or right along the tab bar to
switch tabs quickly, as on the web: each half tab of sliding switches at once,
with a tick. Long-press a tab and drag it to reorder the tab bar (saved to
your profile, so the web follows). Tap TV three times to show a hidden Stash
tab until you tap Stash three times or restart the app. Long-press a Home tile, a task, a chat or a
person for their menu. In Chat, tap the conversation's title to switch
conversations (with **Archived** at the bottom of that list); the pencil starts
a new one and **⋯** archives or deletes the open one. The message field and
**Send** button work as on the web ([Chat](web.md#chat)).

## Home and Admin

Tap a task to see and edit its details, subtasks and comments (with
thumbnails of attached images), as in the web app (`alles://tasks/<id>` opens one). Choose **Edit** on Home to arrange it in
place, as in the web app: hold a tile until it lifts and drag it within or
between sections, drag a section by its handle, tap a section's name to rename
it, and use the minus and resize badges, the arrow, eye and grid buttons, **Add tile** and **Add
section**. The arrow has a section start collapsed: only its heading shows until
you tap it, here and with **Edit** on Tasks, TV and Admin (Admin's tools start
collapsed, so the page is a list). Tapping a heading opens or closes it until the
app restarts. Tapping a bookmark or Home Assistant tile edits it. **Add tile** →
**New group** makes a folder of tiles that opens in a panel when tapped, as on
the web ([groups](web.md#home-dashboard)); its pencil opens only the group's
editor, where Tile size and each tile's Customize size the tiles in its folder as on Home. **Several Home Assistant tiles** adds a tile for each entity picked.
Changes save on
their own and can be undone and redone step by step with the arrows next to
**Done**, which leaves edit mode. Offline, **Edit** still works for the layout
(moving, resizing, hiding and styling tiles, sections): changes save on the
phone (**Saved on this phone**) and are sent once it is back online; bookmarks
and Home Assistant tiles need a connection. In Tasks, completing a task or moving a
grocery item shows a snackbar with **Undo**, and the undo button in the Tasks
header steps back further. Every Home tile has the same menu on a long
press: its actions (**Run** and **Controls** for a Home Assistant tile,
**History** for a sensor, **Search**, **Forecast**, **Open Tasks**, **Play**,
**Open**...), then **Edit** and **Reorder** (edit mode, to drag tiles around). **Ask first** (in a Home Assistant tile's editor,
or **Customize** for Next up, Resume watching and bookmarks) makes a tile ask
before it acts, as on the web; for Home Assistant tiles that includes launcher
shortcuts and the Quick Settings tile, but not its hold menu (whose first entry
is its action: **Toggle**, **Run**, **Activate**) or sheet. **Controls** opens a Home Assistant tile's sheet: what it does, a **Run** button for scripts and scenes, an on/off
switch, sliders, color presets and, for covers, the window with its blind, buttons and presets as on the web (a cover tile on Home has Up, Stop and Down itself). Holding never runs it. The
**Search Home Assistant** tile and sensor tiles work as on the web: search
anything you can control and open its controls, or tap a sensor for its graph
and activity. Admins get an
**Admin** tab (`alles://admin`, pull down to reload it) to send notifications, request locations and
see them on an OpenStreetMap map, ask a phone for its battery, network, sound
and more (**Ask a phone**), and manage anyone's Home tiles and phone settings.

## Self-updates and notifications

In **Settings**, select **Check for updates**, or tap **Update now** on an
"Update Alles" notification (an admin can send one from the Admin tab). Start
Shizuku or Sui and authorize Alles when prompted. The app downloads the
rolling GitHub APK for its ABI and build channel, checks the package, current
signer, release checksum when available, and version code, then submits the
update to Android's package installer through Shizuku. A locally signed build
can update only from a release signed by the same key.

Notifications arrive through UnifiedPush with the distributor built into the
app (FCM Web Push via Google Play services): no distributor app, no setting and
no status notification. Android needs notification permission, which the app
asks for after sign-in; Settings shows whether it is on.

## Automatic location sharing

In **Settings**, turn on **Answer location requests**. Grant precise
location once (approximate works too, but only to about 2 km; **Use precise
location** asks again). A request then arrives as a silent push: no
notification, the phone answers within seconds. Without automatic sharing the
phone shows a notification instead. For requests while the app is closed, use
**Allow background access** and set Android's location permission to
**Allow all the time**. Enable notification delivery so the app can react
promptly to a request. Alles reads a location only for a pending request and
sends it automatically. Turn the switch off to stop sharing.

## Answering status requests

**Answer status requests** in **Settings** lets the phone answer an admin's
**Ask a phone** requests (battery, network and Wi-Fi, sound and Do Not
Disturb, screen and lock, storage, phone and app version) by itself, the same
way as location requests: a silent push, then the answer within seconds. An
admin can ask all of a person's phones or one of them; a request for one phone
reaches only that phone. A phone in Doze gets no fresh location from Android; it then
answers with the newest fix it has and says how old it is (**Fix taken**). It
needs no extra permission; the Wi-Fi name is included only when Alles has
location access (with **Allow all the time** also while the app is closed).
