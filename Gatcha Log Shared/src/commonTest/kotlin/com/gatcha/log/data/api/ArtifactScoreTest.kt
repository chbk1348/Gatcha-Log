package com.gatcha.log.data.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 유물 평가 산식 — **세 게임 모두 유효 롤**(부옵션 ÷ 최대 1회 강화량), 캐릭터 유효옵션만 합산.
 * 원신 아카샤 CV(치확×2 + 치피)는 11/30 에 걷었다 — 치명타를 키우지 않는 캐릭터에게 거짓 점수가 됐다.
 *
 * 숫자가 그대로 화면에 뜨고 유저가 외부 사이트와 대조하는 값이라, 경계·예외를 여기 고정한다.
 */
class ArtifactScoreTest {

    private fun art(vararg subs: Pair<String, String>, main: Pair<String, String> = "공격력(%)" to "46.6%") =
        EnkaArtifact(
            slot = "성배",
            setName = "테스트 세트",
            level = 20,
            main = EnkaStatLine(main.first, main.second),
            subs = subs.map { EnkaStatLine(it.first, it.second) },
        )

    private val giCrit = setOf(StatTok.CRIT_RATE, StatTok.CRIT_DMG, StatTok.ATK_PCT, StatTok.ELEM_DMG)

    // ── 지표 선택 ───────────────────────────────────────────────────────────

    @Test
    fun metricIsRollValueForEveryGame() {
        assertEquals(ScoreMetric.ROLL_VALUE, metricOf("genshin"))
        assertEquals(ScoreMetric.ROLL_VALUE, metricOf("hsr"))
        assertEquals(ScoreMetric.ROLL_VALUE, metricOf("zzz"))
    }

    // ── 원신: 유효 롤(11/30) ───────────────────────────────────────────────

    @Test
    fun genshinRollsUseGiMaxRoll() {
        // 원신 5성 최대 1회: 치확 3.89 · 치피 7.77. 치확 10 + 치피 20 ≈ 2.57 + 2.57 ≈ 5.1 롤.
        val s = ArtifactScoring.score(art("치명타 확률" to "10.0%", "치명타 피해" to "20.0%"), giCrit, "genshin")
        assertEquals(10.0 / 3.89 + 20.0 / 7.77, s.value, 0.0001)
        assertEquals(5.1, (s.value * 10).toInt() / 10.0)
        assertEquals(ScoreMetric.ROLL_VALUE, s.metric)
    }

    @Test
    fun genshinOnlyKeyStatsOfThatCharacterCount() {
        // 코코미(HP% 만) — 치명타가 아무리 잘 붙어도 점수에 안 들어간다. HP% 1롤(5.83)만 센다.
        val kokomi = setOf(StatTok.HP_PCT)
        val s = ArtifactScoring.score(
            art("치명타 확률" to "10.0%", "치명타 피해" to "20.0%", "HP(%)" to "5.83%"), kokomi, "genshin",
        )
        assertEquals(1.0, s.value, 0.0001)
    }

    @Test
    fun genshinMainOnlyStatsInKeySetScoreZero() {
        // 원소 피해 · 치유는 부옵에 안 붙어 최대 강화량 표에 없다 — 키셋에 있어도 0(정규화 안 함).
        val s = ArtifactScoring.score(art("치명타 확률" to "10.0%"), setOf(StatTok.ELEM_DMG, StatTok.HEAL), "genshin")
        assertEquals(0.0, s.value)
        assertTrue(s.isEmpty)
    }

    // ── 스타레일·젠레스: 유효 롤 ────────────────────────────────────────────

    @Test
    fun rollsAreSubstatValueDividedByMaxRoll() {
        // 스타레일 치확 최대 롤 3.24 / 치피 6.48.
        val hunt = setOf(StatTok.CRIT_RATE, StatTok.CRIT_DMG, StatTok.ATK_PCT)
        val s = ArtifactScoring.score(art("치명타 확률" to "6.48%", "치명타 피해" to "12.96%"), hunt, "hsr")
        assertEquals(4.0, s.value, 0.0001)   // 2롤 + 2롤
        assertEquals(ScoreMetric.ROLL_VALUE, s.metric)
    }

