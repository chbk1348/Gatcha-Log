package com.gatcha.log.data

import com.gatcha.log.json.JSONObject
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * HoYoLAB 뽑기 기록 계산 — 2026-11-29 실측 응답(gachaprobe3 · zzzprobe 로그)에서 UID · uuid 를 가린 픽스처.
 * 스타레일 5성 순서(승률 · 배지)는 계산 확인용으로 만든 값이다.
 */
class HoyoGachaLogicTest {

    private val seoul = TimeZone.of("Asia/Seoul")

    // ── 스타레일 픽스처 ──

    private fun pityRow(count: Int) = """{"item":null,"is_up":false,"got_item":false,"gacha_count":$count,"uuid":"","id":"0"}"""

    private fun five(name: String, up: Boolean, count: Int, id: String, type: String = "ItemType_Avatar") =
        """{"item":{"item_id":1,"name":"$name","icon":"https://x/$name.png","item_type":"$type","rarity":5},"is_up":$up,"got_item":true,"gacha_count":$count,"uuid":"x","id":"$id"}"""

    private fun pool(type: Int, cards: String, list: List<String>, truncated: Boolean = false) =
        """{"type":$type,"cards":[$cards],"list":[${list.joinToString(",")}],"truncated":$truncated}"""

    private val card11 = """{"gacha_id":2142,"version":"4.7.0","pool_name":"뭇별을 향한 희롱","total_count":444,"up_count":4,"up_item":{"item_id":1511,"name":"에이언즈★아하"}}"""

    /** 캐릭터 37 · 광추 7 · 콜라보 캐릭터 0 · 콜라보 광추 20 · 상시 3, 초심자는 빈 응답(실측과 같다). */
    private fun hsrRaw(characterList: List<String>, truncated: Boolean = false) = JSONObject(
        """{"pools":[
            ${pool(11, card11, listOf(pityRow(37)) + characterList, truncated)},
            ${pool(12, """{"version":"4.7.0","pool_name":"세월의 응고","total_count":10,"up_count":1,"up_item":{"name":"「아하」가 처음 울리는 순간"}}""",
                listOf(pityRow(7), five("「아하」가 처음 울리는 순간", true, 8, "1794359400000027556", "ItemType_Equipment")))},
            ${pool(21, """{"version":"4.5.0","pool_name":"빛을 붉게 적시는 마석","total_count":2,"up_count":1,"up_item":{"name":"토오사카 린"}}""",
                listOf(pityRow(0), five("토오사카 린", true, 79, "1787746200000032256")))},
            ${pool(22, """{"version":"4.5.0","pool_name":"찬란한 만화의 빛","total_count":14,"up_count":0,"up_item":{"name":"고요히 빛나는 불티"}}""",
                listOf(pityRow(20), five("보답 없는 왕관", true, 22, "1753182600000006756", "ItemType_Equipment")))},
            ${pool(1, """{"version":"4.5.0","pool_name":"뭇별의 워프","total_count":52,"up_count":0,"up_item":null}""",
                listOf(pityRow(3), five("아직 전투는 끝나지 않았다", false, 41, "1794838200000007256", "ItemType_Equipment")))},
            ${pool(2, "", emptyList())}
        ]}""",
    )

    /** 오래된 순 [픽업, 픽뚫, 픽업, 픽업, 픽뚫] — 응답은 최신순이라 거꾸로 싣는다. */
    private val fiveSequence = listOf(
        five("은랑", false, 75, "1794359400000001556"),
        five("에이언즈★아하", true, 78, "1794359400000000500"),
        five("에이언즈★아하", true, 78, "1794359400000000400"),
        five("운리", false, 79, "1784081400000001756"),
        five("효광", true, 78, "1780906200000006456"),
    )

