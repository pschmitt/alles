# TV

The TV tab shows a user's media stack: what they are watching in Jellyfin,
what they asked for in Seerr, what Transmission is downloading and what
Sonarr and Radarr expect in the next two weeks. Every call goes through the
server, which holds the API keys; the apps only talk to Alles.

## Sections

| Section | Source | |
| --- | --- | --- |
| Continue watching, Next up, Recently added | Jellyfin | Play from the poster or open details from the title. |
| Search | Jellyfin, Seerr | What your library has (play it) comes first; below, Seerr results to request. The command palette finds library titles too. |
| Your requests | Seerr | The user's last requests that are not available yet. |
| Downloads | Transmission | Transfers labeled `sonarr`, `radarr`, or `seerr`, with labels, progress, speed, and controls. |
| Coming up | Sonarr, Radarr | Episodes and releases from yesterday to two weeks ahead. |

**Edit** at the top works like Home's edit mode, on the web and on Android:
drag a section by its handle to move it, use the eye to hide it, or use the
arrow to set whether it starts collapsed. Downloads starts collapsed by default.
The settings sync with the profile (`settings.tvSections`).

Every service is optional. A section with nothing to show still appears with
a short note ("Nothing is coming up", or that its service isn't connected);
a service that fails is named at the top ("Couldn't reach Seerr"). The web app refreshes the tab every 15 seconds while it is open and
keeps the last answer for offline use.

## Details and downloads

Android saves original videos in app-private storage. **On this device**
shows them as small posters with a check badge and their size: the poster
plays the saved copy, the title opens the same info sheet as everywhere else
(with **Delete download**), and holding one offers Play, Details and
**Delete download**; offline, the sheet shows what the saved copy knows. When a local
original is available, the player opens it first. Info sheets slide up from
the bottom on phones, on Android and the web.


Select a movie or show title to open its synopsis and metadata in a dialog.
A show lists its episodes with thumbnails, individual play buttons, and links
to episode details. The poster on the TV tab starts playback.

**Download** on a movie or episode saves the original Jellyfin file when the
user's Jellyfin policy permits it. Alles issues an expiring link for that file
and checks that the issuing session is still valid. The browser handles the
file on web. Android downloads it in the background with a progress
notification (size, speed and **Cancel**), keeps going when the app is closed,
and shows the same progress on the info page. A dropped connection resumes
where it stopped, a few times on its own; if it still fails, the notification
and the info page say why and offer **Retry**. Stash scenes download the same
way.

Alles matches Transmission labels without regard to case. A transfer labeled
`whisparr` appears only in [Stash](stash.md), even if it also has a TV label.

Select a Transmission download for transfer rates, progress, errors, and
its file list. TV write access enables Pause or Resume and removal, with
a separate confirmation for deleting the files. Select a Seerr request for
its status, availability, requested seasons, and synopsis. With TV write access,
choose **Remove request** in the details and confirm. You can remove your own
pending requests. Removing a request in another state also requires
Seerr's Manage Requests or Admin permission.

## Playing

Movies and episodes play inside Alles, in the browser and on Android, with
custom controls: a seek bar showing what is buffered, ±10 seconds, volume,
subtitles, audio tracks, speed, picture-in-picture and full screen, and an
Up next card for the next episode during the credits. In the browser:
Space or K plays and pauses, ←/→ (J/L) skip 10 seconds, ↑/↓ change the
volume, F is full screen, M mutes, C cycles through subtitles, Esc closes.

The server asks Jellyfin, as the user, how a device can play the item: the
file itself when it is MP4 (H.264, AAC) or WebM, otherwise an HLS stream
that Jellyfin transcodes to H.264 and AAC. The app gets a random stream
token, and every request under `/tv/stream/<token>/` is forwarded to that
one item's video, playlists, segments and subtitles on Jellyfin with the
server's key. No Jellyfin credential reaches a device; a token is useless
for any other item and expires six hours after its last use.

Text subtitles (SRT, ASS, WebVTT, embedded text) arrive as WebVTT tracks and
switch instantly; the language you pick is remembered. Image subtitles (PGS,
DVD) are drawn into the picture by Jellyfin, so picking one restarts the
stream at the same position, as does picking another audio track.

A show plays its next-up episode, or its first. Playback starts where you left off. The position is saved to your Jellyfin
account every 15 seconds, on pause and when you close the player; near the
end the item is marked as watched, so Continue watching and Next up stay in
step with Jellyfin's own apps.

## Configuration

A media stack is a named set, like the other connectors:

```toml
[media.home]
# Optional: `Name: value` header lines sent to every service below, for
# example a secret header that lets server-to-server calls past an
# authenticating proxy.
headers_file = "/run/secrets/alles/media-headers"

[media.home.jellyfin]
url = "https://tv.example.org"
api_key_file = "/run/secrets/alles/jellyfin-api-key"

[media.home.seerr]
url = "https://requests.example.org"
api_key_file = "/run/secrets/alles/seerr-api-key"

[media.home.sonarr]
url = "https://sonarr.example.org"
api_key_file = "/run/secrets/alles/sonarr-api-key"

[media.home.radarr]
url = "https://radarr.example.org"
api_key_file = "/run/secrets/alles/radarr-api-key"

[media.home.transmission]
url = "https://torrents.example.org/transmission/rpc"
username_file = "/run/secrets/alles/transmission-user"
password_file = "/run/secrets/alles/transmission-password"

[users.alice]
media = "home"
# Her Jellyfin (and Seerr) account, if it is not her Alles username.
jellyfin_user = "alice"
```

For a personal media connection, define a separate stack and set its
`user_login_file` to a protected JSON file with `username` and `password`.
Assign the stack to the corresponding user. Alles signs in to Jellyfin
and Seerr as that account and renews expired sessions. The account must be
allowed to sign in to both services. Sonarr, Radarr, and Transmission
continue to use the stack's configured credentials.

Each service also takes `public_url` when people reach it at another
address than the server does; links and Jellyfin images use it.

- **Jellyfin**: create an API key in the dashboard (Administration, API
  keys). It acts for any user by id, so each user sees their own progress.
- **Seerr**: the API key from Settings, General. Requests are made as the
  user (`X-Api-User`). A user Seerr does not know yet is imported from
  Jellyfin on their first visit.
- **Transmission**: the RPC username and password, if RPC authentication is
  on.
- **Sonarr, Radarr**: the API key from Settings, General.

## Access

Like every tab, TV can be switched off or made read-only per user by an
admin (see [server.md](server.md#tabs-and-access)). Read only shows
everything but hides Request and the download controls; the server refuses
those calls too.
