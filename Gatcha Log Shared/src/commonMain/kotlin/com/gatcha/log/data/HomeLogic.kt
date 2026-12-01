package com.gatcha.log.data

import com.gatcha.log.util.currentTimeMillis
import com.gatcha.log.util.num
import com.gatcha.log.util.won
import kotlin.math.ceil

/**
 * 홈 화면의 순수 파생 계산 모음 — 양 플랫폼(Compose·SwiftUI) 공유 단일 소스.
 *
 * 원래 GL_Android(ui/home/HomeLogic.kt·HomeRedesign.kt·HomeScreen.kt)와
 * GL_IOS(Screens/Home/HomeView.swift)에 같은 로직이 따로 구현돼 있어 문구·우선순위가
 * 갈릴 수 있었다. GachaCalc 와 동일하게 계산은 여기 commonMain 하나로 두고,
 * 아이콘·색·탭 이동 같은 플랫폼 표현만 각 UI 레이어가 [TodayTaskKind]/[HomeAlertKind] 로 매핑한다.
 *
 * 입력은 ViewModel 상태 스냅샷, 출력은 표시 모델. '오늘' 의존 값(nowMillis)은 호출부 주입.
 */

/** 천장 하이라이트 — 가장 임박한 게임 1종(요약·가챠 현황 카드에 공유). */
data class PityHighlight(
    val game: Game,
    val count: Int,
    val soft: Int,
    val hard: Int,
    val tier: PityTier,
)

/** 게임별 이번 달 지출/한도. */
data class GameSpend(val game: Game, val spent: Long, val limit: Long)

/** 재화(레진/개척력/배터리) 임박 경보. full=가득, recovery="약 N시간 후 충전". */
data class ResinAlert(
    val gameShort: String,
    val label: String,
    val cur: Int,
    val max: Int,
    val recovery: String,
    val full: Boolean,
    /** 가득 찰 시각(0 = 모름) — 알림 「약 N시간 뒤 가득」용. */
    val fullAtMillis: Long = 0L,
)

/** 오늘 할 일 종류 — 각 플랫폼이 아이콘과 탭 이동 동작을 결정하는 키. */
enum class TodayTaskKind { ATTENDANCE, RESIN, COMBAT, BANNER, BUDGET }

/**
 * 시즌 마감이 임박했는데 아직 만점이 아닌 전투 콘텐츠 1건.
 * (나선 비경·현실 속 환상극 / 혼돈의 기억·허구 이야기·종말의 환영 등)
 */
data class CombatDeadline(
    val gameShort: String,
    val mode: String,
    val stars: Int,
    val maxStars: Int,
    val dDay: Int,
    /** 시즌 종료 시각 — 알림 키 · 「12월 3일 03:59 마감」용. */
    val endMillis: Long = 0L,
)

/**
 * 오늘 할 일 한 줄(표시 데이터만).
 * busyable=전체출석처럼 진행 중 스피너가 필요한 항목. 아이콘·onClick 은 플랫폼이 [kind] 로 붙인다.
 */
data class TodayTask(
    val kind: TodayTaskKind,
    val message: String,
    val ctaLabel: String,
    val urgent: Boolean,
    val busyable: Boolean,
    /**
     * 목록 식별자 — 종류만으로는 부족하다. RESIN·COMBAT 은 해당되는 게임마다 한 줄씩 나오므로
     * 종류를 키로 쓰면 서로 충돌한다(중복 표시·누락).
     *
     * 그렇다고 [message] 를 쓸 수도 없다 — 수치(12/180)·D-day 가 들어 있어 갱신될 때마다 키가 바뀌고,
     * 그러면 목록이 매번 전부 새로 그려진다. 값이 아니라 **대상**으로 만든다.
     */
    val key: String,
)

/** 홈 「이번 주 일정」의 한 줄 — [HomeLogic.weekSchedule] 이 만든다. */
data class HomeScheduleRow(
    val game: String,
    val name: String,
    val endMillis: Long,
    /** 「D-3」 · 「D-DAY」. */
    val dDayLabel: String,
    /** 마감 임박(D-0~3) — 게임 정보 일정([ScheduleEntry.urgent])과 같은 기준이다. */
    val urgent: Boolean,
)

