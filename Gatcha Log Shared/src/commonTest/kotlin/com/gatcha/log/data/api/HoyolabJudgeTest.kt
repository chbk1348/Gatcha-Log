package com.gatcha.log.data.api

import com.gatcha.log.json.JSONArray
import com.gatcha.log.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 서버 요청에서 떼어 낸 HoYoLAB 판정들 — 잘못 판정하면 피해가 큰 것들(출석 · 선물코드 · 행동력 · 서버 · 대표 UID). */
class HoyolabJudgeTest {

    @Test
    fun checkInRiskIsCaptchaNotSuccess() {
        val r = HoyolabApi.signResult(0, "OK", JSONObject("""{"data":{"gt_result":{"is_risk":true,"risk_code":375}}}"""))
        assertFalse(r.success)
        assertEquals(CheckInResult.Reason.CAPTCHA, r.reason)
        assertEquals(CheckInResult.Reason.CAPTCHA, HoyolabApi.signResult(0, "", JSONObject("""{"data":{"risk_code":375}}""")).reason)
    }

    @Test
    fun checkInRetcodes() {
        val empty = JSONObject("{}")
        assertTrue(HoyolabApi.signResult(0, "", JSONObject("""{"data":{"gt_result":{"is_risk":false,"risk_code":0}}}""")).success)
        HoyolabApi.signResult(-5003, "", empty).let { assertTrue(it.success && it.already) }
        assertEquals(CheckInResult.Reason.AUTH, HoyolabApi.signResult(-1071, "", empty).reason)
        // -100 은 만료가 아니다 — AUTH 로 두면 매일 "로그인이 풀렸어요" 가 떴다.
        assertEquals(CheckInResult.Reason.OTHER, HoyolabApi.signResult(-100, "", empty).reason)
        assertEquals("출석 실패 (-9)", HoyolabApi.signResult(-9, "", empty).message)
        // -1071 말고도 만료 코드가 둘 더 있다.
        listOf(10001, 10002).forEach { assertEquals(CheckInResult.Reason.AUTH, HoyolabApi.signResult(it, "", empty).reason, "$it") }
    }

    @Test
    fun authAndNoGameMessagesMatchAcrossPaths() {
        listOf(-1071, 10001, 10002).forEach { assertEquals("HoYoLAB 토큰이 만료됐어요 — 재연동이 필요해요", HoyolabApi.hoyoMsg(200, it), "$it") }
        // -100 은 출석 · 노트가 같은 문구를 쓴다.
        assertEquals(HoyolabApi.hoyoMsg(200, -100), HoyolabApi.signResult(-100, "", JSONObject("{}")).message)
        assertEquals(null, HoyolabApi.hoyoMsg(200, -1))
    }

    @Test
    fun redeemOnlyDeadCodesAreUnusable() {
        assertTrue(HoyolabApi.redeemResult(0, "").success)
        assertTrue(HoyolabApi.redeemResult(-2017, "").alreadyRedeemed)
        HoyolabApi.redeemResult(-2018, "").let { assertTrue(it.alreadyRedeemed && !it.unusable && !it.success) }
        listOf(-2001, -2003, -2004, -2014).forEach { assertTrue(HoyolabApi.redeemResult(it, "").unusable, "$it") }
        // 재시도 가치가 있거나 모르는 코드는 절대 숨기지 않는다.
        listOf(-2016, -1071, -100, -2011, -1).forEach { assertFalse(HoyolabApi.redeemResult(it, "").unusable, "$it") }
        assertEquals(-2011, HoyolabApi.redeemResult(-2011, "").retcode)
        assertEquals("교환할 수 없는 코드예요 (오류 -2011)", HoyolabApi.redeemResult(-2011, "Error found!").message)
        assertEquals("모험 등급이 부족해요", HoyolabApi.redeemResult(-2011, "모험 등급이 부족해요").message)
    }

    @Test
    fun notesReadEachGamesFields() {
        val gi = HoyolabApi.parseNote("genshin", JSONObject(
            """{"current_resin":120,"max_resin":200,"finished_task_num":3,"total_task_num":4,"resin_discount_num_limit":3,"remain_resin_discount_num":1}""",
        ))
        assertEquals(listOf(120, 200, 3, 4, 2, 3), listOf(gi.currentResin, gi.maxResin, gi.dailyTaskCount, gi.maxDailyTaskCount, gi.weeklyDone, gi.weeklyTotal))

        val hsr = HoyolabApi.parseNote("hsr", JSONObject("""{"current_stamina":50,"max_stamina":300,"current_train_score":400,"max_train_score":500}"""))
        assertEquals(listOf(50, 300, 400, 500), listOf(hsr.currentResin, hsr.maxResin, hsr.dailyTaskCount, hsr.maxDailyTaskCount))

        val zzz = HoyolabApi.parseNote("zzz", JSONObject(
            """{"energy":{"progress":{"current":180,"max":240},"restore":0},"vitality":{"current":400,"max":400},"weekly_task":{"cur_point":700,"max_point":1300}}""",
        ))
        assertEquals(listOf(180, 240, 400, 400, 700, 1300), listOf(zzz.currentResin, zzz.maxResin, zzz.dailyTaskCount, zzz.maxDailyTaskCount, zzz.weeklyDone, zzz.weeklyTotal))
    }

    @Test
    fun serverFromUid() {
        assertEquals("os_usa", HoyolabApi.inferServer("genshin", "600000000"))
        assertEquals("os_asia", HoyolabApi.inferServer("genshin", "800000000"))
        assertEquals("prod_official_euro", HoyolabApi.inferServer("hsr", "700000000"))
        // 젠레스는 끝 8자리를 뺀 앞자리가 서버다.
        assertEquals("prod_gf_us", HoyolabApi.inferServer("zzz", "1012345678"))
        assertEquals("prod_gf_eu", HoyolabApi.inferServer("zzz", "1512345678"))
        assertEquals("prod_gf_jp", HoyolabApi.inferServer("zzz", "1312345678"))
    }

    @Test
    fun representativeUidPrefersChosenThenLevel() {
        val list = JSONArray("""[
            {"game_biz":"hk4e_global","game_uid":"800000001","is_chosen":false,"level":60},
            {"game_biz":"hk4e_global","game_uid":"800000002","is_chosen":true,"level":10},
            {"game_biz":"hkrpg_global","game_uid":"700000001","is_chosen":false,"level":30},
            {"game_biz":"hkrpg_global","game_uid":"700000002","is_chosen":false,"level":70},
            {"game_biz":"nap_global","game_uid":"","is_chosen":true,"level":50},
            {"game_biz":"bh3_global","game_uid":"1","is_chosen":true,"level":80}
        ]""")
        assertEquals(mapOf("genshin" to "800000002", "hsr" to "700000002"), HoyolabApi.pickRoleUids(list))
    }
}
