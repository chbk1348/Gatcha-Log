package com.gatcha.log.data

import com.gatcha.log.data.vm.GachaRecordsController
import com.gatcha.log.storage.InMemoryKvStore
import com.gatcha.log.storage.InMemorySecureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 27.60.0 특성화 — 가챠 파일 가져오기(정규화 · 병합). 범위표 1-9 에서 `mergeAndSave` 로 떼어 내기 **전** 기대값(목록 MS).
 *
 * Android · iOS 모두 Shared 의 `importGachaFromContents` 를 그대로 부른다(Android `GameInfoScreen.kt:329`,
 * iOS `SpendingStore.swift:565`) — 플랫폼마다 다른 판정이 없어 기대값은 하나다.
 * 픽스처의 UID 는 가짜 값(8000…)이고 authkey 는 없다.
 */
class GachaImportMergeTest {

    private fun item(type: String, rank: String, id: String, time: String = "2026-01-01 00:00:00", typeKey: String = "gacha_type") =
        """{"$typeKey":"$type","item_id":"","name":"n$id","item_type":"캐릭터","rank_type":"$rank","time":"$time","id":"$id"}"""

    private val uigf3 = """{"info":{"uid":"800000000","uigf_version":"v3.0"},"list":[
        {"gacha_type":"400","uigf_gacha_type":"301","name":"A","rank_type":"5","time":"2026-01-01 00:00:00","id":"101"},
        ${item("301", "3", "102")}, ${item("302", "4", "103")}, ${item("200", "5", "104")}, ${item("500", "3", "105")}
    ]}"""

    private val srgf = """{"info":{"uid":"800000001","srgf_version":"v1.0"},"list":[
        ${item("11", "5", "201")}, ${item("12", "4", "202")}, ${item("21", "5", "203")}, ${item("1", "3", "204")}
    ]}"""

    private val zzzV4 = """{"info":{"version":"v4.0"},"nap":[{"uid":"800000002","list":[
        ${item("2", "4", "301")}, ${item("3", "3", "302")}, ${item("5", "2", "303")}
    ]}]}"""

    private fun countBy(recs: List<GachaRecord>) = recs.groupingBy { "${it.game}/${it.pool}" }.eachCount()

    // ── 정규화 ──────────────────────────────────────────────────────────────

    @Test
    fun MS1_원신_UIGF_v3() {
        val recs = GachaReport.normalize(uigf3)
        assertEquals(5, recs.size)
        // uigf_gacha_type 이 있으면 그것을 쓴다(400 → 301).
        assertEquals("301", recs[0].gachaType)
        assertEquals(
            mapOf("genshin/character" to 2, "genshin/weapon" to 1, "genshin/permanent" to 1, "genshin/chronicled" to 1),
            countBy(recs),
        )
        assertEquals(2, recs.count { it.rarity == 5 })
        assertEquals(setOf("800000000"), recs.map { it.uid }.toSet())
    }

    @Test
    fun MS2_스타레일_SRGF() {
        val recs = GachaReport.normalize(srgf)
        assertEquals(
            mapOf("starrail/character" to 1, "starrail/lightcone" to 1, "starrail/collab_character" to 1, "starrail/permanent" to 1),
            countBy(recs),
        )
        assertEquals(2, recs.count { it.rarity == 5 })
        assertEquals("800000001", recs[0].uid)
    }

    @Test
    fun MS3_젠레스_UIGF_v4_는_최고_등급이_4_이하면_1씩_올린다() {
        val recs = GachaReport.normalize(zzzV4)
        assertEquals(listOf(5, 4, 3), recs.map { it.rarity })
        assertEquals(listOf("character", "engine", "bangboo"), recs.map { it.pool })
        // 이미 5 가 있으면 그대로 둔다.
        val already = GachaReport.normalize("""{"info":{"version":"v4.0"},"nap":[{"uid":"800000002","list":[${item("2", "5", "1")},${item("2", "3", "2")}]}]}""")
        assertEquals(listOf(5, 3), already.map { it.rarity })
    }

    @Test
    fun MS4_세_게임이_든_UIGF_v4_는_게임별로_나뉜다() {
        val v4 = """{"info":{"version":"v4.0"},
            "hk4e":[{"uid":"800000000","list":[${item("301", "5", "101", typeKey = "uigf_gacha_type")},${item("302", "4", "103", typeKey = "uigf_gacha_type")}]}],
            "hkrpg":[{"uid":"800000001","list":[${item("11", "5", "201")}]}],
            "nap":[{"uid":"800000002","list":[${item("2", "4", "301")},${item("3", "3", "302")}]}]}"""
        val recs = GachaReport.normalize(v4)
        assertEquals(mapOf("genshin" to 2, "starrail" to 1, "zzz" to 2), recs.groupingBy { it.game }.eachCount())
        assertEquals(listOf(5, 4), recs.filter { it.game == "zzz" }.map { it.rarity })
    }

