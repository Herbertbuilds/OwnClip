<img src="https://capsule-render.vercel.app/api?type=waving&height=180&color=0:00ff9c,100:0d1117&text=OwnClip&fontColor=0d1117&fontSize=52&fontAlign=50&fontAlignY=38&desc=Save%20your%20own%20videos%20as%20MP4.%20Everything%20runs%20on%20the%20phone.&descSize=16&descAlignY=60" width="100%" alt="OwnClip" />

<div align="center">

![Android](https://img.shields.io/badge/Android_10+-0d1117?style=for-the-badge&logo=android&logoColor=00ff9c)
![Kotlin](https://img.shields.io/badge/Kotlin-0d1117?style=for-the-badge&logo=kotlin&logoColor=00ff9c)
![Compose](https://img.shields.io/badge/Jetpack_Compose-0d1117?style=for-the-badge&logo=jetpackcompose&logoColor=00ff9c)
![No server](https://img.shields.io/badge/server-none-00ff9c?style=for-the-badge&labelColor=0d1117)
![License](https://img.shields.io/badge/license-GPL--3.0-00ff9c?style=for-the-badge&labelColor=0d1117)

</div>

A personal Android app that saves your own YouTube, TikTok and Instagram videos as MP4 files in `Movies/OwnClip`. Share a link from any app (or paste it), preview the title and available qualities, then download.

**No accounts, ads, analytics or server.**

<!-- Add a screenshot or GIF here:
<p align="center"><img src="docs/screenshot.png" width="320" alt="OwnClip screenshot" /></p>
-->

## What it does

**Get a link in**
- Share target for `text/plain` links, plus a **Paste link** action.
- Preview with title, uploader, duration and a platform tag.
- Quality choices based on the video's short side: Best, 1080p, 720p, 480p.

**Download**
- One download at a time in a foreground service, with a progress notification and **Cancel**.
- Free space is checked first: about 2.2x the estimated file size, or 500 MB if the size is unknown.

**Keep track**
- Saved history with a **Retry** action for failures, and a notice if the app was closed mid-download.
- Cancelled downloads stay as Canceled rows with Remove only.
- **Clear history** in Settings removes the entries without deleting the videos.

**Choose where files go**
- Default is `Movies/OwnClip` through MediaStore, so files appear in Gallery and Files.
- **Change folder** in Settings picks any folder through Android's folder picker. It's written through the Storage Access Framework and keeps its permission across restarts.
- A download briefly uses the app cache while yt-dlp merges video and audio. The cache is cleaned after every job.

**Update the engine**
- Settings shows the current yt-dlp version and an **Update engine** button.
- The bundled engine is yt-dlp 2026.12.12 plus the Python runtime and ffmpeg from `youtubedl-android`.
- Updating pins the latest yt-dlp release tag from GitHub for the whole download, resumes with progress and retries, checks the file against the SHA-256 in `SHA2-256SUMS`, and validates its zipapp contents before install.

## Requirements

- Android 10 (API 29) or newer, on an arm64 or armeabi-v7a device.
- Network access to the platform you share from, and to GitHub if you update the engine.

Built and checked on a Samsung SM-A075F running Android 17 (API 37).

## Build and install

```bash
export JAVA_HOME=$HOME/.local/share/mise/installs/java/21
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then share a video link to OwnClip, or open the app and paste one.

It's a single-module Kotlin + Jetpack Compose (Material 3) app. The only native parts are the bundled yt-dlp and ffmpeg libraries.

## Limits

- **Single public videos only.** Playlists, channels, live streams, premieres, and private or members-only videos are not supported.
- **Extraction is unofficial** and depends on yt-dlp. Platforms change things, so if a link stops working, update the engine in Settings. A download can still fail when a platform blocks the request or the network drops.
- **Custom folders** may not be indexed by Gallery. Use Files to find them. The default `Movies/OwnClip` is indexed by both.

## Privacy

No telemetry and no OwnClip server. The app talks only to the URL you share (through yt-dlp) and, when you tap Update engine, the yt-dlp release host on GitHub. Job history stays in the app's private storage on the device.

## Disclaimer

> [!IMPORTANT]
> Use OwnClip only for videos you own or otherwise have the right to save, and respect each platform's terms. Downloading a video does not give you rights to it. Follow each platform's terms of service and the copyright law that applies to you. You are responsible for how you use the app.

OwnClip is unofficial and is not affiliated with, endorsed by, or sponsored by YouTube, TikTok, Instagram or Meta. Platform names are used only to describe what the app can open.

The software is provided "as is", without warranty of any kind, as set out in the GNU General Public License.

## Third-party code

- [youtubedl-android](https://github.com/yausername/youtubedl-android) (GPL-3.0) provides the Python runtime and bundles [FFmpeg](https://ffmpeg.org/) (GPL-3.0 as built for this app).
- [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense) is bundled at version 2026.12.12.
- The APK ships these binaries unchanged.
- Bricolage Grotesque and Instrument Sans are used under the SIL Open Font License. Licence files are in `docs/licenses`.

## Licence

OwnClip is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, version 3 of the License.

OwnClip is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the [LICENSE](LICENSE) file for the full text.

The source for every release is in this repository. Because the app bundles GPL-3.0 libraries, the combined work is distributed under the same licence.

<div align="center">
<sub>Built by <a href="https://github.com/Herbertbuilds">Herbert Jantjies</a></sub>
</div>
