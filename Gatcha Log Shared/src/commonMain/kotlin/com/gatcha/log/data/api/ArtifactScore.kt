package com.gatcha.log.data.api

import com.gatcha.log.util.fixed

/**
 * 유물/성유물/드라이브 디스크 평가 — 순수 함수·오프라인.
 *
 * **세 게임 모두 유효 롤 하나로 잰다**(11/30 사용자 결정) — Otameta·ScoreMyRelic·ZenlessGrid 계열의
 * 부옵션 ÷ 최대 1회 강화량 × 캐릭터 적합도. 우리 [KeyStatRules] 유효옵션 필터가 그 '적합도'다.
 * 원신도 예전엔 아카샤 CV(치확×2 + 치피)였는데, 치명타를 키우지 않는 캐릭터(HP · 원마 · 충전)에게 거짓 점수가 됐다.
 * 최대 1회 강화량 표에 없는 스탯(원소 피해 · 치유 · 물리 등 메인 전용)은 자동으로 빠진다. 정규화는 하지 않는다.
 *
 * 공통 규칙:
 * - **서브 옵션만 계산한다.** 메인 옵션(성배 치확·모래 공퍼 등)은 사용자가 골라서 맞추는 값이라
 *   '굴림 운'을 재는 취지에 안 맞는다.
 * - 라벨 정규화는 [normStat] 재사용 — 게임별·언어별 표기 차이를 흡수한다.
 * - 값은 "62.2%" 같은 표시 문자열이라 숫자만 파싱한다(천 단위 콤마·선행 기호 허용).
 *
 * ⚠️ 게임마다 최대 강화량 · 유효옵션이 달라 **게임 간 점수 비교는 성립하지 않는다.** 화면에는 [ScoreMetric.label]
 * 과 [ScoreMetric.hint] 로 무엇으로 쟀는지 반드시 함께 밝힌다.
 */

/**
 * 점수 산식 — 숫자만 보여주면 무엇과 비교할 수 있는 값인지 알 수 없어서, 지표 자체를 결과에 실어 나른다.
 * 원신 아카샤 CV(`CRIT_VALUE`)는 걷었다(11/30) — 세 게임 모두 유효 롤.
 */
enum class ScoreMetric(val label: String, val hint: String) {
    /** 부옵션을 최대 1회 강화량으로 나눈 '몇 롤' 환산. 캐릭터 유효옵션만 합산. */
    ROLL_VALUE("유효 롤", "캐릭터 유효옵션 기준"),
}

/** 이 게임이 쓰는 지표 — 지금은 모든 게임이 유효 롤이다(부르는 쪽 계약은 그대로 둔다). */
@Suppress("UNUSED_PARAMETER")
fun metricOf(gameKey: String): ScoreMetric = ScoreMetric.ROLL_VALUE

/** 등급 밴드 — 유물 1장 기준. 실제 구간값은 지표마다 다르다([ArtifactScoring.gradeOf]). */
enum class ArtifactGrade(val label: String) {
    EXCELLENT("최상"),
    GOOD("상"),
    FAIR("중"),
    POOR("하"),
    BAD("최하"),
}

/** 유물 1장의 점수. [value] 는 [metric] 으로 잰 값(유효 롤). */
data class ArtifactScore(
    val value: Double,
    val grade: ArtifactGrade,
    val metric: ScoreMetric,
) {
    /** 점수가 0이면 true — UI 에서 순위 배지 대신 비워둘 때 사용. */
    val isEmpty: Boolean get() = value <= 0.0
}

/** 유물 1장 + 그 점수(랭킹 표시용). */
data class RankedArtifact(val artifact: EnkaArtifact, val score: ArtifactScore)

/**
 * 캐릭터 1인의 유물 세트 집계.
 * [grade] 는 합계가 아니라 **장당 평균 롤** 기준 — 장수가 다른 게임(원신 5칸·HSR 6칸·ZZZ 6칸)을
 * 같은 잣대로 비교하기 위함이다.
 */
