package com.gatcha.log.data.vm

import com.gatcha.log.data.GatchaRepository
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
    private val repo = GatchaRepository("t", storeFactory = { InMemoryKvStore() }, secureFactory = { InMemorySecureStore() })
    private val controller = HoyoGachaController(
        CoroutineScope(Dispatchers.Unconfined), { repo }, { cfg }, onError = {},
        fetch = { _, _, uid -> CompletableDeferred<GachaFetch>().also { calls += uid to it }.await() },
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
    fun onlyOneGameFetchesAtATime() {
        controller.refresh("hsr", force = false)
        controller.refresh("zzz", force = false)
        assertEquals(1, calls.size)
        calls[0].second.complete(GachaFetch(raw, null))
        assertEquals(listOf("800000001", "1300000001"), calls.map { it.first })
    }
}
