package com.gatcha.log.data

import com.gatcha.log.data.api.HoyolabApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HoyoLinkAlertTest {

    private val linked = HoyolabConfig(ltuid = "1", ltoken = "t")

    @Test
    fun 전체_만료가_리딤코드_만료보다_먼저다() {
        assertNull(hoyoLinkAlertOf(linked, tokenExpired = false, redeemExpired = false))
        assertEquals("HoYoLAB 연동이 만료되었어요", hoyoLinkAlertOf(linked, tokenExpired = true, redeemExpired = true)?.title)
        assertEquals("리딤코드 교환 연동이 만료되었어요", hoyoLinkAlertOf(linked, tokenExpired = false, redeemExpired = true)?.title)
        // 연동하지 않았으면 만료도 없다.
        assertNull(hoyoLinkAlertOf(HoyolabConfig(), tokenExpired = true, redeemExpired = true))
    }

    @Test
    fun 모르는_응답은_만료로_단정하지_않는다() {
        assertEquals(true, HoyolabApi.redeemCookieAlive(0))
        assertEquals(false, HoyolabApi.redeemCookieAlive(-100))
        assertEquals(false, HoyolabApi.redeemCookieAlive(-1071))
        assertNull(HoyolabApi.redeemCookieAlive(-1))
        assertNull(HoyolabApi.redeemCookieAlive(-502))
    }
}
