package com.gatcha.log.data

import com.gatcha.log.util.currentTimeMillis
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.math.abs
import kotlin.time.Instant

/**
 * 게임 주년 정보 — 다가오는 주년의 회차([ordinal], 예: 5 = 5주년)와 남은 일수([daysUntil], 0=오늘).
 * 출시일([Game.launchYmd])이 있는 게임만 대상이고, 회차도 그 출시일에서 센다.
 *
 * [launchYmd] 를 함께 들고 다니는 이유는 화면에서 근거를 같이 보여주기 위해서다 —
 * "6주년"만 있으면 어느 날짜 기준인지 알 수 없다.
 */
data class AnniversaryInfo(
    val game: Game,
    val ordinal: Int,
    val daysUntil: Int,
    /** 글로벌 정식 출시일(yyyy-MM-dd) — 회차 계산의 기준값 */
    val launchYmd: String,
    /** 다음 기념일 「MM.DD (요일)」 — 주년 목록 오른쪽 보조(27.60.0). */
    val nextLabel: String,
    /** 다음 기념일 「yyyy.MM.DD (요일)」 — 연간 다이얼 가운데(27.60.0). */
    val nextFullLabel: String,
    /** 다음 기념일의 해 안 일수(0 = 1월 1일) — 연간 다이얼 위치(27.60.0). */
    val nextDayOfYear: Int,
    /** 다음 기념일 「yyyy년 M월 D일 요일」 — 다이얼 접근성 설명. */
    internal val nextSpokenDate: String,
) {
    /** 출시일 표기 — "2020.09.28". 양 플랫폼이 같은 문자열을 쓰도록 여기서 만든다. */
    val launchLabel: String get() = launchYmd.replace('-', '.')

    /** 임박 — 당일 포함 60일 이내. 홈 배너 · 주년 탭이 이 판정 하나를 쓴다. */
    val isSoon: Boolean get() = daysUntil in 0..GameAnniversary.SOON_DAYS
}

/** 연간 다이얼의 게임 점 — [pos] 는 해 안 일수(0 = 1월 1일, 겹치면 비켜 놓아 0 미만 · 365 이상일 수 있다). */
data class AnniversaryDialMarker(val game: Game, val pos: Int)

/**
 * 연간 다이얼 화면 상태(27.60.0 주년 탭 시안 D) — 위치는 전부 해 안 일수(0 = 1월 1일, 12시 방향),
 * 각도는 위치 / 365 × 360° 시계 방향. 두 플랫폼이 같은 점 · 호를 그리도록 여기서 정한다.
 */
data class AnniversaryDial(
    /** 다이얼 가운데에 쓰는 가장 가까운 주년. */
    val next: AnniversaryInfo,
    val todayPos: Int,
    /** 오늘 → [next] 점까지 강조 호 길이(일). 0 이면 당일이라 호가 없다. */
    val arcDays: Int,
    val markers: List<AnniversaryDialMarker>,
    /** 「1년 다이얼 — 오늘 M월 D일. 다음 주년 {게임} N주년, D-n(당일은 오늘), yyyy년 M월 D일 요일」 — 가운데 글자까지 한 번에 읽는다. */
    val a11yLabel: String,
)

object GameAnniversary {
    /** 임박 기준 일수 — [AnniversaryInfo.isSoon]. */
    const val SOON_DAYS = 60

