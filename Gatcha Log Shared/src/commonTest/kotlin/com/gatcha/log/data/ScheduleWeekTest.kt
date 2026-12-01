package com.gatcha.log.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

/**
 * 일정 탭 2.0 주간 보드 — **빈 주도 남긴다** 를 테스트로 굳힌다.
 * 눈으로는 잘 안 보이는데 틀리면 화면이 조용히 거짓말을 한다.
 */
@OptIn(ExperimentalTime::class)
class ScheduleWeekTest {

    private val day = 86_400_000L
    /** 기준 시각은 고정값으로 둔다 — currentTimeMillis 에 기대면 주 경계에서 테스트가 흔들린다. */
    private val now = 1_800_000_000_000L

    private fun entry(target: Long, start: Boolean = false, kind: String = "이벤트", sub: String = "") =
        ScheduleEntry(
            gameKey = "genshin", gameShort = "원신", colorArgb = 0xFF4F8EF7L,
            kind = kind, title = "t", sub = sub, target = target, isStart = start,
        )

    // ---------------------------------------------------------------- 주 묶기

    @Test
    fun 요청한_주_수만큼_항상_돌려준다() {
        // 일정이 하나도 없어도 주 자체는 남는다 — "이번 주는 한가하다"도 정보다.
        val weeks = buildWeeks(emptyList(), now, weeks = 4)
        assertEquals(4, weeks.size)
        assertTrue(weeks.all { it.entries.isEmpty() })
    }

    @Test
    fun 각_주는_일곱_칸이다() {
        buildWeeks(emptyList(), now).forEach { assertEquals(7, it.days.size) }
    }

    @Test
    fun 첫_주_라벨은_이번_주_다음은_다음_주() {
        val weeks = buildWeeks(emptyList(), now, weeks = 3)
        assertEquals("이번 주", weeks[0].label)
        assertEquals("다음 주", weeks[1].label)
        assertTrue(weeks[2].label.endsWith("주"))
    }

    /** 기기 로컬 정오 — 주 계산이 기기 로컬 날짜 기준이라 같은 시간대로 만든다. */
    private fun at(y: Int, m: Int, d: Int) =
        LocalDate(y, m, d).atTime(LocalTime(12, 0)).toInstant(DateUtil.timeZone).toEpochMilliseconds()

    @Test
    fun 주_라벨은_올해가_아니면_연도를_붙인다() {
        // 2026-11-04(수) 기준 — 셋째 주는 11/15 주, 올해라 연도 없음.
        val nowNov = at(2026, 11, 4)
        assertEquals("11월 15일 주", buildWeeks(emptyList(), nowNov, weeks = 3)[2].label)
        // 다음 해 — 2027-01-03(일) 주.
        val next = listOf(entry(at(2027, 1, 5)))
        assertEquals("2027년 1월 3일 주", buildWeeks(next, nowNov, scheduleWeekCount(next, nowNov)).last().label)
        // 연말 걸침 — 2026-12-27(일)~2027-01-02 주는 시작일 연도(올해)라 연도 없음, 보조 범위는 그대로.
        val nowDec = at(2026, 12, 10)
        val cross = buildWeeks(emptyList(), nowDec, weeks = 4)[3]
        assertEquals("12월 27일 주", cross.label)
        assertEquals("12/27 – 1/2", cross.rangeLabel)
    }

    @Test
    fun 오늘은_첫_주_안에_있다() {
        val weeks = buildWeeks(emptyList(), now)
        assertEquals(1, weeks[0].days.count { it.isToday })
    }

    @Test
    fun 항목은_속한_주에_한_번만_들어간다() {
        // 주 수를 넉넉히 준다 — 기준일이 무슨 요일이냐에 따라 +9일이 2주 안에 안 들어올 수 있다.
        val a = entry(now + 2 * day)
        val b = entry(now + 9 * day)
        val weeks = buildWeeks(listOf(a, b), now, weeks = 4)
        val all = weeks.flatMap { it.entries }
        assertEquals(2, all.size)
        // 같은 항목이 두 주에 겹쳐 들어가지 않는다.
        assertEquals(all.size, all.distinct().size)
        // 각 항목은 자기 target 이 속한 주에만.
        weeks.forEach { w ->
            val end = w.startMillis + 7 * day
            assertTrue(w.entries.all { it.target in w.startMillis until end })
        }
    }

