# KidTube

A whitelist-only YouTube viewer for Google TV / Android TV and Android tablets.
Kids only see videos from channels a parent has allowed. No search, no recommendations
from other channels, no links out to the real YouTube app.

## Install on your devices
`KidTube-debug.apk` is a ready-to-install build.
- Tablet: copy it over and open it (allow "install unknown apps"), or `adb install KidTube-debug.apk`.
- Google TV: enable Developer options, turn on USB/network debugging, then
  `adb connect <tv-ip>:5555 && adb install KidTube-debug.apk`
  (or sideload with the "Downloader" app).

## First run
1. Tap the lock icon (top right) and create a parent PIN.
2. Upload your whitelist: **Choose file**, **From link** (a Google Doc/Sheet shared as
   "anyone with the link can view" works), or **Paste text**.
3. Review the channels found, then **Replace list** or **Add to list**.

## Whitelist format
Plain text / CSV / Google Doc / Google Sheet. One channel per line. Any of:
`UCxxxxxxxxxxxxxxxxxxxxxx`, `@handle`, or a youtube.com channel link. See `sample-whitelist.txt`.

## Controls (TV remote)
Home: D-pad to browse, OK to play. Player: OK = play/pause, Left/Right = seek 10 s,
Down = next video, Up = previous, Back = exit.

## How it limits content
- Home/channel pages only list videos from whitelisted channels (via each channel's public feed).
- The player is YouTube's embedded player with `rel=0` (end-of-video suggestions stay on the same
  channel), and all outbound navigation inside it is blocked.
- Videos whose owners disabled embedding show "can't be played here" and can be skipped.
- Optional YouTube Data API key (parent settings) unlocks each channel's full upload history;
  without it each channel shows its latest ~15 videos.

## Build from source
Open in Android Studio, or `ANDROID_HOME=... ./gradlew assembleDebug`. Kotlin + Jetpack Compose, minSdk 26.

## Downloads
- App (APK): https://github.com/kleinjesse/kidtube/raw/main/KidTube.apk
- Whitelist for the app's "From link" box: https://raw.githubusercontent.com/kleinjesse/kidtube/main/FilterTube-whitelist.txt

## API key from the whitelist document (optional)
Add one line to your whitelist document and the app stores the key on the device when you import it:
`apikey: AIza...`
Use this only in a document you keep private (not this public repo).

## Google TV install (short link)
In the Downloader app, type: `github.com/kleinjesse/kidtube/raw/main/tv.apk`
(`tv.apk` is always a copy of the newest build.)
