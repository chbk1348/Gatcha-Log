package com.gatcha.log.data.api

import com.gatcha.log.data.GachaBanner
import com.gatcha.log.data.Game
import com.gatcha.log.data.GameChallenge
import com.gatcha.log.data.GameEvent
import com.gatcha.log.data.RewardItem
import com.gatcha.log.util.currentTimeMillis
import com.gatcha.log.json.JSONArray
import com.gatcha.log.json.JSONObject

data class EnneadResult(
    val banners: List<GachaBanner>,
    val events: List<GameEvent>,
    val challenges: List<GameChallenge> = emptyList(),
)

/**
 * ennead.cc 캘린더 API — 픽업 배너 / 이벤트 (원신·스타레일).
 * 인증 불필요. **mihoyo 경로 우선, 404 시 hoyoverse 경로로 폴백.**
 *
 * 2026-07-29 확인: `api.ennead.cc` 의 hoyoverse 경로가 전 게임 404 로 응답한다(호스트·TLS 는
 * 정상이고 mihoyo 경로는 200). 원래는 hoyoverse 를 먼저 불렀는데, 그러면 새로고침마다 게임당
 * 404 를 한 번씩 맞고(응답 ~1초) 다시 부르게 돼 순수한 낭비였다. 폴백은 지우지 않는다 — 경로가
 * 되돌아올 수 있고, 남겨두는 비용이 0 이다(우선 경로가 200 이면 두 번째 요청은 아예 없다).
 *
 * (KDoc 에 `/` + `*` 조합을 쓰지 말 것 — Kotlin 블록 주석은 중첩돼서 주석이 안 닫힌다.)
 */
object EnneadApi {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** 종료 미정 배너를 시작일로부터 몇 일까지 살려둘지 — 통상 버전 주기(6주)보다 넉넉하게. */
    private const val UNKNOWN_END_MAX_DAYS = 60L

    /**
     * @return 성공 시 캘린더, **네트워크·파싱 실패 시 null**([NewsApi.notices] 와 같은 규약).
     *
     * 빈 결과와 실패를 반드시 구분한다 — 호출부가 둘을 같게 보면, 한 게임이 타임아웃 났을 때
     * '그 게임은 진행 중인 배너·이벤트가 없다'로 읽혀 화면에서 통째로 사라진다.
     */
    suspend fun fetch(game: Game): EnneadResult? {
        val key = game.enneadKey ?: return EnneadResult(emptyList(), emptyList())

        var res = Net.get("https://api.ennead.cc/mihoyo/$key/calendar?lang=ko-kr")
        if (res.code == 404) {
            res = Net.get("https://api.ennead.cc/hoyoverse/$key/calendar?lang=ko-kr")
        }
        if (!res.isOk) return null

        return runCatching { parse(game, JSONObject(res.body)) }.getOrNull()
    }

    /**
     * 젠레스 존 제로 일정 — 응답 형태가 달라 [fetch] 와 따로 둔다.
     *
     * 필드명이 젠레스만 `agents`/`w_engines` 다(다른 게임은 `characters`/`weapons`·`light_cones`).
     * 그건 [firstItems] 가 흡수한다. 보상은 폴리크롬 숫자 필드라 [rewardItemsOf] 가 아이콘을 붙여 따로 다룬다.
     *
     * 예전엔 여기서 영문→한국어 이름 매핑을 씌웠다. ennead 가 ko-kr 요청에도 영문을 주던 시절의
     * 장치인데, **지금은 에이전트·W엔진·이벤트가 전부 한국어로 온다**(레미엘·실낙원·충돌 위치 에너지…).
     * 매핑 키가 영문이라 한 건도 안 맞으면서 새로고침마다 원격 JSON 만 받아 왔다 — 걷어냈다.
     * 상류가 영문으로 되돌아가면 그때 다시 두면 된다.
     *
     * @return [fetch] 와 동일 — 실패 시 null.
     */
    suspend fun fetchZzz(): EnneadResult? {
        val res = Net.get("https://api.ennead.cc/mihoyo/zenless/calendar?lang=ko-kr")
        if (!res.isOk) return null
        // 픽업 배너 — 27.30.x 에서 뺐다가 되살렸다. 응답에는 계속 들어 있었는데
        // 버리고 있어서, 젠존제만 게임 일정에 픽업 줄이 없었다.
        //
        // 단 **W-엔진(무기)은 뺀다.** 상류가 신규 엔진을 못 따라온다 — 3.1 실측에서
        // 시그리드용(id 14159)은 이름이 빈 문자열이었고, 레미엘용(id 14158)은
        // 'Paradise Lost' 로 왔는데 공식은 「돌아온 날개의 시」(Ode of Resurrected Wings)였다.
        // 번역 문제가 아니라 영문 이름부터 틀려서 매핑으로도 못 고친다.
        // 에이전트 이름은 공식과 일치하므로 그쪽만 남긴다.
        return runCatching {
            val r = parse(Game.ZZZ, JSONObject(res.body))
            r.copy(banners = r.banners.filter { it.type != "weapon" })
        }.getOrNull()
    }