    @Test
    fun onlyKeyStatsOfThatCharacterCount() {
        // 힐러(풍요) 유효옵션 = HP%·치유·속도 → 치명타는 아무리 잘 떠도 0점.
        val healer = setOf(StatTok.HP_PCT, StatTok.HEAL, StatTok.SPD)
        val s = ArtifactScoring.score(art("치명타 확률" to "12.9%", "치명타 피해" to "25.9%"), healer, "hsr")
        assertEquals(0.0, s.value)
        assertTrue(s.isEmpty)
    }

    @Test
    fun differentStatUnitsAreComparableAfterRollConversion() {
        // 스타레일 속도(1롤 2.6)와 치명타 피해(1롤 6.48)는 값 크기가 다르지만 롤로는 같은 2롤.
        val harmony = setOf(StatTok.SPD, StatTok.EHR, StatTok.ATK_PCT, StatTok.BREAK)
        val hunt = setOf(StatTok.CRIT_RATE, StatTok.CRIT_DMG, StatTok.ATK_PCT, StatTok.SPD)
        assertEquals(2.0, ArtifactScoring.score(art("속도" to "5.2"), harmony, "hsr").value, 0.0001)
        assertEquals(2.0, ArtifactScoring.score(art("치명타 피해" to "12.96%"), hunt, "hsr").value, 0.0001)
    }

    @Test
    fun sameStatScoresDifferentlyPerGameTable() {
        // 치확 1롤: 스타레일 3.24 · 젠레스 2.4.
        val subs = arrayOf("치명타 확률" to "9.72%")
        assertEquals(3.0, ArtifactScoring.score(art(*subs), giCrit, "hsr").value, 0.0001)
        assertEquals(9.72 / 2.4, ArtifactScoring.score(art(*subs), giCrit, "zzz").value, 0.0001)
    }

    @Test
    fun mainOnlyStatsScoreZeroEvenWhenInKeySet() {
        // 속성 피해·치유는 메인 전용이라 최대 롤값 표에 없다 → 0 (크래시 없이 무시).
        val s = ArtifactScoring.score(art("화염 속성 피해 보너스" to "46.6%"), giCrit, "hsr")
        assertEquals(0.0, s.value)
    }

    @Test
    fun rollValueExcludesMainStat() {
        val hunt = setOf(StatTok.CRIT_RATE, StatTok.CRIT_DMG)
        val s = ArtifactScoring.score(art("효과 저항" to "5.8%", main = "치명타 피해" to "62.2%"), hunt, "hsr")
        assertEquals(0.0, s.value)
    }

    // ── 게임별 라벨 흡수 ─────────────────────────────────────────────────────

    @Test
    fun sameScoreAcrossGameLabelVariants() {
        // ZZZ 는 계정 언어에 따라 영문 라벨이 그대로 올 수 있다(zzzKrStat 미매칭분).
        val ko = ArtifactScoring.score(art("치명타 확률" to "4.8%", "치명타 피해" to "9.6%"), giCrit, "zzz")
        val en = ArtifactScoring.score(art("CRIT Rate" to "4.8%", "CRIT DMG" to "9.6%"), giCrit, "zzz")
        assertEquals(ko.value, en.value)
        assertEquals(4.0, ko.value, 0.0001)   // 치확 2롤 + 치피 2롤
    }

    // ── 유효옵션 판정(UI 유효 뱃지 · 진한 부옵과 동일 소스) ───────────────────────────────

    @Test
    fun isEffectiveMatchesKeyStatRules() {
        val harmony = setOf(StatTok.SPD, StatTok.EHR)
        assertTrue(ArtifactScoring.isEffective(harmony, "속도"))
        assertTrue(ArtifactScoring.isEffective(harmony, "효과 명중"))
        // 치명타는 화합 캐릭 유효옵션이 아니다 — 강조에서 빠져야 한다.
        assertTrue(!ArtifactScoring.isEffective(harmony, "치명타 피해"))
        assertTrue(!ArtifactScoring.isEffective(harmony, "알 수 없는 스탯"))
    }

