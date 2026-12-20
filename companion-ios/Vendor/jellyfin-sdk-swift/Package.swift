// swift-tools-version:6.0
import PackageDescription

// Vendored copy of the official Jellyfin Swift SDK, tag 3.4.0 (https://github.com/jellyfin/jellyfin-sdk-swift),
// MPL-2.0 (LICENSE.md). One change: Sources/JellyfinSocket/JellyfinSocket.swift declares
// `var lastError: (any Error)?` instead of `any Error?`, which current Swift compilers reject.
// The API-generator plugin and its binary are left out. Switch back to the upstream package once fixed there.
let package = Package(
	name: "JellyfinAPI",
	platforms: [.iOS(.v16), .macCatalyst(.v16), .macOS(.v13), .watchOS(.v9), .tvOS(.v16)],
	products: [
		.library(name: "JellyfinAPI", targets: ["JellyfinAPI"]),
	],
	dependencies: [
		.package(url: "https://github.com/kean/Get", from: "2.1.6"),
		.package(url: "https://github.com/apple/swift-nio-transport-services.git", from: "1.17.2"),
	],
	targets: [
		.target(
			name: "JellyfinAPI",
			dependencies: [
				.product(name: "Get", package: "Get"),
				.product(name: "NIOTransportServices", package: "swift-nio-transport-services"),
			],
			path: "Sources"
		),
	]
)
