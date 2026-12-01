package com.gatcha.log.data.api

import com.gatcha.log.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals

/** 보유 캐릭터 목록(시안 F)의 눈금 칸 수 · 둘째 줄 문구 · 등급 섹션 — 두 플랫폼이 같은 값을 그린다. */
class RosterRowTextTest {

    @Test
    fun rankTicksClampsToSteps() {
        assertEquals(0, rankTicks(-1))   // 비공개
        assertEquals(0, rankTicks(0))
        assertEquals(2, rankTicks(2))
        assertEquals(RANK_STEPS, rankTicks(6))
        assertEquals(RANK_STEPS, rankTicks(9))
    }

    @Test
    fun rosterMetaJoinsElementAndRarity() {
        fun c(element: String, rarity: Int) = EnkaChar(id = 1, name = "푸리나", level = 90, rank = 2, rarity = rarity, element = element)
        assertEquals("물 · 5성", rosterMeta("genshin", c("물", 5)))
        assertEquals("서리 · S급", rosterMeta("zzz", c("서리", 5)))
        assertEquals("4성", rosterMeta("hsr", c("", 4)))
        assertEquals("물리", rosterMeta("zzz", c("물리", 2)))   // 모르는 등급은 뺀다
    }

    @Test
    fun rosterGroupsSortsRarityDescKeepingOrder() {
        fun c(id: Int, rarity: Int) = EnkaChar(id = id, name = "#$id", level = 90, rank = 0, rarity = rarity)
        val groups = rosterGroups(listOf(c(1, 4), c(2, 5), c(3, 4), c(4, 3), c(5, 5)))
        assertEquals(listOf(5, 4, 3), groups.map { it.rarity })
        assertEquals(listOf(2, 5), groups[0].chars.map { it.id })   // 같은 등급 안은 받은 순서
        assertEquals(listOf(1, 3), groups[1].chars.map { it.id })
        assertEquals(1, rosterGroups(listOf(c(1, 4), c(2, 4))).size)   // 한 등급만 남으면 섹션 하나
        assertEquals(0, rosterGroups(emptyList()).size)
        assertEquals(listOf(1, 2), rosterGroups(listOf(c(1, 5), c(2, 5), c(1, 4))).flatMap { g -> g.chars.map { it.id } })   // 같은 id 는 첫 번째만
    }

    @Test
    fun rosterSectionsRankOrderAndOriginal() {
        fun c(id: Int, rank: Int, rarity: Int, level: Int = 90) = EnkaChar(id = id, name = "#$id", level = level, rank = rank, rarity = rarity)
        val list = listOf(c(1, 0, 5), c(2, -1, 5), c(3, 6, 4), c(4, 2, 4), c(5, 2, 5), c(6, 2, 5, 80), c(7, 2, 5, 80), c(1, 6, 5))
        val rank = rosterSections(list, RosterSort.RANK)
        assertEquals(1, rank.size)   // 섹션 없음 — 묶음 하나
        // 6 → 2(등급 5 · 레벨 90 → 등급 5 · 레벨 80 둘은 응답 순서 → 등급 4) → 0 → 비공개 -1 맨 끝, 중복 id 1 은 첫 번째만
        assertEquals(listOf(3, 5, 6, 7, 4, 1, 2), rank[0].chars.map { it.id })
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), rosterSections(list, RosterSort.ORIGINAL)[0].chars.map { it.id })   // 기본순 = 응답 순서
        assertEquals(listOf(5, 4), rosterSections(list, RosterSort.RARITY).map { it.rarity })   // 등급순 = 등급 섹션
        assertEquals(0, rosterSections(emptyList(), RosterSort.RANK).size)
        assertEquals("성혼순", rosterSortLabel("hsr", RosterSort.RANK))
        assertEquals("형상 시네마순", rosterSortLabel("zzz", RosterSort.RANK))
        assertEquals(RosterSort.RARITY, rosterSortOf("SOMETHING"))   // 모르는 값 · 없음은 등급순
        assertEquals(RosterSort.RARITY, rosterSortOf(null))
        assertEquals(RosterSort.RANK, rosterSortOf("RANK"))
    }

    @Test
    fun rosterFilterMatchesAllAxesAndDedupes() {
        fun c(id: Int, rarity: Int, element: String, path: String = "", name: String = "#$id") =
            EnkaChar(id = id, name = name, level = 90, rank = 0, rarity = rarity, element = element, path = path)
        val list = listOf(c(1, 5, "화염", "파멸", "반디"), c(2, 4, "화염", "보존"), c(3, 5, "얼음", "파멸"), c(1, 5, "화염", "파멸", "반디"))
        assertEquals(3, rosterFilter(list, 0, "", "", "").size)   // 같은 id 는 하나
        assertEquals(listOf(1), rosterFilter(list, 5, "화염", "", "").map { it.id })
        assertEquals(listOf(1, 3), rosterFilter(list, 0, "", "파멸", "").map { it.id })
        assertEquals(listOf(1), rosterFilter(list, 0, "", "", " 반디 ").map { it.id })   // 앞뒤 공백 무시
        assertEquals(0, rosterFilter(list, 4, "얼음", "", "").size)
    }

    @Test
    fun aloyRarity105ReadsAsFiveStar() {
        val aloy = giCharFromHoyo(JSONObject("""{"base":{"id":10000062,"name":"에일로이","level":90,"rarity":105,"element":"Cryo"}}"""), emptyMap())
        assertEquals(5, aloy.rarity)
        assertEquals("5성", rarityShort("genshin", aloy.rarity))
        assertEquals(4, charRarity(4))
    }
}
