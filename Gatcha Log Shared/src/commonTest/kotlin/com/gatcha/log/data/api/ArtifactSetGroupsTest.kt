package com.gatcha.log.data.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 장비 탭 유물 세트별 묶음(12/1) — 매칭 · 순서 · 1개짜리 · 묶을 수 없을 때 null. */
class ArtifactSetGroupsTest {

    private fun a(slot: String, set: String) =
        EnkaArtifact(slot = slot, setName = set, level = 20, main = EnkaStatLine("HP", "4,780"), subs = emptyList())

    private fun eff(vararg tiers: Pair<Int, Boolean>) = tiers.map { (n, on) -> EnkaSetEffect(n, "효과$n", on) }

    private val gi = listOf("꽃", "깃털", "모래", "성배", "왕관")

    private fun summary(gs: List<ArtifactSetGroup>?) = gs?.map { "${it.name}:${it.count}:${it.artifacts.joinToString("") { a -> a.slot.take(1) }}" }

    @Test
    fun genshinFourPlusOne() {
        val arts = listOf(a(gi[0], "A"), a(gi[1], "A"), a(gi[2], "B"), a(gi[3], "A"), a(gi[4], "A"))
        val gs = artifactSetGroups(arts, listOf(EnkaSet("A", 4, eff(2 to true, 4 to true))))
        assertEquals(listOf("A:4:꽃깃성왕", "B:1:모"), summary(gs))
        assertEquals(listOf(EnkaSetEffect(2, "", false)), gs!![1].effects)
        assertEquals("1개 장착", setCountLabel(gs[1]))
    }

    @Test
    fun genshinTwoTwoOneKeepsFirstSlotOrderOnTie() {
        val arts = listOf(a(gi[0], "B"), a(gi[1], "A"), a(gi[2], "A"), a(gi[3], "B"), a(gi[4], "C"))
        // 응답 순서가 A, B 여도 동률이면 인게임 첫 부위(꽃 = B)가 먼저.
        val gs = artifactSetGroups(arts, listOf(EnkaSet("A", 2, eff(4 to false, 2 to true)), EnkaSet("B", 2, eff(2 to true, 4 to false))))
        assertEquals(listOf("B:2:꽃성", "A:2:깃모", "C:1:왕"), summary(gs))
        assertEquals(listOf(2, 4), gs!![1].effects.map { it.pieces })
    }

    @Test
    fun genshinTwoPlusSinglesEachOwnGroup() {
        val arts = listOf(a(gi[0], "C"), a(gi[1], "A"), a(gi[2], "B"), a(gi[3], "A"), a(gi[4], "D"))
        val gs = artifactSetGroups(arts, listOf(EnkaSet("A", 2, eff(2 to true))))
        assertEquals(listOf("A:2:깃성", "C:1:꽃", "B:1:모", "D:1:왕"), summary(gs))
    }

    @Test
    fun hsrRelicsBeforeOrnaments() {
        val arts = listOf(
            a("머리", "R"), a("핸드", "R"), a("바디", "Q"), a("신발", "R"), a("차원 구체", "O"), a("연결 매듭", "O"),
        )
        val sets = listOf(EnkaSet("O", 2, eff(2 to true), kind = "장신구"), EnkaSet("R", 2, eff(2 to true), kind = "유물"))
        val gs = artifactSetGroups(arts, sets)
        // mihomo 는 장착 수 대신 발동 단계(2)를 준다 — 머리는 실제 유물 수(3).
        assertEquals(listOf("R:3:머핸신", "Q:1:바", "O:2:차연"), summary(gs))
        assertEquals(listOf(null, null, "장신구"), gs!!.map { it.badge })
    }

    @Test
    fun zzzSixSlots() {
        val arts = (1..6).map { a("${it}번", if (it <= 4) "D" else "E") }
        val gs = artifactSetGroups(arts, listOf(EnkaSet("D", 4, eff(2 to true, 4 to true)), EnkaSet("E", 2, eff(2 to true, 4 to false))))
        assertEquals(listOf("D:4:1234", "E:2:56"), summary(gs))
    }

    @Test
    fun cannotGroupReturnsNull() {
        // 원신 Enka 쇼케이스 — 세트 이름을 못 푼다.
        assertNull(artifactSetGroups(gi.map { a(it, "") }, emptyList()))
        // 이름이 안 맞는다(조각 이름 등) — 세트에 맞는 유물이 장착 수보다 적다.
        assertNull(artifactSetGroups(listOf(a("머리", "조각1"), a("핸드", "조각2")), listOf(EnkaSet("R", 2, eff(2 to true)))))
        // 세트 정보가 빠진 2개 이상.
        assertNull(artifactSetGroups(listOf(a(gi[0], "A"), a(gi[1], "A")), emptyList()))
        assertNull(artifactSetGroups(emptyList(), emptyList()))
    }

    @Test
    fun duplicateSetNameReturnsNull() {
        val arts = listOf(a(gi[0], "A"), a(gi[1], "A"))
        assertNull(artifactSetGroups(arts, listOf(EnkaSet("A", 2, eff(2 to true)), EnkaSet("A", 2, eff(2 to true)))))
    }

    @Test
    fun fewerMatchedThanCountReturnsNull() {
        // 이름은 맞지만 4개 장착이라는 세트에 유물이 3개뿐.
        val arts = listOf(a(gi[0], "A"), a(gi[1], "A"), a(gi[2], "A"), a(gi[3], "B"))
        assertNull(artifactSetGroups(arts, listOf(EnkaSet("A", 4, eff(2 to true, 4 to true)))))
    }

    @Test
    fun effectTexts() {
        assertEquals("2세트", setEffectLabel(EnkaSetEffect(2, "x", true)))
        assertEquals("미발동", setEffectText(EnkaSetEffect(2, "", false)))
        assertEquals("효과", setEffectText(EnkaSetEffect(4, "효과", false)))
        assertEquals("2세트 발동, 효과", setEffectA11y(EnkaSetEffect(2, "효과", true)))
        assertEquals("4세트 미발동", setEffectA11y(EnkaSetEffect(4, "", false)))
    }
}
