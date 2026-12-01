package com.gatcha.log.data

import com.gatcha.log.json.JSONArray
import com.gatcha.log.json.JSONObject
import com.gatcha.log.storage.InMemoryKvStore
import com.gatcha.log.storage.InMemorySecureStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 27.60.0 특성화 — 가챠 기록의 **저장 형식 · 백업 복원 · 동기화 호환**(목록 BK-1 ~ BK-16).
 *
 * 링크 가져오기를 붙이기 전에 지금 동작을 못 박는다. 옛 백업(가챠 칸 없음 · 10칸 원소), 빈 칸, 모르는 칸이
 * 섞여도 지금처럼 읽혀야 한다. 「현재 동작 고정」이라 적힌 것은 바람직해서가 아니라 지금 그렇다는 기록이다 —
 * 고치기로 정하면 기대값을 같이 바꾼다. UID 는 가짜 값(8000…)만 쓴다.
 */
class GachaBackupCompatTest {

    private val store = InMemoryKvStore()
    private fun device(kv: InMemoryKvStore = store) =
        GatchaRepository("t", storeFactory = { kv }, secureFactory = { InMemorySecureStore() })

    private fun gacha(id: String, name: String = "x") =
        GachaRecord("genshin", "character", "301", "", name, "", 5, "2026-09-01 00:00:00", "800000000", id)

    private fun sp(id: String) = Spending(id = id, gameName = "원신", amount = 1_000, dateMillis = 1_754_000_000_000)

    /** 지출만 든 백업에 가챠 원소를 손으로 끼운다 — 옛 형식 · 모르는 칸을 그대로 싣기 위해서다. */
    private fun backupWith(vararg gachaElements: String): String {
        val o = JSONObject(device(InMemoryKvStore()).apply { saveSpendings(listOf(sp("s1")), notify = false) }.exportSnapshotJson())
        o.put("gacha_records", JSONArray("[${gachaElements.joinToString(",")}]"))
        return o.toString()
    }

    private fun rawGacha(): JSONArray = JSONArray(store.snapshot["gacha_records"] as String)

    // ── 이전 버전 백업 ──────────────────────────────────────────────────────

    @Test
    fun BK1_가챠_칸이_없는_옛_백업은_가챠_기록을_건드리지_않는다() {
        val dev = device().apply { saveGachaRecords(listOf(gacha("1"), gacha("2"), gacha("3"))) }
        val oldBackup = device(InMemoryKvStore()).apply { saveSpendings(listOf(sp("s1")), notify = false) }.exportSnapshotJson()
        assertTrue("gacha_records" !in oldBackup)

        assertTrue(dev.importBackupJson(oldBackup))
        assertEquals(listOf("1", "2", "3"), dev.loadGachaRecords().map { it.id })
        assertEquals(listOf("s1"), dev.loadSpendings().map { it.id })
    }

    private val old10 = listOf(
        // 스타레일 콜라보 — 옛 앱이 "etc21" 폴백으로 저장했다.
        """{"game":"starrail","pool":"etc21","gachaType":"21","itemId":"1001","name":"A","itemType":"캐릭터","rarity":5,"time":"2026-01-01 00:00:00","uid":"800000001","id":"11"}""",
        // 원신 무기 — 저장된 pool 을 그대로 쓴다.
        """{"game":"genshin","pool":"weapon","gachaType":"302","itemId":"1002","name":"B","itemType":"무기","rarity":4,"time":"2026-01-02 00:00:00","uid":"800000000","id":"12"}""",
        // 저장된 pool 이 gachaType 과 어긋나도 다시 계산하지 않는다(현재 동작 고정).
        """{"game":"genshin","pool":"character","gachaType":"200","itemId":"1003","name":"C","itemType":"캐릭터","rarity":3,"time":"2026-01-03 00:00:00","uid":"800000000","id":"13"}""",
    )

    private val old10Expected = listOf(
        GachaRecord("starrail", "collab_character", "21", "1001", "A", "캐릭터", 5, "2026-01-01 00:00:00", "800000001", "11"),
        GachaRecord("genshin", "weapon", "302", "1002", "B", "무기", 4, "2026-01-02 00:00:00", "800000000", "12"),
        GachaRecord("genshin", "character", "200", "1003", "C", "캐릭터", 3, "2026-01-03 00:00:00", "800000000", "13"),
    )

