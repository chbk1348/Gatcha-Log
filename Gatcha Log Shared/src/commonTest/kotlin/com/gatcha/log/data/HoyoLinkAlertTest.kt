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
    fun 연동_페이지는_상태마다_할_일을_적는다() {
        val full = linked.copy(genshinUid = "8", hsrUid = "9", cookieToken = "c")
        val ok = HoyoLinkPage.status(full, tokenExpired = false, redeemExpired = false)
        assertEquals(HoyoLinkState.LINKED, ok.state)
        assertEquals("리딤코드 교환까지 쓸 수 있어요", ok.body)
        assertEquals("2개 연결됨", ok.gameCount)
        // 교환용 쿠키가 없으면 교환까지 된다고 하지 않는다.
        assertEquals("리딤코드 교환은 로그인으로 연동해야 쓸 수 있어요", HoyoLinkPage.status(linked, tokenExpired = false, redeemExpired = false).body)
        assertEquals("2개 연결됨", HoyoLinkPage.status(full, tokenExpired = false, redeemExpired = true).gameCount)
        assertEquals("2개 멈춤", HoyoLinkPage.status(full, tokenExpired = true, redeemExpired = true).gameCount)
        // 새 기기 — UID 만 동기화되고 토큰이 없으면 연동 전이다.
        val synced = HoyoLinkPage.status(HoyolabConfig(genshinUid = "8"), tokenExpired = true, redeemExpired = true)
        assertEquals(HoyoLinkState.NOT_LINKED, synced.state)
        assertNull(synced.gameCount)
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
