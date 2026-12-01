package com.gatcha.log.data.api

/**
 * 풀돌파 빛 연출의 시간 계산(12/1 시안 「풀돌파 캐릭터 효과」 Main · Hero.dc.html) — Android · iOS 가 같은 값을 쓴다.
 * 그리기(띠 모양 · 입자 크기)는 각 플랫폼이, 「언제 얼마나」는 여기서 정한다.
 * 연출은 속성 연출 설정이 켜지고 동작 줄이기가 꺼졌을 때만 돈다(판정은 화면 쪽).
 */

/** 목록 빛 주기 — 8초마다 한 번 띠가 초상을 훑는다. */
const val FULL_RANK_SHINE_PERIOD_MS = 8000

private const val SHINE_FROM = 0.80f   // 주기의 80% 에 들어와
private const val SHINE_TO = 0.92f     // 92% 에 빠져나간다

/** 목록 빛 띠 진행 0→1(ease-in-out). 지나가는 구간 밖이면 0 — 띠가 초상 밖이라 그리지 않는다. [ms] 는 아무 단조 시계(모든 줄이 같은 시계). */
fun fullRankShineSweep(ms: Long): Float {
    val t = ms.mod(FULL_RANK_SHINE_PERIOD_MS.toLong()).toFloat() / FULL_RANK_SHINE_PERIOD_MS
    if (t <= SHINE_FROM || t >= SHINE_TO) return 0f
    return easeInOut((t - SHINE_FROM) / (SHINE_TO - SHINE_FROM))
}

/** 다음 띠가 들어올 때까지 남은 ms — 지나가는 중이면 0. 기다리는 동안 프레임을 받지 않으려고 쓴다. */
fun fullRankShineWaitMs(ms: Long): Long {
    val period = FULL_RANK_SHINE_PERIOD_MS.toLong()
    val m = ms.mod(period)
    val from = (period * SHINE_FROM).toLong()
    val to = (period * SHINE_TO).toLong()
    return when {
        m < from -> from - m
        m < to -> 0L
        else -> period - m + from
    }
}

/** 상세 빛이 시작되는 때 — 가장 긴 속성 연출(2.6초)이 끝난 뒤. */
const val FULL_RANK_HERO_DELAY_MS = 2600
private const val HERO_SWEEP_MS = 1400
private const val MOTE_MS = 4800
private const val MOTE_GAP_MS = 600

/** 금빛 입자 수. */
const val FULL_RANK_MOTES = 6

/** 입자가 떠오르는 높이(dp · pt). */
const val FULL_RANK_MOTE_RISE = 70f

/** 상세 빛이 모두 끝나는 때 — 마지막 입자가 사라지는 순간. 이후엔 그리지 않는다. */
const val FULL_RANK_HERO_END_MS = FULL_RANK_HERO_DELAY_MS + MOTE_GAP_MS * (FULL_RANK_MOTES - 1) + MOTE_MS

/** 상세 훑기 진행 0→1(ease-out, 1.4초 한 번). 그 전후는 0. [ms] 는 상세가 뜬 뒤 흐른 시간. */
fun fullRankHeroSweep(ms: Long): Float {
    val t = (ms - FULL_RANK_HERO_DELAY_MS).toFloat() / HERO_SWEEP_MS
    if (t <= 0f || t >= 1f) return 0f
    return cubicBezier(0f, 0f, 0.58f, 1f, t)
}

// 시안의 입자 자리(148 틀 안 왼쪽 위 + 반지름 2.5)를 초상 중심(74, 74) 기준으로 옮긴 값.
private val MOTE_X = floatArrayOf(-49.5f, 48.5f, -27.5f, 28.5f, 0.5f, 54.5f)
private val MOTE_Y = floatArrayOf(28.5f, 32.5f, 46.5f, 48.5f, 54.5f, 0.5f)

/** [i] 번 입자의 시작 자리 — 초상 중심 기준 x(dp · pt). */
fun fullRankMoteX(i: Int): Float = MOTE_X[i]

/** [i] 번 입자의 시작 자리 — 초상 중심 기준 y(dp · pt, 아래가 +). */
fun fullRankMoteY(i: Int): Float = MOTE_Y[i]

private fun moteT(i: Int, ms: Long): Float =
    (ms - FULL_RANK_HERO_DELAY_MS - MOTE_GAP_MS * i).toFloat() / MOTE_MS

/** [i] 번 입자가 떠오른 정도 0→1(ease-in-out) — 위로 [FULL_RANK_MOTE_RISE] × 이 값, 크기 0.6 + 0.4 × 이 값. 아직이거나 끝났으면 -1. */
fun fullRankMoteRise(i: Int, ms: Long): Float {
    val t = moteT(i, ms)
    if (t <= 0f || t >= 1f) return -1f
    return easeInOut(t)
}

/** [i] 번 입자 불투명도 — 앞 20% 에 0 → 0.85, 나머지에 0.85 → 0(구간마다 ease-in-out). */
fun fullRankMoteAlpha(i: Int, ms: Long): Float {
    val t = moteT(i, ms)
    if (t <= 0f || t >= 1f) return 0f
    return if (t < 0.2f) 0.85f * easeInOut(t / 0.2f) else 0.85f * (1f - easeInOut((t - 0.2f) / 0.8f))
}

/** CSS ease-in-out. */
private fun easeInOut(t: Float): Float = cubicBezier(0.42f, 0f, 0.58f, 1f, t)

/** CSS cubic-bezier(x1, y1, x2, y2) 의 진행 [x] → 값. x 는 단조라 이분법으로 푼다. */
private fun cubicBezier(x1: Float, y1: Float, x2: Float, y2: Float, x: Float): Float {
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    var lo = 0f
    var hi = 1f
    repeat(20) {
        val mid = (lo + hi) / 2
        if (bezierAt(x1, x2, mid) < x) lo = mid else hi = mid
    }
    return bezierAt(y1, y2, (lo + hi) / 2)
}

private fun bezierAt(a: Float, b: Float, t: Float): Float {
    val u = 1 - t
    return 3 * a * u * u * t + 3 * b * u * t * t + t * t * t
}