    @Test
    fun hsrPityRemainingAndCurrency() {
        val v = HoyoGachaLogic.view("hsr", hsrRaw(fiveSequence), seoul)
        assertEquals(listOf("캐릭터", "광추", "콜라보 캐릭터", "콜라보 광추", "상시"), v.pity.map { it.name })
        assertEquals(listOf("37", "7", "0", "20", "3"), v.pity.map { it.current })
        assertEquals(listOf(90, 80, 90, 80, 90), v.pity.map { it.max })
        assertEquals("다음 픽업까지 최대 53회 · 성옥 8,480", v.pity[0].note)
        assertEquals("다음 픽업까지 최대 73회 · 성옥 11,680", v.pity[1].note)
        assertEquals("다음 5성까지 최대 87회", v.pity[4].note)
        // 초심자 — 카드 · 기록이 없어 숨긴다.
        assertFalse(v.kinds.any { it.name == "초심자" })
    }

    @Test
    fun hsrWinRateGuaranteeAndBadges() {
        val v = HoyoGachaLogic.view("hsr", hsrRaw(fiveSequence), seoul)
        val character = v.kinds.first { it.name == "캐릭터" }
        // 첫 5성 제외 · 픽뚫 다음은 확정이라 제외 → 판정 3회 중 1승.
        assertEquals("33%", character.stats.first { it.label == "픽업 승률" }.value)
        // 가장 최근 5성이 픽뚫 → 다음 픽업 확정.
        assertTrue(v.pity[0].guaranteed)
        assertEquals(listOf("픽뚫", "픽업", "확정으로 얻음", "픽뚫", "픽업"), character.records.map { it.badge })
        // 상시는 배지 · 승률 · 확정 없음.
        val standard = v.kinds.first { it.name == "상시" }
        assertEquals(listOf(""), standard.records.map { it.badge })
        assertFalse(standard.stats.any { it.label == "픽업 승률" })
        assertFalse(v.pity[4].guaranteed)
        // 픽업이 없는 회차(상시)는 「픽업 N」을 두지 않는다.
        assertEquals(GachaBannerRow("뭇별의 워프", "4.5", "52회", ""), standard.banners.single())
        assertEquals(GachaBannerRow("뭇별을 향한 희롱", "4.7 · 에이언즈★아하", "444회", "픽업 4"), character.banners.single())
    }

    @Test
    fun hsrAverageAndDate() {
        val list = listOf(
            five("에이언즈★아하", true, 75, "1794838200000009956"),
            five("에이언즈★아하", true, 78, "1794359400000083556"),
            five("에이언즈★아하", true, 78, "1794359400000050756"),
        )
        val v = HoyoGachaLogic.view("hsr", hsrRaw(list), seoul)
        val character = v.kinds.first { it.name == "캐릭터" }
        assertEquals(GachaStat("3", "5성"), character.stats[0])
        assertEquals(GachaStat("77회", "평균"), character.stats[1])
        assertEquals("75회", character.records.first().count)
        assertEquals("2026.11.16", v.kinds.first { it.name == "상시" }.records.single().date)
        assertEquals(1794838200L, HoyoGachaLogic.hsrIdSeconds("1794838200000007256"))
        // 최근 5성이 픽업 → 확정 아님, 판정 2회 2승.
        assertFalse(v.pity[0].guaranteed)
        assertEquals("100%", character.stats[2].value)
    }

    @Test
    fun hsrTruncatedShowsPlusAndNotice() {
        val character = HoyoGachaLogic.view("hsr", hsrRaw(fiveSequence, truncated = true), seoul).kinds.first()
        assertEquals("5+", character.stats[0].value)
        assertEquals("최근 기록까지만 보여요", character.notice)
    }

    @Test
    fun hsrMissingListIsError() {
        val broken = JSONObject("""{"pools":[{"type":11,"cards":[]}]}""")
        assertNull(runCatching { HoyoGachaLogic.view("hsr", broken, seoul) }.getOrNull())
    }