    /** 일정 응답이라면 하나쯤은 들어 있는 키. */
    private val KNOWN_KEYS = listOf("banners", "events", "challenges")

    internal fun parse(game: Game, root: JSONObject): EnneadResult {
        // **아는 키가 하나도 없으면 실패다**(27.52.0). 상류가 오류 본문을 200 으로 주거나 형식을 바꾸면 예전엔 「배너 · 이벤트
        // 없음」으로 읽혀, 그 게임의 일정이 화면에서 비워지고 그대로 저장됐다. 던지면 호출부가 실패(null)로 받는다.
        if (KNOWN_KEYS.none { root.has(it) }) error("ennead: 아는 키가 없는 응답")
        val now = currentTimeMillis()

        val banners = mutableListOf<GachaBanner>()
        val bannersArr = root.optJSONArray("banners") ?: JSONArray()
        for (i in 0 until bannersArr.length()) {
            val b = bannersArr.optJSONObject(i) ?: continue
            val endMillis = b.optLong("end_time") * 1000
            val startMillis = b.optLong("start_time") * 1000
            // 종료 시각 미공지(end_time=0)인 배너는 버리지 않고 '종료 미정'으로 살린다.
            // 실제 사례: 스타레일 4.4 Fate 콜라보 — 시작만 뜨고 종료가 0 이라 통째로 필터링되고 있었다.
            // 다만 상류가 끝내 안 채우면 영원히 남으므로, 시작 후 [UNKNOWN_END_MAX_DAYS] 지나면 내린다.
            if (endMillis in 1..now) continue
            if (endMillis <= 0L && (startMillis <= 0L || now - startMillis > UNKNOWN_END_MAX_DAYS * DAY_MS)) continue
            val version = b.optString("version")

            val (itemsKey, items) = firstItems(b)
            val isWeapon = itemsKey in WEAPON_KEYS
            val picks = fiveStarPicks(items).ifEmpty {
                b.optString("name").takeIf { it.isNotBlank() }?.let { listOf(PickupItem(it, "")) } ?: emptyList()
            }
            // 게임 일정 줄용 — 배너 이름과 **5성을 뺀** 픽업 대상(API 순서). 5성은 줄의 초상이
            // 이미 보여 주므로 글자로 또 늘어놓지 않는다(10/1). 5성 항목([picks])은 다른 소비처
            // (홈·천장·콜라보) 기준이라 그대로 둔다.
            val bannerName = bannerNameOf(b, itemsKey)
            val lineupItems = (0 until items.length())
                .mapNotNull { items.optJSONObject(it) }
                .filterNot { isFiveStar(it) }
                .map { spaced(it.optString("name")) to it.optString("icon") }
                .filter { it.first.isNotBlank() }
            val lineup = lineupItems.map { it.first }
            // 4성 박스용 아이콘 — 이름과 같은 순서로 나란히 싣는다(10/13).
            val lineupIcons = lineupItems.map { it.second }
            picks.forEach { pick ->
                banners += GachaBanner(
                    game = game.displayName,
                    name = pick.name,
                    type = if (isWeapon) "weapon" else "character",
                    endMillis = endMillis,
                    startMillis = startMillis,
                    version = version,
                    iconUrl = pick.icon,
                    bannerName = bannerName,
                    lineup = lineup,
                    lineupIcons = lineupIcons,
                )
            }
        }

        val events = mutableListOf<GameEvent>()
        val eventsArr = root.optJSONArray("events") ?: JSONArray()
        for (i in 0 until eventsArr.length()) {
            val e = eventsArr.optJSONObject(i) ?: continue
            val endMillis = e.optLong("end_time") * 1000
            // 종료 미정(end_time=0)은 버리지 않는다 — API 가 주는 동안 「기간 미정」 섹션에 싣는다(12/01, 시작이 0 이어도).
            if (endMillis in 1..now) continue
            // `start_time` 은 처음부터 왔는데 안 읽고 버렸다 — 그래서 타임라인이 이벤트를
            // 기간이 아니라 마감 지점으로만 그렸다. 배너와 같은 자리에 같은 형식으로 온다.
            val items = rewardItemsOf(e)
            events += GameEvent(
                game.displayName, e.optString("name"), endMillis, rewardOf(items),
                startMillis = e.optLong("start_time") * 1000,
                rewardItems = items,
                description = cleanDescription(e.optString("description")),
                imageUrl = e.optString("image_url"),
                typeName = e.optString("type_name"),
            )
        }
        events.sortBy { it.endMillis }

        val challenges = mutableListOf<GameChallenge>()
        val chArr = root.optJSONArray("challenges") ?: JSONArray()
        for (i in 0 until chArr.length()) {
            val c = chArr.optJSONObject(i) ?: continue
            val endMillis = c.optLong("end_time") * 1000
            // 이벤트와 같은 규칙 — 종료 미정(0)은 남긴다.
            if (endMillis in 1..now) continue
            val items = rewardItemsOf(c)
            val reward = rewardOf(items)
            challenges += GameChallenge(
                game = game.displayName,
                name = c.optString("name"),
                typeName = c.optString("type_name"),
                endMillis = endMillis,
                reward = reward,
                startMillis = c.optLong("start_time") * 1000,
                rewardItems = items,
            )
        }
        challenges.sortBy { it.endMillis }

        return EnneadResult(banners, events, challenges)
    }

