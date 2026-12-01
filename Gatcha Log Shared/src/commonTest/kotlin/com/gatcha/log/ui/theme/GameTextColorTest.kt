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

    /** 공통 무대 라벨(강조색 14% 면) · 조 칸 고름 글자(강조색 12% 면) — 강조색 전 색. */
    @Test
    fun accentTextReadableOnAccentFaces() {
        for (a in AccentPalette) {
            for (face in listOf(0.14, 0.12)) {
                val bg = mixArgb(a.color, white, 1.0 - face)
                assertTrue(contrastRatio(readableTextArgb(a.color, bg), bg) >= 4.5, "${a.label} · ${face}")
            }
        }
    }

    /** 라이브 카드 「다음」 설명 #4A5159 — 게임색 14% 면 위. */
    @Test
    fun nextDescReadableOnGameFace() {
        for (g in Game.entries) {
            val face = mixArgb(g.color, white, 0.86)
            assertTrue(contrastRatio(0xFF4A5159L, face) >= 4.5, g.name)
        }
    }

    /** GLDS 경고 글자 토큰(#9C6500) — 경고 면 #FFF4E5 위 12 Regular. Android WarningText · iOS GLGColor.warningText 와 같은 값. */
    @Test
    fun warningTextReadableOnWarningFace() {
        assertTrue(contrastRatio(0xFF9C6500L, 0xFFFFF4E5L) >= 4.5)
    }

    @Test
    fun zzzYellowOnWhite() {
        assertTrue(contrastRatio(readableTextArgb(0xFFF5A623L), white) >= 4.5)
    }
}