    @Test
    fun pageGuard() {
        fun step(json: String, sent: String?, page: Int) = HoyoGachaLogic.pageStep(JSONObject(json), sent, page)
        assertEquals(HoyoGachaLogic.PageStep(null, false), step("""{"has_more":false,"next_max_id":"0"}""", null, 1))
        assertEquals(HoyoGachaLogic.PageStep("1784081400000010956", false), step("""{"has_more":true,"next_max_id":"1784081400000010956"}""", null, 1))
        // "0" · 보낸 값과 같음 · 10쪽 상한 — 멈추고 잘렸다고 알린다(오류 아님).
        assertEquals(HoyoGachaLogic.PageStep(null, true), step("""{"has_more":true,"next_max_id":"0"}""", null, 1))
        assertEquals(HoyoGachaLogic.PageStep(null, true), step("""{"has_more":true,"next_max_id":"5"}""", "5", 2))
        assertEquals(HoyoGachaLogic.PageStep(null, true), step("""{"has_more":true,"next_max_id":"6"}""", "5", HoyoGachaLogic.MAX_PAGES))
    }

    // ── 젠레스 픽스처(zzzprobe 실측) ──

    private fun typeStat(type: String, total: String, up: String, avr: String, cur: Int, s: String) =
        """{"gacha_type":"$type","total_count":"$total","up_count":"$up","avr_up_count":"$avr","next_s_cur_times":$cur,"s_count":"$s"}"""

    private val zzzIndex = """{"type_stats":[
        ${typeStat("GACHA_TYPE_CHARACTER_UP", "4111", "46", "89.2", 6, "64")},
        ${typeStat("GACHA_TYPE_CHARACTER_RETURN", "21", "1", "13", 8, "1")},
        ${typeStat("GACHA_TYPE_WEAPON_UP", "1509", "22", "66.1", 1, "29")},
        ${typeStat("GACHA_TYPE_WEAPON_RETURN", "3", "0", "0", 3, "0")},
        ${typeStat("GACHA_TYPE_PERMANENT", "685", "0", "63.9", 46, "10")},
        ${typeStat("GACHA_TYPE_BANGBOO", "1448", "32", "45.1", 4, "32")}
      ],"total_gacha_count":"6329","total_s_count":"104",
      "cur_tickets":[{"ticket_type":"GACHA_TICKET_TYPE_RECHARGE_MONOCHROME","ticket_cnt":0},{"ticket_type":"GACHA_TICKET_TYPE_POLYCHROME","ticket_cnt":1952},
        {"ticket_type":"GACHA_TICKET_TYPE_ENCRYPTED_MASTER_TAPE","ticket_cnt":2},{"ticket_type":"GACHA_TICKET_TYPE_MASTER_TAPE","ticket_cnt":0},
        {"ticket_type":"GACHA_TICKET_TYPE_BOOPON","ticket_cnt":119},{"ticket_type":"GACHA_TICKET_TYPE_UNKNOWN","ticket_cnt":5}],"cur_ver":"3.3"}"""

    private fun item(name: String, up: Boolean, count: String = "0", time: String = "0", type: String = "ItemType_Avatar") =
        """{"item_id":"1","name":"$name","icon":"https://x/$name.png","item_type":"$type","rarity":"S","is_up":$up,"count":"$count","record_time":"$time","sort":"0"}"""

    private fun entry(state: String, start: Long, end: Long, ver: String, items: List<String>, records: List<String>) =
        """{"gacha_state":"$state","start_ts":$start,"end_ts":$end,"version":"$ver","cur_item_list":[${items.joinToString(",")}],"cur_records":[${records.joinToString(",")}]}"""

