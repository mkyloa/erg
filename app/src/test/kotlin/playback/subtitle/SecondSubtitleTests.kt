package org.jellyfin.androidtv.ui.playback.subtitle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

class SecondSubtitleTests : FunSpec({
	test("lines shown together become one block without repeats or blanks") {
		secondSubtitleText(listOf("Hello", " Hello ", null, "  ", "World")) shouldBe "Hello\nWorld"
		secondSubtitleText(emptyList()) shouldBe ""
	}

	test("ASS signs and drawings are dropped, dialogue and headers stay") {
		val script = """
			Format: Layer, Start, End, Style, Text
			Dialogue: 0,0:00:01.00,0:00:02.00,Default,{\i1}Spoken{\i0} line
			Dialogue: 0,0:00:01.00,0:00:02.00,Sign,{\fad(1,1)\pos(10,20)}SHOP
			Dialogue: 0,0:00:01.00,0:00:02.00,Sign,{\move(1,2,3,4)}MOVING
			Dialogue: 0,0:00:01.00,0:00:02.00,Sign,{\p1}m 0 0 l 1 1{\p0}
		""".trimIndent()

		withoutTypesetting(script.toByteArray()).decodeToString() shouldBe script.lines().take(2).joinToString("\n")
		onlyTypesetting(script.toByteArray()).decodeToString() shouldBe (script.lines().take(1) + script.lines().drop(2)).joinToString("\n")
	}

	test("ASS scripts without typesetting are passed on untouched") {
		val script = "Dialogue: 0,0:00:01.00,0:00:02.00,Default,{\\an8\\pbo2}Up here".toByteArray()
		withoutTypesetting(script) shouldBeSameInstanceAs script
	}
})
