package com.gatcha.log.data.api

import kotlin.test.Test
import kotlin.test.assertEquals

/** 스타레일 뽑기 기록 — 배지 로그인으로 받은 게임 전용 쿠키를 webCookie 에 합치는 규칙. */
class GachaBadgeCookieTest {
    @Test
    fun mergesBadgeCookiesReplacingSameName() {
        assertEquals(
            "ltuid_v2=1; e_hkrpg_token=new; e_lrsag=z",
            HoyolabApi.mergeCookies("ltuid_v2=1; e_hkrpg_token=old;", listOf("e_hkrpg_token=new", "e_lrsag=z")),
        )
    }

    /** Darwin 이 여러 Set-Cookie 를 쉼표로 이어 한 값으로 줘도 쿠키마다 편다 — expires 의 쉼표는 쪼개지 않는다. */
    @Test
    fun splitsJoinedSetCookieKeepingExpiresComma() {
        val joined = "e_hkrpg_token=abc; Path=/; Expires=Thu, 01 Jan 2026 00:00:00 GMT; HttpOnly, " +
            "e_lrsag=z; Domain=.hoyolab.com; expires=Fri, 02-Jan-2026 00:00:00 GMT,ltuid_v2=1"
        val split = Net.splitSetCookies(listOf(joined, "x_once=1; Path=/"))
        assertEquals(listOf("e_hkrpg_token", "e_lrsag", "ltuid_v2", "x_once"), split.map { it.substringBefore('=') })
        assertEquals("e_hkrpg_token=abc", split.first().substringBefore(';'))
    }
}
