# Stash

The Stash tab is available to the `pschmitt` administrator when the server has
a Stash connection. Search from the tab, then open a scene to play it or
download its original file. Scene results stay inside the tab, outside the
command palette and global search.

On Android, **Downloads** shows the scenes saved to app-private storage. Open a
scene's info and choose **Delete download** to free the space on that device.
Playback opens the local copy first and works offline. An in-progress download
continues while you use other screens in Alles. If Android ends the app process,
start the download again from the scene's info.

## Android biometric locks

In **Settings → Privacy**, turn on **Require biometrics for Stash** or
**Require biometrics for Admin** independently. The switches are off by
default and apply to the current Android device. Changing either switch
requires a biometric enrolled on that device. The app locks both protected
sections again when it goes into the background. Protected screens are
excluded from screenshots and task previews. A protected Stash video stays
in the app when you leave playback.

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