/** 알림 묶음 — 알림 페이지의 섹션. 선언 순서가 화면 순서다. */
enum class HomeAlertGroup(val title: String) { NOW("지금 할 일"), BUDGET("예산"), SCHEDULE("일정") }

/** 알림 종류 — 줄 아이콘 · 이동 동작을 결정. [group] 이 들어갈 묶음. */
enum class HomeAlertKind(val group: HomeAlertGroup) {
    BUDGET_OVER(HomeAlertGroup.BUDGET),
    BUDGET_NEAR(HomeAlertGroup.BUDGET),
    BUDGET_GAME_OVER(HomeAlertGroup.BUDGET),
    BANNER(HomeAlertGroup.SCHEDULE),
    ATTENDANCE(HomeAlertGroup.NOW),
    RESIN(HomeAlertGroup.NOW),
    COMBAT(HomeAlertGroup.SCHEDULE),
}

/** 알림 값 글자의 톤 — 거의(경고) · 넘음(급함) · 평소. */
enum class HomeAlertTone { NORMAL, WARN, OVER }

/**
 * 구조화된 홈 알림. [key] 가 읽음/삭제 처리 키.
 *
 * 표시용 문자열(제목 · 사실 · 값)은 여기서 다 만든다 — 플랫폼은 그리기만 한다.
 * [message] 는 예전 한 줄 문구(호환용).
 */
data class HomeAlert(
    val kind: HomeAlertKind,
    val message: String,
    val key: String,
    val title: String = message,
    val sub: String = "",
    /** 오른쪽 값(「92%」 · 「232」). 비면 값 없음. */
    val value: String = "",
    /** 값 뒤 작은 글자(「/ 240」). 비면 없음. */
    val valueMax: String = "",
    val tone: HomeAlertTone = HomeAlertTone.NORMAL,
    /** 예산 막대 비율 0..1(넘으면 1). 예산이 아니면 null. */
    val barRatio: Float? = null,
    /** 남은 일수 — 픽업 · 전투만. */
    val dDay: Int? = null,
) {
    val group: HomeAlertGroup get() = kind.group

    /** D-day 알약 글자 — 「D-DAY」 · 「D-n」(게임 일정 알약과 같은 문구). */
    val dDayLabel: String? get() = dDay?.let { if (it == 0) "D-DAY" else "D-$it" }

    /** 알약 임박 상태 — D-0~3 (게임 일정의 urgent 와 같은 기준). */
    val dDayHot: Boolean get() = dDay != null && dDay in 0..3
}

/** 알림 페이지 한 묶음 — 빈 묶음은 만들지 않는다. */
data class HomeAlertSection(val group: HomeAlertGroup, val alerts: List<HomeAlert>)

object HomeLogic {

    /** 게임별 한도 초과 게임(이번 달)의 짧은 이름 목록 — 알림센터 표시용. */
    fun gameOverBudget(
        gameBudgets: Map<String, Long>,
        totalsByGame: Map<String, Long>,
    ): List<String> {
        if (gameBudgets.isEmpty()) return emptyList()
        return GameData.games.mapNotNull { g ->
            val limit = gameBudgets[g.key] ?: 0L
            if (limit > 0 && (totalsByGame[g.key] ?: 0L) > limit) g.shortName else null
        }
    }

    /** 상황별 절약 팁(M 카드 '절약 팁' 칩이 토스트로 노출). */
    fun savingTip(budget: Long, monthlyTotal: Long, gameOverBudget: List<String>): String =
        when {
            budget > 0 && monthlyTotal > budget -> "이번 달은 예산을 넘겼어요. 다음 픽업까지 무·저과금으로 천장을 모아보세요."
            gameOverBudget.isNotEmpty() -> "${gameOverBudget.first()} 한도를 넘었어요. 게임별 예산을 점검해보세요."
            budget <= 0 -> "월 예산을 정하면 페이스를 알려드려요. 보통 한 달 결제액의 80% 선이 적당해요."
            else -> "천장이 가까운 게임부터 모으면 50/50 손해를 줄일 수 있어요."
        }