    @Test
    fun 지난_항목은_버린다() {
        val past = entry(now - 3 * day)
        val weeks = buildWeeks(listOf(past), now)
        assertTrue(weeks.flatMap { it.entries }.isEmpty())
    }

    @Test
    fun 그날_점은_게임색이고_최대_세개() {
        val t = now + day
        val many = listOf(
            entry(t).copy(colorArgb = 0x1L), entry(t).copy(colorArgb = 0x2L),
            entry(t).copy(colorArgb = 0x3L), entry(t).copy(colorArgb = 0x4L),
            entry(t).copy(colorArgb = 0x1L),   // 중복
        )
        val dots = buildWeeks(many, now)[0].days.first { it.dotColors.isNotEmpty() }.dotColors
        assertTrue(dots.size <= 3)
        assertEquals(dots.size, dots.distinct().size)
    }

    // ---------------------------------------------------------------- 표식

    @Test
    fun 시작과_마감이_갈린다() {
        assertEquals(ScheduleMark.END, entry(now + day).mark())
        assertEquals(ScheduleMark.START, entry(now + day, start = true).mark())
    }

    // ---------------------------------------------------------------- 시작 항목

    @Test
    fun 같은_날_시작하는_픽업은_한_줄로_묶는다() {
        // 페이즈마다 캐릭터가 둘씩이면 줄이 두 배가 되어 주간 목록이 넘친다.
        val s = now + 3 * day
        val banners = listOf(
            GachaBanner(game = "원신", name = "에스코피에", startMillis = s, endMillis = s + 20 * day, version = "6.6", lineup = listOf("가")),
            GachaBanner(game = "원신", name = "느비예트", startMillis = s, endMillis = s + 20 * day, version = "6.6", lineup = listOf("나")),
        )
        val out = buildStartEntries(banners, now)
        assertEquals(1, out.size)
        assertTrue(out[0].isStart)
        assertEquals(ScheduleMark.START, out[0].mark())
        assertEquals("4성 캐릭터  가 · 나", out[0].sub)
    }

    @Test
    fun 이미_시작한_픽업은_시작_줄을_만들지_않는다() {
        val banners = listOf(
            GachaBanner(game = "원신", name = "진행중", startMillis = now - day, endMillis = now + 10 * day),
        )
        assertTrue(buildStartEntries(banners, now).isEmpty())
    }

    // ---------------------------------------------------------------- 픽업 캐릭터명

    @Test
    fun 픽업_줄은_5성을_빼고_종류별_한_줄씩() {
        // 원신 7.1 실측(10/1) 모양 — 배너 셋이 같은 날 끝나고, 4성은 배너끼리 겹친다.
        // lineup 은 파서가 이미 5성을 뺀 목록이다(5성은 줄의 초상이 보여 준다).
        val e = now + 10 * day
        fun g(name: String, banner: String, type: String, lineup: List<String>) = GachaBanner(
            game = "원신", name = name, type = type, startMillis = now - day, endMillis = e, version = "7.1",
            bannerName = banner, lineup = lineup,
        )
        val banners = listOf(
            g("베스나", "캐릭터 기원", "character", listOf("디오나", "파루잔", "중운")),
            g("보댜니차", "캐릭터 기원 2", "character", listOf("디오나", "파루잔", "중운")),
            g("나비의 우화", "무기 기원", "weapon", listOf("새순", "페보니우스 대검")),
        )
        val row = ScheduleLogic.buildSchedule(banners, emptyList(), emptyList()).single { it.kind == "패치" }
        assertEquals("v7.1 캐릭터 기원 · 캐릭터 기원 2 · 무기 기원", row.title)
        assertEquals("4성 캐릭터  디오나 · 파루잔 · 중운\n4성 무기  새순 · 페보니우스 대검", row.sub)
    }

