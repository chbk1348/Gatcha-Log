package com.gatcha.log.data.vm

import com.gatcha.log.data.GatchaRepository
import com.gatcha.log.data.HoyoGachaFailure
import com.gatcha.log.data.HoyoGachaLogic
import com.gatcha.log.data.HoyolabConfig
import com.gatcha.log.data.api.HoyolabApi.GachaFetch
import com.gatcha.log.json.JSONObject
import com.gatcha.log.storage.InMemoryKvStore
import com.gatcha.log.storage.InMemorySecureStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 뽑기 기록 컨트롤러 흐름 — UID 변경 · 늦은 응답 · 한 번에 한 게임. 조회는 손으로 끝내는 Deferred 로 갈아끼운다. */
class HoyoGachaControllerTest {

    private val raw = JSONObject("""{"pools":[]}""")
    private val calls = mutableListOf<Pair<String, CompletableDeferred<GachaFetch>>>()
    private var cfg = HoyolabConfig(ltuid = "1", ltoken = "t", hsrUid = "800000001", zzzUid = "1300000001", webCookie = "cookie_token_v2=x")
    private val store = InMemoryKvStore()
    private val repo = GatchaRepository("t", storeFactory = { store }, secureFactory = { InMemorySecureStore() })
    private val controller = HoyoGachaController(
        CoroutineScope(Dispatchers.Unconfined), { repo }, { cfg }, onError = {},
        fetch = { _, _, uid, _, _ -> CompletableDeferred<GachaFetch>().also { calls += uid to it }.await() },
        work = Dispatchers.Unconfined,
    )

    private fun hsr() = controller.states.value["hsr"]

    @Test
    fun uidChangeWhileLoadingRestartsAndDropsOldResult() {
        controller.refresh("hsr", force = false)
        assertTrue(hsr()!!.loading)
        cfg = cfg.copy(hsrUid = "800000002")
        // 받는 중이어도 UID 가 바뀌었으면 옛 조회를 끊고 새로 시작한다(loading 가드에 막히지 않는다).
        controller.refresh("hsr", force = false)
        assertEquals(listOf("800000001", "800000002"), calls.map { it.first })
        calls[0].second.complete(GachaFetch(raw, null))
        assertNull(hsr()?.view)
        calls[1].second.complete(GachaFetch(raw, null))
        assertFalse(hsr()!!.loading)
        assertNotNull(hsr()!!.view)
    }

    @Test
    fun lateResponseForOldUidIsDroppedWithoutStuckSkeleton() {
        controller.refresh("hsr", force = false)
        cfg = cfg.copy(hsrUid = "800000002")
        calls[0].second.complete(GachaFetch(raw, null))
        // 옛 UID 응답은 싣지 않고, 받는 중 표시도 남기지 않는다.
        assertNull(hsr()?.view)
        assertFalse(hsr()!!.loading)
        controller.refresh("hsr", force = false)
        assertEquals("800000002", calls.last().first)
    }

    @Test
    fun fetchedAtRidesOnStateFromSuccessAndSeed() {
        controller.refresh("hsr", force = false)
        assertNull(hsr()!!.fetchedAt)
        calls[0].second.complete(GachaFetch(raw, null))
        val at = assertNotNull(hsr()!!.fetchedAt)
        // 새 컨트롤러가 기기 캐시로 채워도 같은 시각이 실린다.
        val seeded = HoyoGachaController(CoroutineScope(Dispatchers.Unconfined), { repo }, { cfg }, onError = {}, fetch = { _, _, _, _, _ -> error("no fetch") }, work = Dispatchers.Unconfined)
        seeded.seed()
        assertEquals(at, seeded.states.value["hsr"]?.fetchedAt)
    }

