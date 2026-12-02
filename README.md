# Vidora — Local Video & Music Player, Browser & Downloader

Vidora is a complete, free Android media app built with **Java + XML + Material 3**.
It combines a local video and music library, a background music player, a built-in
browser with video detection, a multi-threaded downloader (direct / HLS / DASH) and a
download manager — all running fully on-device with no backend, no accounts and no
subscriptions.

| | |
|---|---|
| App name | Vidora |
| Package | `com.vidora.player` |
| Version | 1.2.0 (versionCode 4) |
| Min SDK | 24 (Android 7.0) |
| Target SDK | 35 (Android 15) |
| Language | Java 17 |
| UI | Material 3, custom theme (light + dark) |
| Cost | LKR 0 — every library used is free and open source |

---

## Features

### Library
- Automatic MediaStore scan of videos and music on the device (Internal + SD card).
- Videos, Music, Folders and Favorites tabs — each with working grid/list toggle.
- Grid and list layouts, folder browsing, favorites, search, sorting by name / date / size / duration.
- Inside any folder, a sort button orders videos by date added (newest or oldest), name (A–Z / Z–A),
  file size or duration, and remembers your choice.
- Music tab with album art tiles; tap a song to play it with artwork in the player.
- Thumbnails (Glide), duration, file size and resolution badges.
- File info screen, rename, delete (with confirmation), share.
- **Multi-select:** long-press a video or song, tap more items (or Select all), then delete
  everything in one go. Android 11+ shows a single system delete dialog for the whole list;
  favorites/history rows are cleaned up, and a music queue stops if one of its songs was deleted.
- Pull-to-refresh and live refresh when switching tabs or returning from the player.
- Empty states and permission flows with clear explanations.

### Music player (Media3 MediaSessionService)
- Tap any song and it starts a real background music queue — the library stays open,
  so you can keep browsing and picking songs while the music plays.
- Media notification with artwork, play/pause, previous and next, plus lock-screen and
  Bluetooth/headset controls. No PiP popup for music.
- Mini player above the bottom navigation with artwork, title, artist, play/pause,
  next and a thin progress line; tap it to open the full player.
- "Now playing" screen: large artwork, seek bar, previous/play/next, shuffle,
  repeat all / repeat one / off, and position/duration.
- Keeps playing when the app goes to the background, the screen turns off, or the app
  is swiped out of Recents while a song is playing. Starting a video pauses the music.

### Player (Media3 / ExoPlayer)
- Gesture controls: double-tap seek, vertical swipe for brightness / volume, horizontal swipe to seek.
- **Hold anywhere on the video for 2× speed** — a bolt indicator appears, the speed chip
  shows `2.0x`, and releasing returns to your chosen speed.
- Playback speed (0.25× – 2.0×), subtitle and audio track selection, aspect-ratio modes, rotation.
- Lock controls, auto-hide controls, seek bar with buffered progress.
- Picture-in-Picture (videos only), sleep timer, resume from last position.
- Background audio support.

### Browser
- Multiple tabs (open, switch, close), incognito mode, desktop-site mode.
- Quick links, bookmarks, history, share page, add bookmark.
- Fullscreen video playback (WebChromeClient) with sensor landscape.
- Automatic video detection:
  - Intercepts media network requests (`.mp4`, `.webm`, `.m3u8`, `.mpd`, `.mov`, `.m4v`, `.ts`).
  - Injects a JavaScript detector on every finished page for `<video>` sources and links.
  - Scores candidates and keeps only the real player: muted autoplay ads, sticky/banner ad
    slots, tiny previews, wide short banners and recommended-video links are ignored.
- Detected-videos sheet with one-tap download, plus a badge counter in the toolbar.

### Downloads
- Direct HTTP downloads with `Range` resume, redirect handling and progress notifications.
- HLS (`.m3u8`) support: master-playlist variant selection, AES-128 decryption.
- Basic DASH (`.mpd`) support.
- Foreground `DownloadService` with queue, pause/resume/cancel, retry on failure.
- Saves to `Movies/Vidora` through MediaStore (Android 10+), a user-picked SAF folder,
  or app-specific external storage on older versions.
- Notification with progress and completion action; opens the file in Vidora when done.

### Settings
- Theme (System / Light / Dark), default playback speed, resume playback, background audio.
- Wi-Fi-only downloads, simultaneous download limit, download location picker.
- Clear history, clear cache, about section.

### Extras
- Splash screen, adaptive launcher icon, edge-to-edge Material 3 bottom navigation.
- Opens videos and links from other apps (`ACTION_VIEW`) and accepts shared links (`ACTION_SEND`).
- All data is local (Room + SharedPreferences). Nothing is uploaded anywhere.

---

## Screenshots

