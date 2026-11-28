# TV

The TV tab shows a user's media stack: what they are watching in Jellyfin,
what they asked for in Seerr, what Transmission is downloading and what
Sonarr and Radarr expect in the next two weeks. Every call goes through the
server, which holds the API keys; the apps only talk to Alles.

## Sections

| Section | Source | |
| --- | --- | --- |
| Continue watching, Next up, Recently added | Jellyfin | Per user: Alles acts for the user's Jellyfin account. Tapping opens the item in Jellyfin. |
| Search and request | Seerr | Search movies and shows; a request is made as the user. |
| Your requests | Seerr | The user's last 20 requests with their state. |
| Downloads | Transmission | Progress, speed and time left; pause, resume, remove (optionally with the files). |
| Coming up | Sonarr, Radarr | Episodes and releases from yesterday to two weeks ahead. |

Every service is optional. A section whose service is not set up is left
out; one that fails is skipped, and the app names it ("Couldn't reach
Seerr"). The web app refreshes the tab every 15 seconds while it is open and
keeps the last answer for offline use.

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