    /**
     * 이벤트/도전 보상 항목 — API `rewards` 를 **순서대로 전부**.
     * `rewards` 엔 대표 보상(special_reward, 원신의 원석 등)이 빠져 있을 때가 있어, 목록에 없으면 맨 앞에 둔다.
     * `rewards` 가 비면 special_reward 하나만. 젠레스는 `polychrome` 정수 필드뿐이라 **폴리크롬 항목 하나**로
     * 싣는다(10/13) — 다른 게임과 같은 보상 목록에 들어간다. 아이콘은 상류가 주지 않아 [ZZZ_POLYCHROME_ICON] 을 붙인다.
     */
    internal fun rewardItemsOf(o: JSONObject): List<RewardItem> {
        val special = o.optJSONObject("special_reward")?.let(::rewardItemOf)
        val arr = o.optJSONArray("rewards")
        val list = (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optJSONObject(it)?.let(::rewardItemOf) }
        val all = if (special != null && list.none { it.name == special.name }) listOf(special) + list else list
        if (all.isNotEmpty()) return all
        val poly = o.optInt("polychrome", 0)
        return if (poly > 0) listOf(RewardItem("폴리크롬", ZZZ_POLYCHROME_ICON, poly)) else emptyList()
    }

    /** 폴리크롬 아이콘 — nanoka `zzz/{ver}/ko/item.json` id 100 의 `IconCurrency.png` 를 같은 CDN 이 webp 로 준다(11/29 실측 200). */
    internal const val ZZZ_POLYCHROME_ICON = "https://static.nanoka.cc/assets/zzz/IconCurrency.webp"

    private fun rewardItemOf(o: JSONObject): RewardItem? {
        val name = spaced(o.optString("name"))
        if (name.isBlank()) return null
        return RewardItem(name, o.optString("icon"), o.optInt("amount", 0))
    }

    /** 보상 글자 표기 — 항목을 "이름 ×수량"(수량 0 이면 이름만)으로 잇는다. 젠레스 폴리크롬도 [rewardItemsOf] 가 항목으로 준다. */
    private fun rewardOf(items: List<RewardItem>): String =
        items.joinToString(" · ") { if (it.amount > 0) "${it.name} ×${it.amount}" else it.name }

    /** NBSP 를 일반 공백으로 — 상류(특히 스타레일)가 이름에 섞어 보내 줄바꿈이 안 된다. */
    private fun spaced(s: String): String = s.replace('\u00A0', ' ')

