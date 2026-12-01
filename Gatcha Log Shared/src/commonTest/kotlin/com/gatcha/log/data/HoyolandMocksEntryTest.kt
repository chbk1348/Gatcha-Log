package com.gatcha.log.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 개발자 단계 목업이 조 편성 없는 회차(2027 일정 미정)에서도 「내 입장권」을 띄울 수 있는가(11/30 제보). */
class HoyolandMocksEntryTest {
    private val noGroups = HoyolandDefaults.event.copy(entryGroups = emptyList())

    @Test
    fun phaseMocksFillEntryGroupsWhenSourceHasNone() {
        for (key in listOf(HoyolandMocks.PHASE_MOCK_BEFORE, HoyolandMocks.PHASE_MOCK_LIVE, HoyolandMocks.PHASE_MOCK_ENDED)) {
            val mock = HoyolandMocks.phaseMockEvent(key, noGroups)!!
            assertTrue(mock.hasEntryGroups, key)
        }
    }

    @Test
    fun phaseMocksKeepSourceEntryGroups() {
        val own = listOf(HoyolandEntryGroup("가", "09:00"))
        val mock = HoyolandMocks.phaseMockEvent(HoyolandMocks.PHASE_MOCK_BEFORE, noGroups.copy(entryGroups = own))!!
        assertEquals(own, mock.entryGroups)
    }
}
