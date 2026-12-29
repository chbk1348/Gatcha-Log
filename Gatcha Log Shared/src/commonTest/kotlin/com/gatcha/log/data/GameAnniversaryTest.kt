package com.gatcha.log.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

/** 주년 탭(27.60.0 시안 D) — 임박 판정 · 다음 기념일 표기 · 다이얼 위치를 고정한다. */
@OptIn(ExperimentalTime::class)
class GameAnniversaryTest {

    /** 기기 로컬 정오 — 계산이 기기 로컬 날짜 기준이라 같은 시간대로 만든다. */
    private fun at(y: Int, m: Int, d: Int) =
        LocalDate(y, m, d).atTime(LocalTime(12, 0)).toInstant(DateUtil.timeZone).toEpochMilliseconds()

    private fun info(days: Int) = AnniversaryInfo(Game.GENSHIN, 1, days, "2020-09-28", "", "", 0, "")

    @Test
    fun isSoonBoundary() {
        assertTrue(info(0).isSoon)
        assertTrue(info(60).isSoon)
        assertFalse(info(61).isSoon)
    }

    @Test
    fun nextLabelHasWeekdayAndYear() {
        // 2026-11-29 기준 엔드필드(2026-01-22 출시) 다음 기념일 = 2027-01-22 (금), D-54
        val ef = GameAnniversary.upcoming(at(2026, 11, 29)).first { it.game == Game.ENDFIELD }
        assertEquals(54, ef.daysUntil)
        assertEquals(1, ef.ordinal)
        assertEquals("01.22 (금)", ef.nextLabel)
        assertEquals("2027.01.22 (금)", ef.nextFullLabel)
        assertEquals(21, ef.nextDayOfYear)
    }

    @Test
    fun firstAnniversaryIsOneYearAfterLaunch() {
        // 실버팰리스(2026-12-14 출시) — 출시 전날 · 출시 당일에도 「0주년」이 아니라 2027-12-14 1주년.
        for (now in listOf(at(2026, 12, 13), at(2026, 12, 14))) {
            val sp = GameAnniversary.upcoming(now).first { it.game == Game.SILVER }
            assertEquals(1, sp.ordinal)
            assertEquals("2027.12.14 (화)", sp.nextFullLabel)
        }
        assertEquals(366, GameAnniversary.upcoming(at(2026, 12, 13)).first { it.game == Game.SILVER }.daysUntil)
    }

    @Test
    fun pickerShowsEveryGameWithMineFirst() {
        assertEquals(GameData.games, GameData.pickerGames(emptySet()))
        // 실버팰리스가 생기기 전에 여섯 게임을 고른 계정 — 한 목록의 끝에 이어진다.
        assertEquals(GameData.games, GameData.pickerGames(GameData.games.map { it.key }.toSet() - "silver"))
        assertEquals(listOf(Game.ZZZ, Game.SILVER, Game.GENSHIN), GameData.pickerGames(setOf("silver", "zzz")).take(3))
    }

    @Test
    fun todayIsDayZeroAndSoon() {
        val gi = GameAnniversary.upcoming(at(2026, 9, 28)).first()
        assertEquals(Game.GENSHIN, gi.game)
        assertEquals(0, gi.daysUntil)
        assertEquals(6, gi.ordinal)
        assertTrue(gi.isSoon)
        assertEquals(0, GameAnniversary.dial(listOf(gi), at(2026, 9, 28))!!.arcDays)
    }

    @Test
    fun dialNudgesNearbyDotsAndEndsArcAtNext() {
        val now = at(2026, 11, 29)
        val dial = GameAnniversary.dial(GameAnniversary.upcoming(now), now)!!
        assertEquals(Game.ENDFIELD, dial.next.game)
        assertEquals(332, dial.todayPos)
        assertEquals(54, dial.arcDays)   // 332 → 21(+365)
        assertEquals(dial.next.daysUntil, dial.arcDays)
        val pos = dial.markers.associate { it.game to it.pos }
        assertEquals(115, pos[Game.HSR])  // 04.26
        assertEquals(123, pos[Game.NTE])  // 04.29 — 3일 이내라 스타레일에서 8일 뒤로
        assertEquals("1년 다이얼 — 오늘 11월 29일. 다음 주년 엔드필드 1주년, D-54, 2027년 1월 22일 금요일", dial.a11yLabel)
        assertEquals(null, GameAnniversary.dial(emptyList(), now))
    }

    @Test
    fun nextDotStaysOnItsDateAndNudgesOverlap() {
        // 2027-04-27 — 다음 주년 이환(04.29, D-2). 스타레일(2028-04-26, 윤년 116)이 겹쳐 이환 점에서 8일 앞으로.
        val now = at(2027, 4, 27)
        val dial = GameAnniversary.dial(GameAnniversary.upcoming(now), now)!!
        assertEquals(Game.NTE, dial.next.game)
        assertEquals(116, dial.todayPos)
        val pos = dial.markers.associate { it.game to it.pos }
        assertEquals(118, pos[Game.NTE])
        assertEquals(110, pos[Game.HSR])
        assertEquals(dial.next.daysUntil, dial.arcDays)
        assertEquals(2, dial.arcDays)
        assertEquals("1년 다이얼 — 오늘 4월 27일. 다음 주년 이환 1주년, D-2, 2027년 4월 29일 목요일", dial.a11yLabel)
    }

    @Test
    fun todayDialKeepsNextDotOnToday() {
        // 2027-04-29 이환 당일 — 이환 점이 오늘 위치, 스타레일이 비킨다.
        val now = at(2027, 4, 29)
        val dial = GameAnniversary.dial(GameAnniversary.upcoming(now), now)!!
        assertEquals(Game.NTE, dial.next.game)
        val pos = dial.markers.associate { it.game to it.pos }
        assertEquals(dial.todayPos, pos[Game.NTE])
        assertEquals(110, pos[Game.HSR])
        assertEquals(0, dial.arcDays)
        assertEquals("1년 다이얼 — 오늘 4월 29일. 다음 주년 이환 1주년, 오늘, 2027년 4월 29일 목요일", dial.a11yLabel)
    }
}