data class CharArtifactScore(
    val total: Double,
    val average: Double,
    val grade: ArtifactGrade,
    val metric: ScoreMetric,
    /** 점수 내림차순 — 1위가 가장 잘 뽑힌 유물, 마지막이 교체 1순위 후보. */
    val ranked: List<RankedArtifact>,
)

object ArtifactScoring {

    /**
     * 스탯별 **최대 1회 강화량**(최고 등급 기준 — 원신은 5성). 값 출처는 각 게임 커뮤니티 표준표.
     * 여기 없는 토큰은 서브 옵션으로 안 붙는 스탯(원소 피해·치유·충격력 등 메인 전용).
     */
    private val GI_MAX_ROLL: Map<StatTok, Double> = mapOf(
        StatTok.HP to 298.75, StatTok.ATK to 19.45, StatTok.DEF to 23.15,
        StatTok.HP_PCT to 5.83, StatTok.ATK_PCT to 5.83, StatTok.DEF_PCT to 7.29,
        StatTok.EM to 23.31, StatTok.ER to 6.48,
        StatTok.CRIT_RATE to 3.89, StatTok.CRIT_DMG to 7.77,
    )

    private val HSR_MAX_ROLL: Map<StatTok, Double> = mapOf(
        StatTok.HP to 42.34, StatTok.ATK to 21.17, StatTok.DEF to 21.17,
        StatTok.HP_PCT to 4.32, StatTok.ATK_PCT to 4.32, StatTok.DEF_PCT to 5.40,
        StatTok.SPD to 2.6, StatTok.BREAK to 6.48,
        StatTok.EHR to 4.32, StatTok.RES to 4.32,
        StatTok.CRIT_RATE to 3.24, StatTok.CRIT_DMG to 6.48,
    )

    /** 젠레스는 강화 1회 값이 고정이라 나눈 몫이 곧 정수 롤 수가 된다. */
    private val ZZZ_MAX_ROLL: Map<StatTok, Double> = mapOf(
        StatTok.HP to 112.0, StatTok.ATK to 19.0, StatTok.DEF to 15.0,
        StatTok.HP_PCT to 3.0, StatTok.ATK_PCT to 3.0, StatTok.DEF_PCT to 4.8,
        StatTok.CRIT_RATE to 2.4, StatTok.CRIT_DMG to 4.8,
        StatTok.PEN to 9.0, StatTok.ANOM_PROF to 9.0,
    )

    /** 게임별 최대 1회 강화량. 미지원 스탯이면 null. */
    fun maxRollOf(gameKey: String, tok: StatTok): Double? = when (gameKey) {
        "hsr", "starrail" -> HSR_MAX_ROLL[tok]
        "zzz" -> ZZZ_MAX_ROLL[tok]
        else -> GI_MAX_ROLL[tok]
    }

    /**
     * 이 스탯 줄이 해당 캐릭터의 유효옵션인가.
     * UI 강조(유효 뱃지 · 진한 부옵)와 점수가 어긋나지 않도록 **양쪽이 이 함수 하나만 본다.**
     */
    fun isEffective(keySet: Set<StatTok>, label: String): Boolean =
        KeyStatRules.isKey(keySet, label)

    /** 유물 1장의 점수(서브 옵션 기준 유효 롤). 최대 강화량은 게임이 정한다 — [maxRollOf]. */
    fun score(artifact: EnkaArtifact, keySet: Set<StatTok>, gameKey: String): ArtifactScore {
        val metric = metricOf(gameKey)
        val value = rollValue(artifact, keySet, gameKey)
        return ArtifactScore(value, gradeOf(value, metric), metric)
    }

