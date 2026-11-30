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
    fun aloyRarity105ReadsAsFiveStar() {
        val aloy = giCharFromHoyo(JSONObject("""{"base":{"id":10000062,"name":"에일로이","level":90,"rarity":105,"element":"Cryo"}}"""), emptyMap())
        assertEquals(5, aloy.rarity)
        assertEquals("5성", rarityShort("genshin", aloy.rarity))
        assertEquals(4, charRarity(4))
    }
}
