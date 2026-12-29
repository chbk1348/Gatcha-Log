package com.gatcha.log.data.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 캐릭터 상세 B안(히어로 + 탭, 11/30)의 문구 — 두 플랫폼이 같은 값을 그린다. */
class CharDetailTextTest {

    private fun c(element: String = "물", rarity: Int = 5, path: String = "", specialty: String = "", camp: String = "", name: String = "푸리나") =
        EnkaChar(id = 1, name = name, level = 90, rank = 2, rarity = rarity, element = element, path = path, specialty = specialty, camp = camp)

    @Test
    fun tabLabelsUseGameRankTitle() {
        assertEquals(listOf("스탯", "장비", "운명의 자리"), CharTab.entries.map { charTabLabel("genshin", it) })
        assertEquals("성혼", charTabLabel("hsr", CharTab.RANK))
        assertEquals("형상 시네마", charTabLabel("zzz", CharTab.RANK))
    }

    @Test
    fun heroMetaPutsRoleAfterRarity() {
        assertEquals("물 · 5성 · Lv.90", heroMeta("genshin", c()))
        assertEquals("화염 · 5성 · 파멸 · Lv.90", heroMeta("hsr", c(element = "화염", path = "파멸")))
        assertEquals("서리 · S급 · 이상 · Lv.90", heroMeta("zzz", c(element = "서리", specialty = "이상")))
        assertEquals("5성 · Lv.90", heroMeta("genshin", c(element = "")))
    }

    @Test
    fun heroBadgePrefersSpecialThenCamp() {
        assertEquals("폰타인의 신", heroBadge("genshin", c(), "폰타인"))
        assertEquals("스네즈나야의 신", heroBadge("genshin", c(name = "아나스타샤"), "스네즈나야"))
        assertEquals("몬드", heroBadge("genshin", c(name = "엠버"), "몬드"))
        assertEquals("빅토리아 하우스키핑", heroBadge("zzz", c(name = "엘렌", camp = "빅토리아 하우스키핑"), null))
        assertNull(heroBadge("hsr", c(name = "반디"), null))
    }

    @Test
    fun rankAndRefineLabels() {
        assertEquals("운명의 자리 2 / 6", rankLine("genshin", 2))
        assertEquals("성혼 0 / 6", rankLine("hsr", -1))
        assertEquals("0 / 6 개방", rankOpenLabel(-1))
        val w = EnkaWeapon(name = "제례검", level = 90, refinement = 5, main = null, sub = null)
        assertEquals("Lv.90 · 재련 5", weaponMeta("genshin", w))
        assertEquals("Lv.90 · 중첩 5", weaponMeta("hsr", w))
        assertEquals("Lv.90 · R5", weaponMeta("zzz", w))
        assertEquals("Lv.90", weaponMeta("zzz", w.copy(refinement = 0)))
    }

    @Test
    fun setSummaryJoinsSets() {
        assertEquals("", setSummary(emptyList()))
        assertEquals("황금 극단 4세트", setSummary(listOf(EnkaSet("황금 극단", 4))))
        assertEquals("A 2세트 · B 2세트", setSummary(listOf(EnkaSet("A", 2), EnkaSet("B", 2))))
        assertEquals("장신구", setKindBadge(EnkaSet("차원계", 2, kind = "장신구")))
        assertNull(setKindBadge(EnkaSet("터널", 4, kind = "유물")))
        assertNull(setKindBadge(EnkaSet("황금 극단", 4)))
    }

    @Test
    fun heroScoreLabelCases() {
        val art = EnkaArtifact("꽃", "", 20, EnkaStatLine("HP", "4,780"), listOf(EnkaStatLine("치명타 확률", "10.5%"), EnkaStatLine("치명타 피해", "21.0%")))
        val crit = setOf(StatTok.CRIT_RATE, StatTok.CRIT_DMG)
        val gi = ArtifactScoring.scoreChar(listOf(art), crit, "genshin")   // 10.5/3.89 + 21/7.77 ≈ 5.4
        assertEquals("유효 롤 5.4 · ${gi.grade.label}", ArtifactScoring.heroScoreLabel(gi, RosterStanding.NONE, "genshin", crit))
        val ranked = RosterStanding(3, 24, 13, true, 30)
        assertEquals("유효 롤 5.4 · ${gi.grade.label} · 24명 중 3위", ArtifactScoring.heroScoreLabel(gi, ranked, "genshin", crit))
        // 부옵으로 붙는 스탯이 키셋에 없으면(원소 피해만) 잴 것이 없다 — 원신도 스타레일과 같다.
        assertEquals("점수 기준을 정해 주세요", ArtifactScoring.heroScoreLabel(gi, ranked, "genshin", setOf(StatTok.ELEM_DMG)))
        // 유물 0장 · 스타레일 판정 불가
        val none = ArtifactScoring.scoreChar(emptyList(), emptySet(), "hsr")
        assertEquals("장착한 유물이 없어요", ArtifactScoring.heroScoreLabel(none, ranked, "hsr", emptySet()))
        val hsr = ArtifactScoring.scoreChar(listOf(art), emptySet(), "hsr")
        assertEquals("점수 기준을 정해 주세요", ArtifactScoring.heroScoreLabel(hsr, ranked, "hsr", emptySet()))
    }
}