    // ── 등급 밴드 ───────────────────────────────────────────────────────────

    @Test
    fun rollValueGradeBands() {
        val m = ScoreMetric.ROLL_VALUE
        assertEquals(ArtifactGrade.EXCELLENT, ArtifactScoring.gradeOf(6.0, m))
        assertEquals(ArtifactGrade.GOOD, ArtifactScoring.gradeOf(5.9, m))
        assertEquals(ArtifactGrade.GOOD, ArtifactScoring.gradeOf(4.5, m))
        assertEquals(ArtifactGrade.FAIR, ArtifactScoring.gradeOf(3.0, m))
        assertEquals(ArtifactGrade.POOR, ArtifactScoring.gradeOf(1.5, m))
        assertEquals(ArtifactGrade.BAD, ArtifactScoring.gradeOf(1.4, m))
    }

    // ── 캐릭터 집계 ─────────────────────────────────────────────────────────

    @Test
    fun scoreCharRanksDescendingAndAveragesPerPiece() {
        val hunt = setOf(StatTok.CRIT_RATE, StatTok.CRIT_DMG)
        val low = art("치명타 피해" to "6.48%")     // 1롤
        val high = art("치명타 확률" to "9.72%")    // 3롤
        val mid = art("치명타 피해" to "12.96%")    // 2롤
        val res = ArtifactScoring.scoreChar(listOf(low, high, mid), hunt, "hsr")
        assertEquals(listOf(3.0, 2.0, 1.0), res.ranked.map { (it.score.value * 10).toInt() / 10.0 })
        assertEquals(6.0, res.total, 0.0001)
        // 평균의 분모는 **착용 수가 아니라 정규 장수**다(스타레일 6칸).
        // 3장만 낀 캐릭터가 6장 낀 캐릭터보다 유리해지지 않게 하려는 것 — 빈 칸은 0점이다.
        assertEquals(1.0, res.average, 0.0001)
        // 6칸 중 3칸만 낀 상태라 캐릭터 등급은 바닥이다 — 빈 칸이 0점으로 잡히기 때문이다.
        assertEquals(ArtifactGrade.BAD, res.grade)
        assertEquals(ScoreMetric.ROLL_VALUE, res.metric)
    }

    @Test
    fun scoreCharUsesRollValueForGenshin() {
        val a = art("치명타 확률" to "7.78%")                           // 2롤
        val b = art("치명타 피해" to "15.54%", "치명타 확률" to "3.89%")  // 2롤 + 1롤
        val res = ArtifactScoring.scoreChar(listOf(a, b), giCrit, "genshin")
        assertEquals(5.0, res.total, 0.0001)
        // 원신 정규 장수 5칸 — 2장만 꼈으므로 5/5 = 1.0
        assertEquals(1.0, res.average, 0.0001)
        assertEquals(ArtifactGrade.BAD, res.grade)   // 캐릭터 밴드에서 1.0 은 '최하'
        assertEquals(ScoreMetric.ROLL_VALUE, res.metric)
        assertEquals(3.0, res.ranked.first().score.value, 0.0001)   // 내림차순
    }