    /** 가장 임박한(티어 높고 카운트 큰) 천장 1종 (M 요약·K 토널 공유). */
    fun topPity(pity: Map<String, PityState>): PityHighlight? =
        GameData.games.mapNotNull { g ->
            val st = pity[g.key] ?: return@mapNotNull null
            if (st.count <= 0) return@mapNotNull null
            val banner = GachaRateData.byKey(g.key)?.character ?: return@mapNotNull null
            PityHighlight(g, st.count, banner.softPity, banner.hardPity, pityTierOf(st.count, banner))
        }.maxWithOrNull(compareBy({ it.tier.ordinal }, { it.count }))

    /** 게임별 이번 달 지출/한도 — 지출 있거나 한도 설정된 게임만, 지출 내림차순. */
    fun perGameSpend(
        totalsByGame: Map<String, Long>,
        gameBudgets: Map<String, Long>,
    ): List<GameSpend> =
        GameData.games.mapNotNull { g ->
            val spent = totalsByGame[g.key] ?: 0L
            val limit = gameBudgets[g.key] ?: 0L
            if (spent <= 0L && limit <= 0L) null else GameSpend(g, spent, limit)
        }.sortedByDescending { it.spent }

    /**
     * 홈 「이번 주 일정」 — 이벤트 · 정기 콘텐츠를 한데 모아 마감이 가까운 순으로 [max]건. 끝난 것은 뺀다.
     *
     * 강조(D-0~3)는 줄에 적히는 D-day 와 **같은 날짜 계산**으로 정한다. 화면마다 남은 시간을 24시간으로
     * 나눠 올림하던 때는 「D-3」이라고 적힌 줄이 강조되지 않는 시간대가 있었다.
     */
    fun weekSchedule(
        events: List<GameEvent>,
        challenges: List<GameChallenge>,
        nowMillis: Long = currentTimeMillis(),
        max: Int = 3,
    ): List<HomeScheduleRow> {
        fun row(game: String, name: String, end: Long, label: String) =
            HomeScheduleRow(game, name, end, label, urgent = DateUtil.daysLeft(end, nowMillis) in 0..3)
        return (events.map { row(it.game, it.name, it.endMillis, it.dDayLabel(nowMillis)) } +
            challenges.map { row(it.game, it.name, it.endMillis, it.dDayLabel(nowMillis)) })
            .filter { it.endMillis > nowMillis }
            .sortedBy { it.endMillis }
            .take(max)
    }

    /** 임박 픽업 배너 — 7일 이내 종료, D-day 오름차순, 최대 4 (상시/종료 배너는 dDay 범위 밖으로 자연 제외). */
    fun soonBanners(banners: List<GachaBanner>, nowMillis: Long = currentTimeMillis()): List<GachaBanner> =
        banners.filter { it.dDay(nowMillis) in 0..7 }.sortedBy { it.dDay(nowMillis) }.take(4)

    /** 재화 임박 경보 — 85% 이상(가득 직전)인 게임 '전부', 가장 찬 순. */
    fun resinAlerts(liveNotes: List<LiveNote>): List<ResinAlert> =
        liveNotes.filter { it.maxResin > 0 && it.resinRatio >= 0.85f }
            .sortedByDescending { it.resinRatio }
            .map {
                ResinAlert(
                    GameData.byName(it.game).shortName, it.resinLabel,
                    // 가득 찰 시각이 지났으면 가득으로 센다([LiveNote.resinNow]) — 캐시로 열어도 문구가 갈리지 않게.
                    it.resinNow(), it.maxResin, it.resinRecoveryTime,
                    it.resinNow() >= it.maxResin,
                    it.resinFullAtMillis,
                )
            }

    /** 미출석 게임 수 — '오늘 할 일'·알림 공통 입력. */
    fun pendingAttendanceCount(attendanceToday: Set<String>, games: List<Game> = GameData.attendanceGames): Int =
        games.count { it.key !in attendanceToday }

    /** 전투 콘텐츠 시즌 마감 경고를 띄우기 시작하는 잔여 일수(D-3부터). */
    const val COMBAT_WARN_DAYS = 3

