package dev.erg.remote

import dev.erg.remote.seerr.SeerrClient
import dev.erg.remote.seerr.SeerrMediaStatus
import dev.erg.remote.ui.library.formatDuration
import dev.erg.remote.ui.seerr.parseJellyfinId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class PureLogicTest {
	@Test
	fun `seerr addresses are normalized like in Erg`() {
		assertEquals("http://seerr.local:5055", SeerrClient.normalizeUrl("seerr.local:5055"))
		assertEquals("https://seerr.example.com", SeerrClient.normalizeUrl(" https://seerr.example.com/api/v1/ "))
		assertNull(SeerrClient.normalizeUrl("   "))
	}

	@Test
	fun `jellyfin ids from seerr parse with or without dashes`() {
		val id = UUID.fromString("0123abcd-4567-89ab-cdef-0123456789ab")
		assertEquals(id, parseJellyfinId("0123abcd456789abcdef0123456789ab"))
		assertEquals(id, parseJellyfinId(id.toString()))
		assertNull(parseJellyfinId("not-an-id"))
	}

	@Test
	fun `durations format as clock time`() {
		assertEquals("0:05", formatDuration(5_000))
		assertEquals("12:34", formatDuration((12 * 60 + 34) * 1000L))
		assertEquals("1:02:03", formatDuration((3600 + 2 * 60 + 3) * 1000L))
	}

	@Test
	fun `seerr status codes map to states`() {
		assertEquals(SeerrMediaStatus.AVAILABLE, SeerrMediaStatus.from(5))
		assertEquals(SeerrMediaStatus.UNKNOWN, SeerrMediaStatus.from(null))
	}
}