    @Test
    fun fetchedAtFreshnessFailureAndUidChange() {
        controller.refresh("hsr", force = false)
        calls[0].second.complete(GachaFetch(raw, null))
        val at = assertNotNull(hsr()!!.fetchedAt)
        // 30분 안 재진입은 조회하지 않고, 직접 새로고침은 바로 조회한다.
        controller.refresh("hsr", force = false)
        assertEquals(1, calls.size)
        controller.refresh("hsr", force = true)
        assertEquals(2, calls.size)
        // 실패해도 받은 시각은 그대로.
        calls[1].second.complete(GachaFetch(null, HoyoGachaFailure.FAILED))
        assertEquals(at, hsr()!!.fetchedAt)
        // UID 가 바뀌면 옛 시각을 버리고 새로 조회한다.
        cfg = cfg.copy(hsrUid = "800000002")
        controller.refresh("hsr", force = false)
        assertNull(hsr()!!.fetchedAt)
        assertEquals("800000002", calls.last().first)
    }

    @Test
    fun onlyOneGameFetchesAtATime() {
        controller.refresh("hsr", force = false)
        controller.refresh("zzz", force = false)
        assertEquals(1, calls.size)
        calls[0].second.complete(GachaFetch(raw, null))
        assertEquals(listOf("800000001", "1300000001"), calls.map { it.first })
    }

    private val zzzRaw = JSONObject("""{"index":{"type_stats":[]},"pools":[]}""")

    @Test
    fun firstEntryDrawsPartialFirstAndSavesOnlyOnFinal() {
        var partials = 0
        val c = HoyoGachaController(
            CoroutineScope(Dispatchers.Unconfined), { repo }, { cfg }, onError = {},
            fetch = { _, _, uid, _, onPartial ->
                onPartial?.let { partials++; it(zzzRaw) }
                CompletableDeferred<GachaFetch>().also { calls += uid to it }.await()
            },
            work = Dispatchers.Unconfined,
        )
        c.refresh("zzz", force = false)
        // 중간 결과가 먼저 그려지지만 받는 중 · 받은 시각 없음 · 저장 없음.
        val mid = c.states.value["zzz"]!!
        assertNotNull(mid.view)
        assertTrue(mid.loading)
        assertNull(mid.fetchedAt)
        assertNull(repo.loadHoyoGacha("zzz"))
        calls[0].second.complete(GachaFetch(zzzRaw, null))
        assertNotNull(c.states.value["zzz"]!!.fetchedAt)
        assertFalse(c.states.value["zzz"]!!.loading)
        assertNotNull(repo.loadHoyoGacha("zzz"))
        // 값이 있으면 중간 결과를 넘기지 않는다.
        c.refresh("zzz", force = true)
        assertEquals(1, partials)
    }

    @Test
    fun passesCachedRawUnlessForced() {
        val prevs = mutableListOf<String?>()
        repo.saveHoyoGacha("zzz", HoyoGachaLogic.cacheEntry("1300000001", 1L, zzzRaw)) // 오래된 캐시 — 진입하면 다시 받는다.
        val c = HoyoGachaController(
            CoroutineScope(Dispatchers.Unconfined), { repo }, { cfg }, onError = {},
            fetch = { _, _, _, prev, _ -> prevs += prev?.toString(); GachaFetch(zzzRaw, null) },
            work = Dispatchers.Unconfined,
        )
        c.refresh("zzz", force = false)
        c.refresh("zzz", force = true)
        assertEquals(listOf(zzzRaw.toString(), null), prevs)
    }

    @Test
    fun cacheIsStoredPerGameAndClearDropsLegacyKey() {
        store.putString("hoyo_gacha_records", """{"zzz":{"v":1}}""")
        // 옛 한 덩어리는 읽지 않는다.
        assertNull(repo.loadHoyoGacha("zzz"))
        repo.saveHoyoGacha("hsr", JSONObject().put("a", 1))
        assertFalse(store.contains("hoyo_gacha_records"))
        repo.saveHoyoGacha("zzz", JSONObject().put("b", 2))
        assertEquals(1, repo.loadHoyoGacha("hsr")?.optInt("a"))
        assertEquals(2, repo.loadHoyoGacha("zzz")?.optInt("b"))
        assertTrue(store.contains("hoyo_gacha_records_hsr") && store.contains("hoyo_gacha_records_zzz"))
        store.putString("hoyo_gacha_records", "{}")
        repo.clearHoyoGacha()
        assertTrue(store.snapshot.keys.none { it.startsWith("hoyo_gacha_records") })
    }
}
