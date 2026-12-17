# yt-dlp-gui for Android

The Android version of [yt-dlp-gui](https://github.com/IlianK/yt-dlp-gui): the same presets, library rules, queue,
history and look as the desktop app, with yt-dlp and ffmpeg built in (via
[youtubedl-android](https://github.com/JunkFood02/youtubedl-android)), so there is nothing else to install.

<table>
  <tr>
    <td align="center" width="20%">
      <a href="img/download.png"><img src="img/download.png" alt="Download screen"></a><br>
      <strong>Download</strong><br>paste or share a link or bulk import
    </td>
    <td align="center" width="20%">
      <a href="img/queue.png"><img src="img/queue.png" alt="Queue screen"></a><br>
      <strong>Queue</strong><br>progress, retries, updates, logs
    </td>
    <td align="center" width="20%">
      <a href="img/library.png"><img src="img/library.png" alt="Library screen"></a><br>
      <strong>Library</strong><br>presets and custom folder rules
    </td>
    <td align="center" width="20%">
      <a href="img/history.png"><img src="img/history.png" alt="History screen"></a><br>
      <strong>History</strong><br>downloads, archive, watched
    </td>
    <td align="center" width="20%">
      <a href="img/settings.png"><img src="img/settings.png" alt="Settings screen"></a><br>
      <strong>Settings</strong><br>network, engine, backup
    </td>
  </tr>
</table>

## Install

Android 7 or newer, 64-bit ARM (practically every phone from the last years).

1. Download `yt-dlp-gui-<version>.apk` from the [Releases](https://github.com/IlianK/yt-dlp-gui-android/releases) page,
   open it on the phone and allow "Install unknown apps" when asked.
2. On first start, allow **All files access**, so downloads go straight into your library folder
   (`/storage/emulated/0/yt-dlp-gui` by default). 
3. Run **Settings → Engine → Update yt-dlp** once. The bundled yt-dlp is too old for YouTube and fails with
   *HTTP Error 403* until it's updated.

Updates install over the previous version; your presets, rules and history stay.

Every release is signed with the same key. To check that an APK comes from this repository, compare its signing
certificate (e.g. with [AppVerifier](https://github.com/soupslurpr/AppVerifier) or `apksigner verify --print-certs`)
with this SHA-256 fingerprint:

```
23:07:5C:74:D4:8E:29:5C:F4:22:09:C7:90:0A:34:8C:7F:C8:89:77:23:28:01:23:45:28:C1:9E:F6:64:7F:D8
```

## Using it

- **Links:** paste one, or share it from YouTube, a browser or any other app (**Share → yt-dlp-gui**).
- **From Shazam:** share a Shazam result to the app and it looks up the matching video on YouTube. The best match shows
  up to check first, **Not it?** lists the others, and nothing is downloaded until you tap Download. Typing
  `artist - title` into the field does the same lookup.

## Differences from the desktop app

- Cookies come from an imported `cookies.txt` (Settings → Access & network); Android apps can't read browser cookies,
  and `.netrc` isn't offered.
- No `yt-dlp.conf` export, global search or "Ask me where to save".
- Queue jobs are reordered with Move up / Move down instead of drag and drop.
- Backups (Settings → Backup) use the same format as the desktop app, so presets and rules move between the two.

## Build

Needs JDK 17 and the Android SDK (set `sdk.dir` in `local.properties`).

```bash
./gradlew :app:testDebugUnitTest   # unit, parity and screenshot tests
./gradlew :app:assembleRelease     # → app/build/outputs/apk/release/app-release.apk
```

- **Signing:** release builds are signed with the key named in `keystore.properties` (`storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`). It and the keystore are gitignored; keep both backed up, because Android only installs an
  update signed with the same key.
- **Parity with the desktop app:** the tests check the Kotlin command builder against fixtures generated from the
  desktop's TypeScript. After changing the desktop builder, regenerate them from a desktop checkout next to this one:
  ```bash
  cd ../yt-dlp-gui
  node_modules/.bin/vite-node ../yt-dlp-gui-android/tools/parity/gen-command-fixtures.ts ../yt-dlp-gui-android/app/src/test/resources/command_fixtures.json
  node_modules/.bin/vite-node ../yt-dlp-gui-android/tools/parity/gen-helper-fixtures.ts ../yt-dlp-gui-android/app/src/test/resources/helper_fixtures.json
  ```
- **Screenshots:** the test run renders the images above to `app/build/readme/`; copy them to `img/` after UI changes.
- **APK size:** the build drops the ffmpeg and Python files the app never loads (task `slimNativeArchives`), taking the
  APK from 57 to about 50 MB.

## Use responsibly

Only download content you have the right to download. Respect the terms of the sites you use (YouTube's Terms of
Service only allow downloading where YouTube offers it) and the copyright law where you live. yt-dlp-gui is a tool;
what you download with it is your responsibility. It is not meant for copyright infringement, and its developers don't
condone it.

yt-dlp-gui is not affiliated with or endorsed by YouTube, Google, Shazam, Apple, or the yt-dlp and ffmpeg projects.
Shazam is mentioned only because its share text can be opened in this app.

## License

yt-dlp-gui is free software under the [GNU General Public License v3.0 or later](LICENSE). You may use, modify, and
redistribute it, including commercially. If you distribute it or a modified version, you must make that version's source
available under the same license.

The APK bundles [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense), [ffmpeg](https://ffmpeg.org/) (GPL-3.0-or-later
as built) and Python with their libraries, through youtubedl-android (GPL-3.0), plus AndroidX, Jetpack Compose, Coil and
the Inter typeface (SIL Open Font License 1.1). **Settings → About → Open-source licenses** lists every bundled
component with its license and source.