    private val zzzRaw = JSONObject(
        """{"index":$zzzIndex,"pools":[
            {"type":2,"list":[
                ${entry("GACHA_STATE_IN_PROGRESS", 1794369600, 1796108399, "3.3", listOf(item("세베리안", true), item("노르마", true)), emptyList())},
                ${entry("GACHA_STATE_ENDED", 1792544400, 1794369599, "3.3", listOf(item("피닉스", true), item("벨리나", true)), listOf(item("피닉스", true, "78", "1792728504")))},
                ${entry("GACHA_STATE_NOT_START", 1796173200, 1799737199, "3.4", listOf(item("", true), item("", true)), emptyList())}
            ]},
            {"type":102,"list":[]},
            {"type":3,"list":[
                ${entry("GACHA_STATE_ENDED", 1792544400, 1794369599, "3.3", listOf(item("열반의 첫 깃", true, type = "ItemType_Weapon")),
                    listOf(item("서프레서 Ⅵ형", false, "53", "1793420700", "ItemType_Weapon")))}
            ]},
            {"type":103,"list":[]},{"type":1,"list":[]},{"type":5,"list":[]}
        ]}""",
    )

    @Test
    fun zzzPityStatsAndGuarantee() {
        val v = HoyoGachaLogic.view("zzz", zzzRaw, seoul)
        assertEquals(listOf("한정 에이전트", "에이전트 복각", "W-엔진", "엔진 복각", "상시", "Bangboo"), v.pity.map { it.name })
        assertEquals(listOf("6", "8", "1", "3", "46", "4"), v.pity.map { it.current })
        assertEquals("다음 픽업까지 최대 84회 · 폴리크롬 13,440", v.pity[0].note)
        assertEquals("다음 픽업까지 최대 79회 · 폴리크롬 12,640", v.pity[2].note)
        assertEquals("다음 S급까지 최대 44회", v.pity[4].note)
        assertEquals("다음 S급까지 최대 76회", v.pity[5].note)
        // W-엔진 최근 S급 「서프레서 Ⅵ형」 픽뚫 → 확정, 한정 에이전트 최근 「피닉스」 픽업 → 없음.
        assertTrue(v.pity[2].guaranteed)
        assertFalse(v.pity[0].guaranteed)
        val agent = v.kinds.first()
        assertEquals(listOf(GachaStat("64", "S급"), GachaStat("46", "픽업"), GachaStat("89.2회", "픽업 1장당 평균")), agent.stats)
        assertEquals("S급 기록은 이번 버전 배너만 보여요", agent.notice)
        assertEquals(listOf(GachaPullRow("피닉스", "https://x/피닉스.png", false, "픽업", "78회", "2026.10.23")), agent.records)
        // 다음 버전 예정 배너는 숨긴다.
        assertEquals(
            listOf(
                GachaBannerRow("세베리안 · 노르마", "3.3 · 11.11 ~ 12.01", "진행 중", "S급 0"),
                GachaBannerRow("피닉스 · 벨리나", "3.3 · 10.21 ~ 11.11", "종료", "S급 1"),
            ),
            agent.banners,
        )
        // 엔진 복각은 픽업 0 이라 1장당 평균 「—」.
        assertEquals("—", v.kinds.first { it.name == "엔진 복각" }.stats[2].value)
    }

    @Test
    fun zzzStringNumbersAndTotals() {
        val index = JSONObject(zzzIndex)
        assertEquals(6329L, HoyoGachaLogic.longOf(index, "total_gacha_count"))
        assertEquals(104L, HoyoGachaLogic.longOf(index, "total_s_count"))
        assertEquals(4111L, HoyoGachaLogic.longOf(JSONObject(typeStat("X", "4111", "46", "89.2", 6, "64")), "total_count"))
        // 못 읽는 숫자는 0 이 아니라 「—」.
        assertNull(HoyoGachaLogic.longOf(JSONObject("""{"s_count":"abc"}"""), "s_count"))
        val raw = JSONObject(zzzRaw.toString().replace("\"s_count\":\"64\"", "\"s_count\":\"abc\""))
        assertEquals("—", HoyoGachaLogic.view("zzz", raw, seoul).kinds.first().stats[0].value)
    }

