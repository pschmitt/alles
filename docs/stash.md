# Stash

The Stash tab is available to the `pschmitt` administrator when the server has
a Stash connection. Browse thumbnail cards in **Recently added** and **Library**,
or search from the tab. On the web, hover over a thumbnail to play its muted
preview if Stash has generated one. Select the thumbnail to play the scene or
open its info to download the original. Scene results stay inside the tab, outside the
command palette and global search.

On web and Android, **Downloads** shows Whisparr-labeled Transmission transfers
after **Recently added** by default and starts collapsed. Select a transfer for its labels, rates,
progress, and file list. Stash write access enables pausing, resuming, and
removing transfers with a separate confirmation for deleting files.

**Edit** lets you reorder, hide, or collapse the sections. The Stash layout syncs
across devices and is saved independently of the TV layout.

On Android, **On this device** shows the scenes saved to app-private storage. Open a
scene's info and choose **Delete download** to free the space on that device.
Playback opens the local copy first and works offline. An in-progress download
continues while you use other screens in Alles. If Android ends the app process,
start the download again from the scene's info.

## Android biometric locks

In **Settings → Privacy**, use **Lock Stash** or **Lock Admin** independently.
Set an **Alles PIN** of 6 to 12 digits to unlock either tab without biometrics.
If you've already locked a tab with biometrics, confirm with biometrics before
setting your first PIN. Changing the PIN requires the current PIN.

These locks are off by default and apply to the current Android device. The
app relocks protected sections when it goes into the background. A locked tab
asks for biometrics as soon as it opens, also when you come back to the app;
**Use PIN** appears once that prompt is cancelled or fails. A Stash tab shown
by three taps on TV hides again instead. Screenshots
and task previews omit protected content. Protected Stash videos stay inside
Alles during playback.


## Server configuration

Add the following to the server's TOML and restart Alles. Use a Stash API key
and give the Alles service read access to the key file.

```toml
[stash]
url = "https://stash.example.org"
api_key_file = "/run/secrets/alles/stash-api-key"
```

Use an endpoint that accepts the Stash API key without an interactive login.
Alles proxies Stash's HLS playback and original files. For a custom reverse
proxy, keep access logging disabled for `/api/v1/stash/` and `/stash/media/`
to keep search queries and temporary media links out of logs.
