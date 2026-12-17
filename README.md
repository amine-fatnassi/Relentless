<p align="center">
  <img src="docs/banner.png" alt="Relentless — Music that never stops" width="100%">
</p>

<p align="center">
  <a href="https://github.com/amine-fatnassi/Relentless/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/amine-fatnassi/Relentless?color=3ddc84&label=release"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white">
  <img alt="Media3" src="https://img.shields.io/badge/Media3-ExoPlayer-073042">
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue"></a>
</p>

**Relentless** is a fast, clean YouTube Music client for Android. It plays the full YouTube Music catalogue, with your account and library. You also get synced lyrics, music videos, offline downloads, your phone's own music files, smarter radio, and stats on what you listen to. There are no ads, and no background-play paywall.

<p align="center">
  <a href="https://github.com/amine-fatnassi/Relentless/releases/latest"><b>⬇ Download the latest APK</b></a>
</p>

---

## Screenshots

| Launch | Home | Player | Lyrics |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/loading.png" width="200"> | <img src="docs/screenshots/home.png" width="200"> | <img src="docs/screenshots/player.png" width="200"> | <img src="docs/screenshots/lyrics.png" width="200"> |

| Music video | Up next | Search | Album |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/video.png" width="200"> | <img src="docs/screenshots/upnext.png" width="200"> | <img src="docs/screenshots/search.png" width="200"> | <img src="docs/screenshots/album.png" width="200"> |

| Downloads | Stats | Dark · Home | Dark · Player |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/downloads.png" width="200"> | <img src="docs/screenshots/stats.png" width="200"> | <img src="docs/screenshots/home-dark.png" width="200"> | <img src="docs/screenshots/player-dark.png" width="200"> |

---

## Features

### 🎵 Listening
- **The whole YouTube Music catalogue:** songs, albums, artists, playlists, mixes and music videos.
- **Background playback**, with media notification and lock-screen controls (Media3 `MediaSessionService`).
- **Player, laid out like YouTube Music**
  - Tap a **singer's name** to open their page.
  - A **Song / Video** switch at the top. The cover and the music video share the same square; the video plays muted, kept in step with the audio.
  - **Swipe the cover sideways** to skip to the next or previous song; **swipe down** anywhere to close the player.
  - A slim progress bar you can tap or drag; the handle grows and the time follows your finger.
  - A single **play-order button** that cycles through *in order → shuffle → repeat all → repeat one*.
  - **Up next · Lyrics · Related** at the bottom. Swipe them up (or tap one) to see:
    - the queue or mix that's playing; tap any song to jump to it;
    - lyrics that scroll along with the song;
    - YouTube Music's related songs, mixes, albums and artists.
  - The sheet follows your finger and keeps the speed of a flick; pull down from the top of a list to close it.
