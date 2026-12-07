package com.gatcha.log.data.api

import com.gatcha.log.data.HoyoGachaFailure
import com.gatcha.log.data.HoyoGachaLogic
import com.gatcha.log.json.JSONArray
import com.gatcha.log.json.JSONObject
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 젠레스 hist_pool_stat 실패 정책 — 묶음 실패는 그 종류만 histFailed, 429 는 남은 hist 를 멈춤, -100 은 다시 연동. */
class ZzzGachaHistTest {

    /** 가짜 hist 는 멈추지 않으니 바로 끝난다. */
    private fun <T> runNow(block: suspend () -> T): Result<T> {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!
    }

    private fun vers(list: List<String>?) = list?.let { l -> ""","has_data_vers":[${l.joinToString(",") { "\"$it\"" }}]""" }.orEmpty()

    private val index = JSONObject(
        """{"type_stats":[
            {"gacha_type":"GACHA_TYPE_CHARACTER_UP"${vers((0..20).map { "1.$it" })}},
            {"gacha_type":"GACHA_TYPE_CHARACTER_RETURN"${vers(listOf("3.1", "2.5"))}},
            {"gacha_type":"GACHA_TYPE_WEAPON_UP"${vers(emptyList())}},
            {"gacha_type":"GACHA_TYPE_WEAPON_RETURN"},
            {"gacha_type":"GACHA_TYPE_PERMANENT"${vers(listOf("3.4", "3.3"))}},
            {"gacha_type":"GACHA_TYPE_BANGBOO"${vers(listOf("3.4"))}}
        ]}""",
    )
    private val cur = listOf(2, 102, 3, 103, 1, 5).map { it to JSONArray() }

    private fun ok(ver: String) = Triple(200, 0, JSONObject("""{"list":[{"version":"$ver","cur_records":[]}]}"""))

    @Test
    fun batchFailureMarksKindAndRateLimitStopsTheRest() {
        val calls = mutableListOf<Pair<Int, String>>()
        val responses = ArrayDeque(
            listOf(
                ok("a"),
                Triple(200, -400005, null),   // 파라미터 오류 — 이 묶음만 건너뜀
                ok("c"),
                Triple(429, -1, null),        // 요청이 많음 — 남은 hist 를 멈춤
            ),
        )
        val pools = runNow { HoyolabApi.zzzPools(index, cur) { type, v -> calls += type to v; responses.removeFirst() } }.getOrThrow()
        val byType = (0 until pools.length()).map { pools.getJSONObject(it) }.associateBy { it.optInt("type") }

        assertEquals(listOf(2, 2, 2, 102), calls.map { it.first })
        assertEquals(10, calls[0].second.split(',').size)
        assertEquals("1.20", calls[0].second.substringBefore(','))
        assertEquals(2, byType.getValue(2).getJSONArray("hist").length())
        assertTrue(byType.getValue(2).optBoolean("histFailed"))
        assertTrue(byType.getValue(102).optBoolean("histFailed"))
        // 빈 vers 는 요청 없이 hist:[] · 키 없는 종류는 hist 키 없음 · 멈춘 뒤 종류는 histFailed.
        assertEquals(0, byType.getValue(3).getJSONArray("hist").length())
        assertFalse(byType.getValue(3).has("histFailed"))
        assertFalse(byType.getValue(103).has("hist"))
        assertTrue(byType.getValue(1).optBoolean("histFailed"))
        assertTrue(byType.getValue(5).optBoolean("histFailed"))
    }

    @Test
    fun relinkStopsEverything() {
        val result = runNow { HoyolabApi.zzzPools(index, cur) { _, _ -> Triple(200, -100, null) } }
        assertEquals(HoyoGachaFailure.RELINK, (result.exceptionOrNull() as? HoyolabApi.GachaStop)?.failure)
    }

    // ── 지난 버전 증분 조회 · 기록 0 종류 생략 ──

    /** 1.0~1.7 · 2.0~2.7 · 3.0~3.4 — cur_ver 3.4 는 빼고 지난 버전 20개(10개씩 두 묶음). */
    private val ladder = (0..7).map { "1.$it" } + (0..7).map { "2.$it" } + (0..4).map { "3.$it" }
    private val incIndex = JSONObject(
        """{"cur_ver":"3.4","type_stats":[{"gacha_type":"GACHA_TYPE_CHARACTER_UP","total_count":"500","s_count":"20"${vers(ladder)}}]}""",
    )
    private val incCur = listOf(2 to JSONArray())

    /** 요청한 버전마다 S급 하나짜리 배너. [fail] 에 걸린 묶음은 -400005. */
    private fun fakeHist(calls: MutableList<String>, fail: (String) -> Boolean = { false }): suspend (Int, String) -> Triple<Int, Int, JSONObject?> =
        { _, v ->
            calls += v
            if (fail(v)) Triple(200, -400005, null)
            else Triple(200, 0, JSONObject("""{"list":[${v.split(',').joinToString(",") { ver ->
                """{"version":"$ver","cur_records":[{"item_id":"$ver","name":"$ver","is_up":true,"count":"70","record_time":"1","sort":"$ver"}]}"""
            }}]}"""))
        }

    private fun raw(pools: JSONArray) = JSONObject().put("index", incIndex).put("pools", pools)
    private fun histVers(pools: JSONArray) = pools.getJSONObject(0).getJSONArray("histVers").let { a -> (0 until a.length()).map { a.getString(it) } }