    /** 다이얼 월 경계 — 평년 기준 해 안 일수(1월 = 0). */
    val dialMonthStarts: List<Int> = listOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)

    /**
     * 같은 날 · [DIAL_NEAR_DAYS]일 이내로 겹치는 점은 앞 점에서 [DIAL_NUDGE_DAYS]일 뒤로 비켜 놓는다(0 기준, 평년 04.26 · 04.29 = 115 · 118 → 115 · 123).
     * 다음 주년 점은 호의 끝이라 늘 제 날짜에 두고, 그 점과 겹치는 점을 다음 주년 점에서 [DIAL_NUDGE_DAYS]일 앞 · 뒤(제 날짜 쪽)로 비킨다.
     */
    private const val DIAL_NEAR_DAYS = 3
    private const val DIAL_NUDGE_DAYS = 8

    @OptIn(ExperimentalTime::class)
    private fun today(nowMillis: Long): LocalDate = Instant.fromEpochMilliseconds(nowMillis)
        .toLocalDateTime(DateUtil.timeZone).date   // 캐시된 타임존(시스템 조회 우회 금지)

    private fun pad2(n: Int) = n.toString().padStart(2, '0')

    /** 출시일이 있는 게임의 다가오는 주년 — daysUntil 오름차순(임박 순). */
    fun upcoming(nowMillis: Long = currentTimeMillis()): List<AnniversaryInfo> {
        val today = today(nowMillis)
        return Game.entries.mapNotNull { g ->
            val ymd = g.launchYmd ?: return@mapNotNull null
            val launch = LocalDate.parse(ymd)
            // 올해 주년일이 아직 안 지났으면 올해, 지났으면 내년.
            val thisYear = LocalDate(today.year, launch.month, launch.day)
            // 첫 주년은 출시 1년 뒤 — 출시 전 · 출시 당일 · 출시한 해에는 「0주년」이 아니라 다음 해로 센다.
            val next = maxOf(
                if (thisYear >= today) thisYear else LocalDate(today.year + 1, launch.month, launch.day),
                LocalDate(launch.year + 1, launch.month, launch.day),
            )
            val md = "${pad2(next.month.number)}.${pad2(next.day)} (${next.dayOfWeek.koLabel})"
            AnniversaryInfo(
                game = g,
                ordinal = next.year - launch.year,
                daysUntil = today.daysUntil(next),
                launchYmd = ymd,
                nextLabel = md,
                nextFullLabel = "${next.year}.$md",
                nextDayOfYear = next.dayOfYear - 1,
                nextSpokenDate = "${next.year}년 ${next.month.number}월 ${next.day}일 ${next.dayOfWeek.koLabel}요일",
            )
        }.sortedBy { it.daysUntil }
    }

    /** [items]([upcoming] 결과) → 연간 다이얼. 비어 있으면 null. */
    fun dial(items: List<AnniversaryInfo>, nowMillis: Long = currentTimeMillis()): AnniversaryDial? {
        val next = items.firstOrNull() ?: return null
        val today = today(nowMillis)
        val todayPos = today.dayOfYear - 1
        val nextPos = next.nextDayOfYear
        var prev: Int? = null
        val markers = items.sortedBy { it.nextDayOfYear }.map { a ->
            val p = prev
            val chained = if (p != null && a.nextDayOfYear - p <= DIAL_NEAR_DAYS) p + DIAL_NUDGE_DAYS else a.nextDayOfYear
            val pos = when {
                a.game == next.game -> nextPos
                abs(chained - nextPos) <= DIAL_NEAR_DAYS ->
                    if (chained < nextPos) nextPos - DIAL_NUDGE_DAYS else nextPos + DIAL_NUDGE_DAYS
                else -> chained
            }
            prev = pos
            AnniversaryDialMarker(a.game, pos)
        }
        return AnniversaryDial(
            next = next,
            todayPos = todayPos,
            // 호는 점에서 끝나야 한다 — 윤년으로 daysUntil 과 하루쯤 어긋날 수 있어 위치 차로 잰다.
            arcDays = if (next.daysUntil == 0) 0 else ((nextPos - todayPos) % 365 + 365) % 365,
            markers = markers,
            a11yLabel = "1년 다이얼 — 오늘 ${today.month.number}월 ${today.day}일. 다음 주년 ${next.game.shortName} ${next.ordinal}주년, " +
                "${if (next.daysUntil == 0) "오늘" else "D-${next.daysUntil}"}, ${next.nextSpokenDate}",
        )
    }
}
