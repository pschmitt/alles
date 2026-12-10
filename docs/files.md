# Files

The Files tab shows your own Nextcloud files, on the web and on Android. Every
person signs in to Nextcloud with their own account, so each sees only their
files, and Nextcloud records every change under their name.

- **Browse**: tap a folder to open it, or tap a part of the path above the list
  to go back up. On Android, Back also goes up one folder. Nextcloud's
  thumbnails show for photos and other files it can preview, and a star marks
  your favorites.
- **Search**: the search box finds names in the folder you are in and in every
  folder under it; search at the top to search all your files. Matches in the
  current folder show as you type, those further down a moment later, with
  their folder next to the size. Every word must appear in the name, in any
  case, and each word needs two or more letters. Nextcloud returns at most 200
  matches, the most recently changed first.
- **Open**: on the web, a file opens in a preview with a **Download** button.
  On Android, a file opens in the app that handles its type. **Share** sends it
  to another app.
- **Download** (web): saves the file without opening it.
- **Upload**: choose **Upload**, or on the web drop files onto the tab. Alles
  asks before it replaces a file with the same name.
- **New folder**, **Rename**, **Delete**: from the buttons and from each
  file's menu (right-click or long-press, or the ⋯ button). Deleted files go
  to your Nextcloud trash bin, where you can restore them.

With read-only access to Files you can browse, open and download, but not
upload, rename or delete. Files that someone shared with you read-only can't
be renamed or deleted either.

Files stay private to their owner: an admin who impersonates someone sees a
note instead of that person's files.

## Server configuration

Add a Nextcloud server and map each user to it in the users file, each with
their own app password (Nextcloud → Settings → Security → Devices & sessions,
or `occ user:auth-tokens:add --name alles <user>`):

```toml
[nextcloud.home]
url = "https://cloud.example.org"

[users.anna]
nextcloud = "home"
# The Nextcloud account; defaults to the Alles username.
nextcloud_user = "anna"
nextcloud_password_file = "/run/secrets/alles/nextcloud/anna"
```

Alles uses Nextcloud's WebDAV API and its preview endpoint with the user's
app password, which never reaches the apps. File names and paths are private:
the `/api/v1/files` routes stay out of the request trace, like Stash's.
