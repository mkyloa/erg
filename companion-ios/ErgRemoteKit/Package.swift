// swift-tools-version:6.0
import PackageDescription

/// Everything in Erg Remote for iOS except the SwiftUI views: accounts, Jellyfin, remote control and Seerr.
/// Kept as a package so it builds and tests with plain `swift build` / `swift test`, on macOS or Linux.
let package = Package(
	name: "ErgRemoteKit",
	platforms: [.iOS(.v17), .macOS(.v14)],
	products: [
		.library(name: "ErgRemoteKit", targets: ["ErgRemoteKit"]),
	],
	dependencies: [
		// Official Jellyfin Swift SDK 3.4.0, vendored with a one-line compile fix (see Vendor/jellyfin-sdk-swift/VENDORED.md)
		.package(path: "../Vendor/jellyfin-sdk-swift"),
	],
	targets: [
		.target(
			name: "ErgRemoteKit",
			dependencies: [.product(name: "JellyfinAPI", package: "jellyfin-sdk-swift")]
		),
		.testTarget(name: "ErgRemoteKitTests", dependencies: ["ErgRemoteKit"]),
	]
)