    @Test
    fun MS8_가챠_파일이_아니면_빈_목록() {
        assertTrue(GachaReport.normalize("""{"foo":1}""").isEmpty())
        assertTrue(GachaReport.normalize("not json").isEmpty())
        assertTrue(GachaReport.normalize("""{"info":{"uigf_version":"v3.0"},"list":[]}""").isEmpty())
    }

    // ── 병합 ────────────────────────────────────────────────────────────────

    /**
     * `GachaRecordsController.kt:45~52` 를 **글자 그대로** 옮긴 것 — 지금은 함수로 떼어 있지 않아 컨트롤러째 돌릴 수 없다
     * (코루틴 + Dispatchers.IO, commonTest 엔 kotlinx-coroutines-test 가 없다). 1-9 분리 뒤엔 이 몸통을 새 함수 호출로 바꾸고
     * 아래 기대값은 그대로 둔다.
     */
    private fun mergeNow(existing: List<GachaRecord>, parsed: List<GachaRecord>): Triple<List<GachaRecord>, Int, Int> {
        val existingIds = existing.mapTo(HashSet()) { it.id }
        var added = 0
        var skipped = 0
        val merged = existing.toMutableList()
        for (r in parsed) {
            if (r.id.isBlank() || r.id in existingIds) { skipped++; continue }
            existingIds.add(r.id); merged.add(r); added++
        }
        return Triple(merged, added, skipped)
    }

    private fun toast(added: Int, skipped: Int) = "가챠 기록 ${added}건 추가 — 중복 ${skipped}건 제외"

    private val existing2 by lazy { GachaReport.normalize(uigf3).take(2) }

    @Test
    fun MS5_기존_2건에_새_3건_중_1건_겹침() {
        val parsed = GachaReport.normalize(uigf3).drop(1).take(3)   // 102(겹침) · 103 · 104
        val (merged, added, skipped) = mergeNow(existing2, parsed)
        assertEquals(2 to 1, added to skipped)
        assertEquals("가챠 기록 2건 추가 — 중복 1건 제외", toast(added, skipped))
        assertEquals(listOf("101", "102", "103", "104"), merged.map { it.id })
    }

    @Test
    fun MS6_한_묶음_안에_같은_id_가_두_번이면_두_번째는_제외() {
        val dup = GachaReport.normalize(uigf3).drop(2).take(1)
        val (merged, added, skipped) = mergeNow(existing2, dup + dup)
        assertEquals(1 to 1, added to skipped)
        assertEquals(3, merged.size)
    }

    @Test
    fun MS7_id_가_빈_기록은_중복으로_세고_저장하지_않는다() {
        val blank = GachaReport.normalize("""{"info":{"uigf_version":"v3.0","uid":"800000000"},"list":[${item("301", "5", "")}]}""")
        assertEquals(1, blank.size)
        val (merged, added, skipped) = mergeNow(existing2, blank)
        assertEquals(0 to 1, added to skipped)
        assertEquals(existing2, merged)
    }

    @Test
    fun MS9_병합_결과_통계는_합친_목록_전체로_다시_계산한다() {
        val (merged, _, _) = mergeNow(existing2, GachaReport.normalize(uigf3) + GachaReport.normalize(srgf))
        val stats = GachaReport.computeAll(merged).first!!
        assertEquals(9, stats.total)
        assertEquals(mapOf("genshin" to 5, "starrail" to 4), stats.byGame.mapValues { it.value.total })
    }

    @Test
    fun MS10_월_연_경계의_기록은_다른_달로_나뉜다() {
        val recs = GachaReport.normalize(
            """{"info":{"uigf_version":"v3.0","uid":"800000000"},"list":[
                ${item("301", "3", "1", time = "2025-12-31 23:59:59")}, ${item("301", "3", "2", time = "2026-01-01 00:00:00")}
            ]}""",
        )
        val dash = GachaReport.computeAll(recs).second!!.byGame.getValue("genshin")
        assertEquals(listOf("2025-12" to 1, "2026-01" to 1), dash.monthly)
    }

    @Test
    fun MS11_파일을_고르지_않으면_아무_일도_없다() {
        val kv = InMemoryKvStore()
        val repo = GatchaRepository("t", storeFactory = { kv }, secureFactory = { InMemorySecureStore() })
        val toasts = mutableListOf<String>()
        // 빈 목록은 launch 전에 돌아가므로 코루틴을 기다릴 필요가 없다.
        GachaRecordsController(CoroutineScope(Dispatchers.Unconfined), { repo }) { msg, _ -> toasts += msg }
            .importGachaFromContents(emptyList())
        assertEquals(emptyList(), toasts)
        assertTrue(!kv.contains("gacha_records"))
    }
}