    @Test
    fun zzzWalletChannel() {
        val wallet = HoyoGachaLogic.view("zzz", zzzRaw, seoul).wallet
        assertEquals(
            listOf(
                GachaStat("14회분", "한정 채널"),
                GachaStat("1,952", "폴리크롬"),
                GachaStat("2", "기밀 마스터 테이프"),
                GachaStat("0", "마스터 테이프"),
                GachaStat("0", "충전 모노크롬"),
                GachaStat("119", "부퐁"),
            ),
            wallet,
        )
    }

    // ── 젠레스 지난 버전(hist_pool_stat, 2026-12-02 실측 꼴) ──

    private fun rec(id: String, name: String, up: Boolean, count: String, time: String, sort: String, type: String = "ItemType_Avatar") =
        """{"item_id":"$id","name":"$name","icon":"https://x/$name.png","item_type":"$type","rarity":"S","is_up":$up,"up_tag":"UP_TAG_NONE","count":"$count","record_time":"$time","sort":"$sort"}"""

    private fun histBanner(type: String, ver: String, records: List<String>) =
        """{"gacha_type":"$type","gacha_state":"GACHA_STATE_ENDED","start_ts":0,"end_ts":0,"sup_lock_show":false,"left_start_ts":0,"left_end_ts":0,"version":"$ver","cur_item_list":[],"cur_records":[${records.joinToString(",")}]}"""

    private val sun = rec("1601", "태양을 가져온 자", true, "16", "1796177790", "4204")

    /** 한정 에이전트: 이번 버전 2 + 지난 버전 2(+ 겹친 1) · W-엔진: 이번 버전 없음 + 지난 픽뚫(묶음 실패) · Bangboo: 다 받음 · 상시: hist 없음. */
    private val zzzHistRaw = JSONObject(
        """{"index":{"type_stats":[
            ${typeStat("GACHA_TYPE_CHARACTER_UP", "4111", "46", "89.2", 6, "64")},
            ${typeStat("GACHA_TYPE_WEAPON_UP", "1509", "22", "66.1", 1, "29")},
            ${typeStat("GACHA_TYPE_PERMANENT", "685", "0", "63.9", 46, "10")},
            ${typeStat("GACHA_TYPE_BANGBOO", "1448", "32", "45.1", 4, "1")}
          ],"cur_ver":"3.4"},"pools":[
            {"type":2,"list":[
                ${entry("GACHA_STATE_IN_PROGRESS", 1796173200, 1799737199, "3.4", listOf(item("태양을 가져온 자", true)),
                    listOf(sun, rec("1101", "콜레다", false, "83", "1796177720", "4188")))}
            ],"hist":[
                ${histBanner("GACHA_TYPE_CHARACTER_UP", "3.4", listOf(sun))},
                ${histBanner("GACHA_TYPE_CHARACTER_UP", "3.3", listOf(rec("1641", "피닉스", true, "78", "1792728504", "4105")))},
                ${histBanner("GACHA_TYPE_CHARACTER_UP", "3.2", listOf(rec("1021", "고양이", false, "70", "1790000000", "4000")))}
            ]},
            {"type":3,"list":[
                ${entry("GACHA_STATE_IN_PROGRESS", 1796173200, 1799737199, "3.4", listOf(item("엔진", true, type = "ItemType_Weapon")), emptyList())}
            ],"hist":[
                ${histBanner("GACHA_TYPE_WEAPON_UP", "3.3", listOf(rec("14102", "서프레서 Ⅵ형", false, "53", "1793420700", "3900", "ItemType_Weapon")))}
            ],"histFailed":true},
            {"type":1,"list":[]},
            {"type":5,"list":[],"hist":[${histBanner("GACHA_TYPE_BANGBOO", "3.3", listOf(rec("54001", "뱅부", true, "40", "1793000000", "3800", "ItemType_Buddy")))}]}
        ]}""",
    )