    /**
     * 시즌 마감 임박 + 미클리어 전투 콘텐츠 — 마감 빠른 순.
     *
     * 판정 조건(모두 충족):
     * - [CombatMode.hasData] — 응답이 비면 '미클리어'로 오해하지 않는다(미연동·조회 실패 방지)
     * - [CombatMode.maxStars] > 0 — 만점 개념이 있는 모드만(점수형 모드는 제외)
     * - stars < maxStars — 아직 만점이 아님
     * - 시즌 종료 시각이 있고 남은 일수가 0..[COMBAT_WARN_DAYS]
     */
    fun combatDeadlines(combats: List<CombatMode>, nowMillis: Long = currentTimeMillis()): List<CombatDeadline> =
        combats.mapNotNull { c ->
            if (!c.hasData || c.maxStars <= 0 || c.stars >= c.maxStars) return@mapNotNull null
            val d = c.dDay(nowMillis) ?: return@mapNotNull null   // endMillis 없으면 시즌 개념 없음
            if (d !in 0..COMBAT_WARN_DAYS) return@mapNotNull null
            CombatDeadline(GameData.byName(c.game).shortName, c.name, c.stars, c.maxStars, d, c.endMillis)
        }.sortedBy { it.dDay }

    /**
     * 출석·재화·전투 시즌·픽업·예산 상태를 우선순위 순으로 훑어 **활성 할 일을 전부** 리스트로 산출.
     *
     * 순서(시간 민감도): 미출석 → 재화 임박 → 전투 시즌 마감 → 픽업 막바지 → 예산 경고. 없으면 빈 리스트.
     * 전투 시즌이 픽업보다 앞인 이유: 픽업은 결제 판단이라 마지막 순간에도 되지만, 전투 콘텐츠는
     * 실제 플레이 시간이 필요해 더 일찍 알려야 만회할 수 있다.
     *
     * [urgentBanner] 가 null 이면 픽업 항목은 생략된다(픽업을 별도 카드로 다루는 화면용).
     */
    fun resolveTodayTasks(
        pendingAttendance: Int,
        resins: List<ResinAlert>,
        urgentBanner: GachaBanner?,
        budget: Long,
        monthlyTotal: Long,
        combats: List<CombatDeadline> = emptyList(),
        nowMillis: Long = currentTimeMillis(),
    ): List<TodayTask> = buildList {
        val budgetPct = if (budget > 0) (monthlyTotal * 100 / budget).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 0
        if (pendingAttendance > 0) {
            add(TodayTask(TodayTaskKind.ATTENDANCE, "출석 안 한 게임 ${pendingAttendance}개", "한 번에 출석", urgent = false, busyable = true, key = "attendance"))
        }
        // 가득/임박한 게임을 전부 — 원신뿐 아니라 스타레일·젠레스 등 해당되는 모든 게임
        resins.forEach { r ->
            val msg = if (r.full) "${r.gameShort} ${r.label} 가득 참" else "${r.gameShort} ${r.label} ${r.cur}/${r.max} 곧 넘침"
            add(TodayTask(TodayTaskKind.RESIN, msg, "게임 정보", urgent = true, busyable = false, key = "resin:${r.gameShort}"))
        }
        // 시즌 마감 임박 + 미클리어 — 만회에 플레이 시간이 필요하므로 픽업보다 먼저 알린다.
        combats.forEach { c ->
            val whenLabel = if (c.dDay == 0) "오늘 마감" else "D-${c.dDay}"
            add(TodayTask(TodayTaskKind.COMBAT, "${c.gameShort} ${c.mode} ${c.stars}/${c.maxStars} · $whenLabel", "전투 콘텐츠", urgent = true, busyable = false, key = "combat:${c.gameShort}:${c.mode}"))
        }
        if (urgentBanner != null) {
            add(TodayTask(TodayTaskKind.BANNER, "${urgentBanner.name} 픽업 ${dhLabel(urgentBanner.endMillis, nowMillis)} 막바지", "픽업 계획", urgent = true, busyable = false, key = "banner:${urgentBanner.name}"))
        }
        if (budget > 0 && monthlyTotal > budget) {
            // 넘은 만큼은 올림한다 — 100,500 / 100,000 이 "예산 0% 초과" 로 나왔다(27.52.0).
            val overPct = ((monthlyTotal - budget) * 100 + budget - 1) / budget
            add(TodayTask(TodayTaskKind.BUDGET, "예산 ${overPct.coerceAtLeast(1)}% 초과", "예산 점검", urgent = true, busyable = false, key = "budget"))
        } else if (budget > 0 && budgetPct >= 90) {
            add(TodayTask(TodayTaskKind.BUDGET, "예산 ${budgetPct}% 사용", "예산 점검", urgent = true, busyable = false, key = "budget"))
        }
    }

