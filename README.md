# OwnClip

A personal Android app that saves your own YouTube, TikTok, and Instagram videos
as MP4 files in `Movies/OwnClip`.

Share a link from any app (or paste it), preview the title and available
qualities, then download. Everything runs on the phone: no accounts, ads,
analytics, or server.

## What it does

- Share target for `text/plain` links, plus a Paste link action.
- Preview with title, uploader, duration, and a platform tag.
- Quality choices based on the video's short side: Best, 1080p, 720p, 480p.
- One download at a time in a foreground service, with a progress notification
  and Cancel.
- Saved history with a retry action for failures and an interrupted-download
  notice when the app was closed mid-download. Cancelled downloads are kept as
  Canceled rows with Remove only. Clear history in Settings removes those
  entries without deleting the videos.
- Settings with the current yt-dlp version and an Update engine button. The
  bundled engine is yt-dlp 2026.12.12 plus the Python runtime and ffmpeg from
  `youtubedl-android`. Updating pins the latest yt-dlp release tag from GitHub
  for the whole download, resumes with progress and retries, and checks the
  file against SHA-256 from `SHA2-256SUMS` and validates its zipapp contents
  before install.
- Choose where files go: the default is `Movies/OwnClip`, and Change folder in
  Settings picks any folder through Android's folder picker.

Files land in `Movies/OwnClip` by default through MediaStore, so they appear in
Gallery and Files. A picked folder is written through Android's Storage Access
Framework and keeps its permission across restarts. A download briefly uses the
app cache while yt-dlp merges video and audio; the cache is cleaned after every
job.

## Requirements

- Android 10 (API 29) or newer, on an arm64 or armeabi-v7a device.
- About 2.2x the estimated file size free before a download starts. If the size
  is unknown, the app asks for 500 MB free.
- Network access to the platform you share from, and to GitHub if you update
  the engine.

Built and checked on a Samsung SM-A075F running Android 17 (API 37).

## Build

```bash
export JAVA_HOME=$HOME/.local/share/mise/installs/java/21
./gradlew testDebugUnitTest assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. The project is a
single-module Kotlin + Jetpack Compose (Material 3) app; the only native parts
are the bundled yt-dlp and ffmpeg libraries.

## Install

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then share a video link to OwnClip, or open the app and paste one.

## Limits

- Single public videos only. Playlists, channels, live streams, premieres, and
  private or members-only videos are not supported.
- Extraction is unofficial and depends on yt-dlp. Platforms change things; if a
  link stops working, update the engine in Settings. A download can still fail
  when a platform blocks the request or the network drops.
- Files saved to a custom folder may not be indexed by Gallery; use Files to
  find them. The default `Movies/OwnClip` is indexed by both.
- Use it for videos you own or otherwise have the right to save, and respect
  each platform's terms.

## Disclaimer

OwnClip is unofficial and is not affiliated with, endorsed by, or sponsored by
YouTube, TikTok, Instagram, or Meta. Platform names are used only to describe
what the app can open.

Downloading a video does not give you rights to it. Use OwnClip only for videos
you own or otherwise have the right to save, and follow each platform's terms of
service and the copyright law that applies to you. You are responsible for how
you use the app.

The software is provided "as is", without warranty of any kind, as set out in
the GNU General Public License.

## Privacy

No telemetry and no OwnClip server. The app talks only to the URL you share
(through yt-dlp) and, when you tap Update engine, the yt-dlp release host on
GitHub. Job history stays in the app's private storage on the device.

## Third-party code

- [youtubedl-android](https://github.com/yausername/youtubedl-android) (GPL-3.0)
  provides the Python runtime and bundles
  [FFmpeg](https://ffmpeg.org/) (GPL-3.0 as built for this app).
  [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense) is bundled at version
  2026.12.12. The APK ships these binaries unchanged.
- Bricolage Grotesque and Instrument Sans are used under the SIL Open Font
  License; licence files are in `docs/licenses`.

## Licence

OwnClip is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, version 3 of the License.

OwnClip is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
PARTICULAR PURPOSE. See the [LICENSE](LICENSE) file for the full text.

The source for every release is in this repository. Because the app bundles
GPL-3.0 libraries, the combined work is distributed under the same licence.
