<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/app_banner.png" alt="erg" width="480">
</p>

# erg

A minimal Android TV client for [Jellyfin](https://jellyfin.org), with built-in [Seerr](https://github.com/seerr-team/seerr) requests.

> [!NOTE]
> erg is an unofficial client. It is not affiliated with or endorsed by the Jellyfin project.

## What it is

erg is the official [Jellyfin for Android TV](https://github.com/jellyfin/jellyfin-androidtv) app (currently based on **v0.20.0**) with the visual style of [DUNE](https://github.com/Sam42a/DUNE) re-applied on top. DUNE was a much-loved fork with a clean, minimalist look that has since been archived; erg keeps that look alive on a current, maintained base.

Starting from upstream rather than from DUNE means erg keeps the official app's player, codec handling, server sync and fixes, and can keep merging new upstream releases.

## Features

**The DUNE look**
- Centered icon toolbar, featured carousel, text library tabs
- Flat cards with a white focus ring instead of zoom
- DUNE's eight themes, dynamic backdrop colors, theme songs
- Restyled detail pages, search, login and user picker, playback overlay
- Extra home rows: Because you watched, Collections, Discover, Recently released, Watch it again, Music videos
- Pin any collection, playlist, genre or studio to the home screen (**Settings → Home → Pinned rows**)
- Gruvbox Dark theme (default), plus DUNE's themes
- Sign in by scanning a QR code: it opens your server's Quick Connect page with the code filled in

**Seerr requests**
- **Discover** in the home toolbar: trending, popular and upcoming movies and shows, plus search
- Request movies, all seasons of a show, or pick seasons; titles you already have open straight in your library
- Sign in with Jellyfin Quick Connect (approve a code on your phone) or username and password; each Jellyfin user on the TV gets their own Seerr session

**Playback**
- Choose the player in **Settings → Playback → Video player**: ExoPlayer (best for HDR and Dolby Vision) or **mpv**, which direct-plays almost any file with full ASS subtitle rendering (Android 8.0+)
- Dolby Vision profile 7 (UHD Blu-ray rips) plays as HDR10 on devices that can't decode it, instead of transcoding
- Audio and subtitle choices are remembered per series and per user, matched by language plus forced / SDH / commentary, so the next episode picks the same kind of track
- Left and right scrub right away, with thumbnails if the server has trickplay images. Tap for one step, hold to pick up speed until the whole film is a few seconds away; playback continues by itself when you stop
- Two subtitles at once: pick a **Second subtitle** in the subtitle menu and it shows at the top of the screen, remembered per series like the first
- Leave for the TV's home screen mid-video and erg opens back into it, where you left off
- YouTube trailers (on details pages and in Seerr) play in erg, up to 1080p; if YouTube can't be read they open in a YouTube app as before. Turn off in **Settings → Playback → Play trailers in erg**

**Polish**
- Crossfading carousel, animated focus states, and loading skeletons instead of spinners

## Install

erg isn't in an app store, so you install the APK yourself once; after that it updates itself. It installs alongside the official Jellyfin app and DUNE (package `dev.erg.tv`).

The newest release is always at this address:

```
https://github.com/mkyloa/erg/releases/latest/download/erg.apk
```

Use whichever way is easiest. The first time, Android asks you to allow the app doing the installing (Downloader, the file manager) to install unknown apps.

**On the TV, no computer needed.** Install the Downloader app (by AFTVnews) from the TV's app store, type the address above into it, and choose **Install** when the download finishes.

**From a USB stick.** Download the APK on a computer, copy it to a USB stick, plug the stick into the TV and open the file with a file manager app.

**With adb,** from a computer on the same network, with network debugging turned on in the TV's developer options:

```sh
adb connect <tv-ip>
adb install erg.apk
```

Older versions are on the [Releases](https://github.com/mkyloa/erg/releases) page as `erg-vX.Y.Z.apk`. You can also build the APK yourself, see [Building](#building).

Seerr is optional: set it up in **Settings → Seerr**.

Release builds check this repository's releases and offer updates (**Settings → Updates**). Android asks once to allow erg to install apps, and confirms each update.

## Building

Requirements: JDK 21 and the Android SDK (platform 37).

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew testDebugUnitTest
```

## Releasing

Push a version tag and CI builds a signed APK and publishes a GitHub release:

```sh
git tag v1.0.0 && git push origin v1.0.0
```

Versions follow [Semantic Versioning](https://semver.org): `vMAJOR.MINOR.PATCH`. The number is chosen by what the release contains since the last one:

| The release contains | Bump | Example |
| --- | --- | --- |
| Only fixes, performance work or internal changes | PATCH | `v0.2.6` → `v0.2.7` |
| A new feature, setting or screen | MINOR, PATCH back to 0 | `v0.2.7` → `v0.3.0` |
| A change that breaks existing installs: settings or sign-ins are lost, a feature is removed, or a newer server is required | MAJOR, the rest back to 0 | `v0.3.0` → `v1.0.0` |

Each release carries the APK twice: as `erg-vX.Y.Z.apk`, and the same file as `erg.apk`, which the install address above points at.

A suffix such as `v0.3.0-rc.1` publishes a pre-release, which the in-app updater and the install address both skip. Each part must stay below 100, because the Android version code is built from them.

The signing key lives outside the repo in `~/.config/erg/` and as Actions secrets (`KEYSTORE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). Keep a backup: without it, updates can't install over existing installs. To build a signed APK locally: `tools/release-local.sh 1.0.0`.

## Keeping up with upstream

The `main` branch tracks the upstream release erg is based on; `erg` carries erg's changes. To move to a newer upstream release, merge its tag into `erg`:

```sh
git remote add upstream https://github.com/jellyfin/jellyfin-androidtv.git   # first time only
git fetch upstream --tags
git merge v0.21.0   # example
```

## Credits

- [Jellyfin for Android TV](https://github.com/jellyfin/jellyfin-androidtv) by the Jellyfin contributors: the foundation of this app
- [DUNE](https://github.com/Sam42a/DUNE) by Sam42a: the visual design erg carries forward
- [Seerr](https://github.com/seerr-team/seerr): the request server erg integrates with
- [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor): reads YouTube trailers so they play in the app
- [Lucide](https://lucide.dev) (ISC): the in-app icons follow its 24px grid and 2px rounded line, and many are its glyphs

## License

GPL-2.0, like the projects it builds on. See [LICENSE](LICENSE).

The mpv engine uses [libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android). Its wrapper code is MIT, but the published package (with the bundled mpv/FFmpeg binaries) declares GPL-3.0-or-later. Upstream does not say whether its GPL-2.0 is "only" or "or later", so resolve that (or switch to a compatibly licensed mpv build) before distributing erg builds publicly.

In-app trailers use [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor), which is GPL-3.0-or-later: the same question applies. Playing YouTube outside YouTube's own apps is also against YouTube's terms of service.