    /**
     * 이벤트 설명 정규화 — 상세 시트에 싣는다(12/01).
     * 원신은 줄바꿈을 글자 그대로의 `\n`(백슬래시 + n 두 글자)으로, 스타레일은 띄어쓰기를 전부 NBSP 로 보낸다(실측).
     * CRLF · 글자 `\n` · `<br>`(`<br/>` · `<br />`, 대소문자 무관) · 블록 태그(`<p>` `</p>` `<div>` `</div>` `<li>`, 이어지면 한 번) → 줄바꿈,
     * 나머지 글자로 시작하는 `<…>` 태그 제거(줄을 넘지 않는다 · 「1<2 그리고 3>2」 같은 부등호는 남긴다),
     * 엔티티 `&lt; &gt; &quot; &#39; &nbsp;` 다음 `&amp;` 순으로 풀기, NBSP → 공백, 빈 줄은 몇 개가 이어져도 1개, 앞뒤 trim.
     * 공백뿐이면 빈 값.
     */
    internal fun cleanDescription(raw: String): String {
        val text = spaced(
            raw.replace("\r\n", "\n").replace("\\n", "\n").replace(BR, "\n").replace(BLOCK, "\n").replace(TAG, "")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&nbsp;", " ").replace("&amp;", "&"),   // &amp; 는 마지막 — "&amp;lt;" 가 "<" 로 두 번 풀리지 않게
        )
        val out = StringBuilder()
        var blank = false
        for (line in text.lines()) {
            if (line.isBlank()) { blank = true; continue }
            if (out.isNotEmpty()) out.append(if (blank) "\n\n" else "\n")
            out.append(line.trimEnd())
            blank = false
        }
        return out.toString().trim()
    }

    private val BR = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    /**
     * `</p><p>` 처럼 이어진 블록 태그는 줄바꿈 하나 — 문단 사이에 빈 줄이 생기지 않게.
     * 태그 사이 공백 · 줄바꿈(앞서 줄바꿈으로 바뀐 `<br>` 포함)도 한 덩어리, 이름 뒤 `-`(`<li-x>` 같은 커스텀 태그)는 블록이 아니다.
     */
    private val BLOCK = Regex("(?:\\s*</?(?:p|div|li)(?=[\\s/>])[^<>\n]*>\\s*)+", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<[A-Za-z/!][^<>\n]*>")

    private val WEAPON_KEYS = setOf("weapons", "light_cones", "w_engines")

    /**
     * 배너 이름 — API `name` 그대로("캐릭터 기원"). 스타레일은 빈 문자열, 젠레스는 필드가 없어서
     * 그때만 항목 배열 종류로 인게임 명칭을 대신 쓴다.
     */
    private fun bannerNameOf(b: JSONObject, itemsKey: String): String =
        spaced(b.optString("name")).trim().ifBlank {
            when (itemsKey) {
                "characters", "agents", "items" -> "캐릭터 픽업"
                "light_cones" -> "광추 픽업"
                "w_engines" -> "W-엔진 픽업"
                "weapons" -> "무기 픽업"
                else -> ""
            }
        }

    /** 캐릭터(characters/agents/items) 우선, 없으면 무기(weapons=원신 / light_cones=스타레일 광추 / w_engines). 키와 배열. */
    private fun firstItems(b: JSONObject): Pair<String, JSONArray> {
        for (key in listOf("characters", "agents", "items") + WEAPON_KEYS) {
            val arr = b.optJSONArray(key)
            if (arr != null && arr.length() > 0) return key to arr
        }
        return "" to JSONArray()
    }

    /** 픽업 한 건 — 이름과 아이콘. 아이콘은 없을 수 있다. */
    private data class PickupItem(val name: String, val icon: String)

    /** 5성(또는 S급) 아이템. 없으면 첫 아이템. */
    /** 5성(젠레스 S급) 항목인가 — 게임마다 필드 이름·표기가 다르다(rarity 5 · rank S 등). */
    private fun isFiveStar(c: JSONObject): Boolean {
        val r = (c.opt("rarity") ?: c.opt("rank") ?: c.opt("grade") ?: "").toString().uppercase()
        return r == "5" || r == "S" || (r.toIntOrNull() ?: 0) >= 5
    }

    private fun fiveStarPicks(items: JSONArray): List<PickupItem> {
        if (items.length() == 0) return emptyList()
        val fiveStar = mutableListOf<PickupItem>()
        val all = mutableListOf<PickupItem>()
        for (i in 0 until items.length()) {
            val c = items.optJSONObject(i) ?: continue
            val name = c.optString("name")
            if (name.isBlank()) continue
            val item = PickupItem(name, c.optString("icon"))
            all += item
            if (isFiveStar(c)) fiveStar += item
        }
        return when {
            fiveStar.isNotEmpty() -> fiveStar
            all.isNotEmpty() -> listOf(all.first())
            else -> emptyList()
        }
    }
}
