package com.gatcha.log.data.api

import com.gatcha.log.data.api.StatTok.*
import com.gatcha.log.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyStatRulesTest {

    @Test
    fun normStat_maps_labels_across_games() {
        // 원신
        assertEquals(ATK_PCT, normStat("공격력(%)"))
        assertEquals(ATK, normStat("공격력"))
        assertEquals(HP, normStat("HP(고정)"))
        assertEquals(HP_PCT, normStat("HP(%)"))
        assertEquals(ELEM_DMG, normStat("불 원소 피해 보너스"))
        assertEquals(PHYS_DMG, normStat("물리 피해 보너스"))
        assertEquals(EM, normStat("원소 마스터리"))
        assertEquals(ER, normStat("원소 충전 효율"))
        assertEquals(HEAL, normStat("치유 보너스"))
        // HSR
        assertEquals(ELEM_DMG, normStat("화염 피해"))
        assertEquals(BREAK, normStat("격파 특수효과"))
        assertEquals(BREAK, normStat("격파 특화"))   // 옛 표기 호환
        assertEquals(EHR, normStat("효과 명중"))
        assertEquals(EHR, normStat("효과 적중"))   // 옛 표기 호환
        assertEquals(SPD, normStat("속도"))
        // ZZZ
        assertEquals(ELEM_DMG, normStat("냉기 속성 피해 보너스"))
        assertEquals(ANOM_PROF, normStat("이상 장악력"))
        assertEquals(ANOM_MASTERY, normStat("이상 마스터리"))
        assertEquals(IMPACT, normStat("충격력"))
        assertEquals(ENERGY, normStat("에너지 자동 회복"))
        assertEquals(PEN, normStat("관통률"))
        // 치명
        assertEquals(CRIT_RATE, normStat("치명타 확률"))
        assertEquals(CRIT_DMG, normStat("치명타 피해"))
        // 미매핑
        assertEquals(OTHER, normStat("알 수 없는 스탯"))
    }

    @Test
    fun hsr_path_drives_role() {
        val destruction = KeyStatRules.keyStats("hsr", "화염", path = "파멸")
        assertTrue(CRIT_DMG in destruction && BREAK in destruction)
        assertFalse(HEAL in destruction)
        // 풍요(힐러)는 치명 대신 HP·치유 — 과잉강조 회귀 방지
        val abundance = KeyStatRules.keyStats("hsr", "물리", path = "풍요")
        assertTrue(HP_PCT in abundance && HEAL in abundance)
        assertFalse(CRIT_RATE in abundance)
    }

    @Test
    fun zzz_specialty_drives_role() {
        val anomaly = KeyStatRules.keyStats("zzz", "화염", specialty = "이상")
        assertTrue(ANOM_MASTERY in anomaly)
        assertFalse(CRIT_RATE in anomaly)
        // 직업 미상 → **판정 불가**. 예전엔 치명타 2종으로 넘겨짚어, 치명타를 안 쓰는 캐릭터도
        // 치명타가 유효옵션으로 잡히고 그게 그대로 유효 점수가 됐다.
        assertNull(KeyStatRules.keyStatsOrNull("zzz", "화염", specialty = ""))
        assertTrue(KeyStatRules.keyStats("zzz", "화염", specialty = "").isEmpty())
    }

    @Test
    fun gi_default_and_exceptions() {
        val default = KeyStatRules.keyStats("genshin", "불", charId = 999999)
        assertTrue(CRIT_RATE in default && ATK_PCT in default && ELEM_DMG in default)
        // 종려(HP 스케일) 예외 — HP%, 공격%는 아님
        val zhongli = KeyStatRules.keyStats("genshin", "바위", charId = 10000030)
        assertTrue(HP_PCT in zhongli)
        assertFalse(ATK_PCT in zhongli)
    }

    // ── 캐릭터별 예외 · HoYoLAB 추천 (11/30 제보: HP 캐릭터가 치명 기본값으로 강조) ──────────

    private fun ch(id: Int, path: String = "", specialty: String = "", rec: List<Int> = emptyList()) =
        EnkaChar(id = id, name = "#$id", level = 90, rank = 0, rarity = 5, path = path, specialty = specialty, recommendedProps = rec)

    @Test
    fun gi_hp_characters_are_not_crit_default() {
        val default = setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG)
        for (id in listOf(10000089, 10000087, 10000060, 10000095, 10000061, 10000082, 10000072, 10000074, 10000039, 10000102)) {
            val s = resolveKeyStats("genshin", ch(id), emptyMap()).stats
            assertTrue(HP_PCT in s, "$id HP% 없음: $s")
            assertTrue(s != default, "$id 가 치명 기본값")
        }
        // 모르는 id → 기본값
        assertEquals(default, resolveKeyStats("genshin", ch(10009999), emptyMap()).stats)
    }

    @Test
    fun gi_table_wins_over_hoyolab_recommendation_and_user_wins_over_both() {
        // 순서(사용자 결정 11/30): 사용자 > 예외 표 > HoYoLAB 추천 > 기본값.
        val rec = listOf(20, 22, 23, 42)   // 치확 · 치피 · 원충 · 물 원소
        // 표에 있는 푸리나 → 추천을 무시하고 표(HP% 포함)
        val furina = resolveKeyStats("genshin", ch(10000089, rec = rec), emptyMap())
        assertEquals(KeyStatRules.keyStats("genshin", charId = 10000089), furina.stats)
        assertTrue(HP_PCT in furina.stats && ER !in furina.stats)
        // 표 밖 id → 추천을 쓴다
        val unknown = resolveKeyStats("genshin", ch(10009999, rec = rec), emptyMap())
        assertEquals(setOf(CRIT_RATE, CRIT_DMG, ER, ELEM_DMG), unknown.stats)
        assertEquals(KeyStatSource.RULE, unknown.source)
        // 표 밖 id 인데 모르는 번호뿐 → 기본값
        assertEquals(KeyStatRules.keyStats("genshin", charId = 10009999), resolveKeyStats("genshin", ch(10009999, rec = listOf(999)), emptyMap()).stats)
        // 사용자 설정이 언제나 먼저(표 id · 표 밖 id 모두)
        for (id in listOf(10000089, 10009999)) {
            val user = resolveKeyStats("genshin", ch(id, rec = rec), mapOf("genshin:$id" to setOf("HP_PCT")))
            assertEquals(setOf(HP_PCT), user.stats)
            assertEquals(KeyStatSource.USER, user.source)
        }
    }

    @Test
    fun gi_hoyolab_recommendation_is_parsed_from_detail() {
        // 공개 픽스처(MehrakBot Aether_TestData.json)와 같은 모양. 모래(6)는 넣지 않는다.
        val o = JSONObject(
            """{"base":{"id":10000089},"recommend_relic_property":{"recommend_properties":{
              "sand_main_property_list":[6],"goblet_main_property_list":[42],"circlet_main_property_list":[20],
              "sub_property_list":[20,22,3]},"custom_properties":null,"has_set_recommend_prop":false}}""",
        )
        assertEquals(listOf(20, 22, 3, 42), giCharFromHoyo(o, emptyMap()).recommendedProps)
        // 필드가 없던 응답 · 옛 캐시 → 빈 목록
        assertTrue(giCharFromHoyo(JSONObject("""{"base":{"id":1}}"""), emptyMap()).recommendedProps.isEmpty())
    }

    @Test
    fun hsr_exceptions_override_path() {
        val blade = resolveKeyStats("hsr", ch(1205, path = "파멸"), emptyMap()).stats
        assertTrue(HP_PCT in blade && ATK_PCT !in blade)
        val firefly = resolveKeyStats("hsr", ch(1310, path = "파멸"), emptyMap()).stats
        assertTrue(BREAK in firefly && CRIT_RATE !in firefly)
        val kafka = resolveKeyStats("hsr", ch(1005, path = "공허"), emptyMap()).stats
        assertTrue(ATK_PCT in kafka && ELEM_DMG in kafka)
        // 모르는 id → 운명의 길
        assertEquals(KeyStatRules.keyStats("hsr", path = "파멸"), resolveKeyStats("hsr", ch(9999, path = "파멸"), emptyMap()).stats)
    }

    @Test
    fun zzz_exceptions_override_specialty() {
        // 7번 직업(클라렛)은 직업명을 못 읽어도 예외 표로 판정한다
        val claret = resolveKeyStats("zzz", ch(1611, specialty = ""), emptyMap())
        assertEquals(KeyStatSource.RULE, claret.source)
        assertTrue(DEF_PCT in claret.stats)
        // 유즈하 — Enka 31401(영문 Anomaly Mastery)은 인게임 「이상 장악력」 = ANOM_PROF
        assertTrue(ANOM_PROF in resolveKeyStats("zzz", ch(1411, specialty = "지원"), emptyMap()).stats)
        val miyabi = resolveKeyStats("zzz", ch(1091, specialty = "이상"), emptyMap()).stats
        assertTrue(CRIT_RATE in miyabi && ANOM_MASTERY !in miyabi)
        assertTrue(PEN in resolveKeyStats("zzz", ch(1211, specialty = "지원"), emptyMap()).stats)
        // 모르는 id → 직업 규칙, 직업도 모르면 판정 불가
        assertEquals(KeyStatRules.keyStats("zzz", specialty = "강공"), resolveKeyStats("zzz", ch(9999, specialty = "강공"), emptyMap()).stats)
        assertEquals(KeyStatSource.NONE, resolveKeyStats("zzz", ch(9999), emptyMap()).source)
    }

    @Test
    fun zzz_rupture_specialty_has_its_own_rule() {
        // 명파(직업 6)는 직업명을 못 읽어 판정 불가(점수 0)였다 — 이제 직업 규칙(HP · 치명).
        assertEquals("명파", zzzSpecialtyKo(6))
        assertEquals("", zzzSpecialtyKo(7))   // 한국어 표기 미확인
        val yixuan = resolveKeyStats("zzz", ch(1371, specialty = zzzSpecialtyKo(6)), emptyMap())
        assertEquals(KeyStatSource.RULE, yixuan.source)
        assertEquals(setOf(HP_PCT, CRIT_RATE, CRIT_DMG, ELEM_DMG), yixuan.stats)
        // 표에 없는 새 명파 에이전트도 직업 규칙으로
        assertEquals(yixuan.stats, resolveKeyStats("zzz", ch(9999, specialty = "명파"), emptyMap()).stats)
        // 후보 목록 밖 토큰 없음
        assertTrue((yixuan.stats - KeyStatRules.selectableStats("zzz").toSet()).isEmpty())
    }

    @Test
    fun every_exception_stays_inside_selectable_stats() {
        // 후보에 없는 토큰은 '바꾸기' 화면에서 안 보이는 채로 선택된다.
        val cases = listOf(
            "genshin" to KeyStatRules.GI_EXCEPTIONS,
            "hsr" to KeyStatRules.HSR_EXCEPTIONS,
            "zzz" to KeyStatRules.ZZZ_EXCEPTIONS,
        )
        for ((game, table) in cases) {
            val selectable = KeyStatRules.selectableStats(game).toSet()
            table.forEach { (id, s) -> assertTrue((s - selectable).isEmpty(), "$game $id: ${s - selectable}") }
        }
    }

    @Test
    fun isKey_integration() {
        val destruction = KeyStatRules.keyStats("hsr", "화염", path = "파멸")
        assertTrue(KeyStatRules.isKey(destruction, "치명타 피해"))
        val abundance = KeyStatRules.keyStats("hsr", "물리", path = "풍요")
        assertFalse(KeyStatRules.isKey(abundance, "공격력(%)"))
    }

    // ── 표시 순서 ────────────────────────────────────────────────────────────
    // stats 는 Set 이라 순서가 없다. iOS 로 브리지되면 Swift Set 이 되면서 캐릭터 상세에 들어갈
    // 때마다 칩이 뒤죽박죽으로 나왔다 — 순서를 여기서 고정하고 양 플랫폼이 같은 배열을 쓴다.

    @Test
    fun orderedKeyStats_followsSelectableOrder() {
        val stats = setOf(ATK_PCT, CRIT_DMG, CRIT_RATE)   // 일부러 뒤섞어 넣는다
        // genshin selectable = [치확, 치피, 공%, HP%, 방%, 원마, 원충]
        assertEquals(listOf(CRIT_RATE, CRIT_DMG, ATK_PCT), orderedKeyStats("genshin", stats))
    }

    @Test
    fun orderedKeyStats_isStableAcrossCalls() {
        val stats = setOf(SPD, CRIT_RATE, BREAK, ATK_PCT, CRIT_DMG)
        assertEquals(orderedKeyStats("hsr", stats), orderedKeyStats("hsr", stats))
    }

    @Test
    fun orderedKeyStats_appendsUnknownTokensLast() {
        // 후보에 없는 토큰(OTHER 등)도 빠지면 안 되고 뒤에 붙어야 한다.
        val out = orderedKeyStats("genshin", setOf(OTHER, CRIT_RATE))
        assertEquals(listOf(CRIT_RATE, OTHER), out)
    }

    @Test
    fun selectableStats_coverEveryTokenTheRulesCanProduce() {
        // 룰이 뽑는 유효옵션이 후보 목록에 없으면, '바꾸기' 화면에 **안 보이면서 선택된 채로 남아**
        // 사용자가 해제할 수 없다. 실제로 원신 원소 피해 보너스·HSR 속도/격파·ZZZ 이상 마스터리가 그랬다.
        val cases = listOf(
            "genshin" to KeyStatRules.keyStats("genshin", charId = 999999),
            "hsr" to KeyStatRules.keyStats("hsr", path = "파멸"),
            "hsr" to KeyStatRules.keyStats("hsr", path = "풍요"),
            "zzz" to KeyStatRules.keyStats("zzz", specialty = "이상"),
            "zzz" to KeyStatRules.keyStats("zzz", specialty = "강공"),
        )
        for ((game, stats) in cases) {
            val selectable = KeyStatRules.selectableStats(game).toSet()
            val missing = stats - selectable
            assertTrue(missing.isEmpty(), "$game 후보 목록에 없는 유효옵션: $missing")
        }
    }

    @Test
    fun orderedKeyStats_emptyStaysEmpty() {
        assertTrue(orderedKeyStats("zzz", emptySet()).isEmpty())
    }

    // ── 인게임 옵션명 ────────────────────────────────────────────────────────

    @Test
    fun statLabel_usesPerGameInGameNames() {
        // 같은 토큰이라도 게임마다 인게임 표기가 다르다.
        assertEquals("치유 보너스", statLabel(HEAL, "genshin"))
        assertEquals("치유량 보너스", statLabel(HEAL, "hsr"))
        assertEquals("원소 피해 보너스", statLabel(ELEM_DMG, "genshin"))
        assertEquals("속성 피해 보너스", statLabel(ELEM_DMG, "hsr"))
        assertEquals("속성 피해 보너스", statLabel(ELEM_DMG, "zzz"))
        assertEquals("에너지 자동 회복", statLabel(ENERGY, "zzz"))
        assertEquals("에너지 회복 효율", statLabel(ENERGY, "hsr"))
        assertEquals("이상 마스터리", statLabel(ANOM_MASTERY, "zzz"))
        assertEquals("효과 명중", statLabel(EHR, "hsr"))   // '적중' 아님
        assertEquals("격파 특수효과", statLabel(BREAK, "hsr"))   // '격파 특화' 아님
        assertEquals("관통률", statLabel(PEN, "zzz"))
    }

    @Test
    fun zzz_english_anomaly_labels_follow_korean_in_game_names() {
        // 영문과 한국어 이름이 엇갈린다(Enka zzz locs): Anomaly Mastery = 「이상 장악력」, Anomaly Proficiency = 「이상 마스터리」.
        // 예전엔 영문을 글자대로 옮겨 영문 계정에서 둘이 뒤바뀌었다.
        assertEquals("이상 장악력", zzzKrStat("Anomaly Mastery"))
        assertEquals("이상 마스터리", zzzKrStat("Anomaly Proficiency"))
        assertEquals(ANOM_PROF, normStat("Anomaly Mastery"))
        assertEquals(ANOM_MASTERY, normStat("Anomaly Proficiency"))
        // 영문 · 한국어 계정이 같은 토큰으로 모인다
        assertEquals(normStat("이상 장악력"), normStat(zzzKrStat("Anomaly Mastery")))
        assertEquals(normStat("이상 마스터리"), normStat(zzzKrStat("Anomaly Proficiency")))
        // 옛 캐시의 '이상 숙련'은 앱이 "Anomaly Mastery" 를 옮긴 이름 → 장악력
        assertEquals(ANOM_PROF, normStat("이상 숙련"))
    }

    @Test
    fun normStat_readsZzzAnomalyMasteryNotElementalMastery() {
        // '이상 마스터리'(ZZZ)가 '마스터리' 규칙에 먼저 걸려 EM(원신 원소 마스터리)으로
        // 잡히던 버그. EM 은 젠레스 후보에 없어서 강조·유효 점수에서 통째로 빠졌다.
        assertEquals(ANOM_MASTERY, normStat("이상 마스터리"))
        assertEquals(EM, normStat("원소 마스터리"))
    }

    // ── 메인 옵션 적합 표식 ─────────────────────────────────────────────────

    @Test
    fun 메인이_유효옵션이면_적합이다() {
        val keys = setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG)
        assertTrue(isMainFit("genshin", "공간의 성배", "원소 피해 보너스", "46.6%", keys))
        assertTrue(isMainFit("genshin", "이성의 왕관", "치명타 확률", "31.1%", keys))
        // 라벨은 "공격력"인데 값이 비율이다 — 값을 함께 봐야 공격%로 읽힌다.
        assertTrue(isMainFit("genshin", "시간의 모래", "공격력", "46.6%", keys))
    }

    @Test
    fun 고정_메인_슬롯에는_표식을_붙이지_않는다() {
        // 생명의 꽃(HP)·죽음의 깃털(공격력)은 사용자가 못 바꾼다 — 칭찬도 지적도 뜻이 없다.
        val keys = setOf(CRIT_RATE, CRIT_DMG, ATK_PCT, ELEM_DMG)
        assertFalse(isMainFit("genshin", "생명의 꽃", "HP", "4780", keys))
        assertFalse(isMainFit("genshin", "죽음의 깃털", "공격력", "311", keys))
        assertFalse(isMainFit("hsr", "머리", "HP", "705", setOf(ATK_PCT)))
        assertFalse(isMainFit("hsr", "핸드", "공격력", "352", setOf(ATK_PCT)))
    }

    @Test
    fun 맞을_때만_말한다() {
        val keys = setOf(CRIT_RATE, CRIT_DMG)
        // 유효옵션에 없다고 "틀렸다"고 하지 않는다 — false 는 '표식 없음'이지 '부적합'이 아니다.
        assertFalse(isMainFit("genshin", "시간의 모래", "원소 충전 효율", "51.8%", keys))
        // 판정 불가(빈 집합)·점수 미사용 게임도 마찬가지로 침묵한다.
        assertFalse(isMainFit("genshin", "공간의 성배", "치명타 확률", "31.1%", emptySet()))
        assertFalse(isMainFit("zzz", "4번 디스크", "치명타 확률", "24.0%", keys))
    }
}
