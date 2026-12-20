# Erg Remote

Phone companion for [Erg](../README.md), the Android TV client for Jellyfin. Kotlin + Jetpack Compose,
using the official Jellyfin Kotlin SDK (same version and toolchain as Erg), with Erg's Gruvbox Dark theme.

- **Sign in** to Jellyfin: server address (auto-discovers http/https and ports, like Erg), then Quick Connect or username/password.
- **Browse and search** the library: continue watching, next up, libraries (paged grid), shows → seasons → episodes, search.
- **Remote-control a TV running Erg**: pick a session, see what's playing, seek, play/pause, previous/next, rewind/fast-forward, stop, volume (when the TV allows it); from any title: *Play on TV*, *Play next*, *Add to queue*, *Show on TV*.
- **Seerr**: discover rows (trending, popular, upcoming), search, details, request movies and seasons (4K when your Seerr user may), watch available titles on the TV.

## Layout

```
app/src/main/kotlin/dev/erg/remote/
  data/            AccountStore, JellyfinRepository (SDK, discovery, auth), LibraryRepository, RemoteRepository
  seerr/           SeerrClient + SeerrModels, ported from Erg (app/.../seerr); keep them in sync
  ui/nav/          per-tab back stacks; each screen keeps its state while it's on the stack
  ui/login/        address → Quick Connect / password
  ui/library/      home, library grid, item details, search
  ui/remote/       remote control screen, TV picker sheet
  ui/seerr/        discover, details/requests, Seerr sign-in
  ui/theme/        Gruvbox palette (same values as Erg's colors_gruvbox.xml)
```

## How it talks to Erg

Everything goes through the Jellyfin server; the phone never connects to the TV directly.

| Phone action | Jellyfin endpoint | Erg handler |
| --- | --- | --- |
| List TVs | `GET /Sessions?controllableByUserId=…` | Erg posts capabilities (`supportsMediaControl`) at startup |
| Play now / next / last | `POST /Sessions/{id}/Playing?playCommand=…&itemIds=…` | `SocketHandler.onPlayMessage` |
| Pause, next, seek, stop… | `POST /Sessions/{id}/Playing/{command}` | `SocketHandler.onPlayStateMessage` (video), `PlaySessionSocketService` (music) |
| Volume, mute | `POST /Sessions/{id}/Command/{VolumeUp…}` / `SetVolume` | `PlaySessionSocketService` |
| Show on TV | `POST /Sessions/{id}/Command` `DisplayContent` | `SocketHandler.onDisplayContent` |

The now-playing card polls `/Sessions` every 2 s while the Remote tab is open.

Seerr sign-in uses the same Seerr endpoints as Erg (`connect.sid` cookie). The one-tap *Sign in as &lt;you&gt;*
button starts Seerr's Jellyfin Quick Connect and approves the code with the phone's own Jellyfin session
(`POST /QuickConnect/Authorize`), so no password is typed. That needs Quick Connect enabled in Jellyfin and
Seerr pointed at the same Jellyfin server; otherwise use the password option.

## What Erg needs to change (findings from reading Erg's code)

Basic remote control works with Erg as it is: play, pause/resume, seek, next/previous, rewind/fast-forward, stop,
Show on TV and volume. These gaps are on Erg's side:

1. **Play next / Add to queue replace what's playing.** `SocketHandler.onPlayMessage` ignores `PlayMessage.data.playCommand`
   and always starts playback of the sent items (via `PlaybackHelper.retrieveAndPlay`). Fix: branch on
   `PlayCommand.PLAY_NEXT` / `PLAY_LAST` and insert into or append to the current queue (the playback controller /
   `MediaManager` queue) instead of launching new playback.
2. **Pause and Unpause both toggle in the video player.** In `onPlayStateMessage`, `PAUSE`, `UNPAUSE` and
   `PLAY_PAUSE` all call `playbackController.playPause()`, so sending *Pause* to a paused video resumes it. The phone works
   around this by only sending `PlayPause`; other remotes (Jellyfin web, the official apps) may send explicit Pause/Unpause.
   Fix: check `isPlaying` / `isPaused` before toggling.
3. **Commands are only received while Erg is in the foreground.** `SocketHandler` subscribes under
   `ProcessLifecycleOwner` with `repeatOnLifecycle(RESUMED)`. If the screensaver or another app is in front, commands
   are dropped and the TV may drop out of the list. Probably fine for a TV app; documenting it.
4. **The video queue isn't reported.** `ReportingHelper` (video) doesn't send `nowPlayingQueue` with progress reports
   (the music path in `PlaySessionService` does), so the phone can only show the queue for music. Fix: include the
   playback controller's item list in `reportPlaybackStart` / `reportPlaybackProgress`.
5. **Volume only on TVs with adjustable volume.** Erg advertises volume commands only when `AudioManager.isVolumeFixed`
   is false, which is rare on HDMI boxes, so the phone hides volume there. That's correct behaviour, not a bug.
6. **Show on TV is ignored during playback** (by design in `onDisplayContent`).
7. Erg reports itself as "Jellyfin for Android TV", so the phone can't tell Erg apart from the upstream app. A distinct
   client name (for example "Erg") would let the phone show only Erg TVs. Optional.

## Building

Requirements: JDK 21 and the Android SDK (platform 37). The Gradle wrapper downloads Gradle 9.9.

```sh
cd companion
echo "sdk.dir=/path/to/Android/sdk" > local.properties   # or set ANDROID_HOME
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/erg-remote-debug.apk
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/erg-remote-release.apk (minified, debug-signed)
./gradlew :app:testDebugUnitTest
```

The release build is signed with the debug key so it installs without setup; add a real signing config before
publishing it anywhere.

## Installing on your phone

1. Build an APK (above), or download `erg-remote-android` from the latest *Companion / Build* run on the
   `companion` branch (GitHub → Actions; artifacts are kept for 14 days).
2. Either:
   - **USB**: enable *Developer options → USB debugging* on the phone, connect it, run `adb install -r app/build/outputs/apk/release/erg-remote-release.apk`; or
   - **Sideload**: copy the APK to the phone (Drive, email, `adb push`), open it, and allow *Install unknown apps* for the app you opened it from.
3. Open **Erg Remote**, enter your Jellyfin address and sign in. Have Erg open on the TV, signed in as the same user, then use the Remote tab.

The debug build installs alongside the release build (`dev.erg.remote.debug`).