    /** 유효 롤 — 부옵션 값 ÷ 최대 1회 강화량. **캐릭터 유효옵션에 해당하는 스탯만** 합산. */
    private fun rollValue(artifact: EnkaArtifact, keySet: Set<StatTok>, gameKey: String): Double {
        var rolls = 0.0
        artifact.subs.forEach { s ->
            val tok = normStat(s.label)
            if (tok == StatTok.OTHER || tok !in keySet) return@forEach
            val max = maxRollOf(gameKey, tok) ?: return@forEach
            if (max > 0.0) rolls += parseStatValue(s.value) / max
        }
        return rolls
    }

    /**
     * **정규 장수** — 캐릭터 평균의 분모. 원신 5칸 · 스타레일 6칸.
     *
     * 실제 착용 수로 나누면 **덜 낀 캐릭터가 유리해진다.** 좋은 3장만 낀 캐릭터가 5장을 다 낀
     * 캐릭터보다 장당 평균이 높게 나왔다(PRD P5). 빈 칸을 0점으로 세면 그 뒤집힘이 사라지고,
     * 평균이 합계의 상수배가 되어 **등급·링과 로스터 순위가 같은 축**에 놓인다.
     */
    fun slotCountOf(gameKey: String): Int = when (gameKey) {
        "hsr", "starrail" -> 6
        else -> 5
    }

    /** 캐릭터가 착용한 유물 전체를 채점하고 점수 내림차순으로 정렬. 빈 목록이면 0점. */
    fun scoreChar(artifacts: List<EnkaArtifact>, keySet: Set<StatTok>, gameKey: String): CharArtifactScore {
        val metric = metricOf(gameKey)
        val ranked = artifacts.map { RankedArtifact(it, score(it, keySet, gameKey)) }
            .sortedByDescending { it.score.value }
        val total = ranked.sumOf { it.score.value }
        // 착용 수가 아니라 **정규 장수**로 나눈다([slotCountOf]).
        val avg = if (ranked.isEmpty()) 0.0 else total / slotCountOf(gameKey)
        return CharArtifactScore(total, avg, gradeOfChar(avg, metric), metric, ranked)
    }

    /**
     * **유물 1장**의 등급 밴드.
     *
     * 보유 로스터 266장(스타레일) 분포로 확인한 값이다 — 6.0 은 상위 10% 밖(p90=5.2)이라 문턱이 타당했다.
     * 원신도 유효 롤로 바꾸며(11/30) 같은 문턱을 쓴다.
     */
    fun gradeOf(value: Double, metric: ScoreMetric): ArtifactGrade = when (metric) {
        ScoreMetric.ROLL_VALUE -> when {
            value >= 6.0 -> ArtifactGrade.EXCELLENT
            value >= 4.5 -> ArtifactGrade.GOOD
            value >= 3.0 -> ArtifactGrade.FAIR
            value >= 1.5 -> ArtifactGrade.POOR
            else -> ArtifactGrade.BAD
        }
    }

    /**
     * **캐릭터**의 등급 밴드 — 장당 밴드와 다른 값이다.
     *
     * ⚠️ 예전엔 [gradeOf] 하나를 1장에도 캐릭터 평균에도 썼다. 그래서 **최상 등급이 사실상
     * 도달 불가**였다 — 실측 분포에서 캐릭터 평균의 최대값이 스타레일 5.1 인데
     * 문턱이 6.0 이었다. 한 명도 최상이 되지 못했다(PRD N1).
     *
     * 문턱은 **감이 아니라 분포**로 잡았다(2026-09-09, 스타레일 45명):
     *
     * | | p25 | p50 | p75 | p90 | max |
     * |---|---|---|---|---|---|
     * | 스타레일 롤 | 1.7 | 2.9 | 3.8 | 4.1 | 5.1 |
     *
     * 최상은 **닿을 수 있되 드물게**(상위 5% 안팎), 나머지는 간격을 벌려 잡았다.
     * 원신은 유효 롤로 바꾸며(11/30) 같은 문턱을 쓴다 — 원신 분포로 다시 재지는 않았다.
     */
    fun gradeOfChar(value: Double, metric: ScoreMetric): ArtifactGrade = when (metric) {
        ScoreMetric.ROLL_VALUE -> when {
            value >= 4.5 -> ArtifactGrade.EXCELLENT
            value >= 3.6 -> ArtifactGrade.GOOD
            value >= 2.4 -> ArtifactGrade.FAIR
            value >= 1.2 -> ArtifactGrade.POOR
            else -> ArtifactGrade.BAD
        }
    }