    @Test
    fun zzzHistMergesSortsAndDedupes() {
        val v = HoyoGachaLogic.view("zzz", zzzHistRaw, seoul)
        val agent = v.kinds.first { it.name == "한정 에이전트" }
        // 겹친 「태양을 가져온 자」는 한 번만, 최신순. 지난 버전 픽뚫(고양이) 다음 픽업(피닉스)은 확정으로 얻음.
        assertEquals(listOf("태양을 가져온 자", "콜레다", "피닉스", "고양이"), agent.records.map { it.name })
        assertEquals(listOf("확정으로 얻음", "픽뚫", "확정으로 얻음", "픽뚫"), agent.records.map { it.badge })
        assertEquals("2026.10.23", agent.records[2].date)
        assertFalse(v.pity[0].guaranteed)
        // 배너 회차는 이번 버전(cur)만.
        assertEquals(listOf("태양을 가져온 자"), agent.banners.map { it.title })
        // 이번 버전 S급이 없어도 지난 버전 마지막이 픽뚫이면 다음 픽업 확정.
        assertTrue(v.pity.first { it.name == "W-엔진" }.guaranteed)
        assertEquals(listOf("서프레서 Ⅵ형"), v.kinds.first { it.name == "W-엔진" }.records.map { it.name })
    }

    @Test
    fun zzzHistNotices() {
        val kinds = HoyoGachaLogic.view("zzz", zzzHistRaw, seoul).kinds.associate { it.name to it.notice }
        assertEquals("오래된 기록은 일부만 보여요", kinds["한정 에이전트"])          // 4 < 64
        assertEquals("지난 버전 기록 일부를 불러오지 못했어요", kinds["W-엔진"])     // 1 < 29 이지만 실패 문구 우선
        assertEquals("S급 기록은 이번 버전 배너만 보여요", kinds["상시"])          // hist 키 없음
        assertEquals("", kinds["Bangboo"])                                            // 1 = 1
        // 옛 캐시(hist 없음)는 모든 종류가 지금 문구 그대로.
        assertTrue(HoyoGachaLogic.view("zzz", zzzRaw, seoul).kinds.all { it.notice == "S급 기록은 이번 버전 배너만 보여요" })
    }

    @Test
    fun zzzHistVersNewestFirstBelowCurVer() {
        val many = (listOf("1.0", "1.1", "1.2", "1.3", "1.4", "1.5", "1.6", "1.7") + (0..7).map { "2.$it" } + (0..4).map { "3.$it" })
        val index = JSONObject(
            """{"type_stats":[
                {"gacha_type":"GACHA_TYPE_CHARACTER_UP","has_data_vers":[${many.joinToString(",") { "\"$it\"" }}]},
                {"gacha_type":"GACHA_TYPE_CHARACTER_RETURN","has_data_vers":["3.9","3.10","2.5"]},
                {"gacha_type":"GACHA_TYPE_WEAPON_UP","has_data_vers":[]},
                {"gacha_type":"GACHA_TYPE_WEAPON_RETURN"}
            ]}""",
        )
        val batches = HoyoGachaLogic.zzzHistVers(index, 2)!!.chunked(HoyoGachaLogic.ZZZ_HIST_VERS_MAX)
        assertEquals(listOf(10, 10, 1), batches.map { it.size })
        assertEquals("3.4", batches[0][0])
        assertEquals("1.0", batches[2][0])
        assertEquals(listOf("3.10", "3.9", "2.5"), HoyoGachaLogic.zzzHistVers(index, 102))
        assertEquals(emptyList(), HoyoGachaLogic.zzzHistVers(index, 3))
        assertNull(HoyoGachaLogic.zzzHistVers(index, 103))
        assertNull(HoyoGachaLogic.zzzHistVers(index, 1))
        // cur_ver 와 그 이후는 hist 가 돌려주지 않아 요청하지 않는다.
        val withCur = JSONObject(index.toString()).put("cur_ver", "3.9")
        assertEquals(listOf("2.5"), HoyoGachaLogic.zzzHistVers(withCur, 102))
        assertEquals("3.4", HoyoGachaLogic.zzzHistVers(withCur, 2)!!.first())
    }

