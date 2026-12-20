# Erg Remote for iOS

Native SwiftUI version of the [Android companion](../companion/README.md): sign in to Jellyfin, browse and
search the library, remote-control a TV running Erg, and discover/request titles through Seerr. Uses the
official [Jellyfin Swift SDK](https://github.com/jellyfin/jellyfin-sdk-swift) (`JellyfinAPI` 3.4.0, vendored in `Vendor/` with a one-line fix) and Erg's
Gruvbox Dark theme. iPhone, iOS 17+.

## Layout

```
ErgRemoteKit/          Swift package with everything except the UI; builds and tests with `swift test`
  Storage.swift        settings (UserDefaults) and secrets (Keychain)
  Account.swift        the signed-in account; the Jellyfin token is kept in the Keychain
  JellyfinService.swift  server discovery, Quick Connect, password sign-in, Quick Connect approval
  LibraryService.swift   libraries, continue watching, next up, folders, seasons/episodes, search, image URLs
  RemoteService.swift    sessions and the /Sessions/{id}/Playing|Command endpoints Erg listens to
  Seerr/               Swift port of Erg's SeerrClient and SeerrModels
App/Sources/           SwiftUI app (tabs: Home, Search, Remote, Discover)
project.yml            XcodeGen spec; ErgRemote.xcodeproj is generated from it and committed
```

The app does the same things as the Android companion, and hits the same Erg limitations. Those are listed in the
Android README under "What Erg needs to change".

## Build and run

Requirements: a Mac with Xcode 16 or later.

1. Open `companion-ios/ErgRemote.xcodeproj`. Xcode fetches the Jellyfin SDK package on first open.
2. Select the **ErgRemote** target → *Signing & Capabilities* → choose your team (a free Apple ID works).
   If Xcode says the bundle id is taken, change `dev.erg.remote` to something unique.
3. Plug in your iPhone (or pick a simulator) and press Run.
   On a phone, the first run needs *Settings → General → VPN & Device Management → trust your developer certificate*,
   and *Settings → Privacy & Security → Developer Mode* turned on.

With a free Apple ID the app expires after 7 days and must be re-run from Xcode; a paid developer account
gives a year and allows TestFlight.

After changing `project.yml`, regenerate the project with `xcodegen` (`brew install xcodegen`).

Core tests: `cd ErgRemoteKit && swift test`.

## Verification status

- `ErgRemoteKit` compiles and its 10 unit tests pass. That was checked on Linux with Swift 6.3, against a copy of
  the Jellyfin SDK patched to import `FoundationNetworking`, because the SDK as shipped is Apple-only. The Keychain store
  is Apple-only and wasn't compiled there.
- The SwiftUI app was only syntax-checked (`swiftc -parse`), since SwiftUI isn't available on Linux.
- The Jellyfin SDK is vendored with a one-line compile fix (see `Vendor/jellyfin-sdk-swift/VENDORED.md`).
- The `Companion / Build` GitHub Actions workflow builds the package and the app for the iOS simulator on a macOS
  runner. Its result is the first real compile of the UI.