- **Volume booster:** a *Boost* tab takes the music past the phone's maximum, up to 200% (+15 dB), for Relentless only. Up to 140% is the safe zone; going further asks you to accept the risk and shows warnings. The tab says *Active* while boosted music plays. After a restart, or when headphones connect, it drops back to the safe zone.
- **Synced lyrics:** YouTube Music's own lyrics first, then [LRCLIB](https://lrclib.net), then plain text. Lyrics are cached on the phone.
- **Search like YouTube Music**
  - Results open on **All** (YouTube's top result first, videos included); the Songs, Videos and other filters keep loading as you scroll.
  - With nothing typed, it shows your recent searches and songs recommended from what you've been playing.
  - While you type, matching past searches and YouTube's suggestions; the ↖ arrow copies one into the box. Search history stays on the phone.
- **Pick several songs at once:** long-press a song in a playlist, album, artist page or Downloads, tap more, then Play next, Queue, Download, Add to playlist or Remove them together. With one song picked, *More* opens its full menu (Start radio, Go to artist, …).
- **Edit your own playlists:** drag the ≡ handle to reorder songs, or remove songs (pick them and *Remove*, or *Remove from playlist* in a song's menu, also from the player while it plays). Changes show at once and keep saving to YouTube Music even if you leave the page right away.
- **Manage playlists:** long-press a playlist for its menu (play, shuffle, queue, download, delete); *Select several* picks more to play, download or delete together. Your own are deleted from YouTube Music (after asking); others only leave your library.
- **Home like YouTube Music:** songs in swipeable columns with *Play all*, your library as big playable cards, and *Today's hits*.
- **Search your library**, and **pull down to refresh** Home, Library, albums, playlists and artist pages.
- **New playlist:** create a private playlist from Library, or from *Add to playlist* with the songs already in it.
- **Add to playlist:** long-press in the list to add to several playlists at once.
- **Last played first:** the playlist or album you last played from moves to the top of your Library, Downloads and *Add to playlist* lists.

### 📻 Smarter radio
Radio starts from YouTube's own radio for the song (`RDAMVM…`). Relentless then reshapes it using your own listening history, all kept on the phone:
- **Fresh:** songs you heard in the last 4 hours are left out.
- **Spread out:** at most 3 songs per artist, and never the same artist twice in a row.
- **Yours mixed in:** songs you often play together with the seed song are blended in, about 2 in every 5.
- The radio keeps extending itself as you get near the end of the queue.

Each of these can be switched off in Settings.

### ⬇️ Offline
- **Downloads** for single songs, or *Download all* for a whole album or playlist. Downloads are fetched in 1 MB range pieces, which gets around googlevideo's throttling.
  - **Songs already saved are never downloaded twice.** A playlist that shares songs with one you downloaded before only fetches the new ones.
  - A playlist or album that's downloading shows a **progress ring** on its row and card everywhere, and a check once it's done. Songs that failed to download don't keep it spinning: they're listed inside it, to retry with a tap.
  - The download notification shows **how many songs are left**, counting down as each one is saved.
  - **Cancel download** stops a playlist or album part way; the songs already saved stay.
  - **Cover art is saved with your downloads**, so it shows offline too.
- **Offline, your music as it was last online.** Home, your library, playlists, albums and artist pages are kept on the phone as you browse. With no connection they show as you last saw them, under a *No internet* notice, and refresh by themselves once you're back online. Stats work offline too.
  - In Library, the Playlists, Albums and Artists tabs show what you've downloaded.
  - Tapping a song that isn't downloaded says so instead of trying to play it; playing a playlist offline queues just its downloaded songs.
  - *Open Downloads when offline* in Settings takes you to Downloads instead when the connection drops.
- **Downloads tab**
  - A search bar at the top filters the songs and groups.
  - Songs are grouped by **Songs · Playlists · Albums · Artists**, each showing how many it holds, and each group opens its own page.
  - **Music files on your phone** appear under *On this device*. They're read from the system media library and play straight from the file.
- **Offline search:** with no connection, the Search tab looks through your downloads and phone music instead.

### 🔄 Updates
- Relentless **checks this repository's releases** each time it starts. When there's a newer version, a slim bar appears above the player (no popup): ⓘ shows what's new, ✕ hides it until next time.
- *Download* downloads the new APK and opens Android's installer. Your sign-in, settings, history and downloads are kept, because it's the same app signed with the same key.
- You can also check for updates from Settings.
- Version 1.0.0 doesn't have the updater yet, so if you're on it, install 1.1.0 by hand once. Updates are automatic from then on.

### 👤 Your account
- **Sign in to YouTube Music** inside the app, then pick which **channel / brand account** to use.
- Your **library, playlists, liked music and listening history** come from your account. Library opens on your playlists.
- **Playlist suggestions:** your own playlists show related songs that you can add with one tap.
- **Sign out everywhere:** this also clears the cookies, storage and cache of the sign-in page inside the app.

### 📊 Stats
All computed on your phone from your play history:
- time listened, plays, songs, artists and your day streak;
- a daily chart, **favourite artists** and **most played** songs;
- **When you listen:** a 24-hour chart and your peak hour;
- week, month, year and all-time ranges.


### ⚙️ Settings
Theme, data saver (smaller audio), fresh radio, your music in radio, open Downloads when offline, keep listening history, clear history, clear the play cache, switch channel, and sign out.

---

## How it works

### Getting a playable stream
1. **The fast path:** Relentless asks YouTube directly for an audio link (the *visionOS* client), which usually answers at once.
2. **The fallback:** if that link is missing or refused, it uses [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) instead.
3. **Chunked reads:** googlevideo slows down long single requests, so every stream is read in 1 MB `&range=` pieces and stitched back together.

### Recovering from a refused link (HTTP 403)
Stream links expire, and YouTube sometimes refuses them partway through a song. When that happens:
- the refused piece is recognised, and the dead link is dropped;
- a **new link in the same audio format** is fetched before playback continues, so cached bytes still match;
- the song resumes **from the same position**;
- a song whose fast link was refused goes straight to the fallback next time, and fast links are paused for 30 minutes.

The format chosen for each song is remembered across restarts. This means switching data saver never mixes two formats in one cached file.

### Caching
- A **play cache** (up to 512 MB, least-recently-used out first) holds what you've listened to.
- A separate **download cache** holds what you've saved.
- The player reads downloads first, then the play cache, then the network. Phone files go straight to the file.

---

## Tech stack

| Area | Technology |
|---|---|
| Language | **Kotlin 2.4**, coroutines and Flow |
| UI | **Jetpack Compose**, Material 3, a custom design system (`Rl.colors` / `Rl.type`, spacing, radius and motion tokens) |
| Playback | **AndroidX Media3 1.11**: ExoPlayer, MediaSession and MediaSessionService, CacheDataSource, DownloadManager |
| YouTube Music | **InnerTube** (`WEB_REMIX`) API client written for this app |
| Stream links | Direct client links, with **NewPipeExtractor 0.26** as the fallback |
| Networking | **OkHttp 5**, with a chunked-range interceptor |
| Serialization | **kotlinx.serialization** (JSON) |
| Images | **Coil 3** |
| Lyrics | YouTube Music lyrics and **LRCLIB** synced lyrics |
| Phone music | **MediaStore** audio, `READ_MEDIA_AUDIO` |
| Storage | SharedPreferences stores, a JSON-lines play history, Media3 SimpleCache |
| Launch | AndroidX **SplashScreen**, plus an animated Compose loader |
| Build | Gradle 9.8 (Kotlin DSL), AGP 9.4, R8 minify and resource shrinking, core-library desugaring |
| Min / target SDK | 26 (Android 8.0) / 36 |

### Project layout
```
app/src/main/java/com/relentless/music/
├── App.kt                  # AppGraph: the app's single shared services (HTTP, caches, stores, player)
├── MainActivity.kt         # Tabs, page stack, theme, offline switch, launch loader
├── data/
│   ├── yt/                 # InnerTube client, YouTube Music API, response parsing
│   ├── stream/             # StreamResolver (direct → NewPipe), ChunkedStreams interceptor
│   ├── history/            # Play history, stats, radio arrangement
│   ├── local/              # Music files on the phone (MediaStore)
│   ├── lyrics/             # Synced and plain lyrics
│   ├── library/            # Saved (downloaded) albums and playlists
│   ├── account/  settings/ # Sign-in state, app settings
│   └── Network.kt          # Online/offline state
├── playback/               # PlaybackService (MediaSession), PlayerConnection
├── download/               # Media3 downloads and their service
└── ui/
    ├── screens/            # Home, Search, Library, Downloads, Stats, Player, Settings, …
    ├── components/         # Shared UI: song rows, shelves, song menu, launch loader
    └── theme/              # Colours, type, spacing, motion
```

---

## Build it yourself

You need **Android Studio** (or JDK 17+) and the Android SDK.

```bash
git clone https://github.com/amine-fatnassi/Relentless.git
cd Relentless
./gradlew assembleDebug           # app/build/outputs/apk/debug/app-debug.apk
```

**Release builds** are signed when a `keystore.properties` file exists in the project root. It is kept out of git:
```properties
storeFile=/path/to/your-release.jks
storePassword=…
keyAlias=…
keyPassword=…
```
```bash
./gradlew assembleRelease         # app/build/outputs/apk/release/app-release.apk
```
Without that file, the release APK is built unsigned.

---

## Credits

- Parts of the stream handling, radio logic and music-video matching are adapted from **[Prism](https://github.com/amine-fatnassi/Prism)** (GPL-3.0).
- **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** (GPL-3.0) provides the fallback stream links.
- [yt-dlp's EJS solver](https://github.com/yt-dlp/ejs) (Unlicense), with [meriyah](https://github.com/meriyah/meriyah) and [astring](https://github.com/davidbonnet/astring), unlocks age-restricted and Premium-only songs.
- **[LRCLIB](https://lrclib.net)** provides synced lyrics.

## Disclaimer

Relentless is an independent project. It is not affiliated with, endorsed by or connected to YouTube or Google. *YouTube* and *YouTube Music* are trademarks of Google LLC. Use it in line with the terms of the services you sign in to.

## License

Relentless is free software, licensed under the **[GNU General Public License v3.0](LICENSE)**.