    @Test
    fun 캐릭터_밴드는_장당_밴드와_다르다() {
        // ⚠️ 예전엔 둘이 같아서 **최상이 도달 불가**였다(실측 캐릭터 평균 최대: HSR 5.1).
        // 장당 문턱(6.0)은 그대로 두고, 캐릭터 문턱만 분포로 다시 잡았다.
        val rv = ScoreMetric.ROLL_VALUE
        assertEquals(ArtifactGrade.GOOD, ArtifactScoring.gradeOf(5.0, rv), "1장 5.0 은 '상'")
        assertEquals(ArtifactGrade.EXCELLENT, ArtifactScoring.gradeOfChar(5.0, rv), "캐릭터 평균 5.0 은 '최상'")
        assertEquals(ArtifactGrade.GOOD, ArtifactScoring.gradeOfChar(3.6, rv))
        assertEquals(ArtifactGrade.FAIR, ArtifactScoring.gradeOfChar(2.4, rv))
        assertEquals(ArtifactGrade.POOR, ArtifactScoring.gradeOfChar(1.2, rv))
        // 문턱 바로 아래는 한 단 아래다.
        assertEquals(ArtifactGrade.GOOD, ArtifactScoring.gradeOfChar(4.49, rv))
        assertEquals(ArtifactGrade.FAIR, ArtifactScoring.gradeOfChar(3.59, rv))
        assertEquals(ArtifactGrade.POOR, ArtifactScoring.gradeOfChar(2.39, rv))
        assertEquals(ArtifactGrade.BAD, ArtifactScoring.gradeOfChar(1.19, rv))
    }

    @Test
    fun 링은_캐릭터_최상_문턱을_분모로_쓴다() {
        // 등급이 '최상'인 순간 링도 가득이어야 한다 — 둘이 다른 분모를 쓰면 화면이 어긋난다.
        assertEquals(1.0, ArtifactScoring.excellenceProgress(4.5, ScoreMetric.ROLL_VALUE), 0.0001)
        // 실측 중앙값(HSR 2.9)이 절반을 넘어야 한다 — 예전엔 48% 였다.
        assertTrue(ArtifactScoring.excellenceProgress(2.9, ScoreMetric.ROLL_VALUE) > 0.6)
    }

    @Test
    fun 평균은_착용_수가_아니라_정규_장수로_나눈다() {
        // P5 — 좋은 것만 몇 장 낀 캐릭터가 다 낀 캐릭터를 앞지르지 않게.
        val one = art("치명타 확률" to "7.78%")   // 2롤
        val few = ArtifactScoring.scoreChar(listOf(one), giCrit, "genshin")
        val many = ArtifactScoring.scoreChar(List(5) { one }, giCrit, "genshin")
        assertEquals(0.4, few.average, 0.0001)
        assertEquals(2.0, many.average, 0.0001)
        assertTrue(many.average > few.average, "같은 품질이면 많이 낀 쪽이 높아야 한다")
        // 평균이 합계의 상수배 — 등급(평균)과 순위(합계)가 같은 축에 놓인다.
        assertEquals(many.total / 5.0, many.average, 0.0001)
    }

    @Test
    fun scoreCharHandlesEmptyList() {
        val res = ArtifactScoring.scoreChar(emptyList(), giCrit, "genshin")
        assertEquals(0.0, res.total)
        assertEquals(0.0, res.average)
        assertTrue(res.ranked.isEmpty())
        assertEquals(ArtifactGrade.BAD, res.grade)
    }

    // ── 파싱·표기 ───────────────────────────────────────────────────────────

    @Test
    fun parseStatValueHandlesDisplayFormats() {
        assertEquals(62.2, ArtifactScoring.parseStatValue("62.2%"))
        assertEquals(5.4, ArtifactScoring.parseStatValue("+5.4%"))
        assertEquals(1234.0, ArtifactScoring.parseStatValue("1,234"))
        assertEquals(7.0, ArtifactScoring.parseStatValue("7"))
        assertEquals(0.0, ArtifactScoring.parseStatValue(""))
        assertEquals(0.0, ArtifactScoring.parseStatValue("—"))
    }

    @Test
    fun scoreLabelKeepsOneDecimal() {
        assertEquals("5.4", ArtifactScoring.scoreLabel(5.44))
        assertEquals("5.5", ArtifactScoring.scoreLabel(5.46))
        assertEquals("6.0", ArtifactScoring.scoreLabel(5.96))
        assertEquals("0.0", ArtifactScoring.scoreLabel(0.0))
    }
}
