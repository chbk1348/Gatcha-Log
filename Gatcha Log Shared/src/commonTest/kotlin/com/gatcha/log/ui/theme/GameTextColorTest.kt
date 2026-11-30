package com.gatcha.log.ui.theme

import com.gatcha.log.data.Game
import kotlin.test.Test
import kotlin.test.assertTrue

/** 글자용 짙은 게임색 — 게임색 전부 × 글자가 얹히는 면(흰 바탕 · 14% 게임색 면 · 히어로 강조색 10% 패널)에서 대비 4.5 이상. */
class GameTextColorTest {
    private val white = 0xFFFFFFFFL

    @Test
    fun everyGameColorReadableOnEveryFace() {
        val fails = mutableListOf<String>()
        for (g in Game.entries) {
            val faces = buildList {
                add("흰 바탕" to white)
                add("14% 면" to mixArgb(g.color, white, 0.86))
                AccentPalette.forEach { add("히어로 패널(${it.label})" to mixArgb(it.color, white, 0.90)) }
            }
            for ((name, face) in faces) {
                val ratio = contrastRatio(readableTextArgb(g.color, face), face)
                if (ratio < 4.5) fails += "${g.name} · $name = $ratio"
            }
        }
        assertTrue(fails.isEmpty(), fails.joinToString("\n"))
    }

    @Test
    fun zzzYellowOnWhite() {
        assertTrue(contrastRatio(readableTextArgb(0xFFF5A623L), white) >= 4.5)
    }
}