    /**
     * 홈 알림센터 목록 — 묶음 순서([HomeAlertGroup]: 지금 할 일 → 예산 → 일정)로 정렬해 돌려준다.
     * 일정 묶음 안은 남은 일수 순, 나머지는 만든 순서(출석 → 재화 · 전체 → 게임별 예산).
     *
     * 읽음(넛징) 키는 메시지가 아니라 안정적 식별자로 — 메시지에 든 가변값(%·D-day·남은 개수)이
     * 바뀌어도 한 번 확인하면 다시 안 뜨도록. 영구 저장돼도 자연 만료되게 기간을 키에 포함:
     * 예산=종류+월, 출석=오늘 날짜, 배너=배너명+종료, 재화=게임+호요 날짜, 전투=게임+모드+시즌 종료.
     * 이미 저장된 키(budget_over · budget_near · budget_game_over · banner · attendance)의 형식은 바꾸지 않는다 — 지운 알림이 되살아난다.
     *
     * 재화 · 전투는 「오늘 할 일」과 같은 입력([resinAlerts] · [combatDeadlines])을 받는다.
     * [gameSpends] 는 게임별 한도 줄의 금액 · 막대용 — 없으면 그 줄은 제목만 선다.
     */
    fun buildAlerts(
        monthlyTotal: Long,
        budget: Long,
        gameOverBudget: List<String>,
        banners: List<GachaBanner>,
        attendanceToday: Set<String>,
        monthKey: String,
        nowMillis: Long = currentTimeMillis(),
        attendanceGames: List<Game> = GameData.attendanceGames,
        resins: List<ResinAlert> = emptyList(),
        combats: List<CombatDeadline> = emptyList(),
        gameSpends: List<GameSpend> = emptyList(),
    ): List<HomeAlert> = buildList {
        val pendingGames = attendanceGames.filter { it.key !in attendanceToday }
        if (pendingGames.isNotEmpty()) {
            add(HomeAlert(
                HomeAlertKind.ATTENDANCE, "오늘 출석체크가 ${pendingGames.size}개 남아있어요", "attendance:${DateUtil.hoyoDayKey(nowMillis)}",
                title = "오늘 출석 체크", sub = "${pendingGames.joinToString(" · ") { it.shortName }} 남음",
            ))
        }
        resins.forEach { r ->
            val sub = when {
                r.full -> "가득 참"
                r.fullAtMillis > nowMillis -> "약 ${ceil((r.fullAtMillis - nowMillis) / 3_600_000.0).toInt()}시간 뒤 가득"
                else -> ""
            }
            add(HomeAlert(
                HomeAlertKind.RESIN,
                if (r.full) "${r.gameShort} ${r.label} 가득 참" else "${r.gameShort} ${r.label} ${r.cur}/${r.max} 곧 넘침",
                "resin:${r.gameShort}:${DateUtil.hoyoDayKey(nowMillis)}",
                title = "${r.gameShort} ${r.label}", sub = sub, value = "${r.cur}", valueMax = "/ ${r.max}",
            ))
        }
        if (budget > 0) {
            val pct = (monthlyTotal * 100 / budget).toInt()
            val over = monthlyTotal > budget
            if (over || pct >= 90) {
                add(HomeAlert(
                    if (over) HomeAlertKind.BUDGET_OVER else HomeAlertKind.BUDGET_NEAR,
                    if (over) "이번 달 예산을 초과했어요 (${pct}%)" else "이번 달 예산의 ${pct}%를 사용했어요",
                    if (over) "budget_over:$monthKey" else "budget_near:$monthKey",
                    title = "이번 달 예산", sub = spendSub(monthlyTotal, budget), value = "${usedPct(monthlyTotal, budget)}%",
                    tone = if (over) HomeAlertTone.OVER else HomeAlertTone.WARN,
                    barRatio = (monthlyTotal.toFloat() / budget).coerceIn(0f, 1f),
                ))
            }
        }
        gameOverBudget.forEach { name ->
            val spend = gameSpends.firstOrNull { it.game.shortName == name }?.takeIf { it.limit > 0 }
            add(HomeAlert(
                HomeAlertKind.BUDGET_GAME_OVER, "$name 이번 달 한도를 초과했어요", "budget_game_over:$name:$monthKey",
                title = "$name 이번 달 한도",
                sub = spend?.let { spendSub(it.spent, it.limit) } ?: "",
                value = spend?.let { "${usedPct(it.spent, it.limit)}%" } ?: "",
                tone = HomeAlertTone.OVER,
                barRatio = spend?.let { 1f },   // 한도를 넘은 게임만 온다
            ))
        }
        banners.forEach { b ->
            val d = b.dDay(nowMillis)
            if (d in 0..3) {
                val game = GameData.byNameOrNull(b.game)?.shortName ?: b.game
                val ver = if (b.version.isBlank()) "" else " v${b.version}"
                add(HomeAlert(
                    HomeAlertKind.BANNER, "${b.name} 픽업 배너 종료 ${if (d == 0) "D-DAY" else "D-$d"}", "banner:${b.name}:${b.endMillis}",
                    title = "${b.name} 픽업 배너 종료", sub = "$game$ver · ${monthDayTime(b.endMillis)}", dDay = d,
                ))
            }
        }
        combats.forEach { c ->
            val end = if (c.endMillis > 0) " · ${monthDayTime(c.endMillis)} 마감" else ""
            add(HomeAlert(
                HomeAlertKind.COMBAT, "${c.gameShort} ${c.mode} ${c.stars}/${c.maxStars}", "combat:${c.gameShort}:${c.mode}:${c.endMillis}",
                title = c.mode, sub = "${c.gameShort} · 별 ${c.stars}/${c.maxStars}$end", dDay = c.dDay,
            ))
        }
    }.sortedWith(compareBy({ it.group.ordinal }, { it.dDay ?: 0 }))