    @Test
    fun cachedVersionsAreNotAskedAgainAndCurVerNever() {
        val calls = mutableListOf<String>()
        val full = runNow { HoyolabApi.zzzPools(incIndex, incCur, null, fakeHist(calls)) }.getOrThrow()
        assertEquals(2, calls.size)
        assertTrue(calls.none { "3.4" in it.split(',') })
        assertEquals(20, histVers(full).size)
        // 캐시에 다 있으면 hist 요청 0 — 화면 값(S급 기록 · 안내)은 전부 받은 것과 같다.
        calls.clear()
        val again = runNow { HoyolabApi.zzzPools(incIndex, incCur, raw(full), fakeHist(calls)) }.getOrThrow()
        assertEquals(0, calls.size)
        assertEquals(HoyoGachaLogic.view("zzz", raw(full)), HoyoGachaLogic.view("zzz", raw(again)))
        assertEquals("", HoyoGachaLogic.view("zzz", raw(again)).kinds.single().notice)
        // 옛 캐시(histVers 없음)는 전부 다시 받는다.
        calls.clear()
        val legacy = JSONArray().put(JSONObject(full.getJSONObject(0).toString()).apply { remove("histVers") })
        runNow { HoyolabApi.zzzPools(incIndex, incCur, raw(legacy), fakeHist(calls)) }.getOrThrow()
        assertEquals(2, calls.size)
    }

    @Test
    fun failedBatchVersionsAreAskedAgainNextTime() {
        val calls = mutableListOf<String>()
        val first = runNow { HoyolabApi.zzzPools(incIndex, incCur, null, fakeHist(calls) { it.startsWith("3.3") }) }.getOrThrow()
        assertTrue(first.getJSONObject(0).optBoolean("histFailed"))
        assertEquals(10, histVers(first).size)
        assertFalse("3.3" in histVers(first))
        calls.clear()
        val second = runNow { HoyolabApi.zzzPools(incIndex, incCur, raw(first), fakeHist(calls)) }.getOrThrow()
        assertEquals(1, calls.size)
        assertEquals("3.3", calls[0].substringBefore(','))
        assertFalse(second.getJSONObject(0).has("histFailed"))
        assertEquals(20, histVers(second).size)
        assertEquals(20, second.getJSONObject(0).getJSONArray("hist").length())
    }

    @Test
    fun curBannerVersionsAndMissingCurVerAreNotRecorded() {
        val calls = mutableListOf<String>()
        val openCur = listOf(2 to JSONObject("""{"a":[{"version":"3.2~3.3","cur_records":[]}]}""").getJSONArray("a"))
        val first = runNow { HoyolabApi.zzzPools(incIndex, openCur, null, fakeHist(calls)) }.getOrThrow()
        assertEquals(18, histVers(first).size)
        assertTrue(histVers(first).none { it == "3.2" || it == "3.3" })
        // 이번 cur 배너 버전은 다음 조회에서 다시 받는다.
        calls.clear()
        runNow { HoyolabApi.zzzPools(incIndex, openCur, raw(first), fakeHist(calls)) }.getOrThrow()
        assertEquals(listOf("3.3,3.2"), calls)
        // index 에 cur_ver 가 없으면 hist 는 받되 histVers 는 하나도 기록하지 않는다.
        val noCur = JSONObject(incIndex.toString()).apply { remove("cur_ver") }
        assertEquals(0, histVers(runNow { HoyolabApi.zzzPools(noCur, incCur, null, fakeHist(mutableListOf())) }.getOrThrow()).size)
    }

    @Test
    fun emptyListIsNotRecordedAndAskedAgain() {
        val calls = mutableListOf<String>()
        val real = fakeHist(mutableListOf())
        val first = runNow {
            HoyolabApi.zzzPools(incIndex, incCur, null) { t, v -> if (v.startsWith("3.3")) Triple(200, 0, JSONObject("""{"list":[]}""")) else real(t, v) }
        }.getOrThrow()
        assertFalse(first.getJSONObject(0).has("histFailed"))
        assertEquals(10, histVers(first).size)
        calls.clear()
        runNow { HoyolabApi.zzzPools(incIndex, incCur, raw(first), fakeHist(calls)) }.getOrThrow()
        assertEquals(1, calls.size)
        assertEquals("3.3", calls[0].substringBefore(','))
    }

    @Test
    fun zeroCountKindsAreNotFetchedAndViewIsSame() {
        val idx = JSONObject(
            """{"type_stats":[
                {"gacha_type":"GACHA_TYPE_CHARACTER_UP","total_count":"5","s_count":"0"${vers(listOf("1.0"))}},
                {"gacha_type":"GACHA_TYPE_WEAPON_UP","total_count":"0","s_count":"0"${vers(listOf("1.0"))}},
                {"gacha_type":"GACHA_TYPE_BANGBOO","total_count":"abc"}
            ]}""",
        )
        // 0 인 종류(W-엔진)만 빠진다 — 못 읽거나 index 에 없는 종류는 지금처럼 받는다.
        val fetchTypes = HoyoGachaLogic.zzzFetchTypes(idx)
        assertEquals(listOf(2, 102, 103, 1, 5), fetchTypes)
        val histTypes = mutableListOf<Int>()
        val empty: suspend (Int, String) -> Triple<Int, Int, JSONObject?> = { t, _ -> histTypes += t; Triple(200, 0, JSONObject("""{"list":[]}""")) }
        val skipped = runNow { HoyolabApi.zzzPools(idx, fetchTypes.map { it to JSONArray() }, null, empty) }.getOrThrow()
        assertEquals(listOf(2), histTypes)
        val all = runNow { HoyolabApi.zzzPools(idx, cur, null, empty) }.getOrThrow()
        assertEquals(
            HoyoGachaLogic.view("zzz", JSONObject().put("index", idx).put("pools", all)),
            HoyoGachaLogic.view("zzz", JSONObject().put("index", idx).put("pools", skipped)),
        )
    }
}
