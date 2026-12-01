package com.gatcha.log.data.api

import com.gatcha.log.data.Game
import com.gatcha.log.data.GameEvent
import com.gatcha.log.data.RewardItem
import com.gatcha.log.data.ScheduleLogic
import com.gatcha.log.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 게임 일정 보상 목록 — ennead `rewards[]` 를 항목으로 받는 규칙(2026-10-06 실응답 모양).
 * 원신은 대표 보상(원석)이 `rewards` 에 없어 맨 앞에 붙이고, 스타레일은 이미 있어 중복하지 않는다.
 */
class EnneadRewardTest {

    private fun item(name: String, amount: Int) = """{"name":"$name","icon":"https://x/$amount.png","rarity":"5","amount":$amount}"""

    @Test
    fun specialRewardGoesFirstWhenMissingFromRewards() {
        val o = JSONObject("""{"special_reward":${item("원석", 450)},"rewards":[${item("깨달음의 가루", 3)},${item("찬란한 형상", 0)}]}""")
        val items = EnneadApi.rewardItemsOf(o)
        assertEquals(
            listOf(
                RewardItem("원석", "https://x/450.png", 450),
                RewardItem("깨달음의 가루", "https://x/3.png", 3),
                RewardItem("찬란한 형상", "https://x/0.png", 0),
            ),
            items,
        )
    }

    @Test
    fun specialRewardNotDuplicatedAndNbspNormalized() {
        val o = JSONObject("""{"special_reward":${item("성옥", 500)},"rewards":[${item("성옥", 500)},${item("트렌디 토이", 18)}]}""")
        assertEquals(listOf("성옥", "트렌디 토이"), EnneadApi.rewardItemsOf(o).map { it.name })
    }

    @Test
    fun polychromeOnlyBecomesSingleItemWithIcon() {
        // 젠레스는 숫자 필드뿐 — 폴리크롬 항목 하나로 실어 다른 게임과 같은 목록에 넣는다(10/13). 아이콘은 nanoka(11/29).
        assertEquals(
            listOf(RewardItem("폴리크롬", "https://static.nanoka.cc/assets/zzz/IconCurrency.webp", 800)),
            EnneadApi.rewardItemsOf(JSONObject("""{"polychrome":800}""")),
        )
        assertTrue(EnneadApi.rewardItemsOf(JSONObject("""{"polychrome":0}""")).isEmpty())
        assertTrue(EnneadApi.rewardItemsOf(JSONObject("""{}""")).isEmpty())
    }

    @Test
    fun amountLabelGroupsThousandsAndHidesZero() {
        assertEquals("×420", RewardItem("원석", "u", 420).amountLabel)
        assertEquals("×600,000", RewardItem("모라", "u", 600000).amountLabel)
        assertEquals("", RewardItem("영웅의 경험", "u", 0).amountLabel)
    }

    @Test
    fun scheduleEntryCarriesRewardItems() {
        val items = listOf(RewardItem("원석", "u", 450))
        val ev = GameEvent("원신", "이벤트", Long.MAX_VALUE / 2, reward = "원석 ×450", rewardItems = items)
        val entry = ScheduleLogic.buildSchedule(emptyList(), listOf(ev), emptyList()).single()
        assertEquals(items, entry.rewardItems)
        assertEquals("원석 ×450", entry.sub)
    }

    @Test
    fun descriptionIsNormalized() {
        // 원신 — 줄바꿈이 글자 그대로의 백슬래시 + n. 태그 제거 · 빈 줄 3개 이상은 1개로 · 앞뒤 trim.
        assertEquals(
            "보물을 얻기 위해서는\n지도를 따라가요\n\n끝",
            EnneadApi.cleanDescription("  <b>보물을 얻기 위해서는</b>\\n지도를 따라가요\r\n\n\n\n\n끝  "),
        )
        // 스타레일 — 띄어쓰기가 전부 NBSP.
        assertEquals("이벤트 기간에 「시뮬레이션 우주」", EnneadApi.cleanDescription("이벤트\u00A0기간에\u00A0「시뮬레이션\u00A0우주」"))
        // 빈 줄은 몇 개가 이어져도 1개, 공백뿐이면 빈 값.
        assertEquals("가\n\n나", EnneadApi.cleanDescription("가\n\n\n나"))
        assertEquals("가\n\n나", EnneadApi.cleanDescription("가\n\n나"))
        assertEquals("", EnneadApi.cleanDescription(" \u00A0<br> \\n "))
    }

    @Test
    fun descriptionBrEntitiesAndTagsStayOnOneLine() {
        // <br> 변형은 줄바꿈, 나머지 태그는 지우되 줄을 넘어 본문을 삼키지 않는다.
        assertEquals("가\n나\n다\n라", EnneadApi.cleanDescription("가<br>나<BR/>다<br />라"))
        assertEquals("a < b\nc > d", EnneadApi.cleanDescription("a < b\nc > d"))
        // 글자로 시작하지 않는 <…> 는 태그가 아니다 — 부등호 원문 유지.
        assertEquals("1<2 그리고 3>2", EnneadApi.cleanDescription("1<2 그리고 3>2"))
        // 블록 태그는 줄바꿈 — 문단이 붙지 않고, 이어진 </p><p> 는 빈 줄을 만들지 않는다.
        assertEquals("가\n나", EnneadApi.cleanDescription("<p>가</p><p>나</p>"))
        // 태그 사이 공백 · 줄바꿈도 한 덩어리 — 빈 줄이 생기지 않는다.
        assertEquals("가\n나", EnneadApi.cleanDescription("<p>가</p> <p>나</p>"))
        assertEquals("가\n나", EnneadApi.cleanDescription("<p>가</p>\n<p>나</p>"))
        // 이름 뒤 '-' 는 커스텀 태그 — 블록이 아니라 지우기만 한다.
        assertEquals("a가b", EnneadApi.cleanDescription("a<li-x>가</li-x>b"))
        // 엔티티 — &amp; 는 마지막이라 "&amp;lt;" 는 글자 "&lt;" 로 남는다.
        assertEquals(
            "<A & B> \"C\" 'D' E &lt;",
            EnneadApi.cleanDescription("&lt;A &amp; B&gt; &quot;C&quot; &#39;D&#39;&nbsp;E &amp;lt;"),
        )
    }

    @Test
    fun parseKeepsUndatedEventAndReadsDetailFields() {
        val root = JSONObject(
            """{"events":[
              {"name":"미정","end_time":0,"start_time":0,"description":"줄1<br/>줄2 &amp; 끝","image_url":"https://x/a.png","type_name":"웹"},
              {"name":"지남","end_time":1000,"start_time":0},
              {"name":"먼","end_time":4070908800,"start_time":0}
            ]}""",
        )
        val events = EnneadApi.parse(Game.GENSHIN, root).events
        assertEquals(listOf("미정", "먼"), events.map { it.name })   // 종료 0 은 남고 지난 것만 빠진다
        val undated = events.first { it.name == "미정" }
        assertEquals(0L, undated.endMillis)
        assertEquals("줄1\n줄2 & 끝", undated.description)
        assertEquals("https://x/a.png", undated.imageUrl)
        assertEquals("웹", undated.typeName)
        // 필드가 없으면 빈 값.
        val far = events.first { it.name == "먼" }
        assertEquals(listOf("", "", ""), listOf(far.description, far.imageUrl, far.typeName))
    }
}
