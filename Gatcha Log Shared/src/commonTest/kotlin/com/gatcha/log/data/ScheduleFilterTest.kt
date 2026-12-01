package com.gatcha.log.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 일정 탭 게임 드롭다운 — 메뉴 목록 · 원천 거르기 · 0건 판정. */
class ScheduleFilterTest {

    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun banner(game: Game, endDays: Long) =
        GachaBanner(game = game.displayName, name = "p", endMillis = if (endDays == 0L) 0L else now + endDays * day, startMillis = now - 7 * day)

    private fun event(game: Game, endDays: Long) = GameEvent(game = game.displayName, name = "e", endMillis = now + endDays * day)

    @Test
    fun 메뉴에는_4주_안_일정이나_종료_미정_픽업이_있는_게임만_게임_순서로() {
        val banners = listOf(banner(Game.HSR, 0), banner(Game.GENSHIN, 5))   // 스타레일은 종료 미정
        val events = listOf(event(Game.ZZZ, 60))                              // 4주 밖 — 12/01 부터 보드가 4주 뒤 일정 있는 주도 이어 붙여 메뉴에도 든다
        val games = ScheduleLogic.scheduleGames(banners, events, emptyList(), "all", now)
        assertEquals(listOf(Game.GENSHIN, Game.HSR, Game.ZZZ), games)
    }

    @Test
    fun 먼_종료일_이벤트도_메뉴에_든다() {
        // 2099 종료 — 보드와 같은 규칙(앞 4주 + 일정 있는 주)이라 빈 주 수천 개 없이 메뉴에 든다(12/01).
        val events = listOf(event(Game.GENSHIN, 5), GameEvent(game = Game.ZZZ.displayName, name = "z", endMillis = 4_070_908_800_000L))
        assertEquals(listOf(Game.GENSHIN, Game.ZZZ), ScheduleLogic.scheduleGames(emptyList(), events, emptyList(), "all", now))
    }

    @Test
    fun 종료_미정_이벤트도_메뉴와_빈_상태에_든다() {
        val events = listOf(event(Game.GENSHIN, 3), GameEvent(game = Game.WUWA.displayName, name = "u", endMillis = 0L))
        assertEquals(listOf(Game.GENSHIN, Game.WUWA), ScheduleLogic.scheduleGames(emptyList(), events, emptyList(), "all", now))
        val s = ScheduleLogic.sourcesFor(emptyList(), events, emptyList(), Game.WUWA.key)
        val weeks = buildWeeks(ScheduleLogic.buildSchedule(s.banners, s.events, s.challenges), now)
        assertFalse(ScheduleLogic.isSelectedEmpty(Game.WUWA.key, weeks, emptyList(), ScheduleLogic.undatedEntries(s.events, s.challenges)))
    }

    @Test
    fun 일정_있는_게임이_하나뿐이면_전체에선_빈_목록_고른_게임은_남긴다() {
        val events = listOf(event(Game.GENSHIN, 3))
        assertTrue(ScheduleLogic.scheduleGames(emptyList(), events, emptyList(), "all", now).isEmpty())
        // 새로고침 뒤 0건이 된 스타레일 — 메뉴에서 사라지지 않는다.
        assertEquals(listOf(Game.GENSHIN, Game.HSR), ScheduleLogic.scheduleGames(emptyList(), events, emptyList(), Game.HSR.key, now))
    }

    @Test
    fun 원천_3종을_고른_게임_것만_남긴다() {
        val banners = listOf(banner(Game.GENSHIN, 5), banner(Game.HSR, 5))
        val events = listOf(event(Game.GENSHIN, 3), event(Game.ZZZ, 3))
        val challenges = listOf(GameChallenge(game = Game.HSR.displayName, name = "c", typeName = "t", endMillis = now + day))
        val s = ScheduleLogic.sourcesFor(banners, events, challenges, Game.HSR.key)
        assertEquals(listOf(Game.HSR.displayName), s.banners.map { it.game })
        assertTrue(s.events.isEmpty())
        assertEquals(1, s.challenges.size)
        assertEquals(ScheduleSources(banners, events, challenges), ScheduleLogic.sourcesFor(banners, events, challenges, "all"))
    }

    @Test
    fun 고른_게임이_0건이면_빈_상태_전체는_아니다() {
        val s = ScheduleLogic.sourcesFor(emptyList(), listOf(event(Game.GENSHIN, 3)), emptyList(), Game.HSR.key)
        val weeks = buildWeeks(ScheduleLogic.buildSchedule(s.banners, s.events, s.challenges), now)
        assertTrue(ScheduleLogic.isSelectedEmpty(Game.HSR.key, weeks, ScheduleLogic.undatedPickups(s.banners)))
        assertFalse(ScheduleLogic.isSelectedEmpty("all", buildWeeks(emptyList(), now), emptyList()))
        // 종료 미정 픽업만 있어도 0건이 아니다(콜라보 블록이 선다).
        assertFalse(ScheduleLogic.isSelectedEmpty(Game.HSR.key, weeks, listOf(banner(Game.HSR, 0))))
    }
}