| | |
|---|---|
| `01_splash.png` — splash | `02_library_light.png` — library (grid) |
| `03_library_dark.png` — dark theme | `04_folders_dark.png` — folder view |
| `05_favorites_dark.png` — favorites | `06_video_actions_dark.png` — long-press actions |
| `07_player.png` — player controls | `08_player_speed.png` — playback speed |
| `09_browser_home.png` — browser home | `10_browser_page.png` — browsing a page |
| `11_download_dialog.png` — download sheet | `12_downloads_complete.png` — download manager |
| `13_player_downloaded.png` — playing a download | `14_settings_light.png` — settings |
| `15_tabs_sheet.png` — tab manager | `16_player_ended.png` — replay prompt |
| `17_player_replay.png` — replay from 0:00 | `18_detection_page.png` — single-video detection |
| `19_detected_sheet.png` — detected videos sheet | `20_music.png` — music tab |
| `21_folders.png` — folders grid | `22_audio_player.png` — audio artwork panel |
| `23_folder_sort.png` — sorting videos inside a folder | `24_now_playing.png` — Now playing screen |
| `25_mini_player.png` — mini player over the library | `26_music_notification.png` — media notification |
| `27_player_boost.png` — hold for 2× speed | `28_multi_select.png` — multi-select and bulk delete |

All screenshots were taken from the signed release build on a Pixel 4 emulator
(Android 15).

---

## Verified on device

- Library scan, thumbnails, folders, favorites, long-press actions, search and all four
  sort modes (date added, name, file size, duration).
- Grid/list toggle works on the Videos, Music and Folders tabs (folder cards switch between
  a two-column grid and full-width rows).
- Folder screen sort menu: newest/oldest first, name A–Z / Z–A, file size and duration,
  with the choice remembered between visits.
- Music tab lists audio files with artwork, and a song plays in the player with the large
  album-art panel above the controls.
- Music player: tapping a song starts the queue and keeps the library on screen, the mini
  player shows the current song with a progress line, the Now playing screen controls
  shuffle/repeat and seeking, and the media notification's play/pause/next/previous
  buttons drive the same session. Verified that playback continues with the screen off,
  after pressing Home, and after swiping the app out of Recents, with no PiP window.
- Player gestures: double-tap left/right seeks ±10 s, and holding on the video shows the
  bolt "2× speed" indicator, sets the speed chip to 2.0x, then restores the user's speed
  on release.
- File details: rename through the Android 11+ write-request prompt, delete through the
  system delete prompt on Android 15, with favorites/history rows cleaned up afterwards.
- Multi-select: long-press enters selection mode with a check badge and a purple border,
  tapping more items updates the count, Select all picks everything, and Delete shows one
  confirmation followed by the system delete dialog. Verified that 2 videos and 2 songs
  are removed from the device and the lists refresh; deleting the playing song also clears
  the music queue and hides the mini player. Verified on the Videos/Music tabs and in the
  folder screen, plus back-button exit from selection mode. A long press only selects the
  row - it no longer starts playback of that video or song.
- Player: playback, seek, speed selection, control auto-hide, replay from the ended state,
  lock, rotate, PiP, sleep timer, and controls that stay above the 3-button navigation bar
  in both portrait and landscape.
- Browser: page loading, deep links (`ACTION_VIEW`), tab switching/closing, bookmark
  add/list/delete (duplicates rejected), per-row history delete, and video detection that
  reports only the current page's main video while ignoring muted autoplay ads, large
  sticky top/bottom banner ads and recommended-video links.
- Download: direct HTTP download from a local test server, pause/resume at 11.4 MB with a
  byte-exact 12,582,912-byte result, progress/completion notifications, save to
  `Movies/Vidora`; "Delete from device" removes the file and the row, while
  "Remove from list" keeps the file on disk.
- Settings: cache clearing leaves in-progress `dl_*.part` downloads untouched.
- Edge-to-edge layout: the library header and the multi-select bar always start below the
  status bar, and the bottom navigation stays above the system navigation bar - verified on
  a cold start, after a theme change, after force-stopping and reopening the app, and on the
  Browser, Downloads, Settings, folder, player and mini-player screens.
- Light and dark themes, bottom-navigation switching, process-death state restore.

The release APK is signed with the project keystore (`CN=Vidora`, APK Signature Scheme V2).

---

## Project structure

```
app/src/main/java/com/vidora/player/
├── main/        MainActivity — bottom navigation, back handling, intents
├── splash/      SplashActivity
├── library/     MediaScanner, LibraryFragment, adapters, FileInfoActivity, folders
├── player/      PlayerActivity — Media3 player, gestures, tracks, PiP
├── music/       MusicService (MediaSessionService), MusicController, NowPlayingActivity
├── browser/     BrowserFragment, VideoDetector, detected videos sheet, panels
├── download/    DownloadService, Downloader, HlsParser, storage, UI
├── settings/    SettingsFragment
└── data/        Room entities/DAOs, AppDatabase, Prefs

app/src/main/res/
├── layout/      24 screens and components
├── drawable/    vector icons + backgrounds
├── values/      colors, strings, themes (light)
├── values-night/ dark theme overrides
└── xml/         backup rules, file paths
```