    @Test
    fun BK2_옛_10칸_원소를_복원하면_etc_만_다시_계산하고_다음_저장에서_7칸이_된다() {
        val dev = device()
        assertTrue(dev.importBackupJson(backupWith(*old10.toTypedArray())))
        assertEquals(old10Expected, dev.loadGachaRecords())

        dev.saveGachaRecords(dev.loadGachaRecords())
        val keys = (0 until rawGacha().length()).map { rawGacha().getJSONObject(it).keys().asSequence().toSet() }.toSet()
        assertEquals(setOf(setOf("game", "gachaType", "name", "rarity", "time", "uid", "id")), keys)
        // 7칸으로 줄면 itemId · itemType 은 빈 값으로 읽힌다 — pool 은 game+gachaType 로 다시 계산된다.
        assertEquals(listOf("collab_character", "weapon", "permanent"), dev.loadGachaRecords().map { it.pool })
    }

    @Test
    fun BK3_같은_옛_백업을_클라우드_경로로_받아도_같은_목록이다() {
        val dev = device()
        dev.importSnapshotJson(backupWith(*old10.toTypedArray()))
        assertEquals(old10Expected, dev.loadGachaRecords())
    }

    // ── 새 필드 비어 있음 ───────────────────────────────────────────────────

    @Test
    fun BK4_칸이_빠지거나_null_이면_빈_값으로_읽는다() {
        val recs = GachaReport.fromJsonArray(
            """[
              {"game":"genshin","gachaType":"301","name":"A","time":"t","uid":"800000000","id":"1"},
              {"game":"genshin","gachaType":"301","name":"A","rarity":5,"time":"t","id":"2"},
              {"game":"genshin","gachaType":"301","name":"A","rarity":5,"uid":"800000000","id":"3"},
              {"game":"genshin","gachaType":"301","rarity":5,"time":"t","uid":"800000000","id":"4"},
              {"game":"genshin","gachaType":"301","name":null,"rarity":null,"time":null,"uid":null,"id":"5"}
            ]""",
        )
        assertEquals(5, recs.size)
        assertEquals(listOf(0, 5, 5, 5, 0), recs.map { it.rarity })
        assertEquals("", recs[1].uid)
        assertEquals("", recs[2].time)
        assertEquals("", recs[3].name)
        assertEquals(listOf("", "", ""), listOf(recs[4].name, recs[4].time, recs[4].uid))
    }

    @Test
    fun BK5_gachaType_이_비면_분류_밖_칸으로_세고_통계에서_빠지지_않는다() {
        val recs = GachaReport.fromJsonArray("""[{"game":"genshin","gachaType":"","name":"A","rarity":5,"time":"t","uid":"800000000","id":"1"}]""")
        assertEquals("etc", recs.single().pool)
        val gi = GachaReport.computeStats(recs)!!.byGame.getValue("genshin")
        assertEquals(1, gi.total)
        assertEquals(setOf("etc"), gi.pools.keys)
    }

    // ── 알 수 없는 필드 ─────────────────────────────────────────────────────

    private val withUnknown =
        """{"game":"genshin","gachaType":"301","name":"A","rarity":5,"time":"2026-01-01 00:00:00","uid":"800000000","id":"21","source":"link","importedAt":1}"""

    @Test
    fun BK6_원소의_모르는_칸은_무시하고_읽는다() {
        val r = GachaReport.fromJsonArray("[$withUnknown]").single()
        assertEquals(GachaRecord("genshin", "character", "301", "", "A", "", 5, "2026-01-01 00:00:00", "800000000", "21"), r)
    }

    @Test
    fun BK7_백업_최상위의_모르는_키는_무시하고_나머지를_복원한다() {
        val o = JSONObject(backupWith(withUnknown)).put("future_key", JSONObject("""{"a":1}"""))
        val dev = device()
        assertTrue(dev.importBackupJson(o.toString()))
        assertEquals(listOf("21"), dev.loadGachaRecords().map { it.id })
        assertEquals(listOf("s1"), dev.loadSpendings().map { it.id })
        assertTrue(!store.contains("future_key"))
        assertTrue("future_key" !in dev.exportSnapshotJson())
    }

    @Test
    fun BK8_복원한_원소의_모르는_칸은_다음_올리기에_그대로_실린다_현재_동작_고정() {
        val dev = device()
        dev.importBackupJson(backupWith(withUnknown))
        val out = JSONObject(dev.exportSnapshotJson()).getJSONArray("gacha_records").getJSONObject(0)
        // 합집합(unionGacha)이 원문 객체를 그대로 보관한다 — 다음 가져오기(saveGachaRecords) 전까지 남는다(R-2).
        assertEquals("link", out.optString("source"))
        assertEquals(1, out.optInt("importedAt"))
    }

