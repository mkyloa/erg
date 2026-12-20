# Vendored Jellyfin Swift SDK

Source: https://github.com/jellyfin/jellyfin-sdk-swift, tag `3.4.0` (commit e69dd03). License: MPL-2.0, see `LICENSE.md`.

Changes from upstream:

- `Sources/JellyfinSocket/JellyfinSocket.swift`, line 145: `var lastError: any Error?` → `var lastError: (any Error)?`.
  Current Swift compilers (Xcode 26.x) reject the upstream spelling, so the package doesn't build as released.
- `Package.swift` drops the `GenerateAPI` plugin, the `openapi-generator` binary target and the tests.

To go back to upstream once it's fixed, replace the `.package(path: "../Vendor/jellyfin-sdk-swift")` line in
`ErgRemoteKit/Package.swift` with `.package(url: "https://github.com/jellyfin/jellyfin-sdk-swift", from: "<fixed version>")`,
change the JellyfinAPI package in `project.yml` the same way, and delete this folder.