---

## Build

Requirements: **JDK 17** and Android SDK (compileSdk 35). Gradle 8.11.1 is used
through the wrapper configuration in `gradle.properties`.

```powershell
# Debug APK
.\gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# Signed release APK + App Bundle
.\gradlew assembleRelease bundleRelease
# → app/build/outputs/apk/release/app-release.apk
# → app/build/outputs/bundle/release/app-release.aab
```

Release signing reads `keystore.properties` from the project root:

```properties
storeFile=vidora-release.jks
storePassword=********
keyAlias=vidora
keyPassword=********
```

The bundled `vidora-release.jks` is a self-signed key generated for this project.
Replace it with your own keystore before publishing to Google Play, and never
commit real keystore passwords to a public repository.

---

## Download

| File | Size | SHA-256 |
|---|---|---|
| `Vidora-1.2.0.apk` | 9,014,021 bytes (8.6 MB) | `AE74EAE837FDAA1252E8ACB566EFC596A07316C1845C93F857E3061B3B96186F` |

Install with `adb install Vidora-1.2.0.apk`, or copy it to the phone and tap it
(allow "install unknown apps" for your file manager). Check the SHA-256 before
installing: a different hash means the file was modified after download.

---

## Permissions

| Permission | Why |
|---|---|
| `READ_MEDIA_VIDEO` (33+) / `READ_EXTERNAL_STORAGE` (≤32) | Read the local video library |
| `READ_MEDIA_AUDIO` (33+) / `READ_EXTERNAL_STORAGE` (≤32) | Read local music for the Music tab |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Browser and downloads |
| `POST_NOTIFICATIONS` (33+) | Download progress and music playback notifications |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Background downloads |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Background music playback with a media notification |
| `WAKE_LOCK` | Keep downloads and music running with the screen off |

No location, contacts, camera or microphone access is requested. There is no
accessibility service, no device-admin, no overlay permission, no SMS access and
no `REQUEST_INSTALL_PACKAGES`. App data backup is disabled (`allowBackup="false"`).

---

## Safety and false-positive virus warnings

Phones that ship with a built-in security scanner (Xiaomi, Samsung, Oppo, Vivo,
Huawei, Tecno and third-party cleaners) often label **sideloaded, self-signed**
apps as *riskware*, *unknown* or *harmful*. That verdict comes from a heuristic:

1. The app was not installed from Google Play, so the publisher is unknown.
2. The APK is signed with the project key (`CN=Vidora`), not a store key.
3. It contains a browser, a downloader and media access — a combination that
   generic "downloader" rules flag even when every permission is normal.

What Vidora actually does, verifiably:

- No native code (`lib/` is empty), no obfuscation, no `DexClassLoader`,
  no `Runtime.exec`, no accessibility/device-admin services.
- All components except two launcher/share entry points are `exported="false"`.
- The downloader only saves video and audio. `.apk`, `.exe`, `.jar`, `.dex`,
  `.sh`, `.html` and similar payloads are rejected by `DownloadGuard`, both from
  the URL and from the server's `Content-Type`.
- No analytics, ads, trackers or C2 domains in the DEX. The only network calls
  are pages the user opens and files the user chooses to download.
- Windows Defender and Play Protect scans of the release APK report no threats;
  the hash published with each build can be checked on VirusTotal.

If a scanner warns, compare SHA-256 with the published value first. A mismatch
means the APK was modified after download — reinstall the official build.

---

## Limitations (by design)

1. Only content the user is allowed to access can be played or downloaded.
2. **DRM-protected streams are not supported and are never bypassed.** Encrypted
   HLS beyond standard AES-128 (e.g. SAMPLE-AES / Widevine) is rejected with a clear message.
3. Live streams are downloaded as VOD playlists where the server allows it.
4. DASH support covers common single-period manifests; exotic manifests may fail.
5. Sites that require login inside a WebView, or that block embedded players, may not work.
6. Downloading copyrighted material without permission may be illegal in your country.
   The app is a tool; responsibility for use lies with the user.

---

## Test assets

`testserver/` contains tiny local pages used to verify video detection and downloads:
`detect.html` (main player + muted ad + recommended links) and `detect2.html`
(main player between two large sticky banner ads).

```powershell
cd testserver
python -m http.server 8099
# open http://<host-ip>:8099/ from the emulator (10.0.2.2:8099)
```

---

## License

Released for personal use. Third-party libraries keep their own licenses
(AndroidX, Material Components, Media3, OkHttp, Glide, Room — all Apache 2.0).
