# Duskreel

*Stories after sundown.* An Android TV app for browsing movies and TV shows from TMDB, with local profiles and native video playback.

> **Verification status:** the Kotlin and resources compile against Android 34 and 12 unit tests pass. The app has **not** been run on an emulator or device, and the Gradle build has not been run. See [Unverified](#unverified).

## Features

- Animated splash screen, original logo and TV banner, dark theme only
- Up to 6 local profiles, no accounts. Profile selection on every launch and after the app leaves the screen
- Separate My List and viewing progress per profile
- Home: featured banner, Continue Watching, Trending Today and This Week, Latest, Popular Movies and TV, Ongoing, Airing Today, Upcoming, Top Rated (movies and TV), Genres, Recommendations, My List
- Search by title, with type, genre, year, rating and sort filters, and endless paging
- Details: synopsis, rating, genres, cast, seasons, episodes, recommendations
- Native player: play/pause, ±10 s, seek bar, resume, start over, audio track selection, fullscreen/windowed, media keys, audio focus, error and retry
- Loading, error (with retry) and empty states
- D-pad navigation with visible focus. No WebView

## Screenshots

Not captured yet: no emulator or device was available. After installing, capture them with:

```sh
mkdir -p docs/screenshots
adb exec-out screencap -p > docs/screenshots/home.png
```

Capture splash, profiles, home, search, details and player, then link them here, for example `![Home](docs/screenshots/home.png)`.

## Technology stack

| Area | Used |
|---|---|
| Language | Kotlin 2.0.21 |
| UI | Android framework Views, built in code |
| Playback | `android.media.MediaPlayer` with `SurfaceView` |
| Networking | `HttpURLConnection`, `org.json` |
| Storage | `SharedPreferences` |
| Build | Gradle 8.9, Android Gradle Plugin 8.7.3, compileSdk 34, minSdk 23 |
| Tests | JUnit 4.13.2, `org.json` 20240303 (tests only) |

The app has no third-party runtime libraries other than the Kotlin standard library.

## Prerequisites

- Android Studio (Ladybug or newer) with Android SDK 34
- JDK 17
- A free TMDB account and API key
- An Android TV emulator or device

## TMDB API key (developers only)

1. Create an account at <https://www.themoviedb.org/>, then open **Settings → API** and request a key.
2. Add it to `local.properties` in the project root (see `local.properties.example`):

   ```properties
   TMDB_API_KEY=your_key_here
   ```

Either the v3 API key or the v4 read access token works. `-PTMDB_API_KEY=...` and the `TMDB_API_KEY` environment variable are also accepted. In GitHub Actions, add a repository secret named `TMDB_API_KEY`.

The key is compiled into the APK, so end users never enter one. It is not committed to the repository, but anyone holding the APK can extract it. A production app should proxy TMDB through a server.

## Build and install

```sh
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or open the folder in Android Studio, create a TV device (**Device Manager → Add → TV**, API 34), and press Run. For a physical TV, enable developer options and USB or network debugging first.

## Project layout

```
app/src/main/java/com/duskreel/tv/
  data/   models, TMDB client and parser, filters, profile storage
  ui/     splash, profiles, home, search, details, player
app/src/test/   unit tests
```

## Playback

Every movie and episode plays the reference file <https://samplelib.com/mp4/sample-30s.mp4>. TMDB supplies metadata, not video. Resume positions are stored per title and episode even though the file is the same. A position is resumable after 3 s and until 95% watched.

The **Test video player** button appears on the home screen when no key is configured or the featured title fails to load.

## Known limitations

- **Audio selection** lists the tracks `MediaPlayer` reports. With one track, the app says there is nothing to switch to. The sample file's track layout has not been inspected, and switching has not been tested with a multi-track file.
- No subtitles, adaptive streaming (HLS/DASH setup), or playback speed.
- No video caching, so playback needs a network connection.
- Resume uses closest-frame seeking on API 26+. Older versions may land on an earlier key frame.
- TMDB text search does not support genre, rating or sort. These are applied on the device to the pages loaded, so "Highest rated" is not a global ordering during a text search.
- Home rows show the first TMDB page (about 20 titles).
- "Ongoing" means returning series with an episode aired in the last 60 days. "Latest" requires at least 20 votes.
- Next-episode logic assumes episodes are numbered 1 to N. There is no auto-play of the next episode.
- Metadata language is `en-US`. Profiles and progress stay on the device (backup disabled).

## Unverified

Nothing below has been checked at runtime:

- The Gradle/Android Studio build (the GitHub Actions workflow will exercise it on first push)
- Installation and launch on an Android TV emulator or physical device
- Screen layout, text sizing, focus order and D-pad navigation
- Live TMDB requests and images (parsing is tested against hand-written JSON)
- Playback, seeking, resume, audio tracks and fullscreen/windowed with the sample URL
- Behaviour on API 23 to 25

### Manual test checklist

- [ ] Splash animates, then profile selection appears
- [ ] Create, rename and delete profiles; lists stay separate
- [ ] Press Home, reopen: profile selection appears
- [ ] Every home row loads and can be reached with the D-pad
- [ ] Genre chips, search and each filter return sensible results
- [ ] Movie and TV details, season switching, episode playback
- [ ] Play, pause, seek, exit, resume; Continue Watching updates
- [ ] Audio button and Windowed/Fullscreen
- [ ] Disconnect the network: errors and Retry behave

## Credits

This product uses the TMDB API but is not endorsed or certified by TMDB. Sample video from samplelib.com.