    // ── 캐시 · 갈래 ──

    @Test
    fun cacheDropsOtherUidAndVersion() {
        val raw = JSONObject("""{"pools":[]}""")
        val entry = HoyoGachaLogic.cacheEntry("800000001", 123L, raw)
        assertEquals(123L, HoyoGachaLogic.cacheRaw(entry, "800000001")?.first)
        assertNull(HoyoGachaLogic.cacheRaw(entry, "800000002"))
        assertNull(HoyoGachaLogic.cacheRaw(JSONObject(entry.toString()).put("v", 2), "800000001"))
        assertNull(HoyoGachaLogic.cacheRaw(null, "800000001"))
    }

    @Test
    fun fetchedLabelBoundaries() {
        val at = 1_764_547_200_000L // 2025-12-01 09:00 서울
        fun label(d: Long) = HoyoGachaLogic.fetchedLabel(at, at + d, seoul)
        val s = 1_000L
        val m = 60 * s
        val h = 60 * m
        assertEquals("방금 전 기준", label(59 * s))
        assertEquals("1분 전 기준", label(60 * s))
        assertEquals("59분 전 기준", label(59 * m + 59 * s))
        assertEquals("1시간 전 기준", label(60 * m))
        assertEquals("23시간 전 기준", label(23 * h + 59 * m))
        assertEquals("12/1 기준", label(24 * h))
        // 서울 12/2 03:00 = UTC 12/1 18:00 — 날짜가 갈리는 시각이라 시간대를 가려낸다.
        val dawn = at + 18 * h
        assertEquals("12/2 기준", HoyoGachaLogic.fetchedLabel(dawn, dawn + 25 * h, seoul))
        assertEquals("12/1 기준", HoyoGachaLogic.fetchedLabel(dawn, dawn + 25 * h, TimeZone.UTC))
        assertEquals("방금 전 기준", label(-5 * m))
        assertEquals("", HoyoGachaLogic.fetchedLabel(null, at, seoul))
        assertEquals("", HoyoGachaLogic.fetchedLabel(0L, at, seoul))
    }

    @Test
    fun screenBranches() {
        val linked = HoyolabConfig(ltuid = "1", ltoken = "t", hsrUid = "800000001", webCookie = "cookie_token_v2=x")
        assertEquals(HoyoGachaScreen.UNLINKED, HoyoGachaLogic.screen(HoyolabConfig(), null))
        assertEquals(HoyoGachaScreen.NO_UID, HoyoGachaLogic.screen(linked.copy(hsrUid = "", genshinUid = "1"), null))
        assertEquals(listOf("hsr"), HoyoGachaLogic.games(linked))
        assertEquals(HoyoGachaScreen.RELINK, HoyoGachaLogic.screen(linked.copy(webCookie = ""), null))
        assertEquals(HoyoGachaScreen.LOADING, HoyoGachaLogic.screen(linked, HoyoGachaState(loading = true)))
        assertEquals(HoyoGachaScreen.FAILED, HoyoGachaLogic.screen(linked, HoyoGachaState(failure = HoyoGachaFailure.RATE_LIMITED)))
        assertEquals(HoyoGachaScreen.RELINK, HoyoGachaLogic.screen(linked, HoyoGachaState(failure = HoyoGachaFailure.RELINK)))
        val empty = HoyoGachaView(emptyList(), emptyList(), emptyList())
        assertEquals(HoyoGachaScreen.EMPTY, HoyoGachaLogic.screen(linked, HoyoGachaState(view = empty, failure = HoyoGachaFailure.FAILED)))
    }
}
