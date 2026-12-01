package com.gatcha.log.data.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FullRankFxTest {

    @Test
    fun fullRankIsSixOrMore() {
        assertFalse(isFullRank(-1))   // 비공개
        assertFalse(isFullRank(0))
        assertFalse(isFullRank(5))
        assertTrue(isFullRank(6))
        assertTrue(isFullRank(9))
    }

    @Test
    fun shineOnlyForTopRarityFullRank() {
        assertTrue(hasFullRankShine(5, 6))
        assertFalse(hasFullRankShine(4, 6))   // 4성 · A급 풀돌파는 빛 없음
        assertFalse(hasFullRankShine(5, 5))
        assertFalse(hasFullRankShine(5, -1))  // 비공개
        assertTrue(hasFullRankShine(5, 9))    // 넘쳐도 풀돌파
    }

    @Test
    fun boundariesAndNegativeClock() {
        assertEquals(0L, fullRankShineWaitMs(6400))     // 들어오는 순간
        assertEquals(7040L, fullRankShineWaitMs(7360))  // 빠져나간 순간 → 다음 주기 6400 까지
        assertEquals(0f, fullRankMoteAlpha(0, 2600L + 4800))   // 입자 끝은 투명
        assertEquals(-1f, fullRankMoteRise(0, 2600L + 4800))
        // 음수 시계도 주기로 접는다(-1120 ≡ 6880).
        assertEquals(0.5f, fullRankShineSweep(-1120), 0.01f)
        assertEquals(0f, fullRankShineSweep(-1600))
        assertEquals(6400L, fullRankShineWaitMs(-8000))
        assertEquals(0f, fullRankHeroSweep(-1))
        assertEquals(-1f, fullRankMoteRise(0, -1))
        assertEquals(0f, fullRankMoteAlpha(0, -1))
    }

    @Test
    fun listSweepRunsOnlyIn80To92Percent() {
        assertEquals(0f, fullRankShineSweep(0))
        assertEquals(0f, fullRankShineSweep(6400))
        assertEquals(0.5f, fullRankShineSweep(6880), 0.01f)          // 구간 한가운데
        assertEquals(0.5f, fullRankShineSweep(8000 + 6880), 0.01f)   // 다음 주기도 같다
        assertEquals(0f, fullRankShineSweep(7360))
        assertEquals(6400L, fullRankShineWaitMs(0))
        assertEquals(0L, fullRankShineWaitMs(7000))
        assertEquals(6900L, fullRankShineWaitMs(7500))
    }

    @Test
    fun heroFxStartsAfterElementFxAndEnds() {
        assertEquals(0f, fullRankHeroSweep(2600))
        assertTrue(fullRankHeroSweep(3300) > 0f)
        assertEquals(0f, fullRankHeroSweep(4000))
        assertEquals(-1f, fullRankMoteRise(0, 2600))
        assertEquals(0.5f, fullRankMoteRise(0, 2600 + 2400), 0.01f)
        assertEquals(0.85f, fullRankMoteAlpha(0, 2600 + 960), 0.01f)
        assertEquals(-1f, fullRankMoteRise(FULL_RANK_MOTES - 1, FULL_RANK_HERO_END_MS.toLong()))
        assertEquals(10400, FULL_RANK_HERO_END_MS)
    }
}
