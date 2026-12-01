package com.gatcha.log.data

import com.gatcha.log.storage.InMemoryKvStore
import com.gatcha.log.storage.InMemorySecureStore
import kotlin.test.Test
import kotlin.test.assertEquals

/** 일정 캐시(이벤트) 왕복 — 12/01 에 더한 설명 · 이미지 · type_name 과 옛 캐시 기본값. */
class GameEventCacheTest {

    private fun repo(store: InMemoryKvStore) =
        GatchaRepository(accountId = "test", storeFactory = { store }, secureFactory = { InMemorySecureStore() })

    @Test
    fun 새_필드가_저장_뒤_그대로_돌아온다() {
        val store = InMemoryKvStore()
        val ev = GameEvent(
            "원신", "이벤트", 0L, reward = "원석 ×420", startMillis = 0L,
            rewardItems = listOf(RewardItem("원석", "u", 420)),
            description = "줄1\n\n줄2", imageUrl = "https://x/a.png", typeName = "웹",
        )
        repo(store).saveGameEvents(listOf(ev))
        assertEquals(listOf(ev), repo(store).loadGameEvents())
    }

    @Test
    fun 옛_캐시는_새_필드가_빈_값() {
        val store = InMemoryKvStore()
        // 12/01 이전 형식 — description · imageUrl · typeName 키가 없다.
        store.putString("game_events", """[{"game":"원신","name":"옛","endMillis":5,"reward":"r","startMillis":1}]""")
        val ev = repo(store).loadGameEvents().single()
        assertEquals("옛", ev.name)
        assertEquals(listOf("", "", ""), listOf(ev.description, ev.imageUrl, ev.typeName))
    }
}