    @Test
    fun 젠레스는_A급과_인게임_명칭() {
        val picks = listOf(
            GachaBanner(game = "젠레스 존 제로", name = "록시", type = "character", lineup = listOf("코린", "빌리")),
            GachaBanner(game = "젠레스 존 제로", name = "엔진", type = "weapon", lineup = listOf("W1")),
        )
        assertEquals("A급 에이전트  코린 · 빌리\nA급 W-엔진  W1", pickupNames(picks))
    }

    @Test
    fun 스타레일_무기는_광추() {
        val picks = listOf(GachaBanner(game = "붕괴: 스타레일", name = "x", type = "weapon", lineup = listOf("광추1")))
        assertEquals("4성 광추  광추1", pickupNames(picks))
    }

    @Test
    fun 사성_박스는_종류별로_묶고_아이콘을_나란히_싣는다() {
        val picks = listOf(
            GachaBanner(game = "원신", name = "가", type = "character", lineup = listOf("디오나", "파루잔"), lineupIcons = listOf("d.png", "f.png")),
            // 두 번째 캐릭터 배너는 4성이 같다 — 중복은 한 번만.
            GachaBanner(game = "원신", name = "나", type = "character", lineup = listOf("디오나", "파루잔"), lineupIcons = listOf("d.png", "f.png")),
            GachaBanner(game = "원신", name = "검", type = "weapon", lineup = listOf("새순"), lineupIcons = listOf("")),
        )
        assertEquals(
            listOf(
                LineupGroup(weapon = false, label = "4성 캐릭터", items = listOf(LineupItem("디오나", "d.png"), LineupItem("파루잔", "f.png"))),
                // 아이콘이 빈 칸은 그대로 싣는다 — 화면이 그 칸만 실루엣으로 세운다.
                LineupGroup(weapon = true, label = "4성 무기", items = listOf(LineupItem("새순", ""))),
            ),
            pickupLineup(picks),
        )
    }

    @Test
    fun 사성_박스_젠레스는_A급이고_아이콘이_하나도_없으면_만들지_않는다() {
        val zzz = listOf(GachaBanner(game = "젠레스 존 제로", name = "록시", lineup = listOf("코린"), lineupIcons = listOf("c.png")))
        assertEquals("A급 에이전트", pickupLineup(zzz).single().label)
        // 옛 캐시(lineupIcons 없음) — 박스 대신 글자 부제를 쓰도록 빈 목록.
        val old = listOf(GachaBanner(game = "원신", name = "가", lineup = listOf("디오나", "파루잔")))
        assertEquals(emptyList(), pickupLineup(old))
        assertEquals(emptyList(), pickupLineup(emptyList()))
    }

    @Test
    fun 등급_뱃지는_등급과_인게임_명칭을_잇는다() {
        assertEquals("5성 캐릭터", pickupBadgeLabel("원신", weapon = false, topGrade = true))
        assertEquals("4성 무기", pickupBadgeLabel("원신", weapon = true, topGrade = false))
        assertEquals("5성 광추", pickupBadgeLabel("붕괴: 스타레일", weapon = true, topGrade = true))
        assertEquals("S급 에이전트", pickupBadgeLabel("젠레스 존 제로", weapon = false, topGrade = true))
        assertEquals("A급 W-엔진", pickupBadgeLabel("젠레스 존 제로", weapon = true, topGrade = false))
    }

    @Test
    fun lineup_이_없으면_줄을_만들지_않는다() {
        // 옛 캐시(lineup 없음) — 5성 이름만 있으니 부제로 쓰지 않는다.
        val picks = listOf(GachaBanner(game = "원신", name = "같은이름", startMillis = now, endMillis = now + day))
        assertEquals("", pickupNames(picks))
    }

    @Test
    fun 이름이_없으면_빈_문자열() {
        assertEquals("", pickupNames(emptyList()))
    }

    // ---------------------------------------------------------------- 종료 미정 · 주 수 (12/01)

