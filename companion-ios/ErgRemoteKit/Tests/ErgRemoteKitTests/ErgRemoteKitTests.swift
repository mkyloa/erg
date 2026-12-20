import XCTest
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import ErgRemoteKit

final class ServerAddressTests: XCTestCase {
	func testBareHostTriesHttpsThenDefaultPorts() {
		XCTAssertEqual(
			JellyfinService.candidates(for: "jellyfin.local").map(\.absoluteString),
			["https://jellyfin.local", "http://jellyfin.local:8096", "https://jellyfin.local:8920", "http://jellyfin.local"]
		)
	}

	func testHostWithPortKeepsPort() {
		XCTAssertEqual(
			JellyfinService.candidates(for: " 192.168.1.5:8096/ ").map(\.absoluteString),
			["https://192.168.1.5:8096", "http://192.168.1.5:8096"]
		)
	}

	func testFullURLIsUsedAsIs() {
		XCTAssertEqual(JellyfinService.candidates(for: "http://nas:8096/jellyfin").map(\.absoluteString), ["http://nas:8096/jellyfin"])
		XCTAssertEqual(JellyfinService.candidates(for: "  "), [])
	}
}

final class SeerrTests: XCTestCase {
	func testAddressNormalizationMatchesErg() {
		XCTAssertEqual(SeerrClient.normalize("seerr.local:5055"), "http://seerr.local:5055")
		XCTAssertEqual(SeerrClient.normalize(" https://seerr.example.com/api/v1/ "), "https://seerr.example.com")
		XCTAssertNil(SeerrClient.normalize("   "))
	}

	func testSessionCookieIsExtracted() {
		let response = HTTPURLResponse(
			url: URL(string: "http://seerr")!,
			statusCode: 200,
			httpVersion: nil,
			headerFields: ["Set-Cookie": "connect.sid=s%3Aabc.def; Path=/; Expires=Wed, 21 Oct 2026 07:28:00 GMT; HttpOnly"]
		)!
		XCTAssertEqual(SeerrClient.sessionCookie(from: response), "connect.sid=s%3Aabc.def")
	}

	func testJellyfinIDs() {
		XCTAssertEqual(normalizedJellyfinID("0123ABCD-4567-89ab-cdef-0123456789ab"), "0123abcd456789abcdef0123456789ab")
		XCTAssertNil(normalizedJellyfinID("nope"))
	}

	func testSeasonStatusFromMediaInfoAndRequests() throws {
		let json = """
		{
		  "id": 1399, "name": "Show", "firstAirDate": "2011-04-17", "someUnknownField": true,
		  "seasons": [{"seasonNumber": 0}, {"seasonNumber": 1}, {"seasonNumber": 2}, {"seasonNumber": 3}],
		  "mediaInfo": {
		    "status": 4,
		    "seasons": [{"seasonNumber": 1, "status": 5}],
		    "requests": [{"id": 9, "status": 1, "is4k": false, "seasons": [{"seasonNumber": 2}]}]
		  }
		}
		"""
		let details = try JSONDecoder().decode(SeerrDetails.self, from: Data(json.utf8))
		XCTAssertEqual(details.year, "2011")
		XCTAssertEqual(details.status, .partiallyAvailable)
		XCTAssertEqual(details.requestableSeasons.map(\.seasonNumber), [1, 2, 3])
		XCTAssertEqual(details.seasonStatus(1), .available)
		XCTAssertEqual(details.seasonStatus(2), .pending)
		XCTAssertEqual(details.missingSeasons().map(\.seasonNumber), [3])
		XCTAssertEqual(details.missingSeasons(is4K: true).map(\.seasonNumber), [1, 2, 3])
	}

	func testPermissions() {
		let admin = SeerrUser(id: 1, permissions: SeerrPermission.admin)
		let plain = SeerrUser(id: 2, permissions: 32)
		XCTAssertTrue(admin.canRequest4K(isMovie: true))
		XCTAssertFalse(plain.canRequest4K(isMovie: false))
	}
}

final class FormattingTests: XCTestCase {
	func testDurations() {
		XCTAssertEqual(formatDuration(5), "0:05")
		XCTAssertEqual(formatDuration(754), "12:34")
		XCTAssertEqual(formatDuration(3723), "1:02:03")
		XCTAssertEqual(seconds(fromTicks: 600_000_000), 60)
	}

	func testAccountRoundTripKeepsTokenInSecrets() {
		let settings = MemoryStore(), secrets = MemoryStore()
		let store = AccountStore(settings: settings, secrets: secrets)
		let account = Account(serverURL: URL(string: "https://jf.example")!, serverName: "Home", userID: "u1", userName: "me", accessToken: "t0k")
		store.save(account)
		XCTAssertEqual(store.load(), account)
		XCTAssertEqual(secrets.string("access_token"), "t0k")
		XCTAssertNil(settings.string("access_token"))
		store.clear()
		XCTAssertNil(store.load())
		XCTAssertEqual(store.lastServerAddress, "https://jf.example")
	}
}