    /**
     * **최상 등급까지의 진행률**(0~1) — 캐릭터 상세 히어로의 링 게이지 채움에 쓴다.
     *
     * 기준은 [gradeOf] 와 같은 **장당 평균**이다. 링과 등급 배지가 같은 값을 봐야
     * "최상인데 링은 절반" 같은 어긋남이 안 생긴다.
     *
     * 분모는 캐릭터 최상 문턱 4.5. 이미 넘었으면 1.0.
     */
    fun excellenceProgress(average: Double, metric: ScoreMetric): Double {
        // 분모는 **캐릭터 최상 문턱**이다([gradeOfChar]). 예전엔 1장 문턱(6.0)을 썼는데,
        // 캐릭터 평균이 거기 닿을 수 없어 링이 구조적으로 절반 언저리에서 멈췄다 —
        // 실측 중앙값이 스타레일 48% 였다. 등급과 링이 같은 값을 보게 맞춘다.
        val top = when (metric) {
            ScoreMetric.ROLL_VALUE -> 4.5
        }
        if (average <= 0.0) return 0.0
        return (average / top).coerceIn(0.0, 1.0)
    }

    /**
     * 링 아래 점수 라벨(상세 B안, 11/30) — 무엇으로 쟀는지 밝힌다. 「유효 롤 21.3 · 최상」, 순위가 서면 「· 24명 중 3위」.
     * 유물 0장이면 「장착한 성유물이 없어요」. 유효옵션에 부옵으로 붙는 스탯이 하나도 없으면(빈 [keySet] 이나
     * 원소 피해처럼 최대 강화량 표에 없는 것만) 잴 것이 없어 「점수 기준을 정해 주세요」(순위 모수는 그대로).
     * 순위는 [RosterStanding.hasRank] 일 때만 붙인다(모수 미달이면 없음).
     */
    fun heroScoreLabel(score: CharArtifactScore, standing: RosterStanding, gameKey: String, keySet: Set<StatTok>): String {
        if (score.ranked.isEmpty()) return noRelicText(gameKey)
        if (keySet.none { maxRollOf(gameKey, it) != null }) return "점수 기준을 정해 주세요"
        val base = "${score.metric.label} ${scoreLabel(score.total)} · ${score.grade.label}"
        return if (standing.hasRank) "$base · ${standing.pool}명 중 ${standing.rank}위" else base
    }

    /** 소수 1자리 표기 — "5.4". 양 플랫폼이 같은 표기를 쓰도록 공유 [fixed] 를 재사용한다. */
    fun scoreLabel(value: Double): String = fixed(value, 1)

    /**
     * 표시용 스탯 문자열에서 숫자만 뽑는다. "62.2%" → 62.2, "1,234" → 1234.0, "+5.4%" → 5.4.
     * 파싱 실패는 0.0 — 새 표기가 들어와도 점수만 낮아질 뿐 크래시나지 않는다.
     */
    internal fun parseStatValue(raw: String): Double {
        val sb = StringBuilder()
        var started = false
        for (ch in raw) {
            when {
                ch.isDigit() || ch == '.' -> { sb.append(ch); started = true }
                ch == ',' && started -> Unit                       // 천 단위 구분자
                started -> return sb.toString().toDoubleOrNull() ?: 0.0  // 숫자 구간 종료
                else -> Unit                                        // 선행 기호(+ 등)
            }
        }
        return sb.toString().toDoubleOrNull() ?: 0.0
    }
}
