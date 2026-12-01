package com.gatcha.log.data.api

import com.gatcha.log.util.fixed
import kotlin.math.ceil

/**
 * 로스터 안에서의 상대 위치 — "이 캐릭터 잘 컸나"에 답하기 위한 순위·백분위.
 *
 * 유물 점수([ArtifactScoring.scoreChar])는 지금까지 **그 캐릭터 안에서만** 쓰고 버렸다.
 * 같은 계산을 로스터 전체로 펼치면 순위가 새 데이터 없이 나온다.
 *
 * ## 모수를 좁히는 이유
 *
 * 그냥 세면 순위가 거짓말을 한다.
 * - **게임을 섞으면 안 된다.** 세 게임 모두 유효 롤이지만 최대 강화량 · 유효옵션이 게임마다 달라
 *   스케일이 다르다([ArtifactScore] 문서). 47명을 한 줄로 세우는 순간 지표가 뒤섞인다.
 * - **상세가 없는 캐릭터는 셀 수 없다.** HoYoLAB 미연동이면 Enka 는 인게임에서 공개한
 *   쇼케이스분만 준다([EnkaApi] `avatarInfoList`). 유물이 없으니 점수가 0이고,
 *   0점 40명 위에 서서 "1위"가 된다.
 * - **육성 안 한 캐릭터도 셀 수 없다.** 레벨 1짜리가 분모에 있으면 순위가 부풀려진다.
 *
 * 그래서 모수는 **같은 게임 · [DETAIL 있음] · 유물 장착 · [MIN_LEVEL] 이상**이고,
 * 그마저 [MIN_POOL] 명이 안 되면 순위를 내지 않는다([hasRank] = false).
 * "3명 중 1위"는 알려 줄 값어치가 없다.
 *
 * @param rank 1부터. 동점은 같은 순위(경쟁 순위). [hasRank] 가 false 면 0
 * @param pool 순위 계산에 실제로 들어간 인원 — 화면에 **반드시 함께 밝힌다**
 * @param percentile 상위 N%(1~100). [hasRank] 가 false 면 0
 * @param detailedCount 이 게임에서 상세를 읽을 수 있었던 인원(모수 미달 사유 안내용)
 */
data class RosterStanding(
    val rank: Int,
    val pool: Int,
    val percentile: Int,
    val hasRank: Boolean,
    val detailedCount: Int,
) {
    companion object {
        /** 순위를 그리기 위한 최소 모수. 이보다 적으면 비교가 아니라 조롱이 된다. */
        const val MIN_POOL = 10

        /** 모수에 넣을 최소 레벨 — 육성을 시작한 캐릭터만 센다. */
        const val MIN_LEVEL = 70

        /** 순위 없음. */
        val NONE = RosterStanding(0, 0, 0, false, 0)
    }
}

// '다음 한 걸음'(NextStep · nextStep · rollsOf)은 여기 있었다.
//
// 유일한 소비처였던 '이 캐릭터는' 카드를 양 플랫폼에서 걷어내면서(2026-09-08) 계산만 하고
// 버려지는 코드가 됐다. 게다가 후보 집합에 **부옵션으로 붙지도 않는 스탯**이 섞여 있어
// (풍요의 치유량 보너스, 파멸·수렵·지식의 속성 피해 보너스 — 셋 다 상시 0롤)
// 화면에 올리는 순간 "손댈 수 없는 항목"을 조언하게 되는 상태였다(PRD N2).
//
// 되살릴 때는 후보를 `ArtifactScoring.maxRollOf(gameKey, tok) != null` 로 먼저 거르고,
// 원신만 덮던 테스트에 스타레일 경로를 반드시 추가할 것.

object RosterStandings {

    /**
     * 모수에 넣을 수 있는 캐릭터인가 — 상세가 있고, 유물을 꼈고, 레벨이 [RosterStanding.MIN_LEVEL] 이상.
     */
    fun isRankable(c: EnkaChar): Boolean =
        c.detailed && c.artifacts.isNotEmpty() && c.level >= RosterStanding.MIN_LEVEL

    /**
     * [target] 이 [roster] 안에서 몇 위인지. [roster] 는 **같은 게임**의 캐릭터만 넘긴다.
     *
     * 각 캐릭터의 점수는 그 캐릭터의 유효옵션으로 매긴다([resolveKeyStats]) — 유효옵션이
     * 다르면 같은 유물도 점수가 다르므로, 하나의 기준으로 몰아 재면 비교가 어긋난다.
     * (세 게임 모두 유효 롤이라 유효옵션이 다르면 결과도 달라진다 — 11/30 원신 CV 폐지.)
     */
    fun of(
        target: EnkaChar,
        roster: List<EnkaChar>,
        gameKey: String,
        overrides: Map<String, Set<String>> = emptyMap(),
    ): RosterStanding {
        // 점수를 안 쓰는 게임은 순위도 없다 — 순위는 점수를 줄 세운 것이라 같이 무너진다.
        if (!usesArtifactScore(gameKey)) return RosterStanding.NONE
        val detailed = roster.count { it.detailed }
        val pool = roster.filter { isRankable(it) }
        if (!isRankable(target) || pool.size < RosterStanding.MIN_POOL) {
            return RosterStanding.NONE.copy(detailedCount = detailed)
        }

        val myScore = totalOf(target, gameKey, overrides)
        // 동점은 같은 순위 — 나보다 **높은** 점수만 센다.
        val above = pool.count { it.id != target.id && totalOf(it, gameKey, overrides) > myScore }
        val rank = above + 1
        // 상위 N% — 1위가 0% 로 보이지 않게 올림한다. 100 을 넘지 않는다.
        val percentile = ceil((rank.toDouble() / pool.size) * 100).toInt().coerceIn(1, 100)
        return RosterStanding(rank, pool.size, percentile, true, detailed)
    }

    /** 캐릭터 1인의 유물 총점 — 그 캐릭터의 유효옵션 기준. */
    private fun totalOf(c: EnkaChar, gameKey: String, overrides: Map<String, Set<String>>): Double {
        val keys = resolveKeyStats(gameKey, c, overrides).stats
        return ArtifactScoring.scoreChar(c.artifacts, keys, gameKey).total
    }
}