    // ── 앞으로 호환 · 경계 ──────────────────────────────────────────────────

    @Test
    fun BK9_저장_원소는_정확히_7칸이다() {
        val arr = JSONArray(GachaReport.toJsonArray(listOf(old10Expected[0])))
        assertEquals(setOf("game", "gachaType", "name", "rarity", "time", "uid", "id"), arr.getJSONObject(0).keys().asSequence().toSet())
    }

    @Test
    fun BK10_따옴표_없는_큰_id_도_자리_손실_없이_읽고_중복을_가린다() {
        val dev = device().apply { saveGachaRecords(listOf(gacha("1700000000000000001"))) }
        dev.importBackupJson(
            backupWith("""{"game":"genshin","gachaType":"301","name":"x","rarity":5,"time":"t","uid":"800000000","id":1700000000000000001}"""),
        )
        assertEquals(listOf("1700000000000000001"), dev.loadGachaRecords().map { it.id })
        assertEquals("1700000000000000001", GachaReport.fromJsonArray("""[{"id":1700000000000000001}]""").single().id)
    }

    @Test
    fun BK11_문자열_등급도_숫자로_읽는다() {
        assertEquals(5, GachaReport.fromJsonArray("""[{"game":"genshin","gachaType":"301","rarity":"5","id":"1"}]""").single().rarity)
    }

    @Test
    fun BK12_객체가_아닌_원소만_건너뛴다() {
        val good = """{"game":"genshin","gachaType":"301","name":"x","rarity":5,"time":"t","uid":"800000000","id":"31"}"""
        assertEquals(listOf("31"), GachaReport.fromJsonArray("""[1,"x",null,$good]""").map { it.id })
        // 백업 복원도 같다 — 합집합이 객체 아닌 원소를 넘긴다.
        val dev = device()
        assertTrue(dev.importBackupJson(backupWith("1", "\"x\"", good)))
        assertEquals(listOf("31"), dev.loadGachaRecords().map { it.id })
        assertEquals(1, rawGacha().length())
    }

    // ── 중복 호출 ───────────────────────────────────────────────────────────

    @Test
    fun BK13_같은_백업을_두_번_복원해도_건수가_같다() {
        val backup = device(InMemoryKvStore()).apply { saveGachaRecords(listOf(gacha("1"), gacha("2"))) }.exportSnapshotJson()
        val dev = device()
        dev.importBackupJson(backup)
        dev.importBackupJson(backup)
        assertEquals(listOf("1", "2"), dev.loadGachaRecords().map { it.id })
    }

    @Test
    fun BK14_id_가_빈_옛_기록은_두_번_복원하면_두_배가_된다_현재_동작_고정() {
        val blank = """{"game":"genshin","gachaType":"301","name":"x","rarity":3,"time":"t","uid":"800000000","id":""}"""
        val backup = backupWith(blank, blank)
        val dev = device()
        dev.importBackupJson(backup)
        assertEquals(2, dev.loadGachaRecords().size)
        dev.importBackupJson(backup)
        // unionGacha 가 id 빈 원소를 매번 다시 넣는다(R-1). 거르기로 정하면 기대값을 2 로 바꾼다.
        assertEquals(4, dev.loadGachaRecords().size)
    }

    // ── 용량(측정) ──────────────────────────────────────────────────────────

    @Test
    fun BK16_1만_건_저장_크기를_잰다() {
        val n = 10_000
        val recs = (0 until n).map {
            GachaRecord("genshin", "character", "301", "10000063", "라이덴 쇼군", "캐릭터", 3,
                "2026-01-01 00:00:00", "800000000", (1_700_000_000_000_000_000L + it).toString())
        }
        val now7 = GachaReport.toJsonArray(recs).encodeToByteArray().size
        val old10 = JSONArray().apply {
            recs.forEach { r ->
                put(JSONObject().put("game", r.game).put("pool", r.pool).put("gachaType", r.gachaType).put("itemId", r.itemId)
                    .put("name", r.name).put("itemType", r.itemType).put("rarity", r.rarity).put("time", r.time)
                    .put("uid", r.uid).put("id", r.id))
            }
        }.toString().encodeToByteArray().size
        // 단정하지 않는다 — OQ 10(클라우드 백업 900 KB 경고 · 1 MiB 한도)의 근거로 쓰려고 출력만 한다.
        println("BK-16 가챠 1만 건: 7칸 ${now7}B (${now7 / n}B/건, 900KB 초과=${now7 > 900_000}) · 옛 10칸 ${old10}B (${old10 / n}B/건)")
        assertTrue(now7 in 1 until old10)
    }
}