    @Test
    fun 주_수는_앞_4주_더하기_그_뒤_일정이_있는_주() {
        assertEquals(4, scheduleWeekCount(emptyList(), now))
        assertEquals(4, scheduleWeekCount(listOf(entry(now + day)), now))
        // 지난 항목은 세지 않는다.
        assertEquals(4, scheduleWeekCount(listOf(entry(now - 30 * day)), now))
        val far = now + 60 * day
        val n = scheduleWeekCount(listOf(entry(now + day), entry(far)), now)
        assertEquals(5, n)
        val weeks = buildWeeks(listOf(entry(far)), now, n)
        assertEquals(n, weeks.size)
        assertEquals(1, weeks.last().entries.size)   // 마지막 일정이 마지막 주에 든다
        assertTrue(weeks.dropLast(1).all { it.entries.isEmpty() })   // 앞 4주는 비어도 남는다
    }

    @Test
    fun 먼_종료일이어도_빈_주를_잇지_않는다() {
        // 2099 종료 이벤트 하나 — 예전엔 그 주까지 빈 주 수천 개를 만들었다(QA 12/01).
        val y2099 = 4_070_908_800_000L
        assertEquals(5, scheduleWeekCount(listOf(entry(y2099)), now))
        val weeks = buildWeeks(listOf(entry(y2099)), now, scheduleWeekCount(listOf(entry(y2099)), now))
        assertEquals(5, weeks.size)
        assertEquals(DateUtil.startOfWeek(y2099), weeks.last().startMillis)
        assertEquals(1, weeks.last().entries.size)
        // 6개월 뒤 하나도 같다.
        assertEquals(5, scheduleWeekCount(listOf(entry(now + 180 * day)), now))
        // 4주 뒤 두 일정 사이 빈 주는 그리지 않는다 — 같은 주 둘은 한 주로.
        val later = listOf(entry(now + 60 * day), entry(now + 60 * day + 1), entry(now + 120 * day))
        val w = buildWeeks(later, now, scheduleWeekCount(later, now))
        assertEquals(6, w.size)
        assertEquals(listOf(2, 1), w.drop(4).map { it.entries.size })
        // 화면이 주 수를 4보다 적게 청하면 앞에서 그만큼만.
        assertEquals(3, buildWeeks(later, now, 3).size)
    }

    @Test
    fun 종료_미정_이벤트는_보드에서_빼고_게임_순_시작_최근_순으로_따로() {
        val ev = listOf(
            GameEvent(game = "붕괴: 스타레일", name = "스타", endMillis = 0L, startMillis = now),
            GameEvent(game = "원신", name = "원-옛", endMillis = 0L, startMillis = now - 9 * day),
            GameEvent(game = "원신", name = "원-0", endMillis = 0L),
            GameEvent(game = "원신", name = "원-새", endMillis = 0L, startMillis = now - day),
            GameEvent(game = "원신", name = "날짜", endMillis = now + day),
        )
        val ch = listOf(GameChallenge(game = "원신", name = "콘", typeName = "t", endMillis = 0L, startMillis = now - 5 * day))
        assertEquals(listOf("날짜"), ScheduleLogic.buildSchedule(emptyList(), ev, ch).map { it.title })
        assertEquals(
            listOf("원-새", "콘", "원-옛", "원-0", "스타"),
            ScheduleLogic.undatedEntries(ev, ch).map { it.title },
        )
        // 요약 · 홈에 섞이지 않는다.
        assertEquals(1, ScheduleLogic.summarize(emptyList(), ScheduleLogic.buildSchedule(emptyList(), ev, ch), now).extras)
        assertEquals(listOf("날짜"), HomeLogic.weekSchedule(ev, ch, now).map { it.name })
    }

    @Test
    fun 시트_기간_줄은_미정_쪽을_적고_둘_다_없으면_게임만() {
        val start = DateUtil.shortDateTime(now)
        val end = DateUtil.shortDateTime(now + day)
        fun e(s: Long, t: Long) = entry(t).copy(startMillis = s)
        assertEquals("원신 · $start ~ $end", scheduleSheetMeta(e(now, now + day)))
        assertEquals("원신 · $start ~ 미정", scheduleSheetMeta(e(now, 0L)))
        assertEquals("원신 · 미정 ~ $end", scheduleSheetMeta(e(0L, now + day)))
        assertEquals("원신", scheduleSheetMeta(e(0L, 0L)))
    }
}