    /** 알림을 묶음별로 — 빈 묶음은 뺀다. 순서는 [HomeAlertGroup] 선언 순서. */
    fun groupAlerts(alerts: List<HomeAlert>): List<HomeAlertSection> =
        HomeAlertGroup.entries.mapNotNull { g ->
            alerts.filter { it.group == g }.takeIf { it.isNotEmpty() }?.let { HomeAlertSection(g, it) }
        }

    /**
     * 쓴 비율(%) — 넘었으면 **올림**한다. 내림이면 100,500 / 100,000 이 「100%」로 나와 넘었는데도 딱 맞춘 것처럼 읽혔다.
     * 넘지 않았으면 내림(90% 경고 기준과 같은 값).
     */
    private fun usedPct(spent: Long, limit: Long): Long =
        if (spent > limit) (spent * 100 + limit - 1) / limit else spent * 100 / limit

    /** 「276,000 / 300,000원 · 24,000원 남음」 · 넘으면 「… · 12,000원 넘음」. */
    private fun spendSub(spent: Long, limit: Long): String =
        "${num(spent)} / ${won(limit)} · " +
            if (spent > limit) "${won(spent - limit)} 넘음" else "${won(limit - spent)} 남음"

    /** 「12월 2일 17:59」(기기 시간대 — D-day 와 같은 기준). */
    private fun monthDayTime(millis: Long): String {
        fun pad(n: Int) = if (n < 10) "0$n" else "$n"
        return "${DateUtil.month(millis)}월 ${DateUtil.dayOfMonth(millis)}일 ${pad(DateUtil.hourOf(millis))}:${pad(DateUtil.minuteOf(millis))}"
    }
}
