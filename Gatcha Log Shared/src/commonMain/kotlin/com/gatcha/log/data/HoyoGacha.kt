package com.gatcha.log.data

import com.gatcha.log.json.JSONArray
import com.gatcha.log.json.JSONObject
import com.gatcha.log.util.num
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// ════════════════════════════════════════════════════════════════════════════
// HoYoLAB 뽑기 기록(스타레일 도약 · 젠레스 변조) — 화면에 그릴 값과 그 계산(순수 함수).
//
// 가져온 UIGF · SRGF 기록(`gacha_records`, [GachaReport])과 섞지 않는다 — 4성 · A급이 없고 받은 범위도 다르다.
// 응답 본문을 그대로 모은 raw(→ [HoyoGachaLogic.view])를 기기에만 저장하고, 화면 값은 그때마다 다시 만든다.
// Android · iOS 는 여기서 만든 글자를 그대로 그린다(두 플랫폼이 같은 값).
// ════════════════════════════════════════════════════════════════════════════

/** 뽑기 기록 한 게임치 화면. [wallet] 은 젠레스 「보유 재화」 — 스타레일은 비어 있다. */
data class HoyoGachaView(
    val pity: List<GachaPityRow>,
    val kinds: List<GachaKindBlock>,
    val wallet: List<GachaStat>,
) {
    /** 보여 줄 배너 종류가 하나도 없다 — 「아직 뽑기 기록이 없어요」. */
    val isEmpty: Boolean get() = kinds.isEmpty()
}

/**
 * 「현재 천장」 한 줄. [current] 는 「37」 또는 모르면 「—」, [progress] 는 0~1(모르면 0).
 * [note] 가 비면 보조 줄을 그리지 않는다(스타레일 초심자 · 천장을 모를 때).
 */
data class GachaPityRow(
    val name: String,
    val current: String,
    val max: Int,
    val progress: Float,
    val note: String,
    /** 「다음 픽업 확정」 배지 — 한정 종류에서 가장 최근 5성 · S급이 픽업이 아닐 때만. */
    val guaranteed: Boolean,
)

/** 배너 종류 칩 하나를 골랐을 때 보이는 묶음 — 통계 · 안내 · 기록 · 배너 회차. */
data class GachaKindBlock(
    val name: String,
    val stats: List<GachaStat>,
    /** 통계 아래 안내 한 줄(잘림 · 젠레스 이번 버전). 비면 없음. */
    val notice: String,
    /** 「5성 기록」 · 「S급 기록」 */
    val recordTitle: String,
    val records: List<GachaPullRow>,
    val banners: List<GachaBannerRow>,
)

/** 값 + 라벨(통계 3열 · 보유 재화 칸). */
data class GachaStat(val value: String, val label: String)

/** 5성 · S급 기록 한 줄. [badge] 가 비면 배지 없음(상시 · Bangboo · 초심자). */
data class GachaPullRow(
    val name: String,
    val iconUrl: String,
    val weapon: Boolean,
    val badge: String,
    /** 「75회」 또는 「—」 */
    val count: String,
    /** 「2026.11.16」(기기 시간대), 모르면 빈 값 */
    val date: String,
)

/** 배너 회차 한 줄 — 왼쪽 [title] / [subtitle], 오른쪽 [value] / [caption]. */
data class GachaBannerRow(val title: String, val subtitle: String, val value: String, val caption: String)

/** 조회 실패 사유 — [RATE_LIMITED] 는 「요청이 많아요」, [RELINK] 는 이메일로 다시 연동해야 한다. */
enum class HoyoGachaFailure { FAILED, RATE_LIMITED, RELINK }

/** 한 게임의 화면 상태 — 받아 둔 값 · 받는 중 · 마지막 실패. */
data class HoyoGachaState(
    val view: HoyoGachaView? = null,
    val loading: Boolean = false,
    val failure: HoyoGachaFailure? = null,
    /** [view] 를 받은 시각(epoch ms, 캐시에서 읽은 값 포함) — 「현재 천장」 옆 「N분 전 기준」. 없으면 null. */
    val fetchedAt: Long? = null,
)

/** 뽑기 기록 페이지가 지금 그릴 것 — 두 플랫폼이 같은 갈래를 탄다. */
enum class HoyoGachaScreen { UNLINKED, NO_UID, RELINK, LOADING, FAILED, EMPTY, CONTENT }

object HoyoGachaLogic {

    /** 이 기능이 다루는 게임 — 원신은 같은 API 가 없다. */
    private val GAMES = listOf("hsr", "zzz")

    /** 한 풀에서 넘기는 쪽 상한. */
    internal const val MAX_PAGES = 10

    /** 기기 캐시 형식 — 바뀌면 옛 캐시를 버린다. */
    internal const val CACHE_VERSION = 1

    const val RATE_LIMIT_MESSAGE = "요청이 많아요. 잠시 후 다시 시도해주세요"
    const val RELINK_MESSAGE = "뽑기 기록을 보려면 이메일로 다시 연동해 주세요"
    const val FAILED_MESSAGE = "뽑기 기록을 불러오지 못했어요"

    private const val TRUNCATED_NOTICE = "최근 기록까지만 보여요"
    private const val ZZZ_NOTICE = "S급 기록은 이번 버전 배너만 보여요"
    private const val ZZZ_HIST_FAILED_NOTICE = "지난 버전 기록 일부를 불러오지 못했어요"
    private const val ZZZ_PARTIAL_NOTICE = "오래된 기록은 일부만 보여요"

    /** 젠레스 hist_pool_stat 한 번에 보낼 vers 상한 — 11개부터 -400005(2026-12-02 실측). */
    internal const val ZZZ_HIST_VERS_MAX = 10
    private const val DASH = "—"

    /** 배너 종류 — [type] 은 요청 gacha_type, [code] 는 젠레스 index 의 문자열 종류. */
    private class Kind(val type: Int, val name: String, val max: Int, val limited: Boolean, val code: String = "", val noRemain: Boolean = false)

    // 콜라보 21 · 22 는 11 · 12 와, 젠레스 복각 102 · 103 은 2 · 3 과 같게 둔다(명세 가정).
    private val HSR_KINDS = listOf(
        Kind(11, "캐릭터", 90, true),
        Kind(12, "광추", 80, true),
        Kind(21, "콜라보 캐릭터", 90, true),
        Kind(22, "콜라보 광추", 80, true),
        Kind(1, "상시", 90, false),
        // shortcut: 초심자 최대 50 은 게임 규칙값(명세에 없음) — 남은 횟수 줄은 그리지 않는다, 기획이 다른 값을 주면 바꾼다.
        Kind(2, "초심자", 50, false, noRemain = true),
    )
    private val ZZZ_KINDS = listOf(
        Kind(2, "한정 에이전트", 90, true, "GACHA_TYPE_CHARACTER_UP"),
        Kind(102, "에이전트 복각", 90, true, "GACHA_TYPE_CHARACTER_RETURN"),
        Kind(3, "W-엔진", 80, true, "GACHA_TYPE_WEAPON_UP"),
        Kind(103, "엔진 복각", 80, true, "GACHA_TYPE_WEAPON_RETURN"),
        Kind(1, "상시", 90, false, "GACHA_TYPE_PERMANENT"),
        Kind(5, "Bangboo", 80, false, "GACHA_TYPE_BANGBOO"),
    )

    /** 스타레일 요청 순서(gacha_type). */
    internal val HSR_TYPES: List<Int> = HSR_KINDS.map { it.type }

    /** 젠레스 보유 재화 — 순서 · 이름. 모르는 ticket_type 은 숨긴다. */
    private val ZZZ_TICKETS = listOf(
        "GACHA_TICKET_TYPE_POLYCHROME" to "폴리크롬",
        "GACHA_TICKET_TYPE_ENCRYPTED_MASTER_TAPE" to "기밀 마스터 테이프",
        "GACHA_TICKET_TYPE_MASTER_TAPE" to "마스터 테이프",
        "GACHA_TICKET_TYPE_RECHARGE_MONOCHROME" to "충전 모노크롬",
        "GACHA_TICKET_TYPE_BOOPON" to "부퐁",
    )

    // ── 페이지 갈래 ──

    /** UID 가 있는 게임(스타레일 → 젠레스 순). 미연동이면 빈 목록. */
    fun games(config: HoyolabConfig): List<String> =
        if (!config.isLinked) emptyList() else GAMES.filter { config.uidByGame[it].orEmpty().isNotBlank() }

    /** 지금 그릴 갈래 — 받아 둔 값이 있으면 실패 · 받는 중이어도 본문을 그린다. */
    fun screen(config: HoyolabConfig, state: HoyoGachaState?): HoyoGachaScreen {
        val view = state?.view
        return when {
            !config.isLinked -> HoyoGachaScreen.UNLINKED
            games(config).isEmpty() -> HoyoGachaScreen.NO_UID
            view != null -> if (view.isEmpty) HoyoGachaScreen.EMPTY else HoyoGachaScreen.CONTENT
            config.webCookie.isBlank() -> HoyoGachaScreen.RELINK
            state?.loading == true -> HoyoGachaScreen.LOADING
            state?.failure == HoyoGachaFailure.RELINK -> HoyoGachaScreen.RELINK
            state?.failure != null -> HoyoGachaScreen.FAILED
            // 아직 조회가 시작되지 않은 첫 프레임 — 곧 받기 시작한다.
            else -> HoyoGachaScreen.LOADING
        }
    }

    // ── 기기 캐시(로컬 전용) ──

    /** 캐시 한 게임치 `{v, uid, fetchedAt, raw}` — 응답 본문만 담고 토큰 · 쿠키는 싣지 않는다. */
    internal fun cacheEntry(uid: String, fetchedAt: Long, raw: JSONObject): JSONObject =
        JSONObject().put("v", CACHE_VERSION).put("uid", uid).put("fetchedAt", fetchedAt).put("raw", raw)

    /** 캐시에서 (받은 시각, raw) — 형식이 다르거나 다른 UID 것이면 null(버린다). */
    internal fun cacheRaw(entry: JSONObject?, uid: String): Pair<Long, JSONObject>? {
        if (entry == null || entry.optInt("v", -1) != CACHE_VERSION || entry.optString("uid") != uid) return null
        val raw = entry.optJSONObject("raw") ?: return null
        return entry.optLong("fetchedAt") to raw
    }

    // ── 쪽 넘김(스타레일 five_star_list) ──

    /** 다음 쪽에 보낼 max_id(멈추면 null) · 상한이나 가드로 멈췄는가(「최근 기록까지만 보여요」). */
    internal data class PageStep(val nextMaxId: String?, val truncated: Boolean)

    /**
     * [data] 는 방금 받은 쪽, [sentMaxId] 는 그 쪽을 받을 때 보낸 max_id(첫 쪽은 null), [page] 는 1부터.
     * has_more 가 false 면 끝. next_max_id 가 비거나 "0" 이거나 보낸 값과 같으면 같은 쪽을 맴도는 것이라 멈춘다(오류 아님).
     */
    internal fun pageStep(data: JSONObject, sentMaxId: String?, page: Int): PageStep {
        if (!data.optBoolean("has_more")) return PageStep(null, false)
        val next = data.optString("next_max_id")
        if (next.isBlank() || next == "0" || next == sentMaxId || page >= MAX_PAGES) return PageStep(null, true)
        return PageStep(next, false)
    }

    // ── 화면 값 ──

    /** raw → 화면 값(날짜는 기기 시간대). 필수 필드가 없으면 예외 — 부른 쪽이 「없음」으로 다룬다. */
    internal fun view(game: String, raw: JSONObject, tz: TimeZone = DateUtil.timeZone): HoyoGachaView =
        if (game == "zzz") zzzView(raw, tz) else hsrView(raw, tz)

    /** 5성 · S급 하나 — 화면 배지 · 승률 · 평균 계산에 쓰는 최소 값. [time] 은 epoch 초(모르면 null). */
    internal class Pull(val name: String, val icon: String, val weapon: Boolean, val up: Boolean, val count: Int?, val time: Long?)

    /**
     * 기록 배지 — 오래된 순으로 보며, 바로 앞(더 오래된) 5성이 픽뚫이었으면 이번 픽업은 「확정으로 얻음」.
     * [newestFirst] 와 같은 순서로 돌려준다.
     */
    internal fun badges(newestFirst: List<Pull>): List<String> {
        var prevLost = false
        return newestFirst.asReversed().map { p ->
            val b = when {
                !p.up -> "픽뚫"
                prevLost -> "확정으로 얻음"
                else -> "픽업"
            }
            prevLost = !p.up
            b
        }.asReversed()
    }

    /**
     * 픽업 승률(%) — 받은 범위의 첫 5성은 앞을 몰라 빼고, 바로 앞이 픽뚫이면 확정이라 뺀다.
     * 판정이 하나도 없으면 null(「—」).
     */
    internal fun winRate(newestFirst: List<Pull>): Int? {
        var judged = 0
        var wins = 0
        var prevLost: Boolean? = null
        for (p in newestFirst.asReversed()) {
            if (prevLost == false) {
                judged++
                if (p.up) wins++
            }
            prevLost = !p.up
        }
        return if (judged == 0) null else (wins * 100.0 / judged).roundToInt()
    }

    /** 5성 gacha_count 평균(반올림). 셀 것이 없으면 null. */
    internal fun average(pulls: List<Pull>): Int? =
        pulls.mapNotNull { it.count }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()

    /** 「현재 천장」 보조 줄. 천장을 모르거나 초심자면 빈 값. */
    internal fun pityNote(current: Int?, max: Int, limited: Boolean, noRemain: Boolean, grade: String, currency: String): String {
        if (current == null || noRemain) return ""
        val left = (max - current).coerceAtLeast(0)
        return if (limited) "다음 픽업까지 최대 ${num(left)}회 · $currency ${num(left.toLong() * PER_PULL)}"
        else "다음 ${grade}까지 최대 ${num(left)}회"
    }

    /** 1뽑 재화 — 스타레일 · 젠레스 모두 160([GachaRateData]). */
    private val PER_PULL: Int = GachaRateData.games.firstOrNull { it.key == "hsr" }?.character?.perPull ?: 160

    private fun pityRow(k: Kind, current: Int?, guaranteed: Boolean, grade: String, currency: String) = GachaPityRow(
        name = k.name,
        current = current?.let { num(it) } ?: DASH,
        max = k.max,
        progress = ((current ?: 0).toFloat() / k.max).coerceIn(0f, 1f),
        note = pityNote(current, k.max, k.limited, k.noRemain, grade, currency),
        guaranteed = k.limited && guaranteed,
    )

    private fun pullRows(pulls: List<Pull>, limited: Boolean, tz: TimeZone): List<GachaPullRow> {
        val badges = if (limited) badges(pulls) else List(pulls.size) { "" }
        return pulls.mapIndexed { i, p ->
            GachaPullRow(
                name = p.name,
                iconUrl = p.icon,
                weapon = p.weapon,
                badge = badges[i],
                count = p.count?.let { "${num(it)}회" } ?: DASH,
                date = p.time?.let { ymd(it, tz) }.orEmpty(),
            )
        }
    }

    // ── 스타레일 ──

    /**
     * raw = `{pools:[{type, cards, list, truncated}]}` — cards 는 pool_stat, list 는 five_star_list 쪽들을 이은 것
     * (첫 쪽 맨 앞의 `item:null · got_item:false` 가 현재 천장).
     */
    private fun hsrView(raw: JSONObject, tz: TimeZone): HoyoGachaView {
        val pools = raw.optJSONArray("pools") ?: error("pools 없음")
        val byType = objects(pools).associateBy { it.optInt("type") }
        val pity = mutableListOf<GachaPityRow>()
        val kinds = mutableListOf<GachaKindBlock>()
        for (k in HSR_KINDS) {
            val pool = byType[k.type] ?: continue
            val cards = objects(pool.optJSONArray("cards") ?: error("cards 없음"))
            val list = objects(pool.optJSONArray("list") ?: error("list 없음"))
            val current = list.firstOrNull { it.optJSONObject("item") == null && !it.optBoolean("got_item") }
                ?.let { intOf(it, "gacha_count") }
            val pulls = list.filter { it.optBoolean("got_item") && it.optJSONObject("item") != null }
                .map { o ->
                    val item = o.getJSONObject("item")
                    val id = o.optString("id")
                    Pull(
                        name = item.optString("name"),
                        icon = item.optString("icon"),
                        weapon = item.optString("item_type") == "ItemType_Equipment",
                        up = o.optBoolean("is_up"),
                        count = intOf(o, "gacha_count"),
                        time = hsrIdSeconds(id),
                    ) to (id.toLongOrNull() ?: 0L)
                }
                .sortedByDescending { it.second }
                .map { it.first }
            // 데이터 없는 종류는 숨긴다 — 배너 회차도 기록도 없고 천장도 0(또는 모름)이면.
            if (cards.isEmpty() && pulls.isEmpty() && (current ?: 0) == 0) continue
            val truncated = pool.optBoolean("truncated")
            pity += pityRow(k, current, guaranteed = pulls.firstOrNull()?.up == false, grade = "5성", currency = "성옥")
            val stats = buildList {
                add(GachaStat(num(pulls.size) + if (truncated) "+" else "", "5성"))
                add(GachaStat(average(pulls)?.let { "${num(it)}회" } ?: DASH, "평균"))
                if (k.limited) add(GachaStat(winRate(pulls)?.let { "$it%" } ?: DASH, "픽업 승률"))
            }
            kinds += GachaKindBlock(
                name = k.name,
                stats = stats,
                notice = if (truncated) TRUNCATED_NOTICE else "",
                recordTitle = "5성 기록",
                records = pullRows(pulls, k.limited, tz),
                banners = cards.map { c ->
                    val up = c.optJSONObject("up_item")
                    GachaBannerRow(
                        title = c.optString("pool_name"),
                        subtitle = listOf(shortVersion(c.optString("version")), up?.optString("name").orEmpty())
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        value = longOf(c, "total_count")?.let { "${num(it)}회" } ?: DASH,
                        // shortcut: 픽업 아이템이 없는 회차(상시)는 「픽업 N」을 두지 않는다 — 시안이 정하지 않았다, 정해지면 맞춘다.
                        caption = if (up != null) "픽업 ${longOf(c, "up_count")?.let { num(it) } ?: DASH}" else "",
                    )
                },
            )
        }
        return HoyoGachaView(pity, kinds, emptyList())
    }

    /** 스타레일 기록 id 앞 10자리 = 얻은 시각(epoch 초). */
    internal fun hsrIdSeconds(id: String): Long? = id.takeIf { it.length >= 10 }?.take(10)?.toLongOrNull()?.takeIf { it > 0 }

    // ── 젠레스 ──

    /**
     * cur_pool_stat 을 받을 종류(요청 순서) — index type_stats 의 total_count 가 0 인 종류는 화면이 숨기므로([zzzView]) 뺀다.
     * total_count 를 못 읽거나 종류가 index 에 없으면 지금처럼 받는다.
     */
    internal fun zzzFetchTypes(index: JSONObject): List<Int> {
        val stats = objects(index.optJSONArray("type_stats")).associateBy { it.optString("gacha_type") }
        return ZZZ_KINDS.filter { k -> stats[k.code]?.let { longOf(it, "total_count") } != 0L }.map { it.type }
    }

    /**
     * hist_pool_stat 에 보낼 지난 버전 — index type_stats 중 [type] 종류의 has_data_vers 를 최신순으로.
     * index cur_ver 와 그 이후는 hist 가 돌려주지 않아 뺀다(cur_ver 가 없으면 빼지 않는다).
     * 키가 없거나 배열이 아니면 null(요청하지 않는다), 빈 배열이면 빈 목록. 묶음(10개씩)은 부른 쪽이 나눈다.
     */
    internal fun zzzHistVers(index: JSONObject, type: Int): List<String>? {
        val code = ZZZ_KINDS.firstOrNull { it.type == type }?.code ?: return null
        val stat = objects(index.optJSONArray("type_stats")).firstOrNull { it.optString("gacha_type") == code } ?: return null
        val vers = stat.optJSONArray("has_data_vers") ?: return null
        val curVer = index.optString("cur_ver").trim()
        return (0 until vers.length()).map { vers.optString(it).trim() }
            .filter { it.isNotEmpty() && (curVer.isEmpty() || versionOrder.compare(it, curVer) < 0) }
            .sortedWith(versionOrder.reversed())
    }

    /**
     * histVers 에 기록하지 않을 버전 — 이번 cur 배너 version 에 나오는 버전("3.4~3.5" 는 ~ 로 나눈 각각, 아직 바뀔 수 있다).
     * index 에 cur_ver 가 없으면 null — 이번 조회는 histVers 를 하나도 기록하지 않는다.
     */
    internal fun zzzOpenVers(index: JSONObject, cur: List<JSONArray>): Set<String>? {
        if (index.optString("cur_ver").isBlank()) return null
        return cur.flatMap { objects(it) }.flatMap { it.optString("version").split('~') }.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    /** "3.10" > "3.9" — 점으로 나눈 숫자끼리 비교한다(못 읽는 칸은 0). */
    private val versionOrder = Comparator<String> { a, b ->
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        (0 until maxOf(x.size, y.size)).map { x.getOrElse(it) { 0 }.compareTo(y.getOrElse(it) { 0 }) }.firstOrNull { it != 0 } ?: 0
    }

    /**
     * raw = `{index, pools:[{type, list, hist?, histVers?, histFailed?}]}` — index 는 index 응답 data, list 는 cur_pool_stat 의 list,
     * hist 는 hist_pool_stat 배너들(옛 캐시 · has_data_vers 없는 종류는 키 없음), histVers 는 hist 를 받아 둔 버전(다음 조회에서
     * 다시 요청하지 않는다), histFailed 는 묶음 일부를 못 받았을 때. 기록 0 종류는 pool 이 없을 수 있다(어차피 숨긴다).
     */
    private fun zzzView(raw: JSONObject, tz: TimeZone): HoyoGachaView {
        val index = raw.optJSONObject("index") ?: error("index 없음")
        val typeStats = objects(index.optJSONArray("type_stats") ?: error("type_stats 없음")).associateBy { it.optString("gacha_type") }
        val poolByType = objects(raw.optJSONArray("pools") ?: error("pools 없음")).associateBy { it.optInt("type") }
        val pools = poolByType.mapValues { objects(it.value.optJSONArray("list") ?: error("list 없음")) }
        val pity = mutableListOf<GachaPityRow>()
        val kinds = mutableListOf<GachaKindBlock>()
        for (k in ZZZ_KINDS) {
            val stat = typeStats[k.code] ?: continue
            if (longOf(stat, "total_count") == 0L) continue
            // 이번 버전 배너만 — 다음 버전 예정(NOT_START, 이름 빈 값)은 숨긴다.
            val entries = pools[k.type].orEmpty().filter { it.optString("gacha_state") != "GACHA_STATE_NOT_START" && bannerTitle(it).isNotBlank() }
            val pool = poolByType[k.type]
            val hist = pool?.optJSONArray("hist")
            // 지난 버전 배너는 거르지 않고 모두 — 같은 기록이 겹쳐 오면 이번 버전 쪽을 남긴다.
            val pulls = (entries + objects(hist)).flatMap { e -> objects(e.optJSONArray("cur_records")) }
                .distinctBy { listOf("item_id", "record_time", "sort", "count").joinToString("|") { key -> it.optString(key) } }
                .sortedWith(compareByDescending<JSONObject> { longOf(it, "record_time") ?: 0L }.thenByDescending { longOf(it, "sort") ?: 0L })
                .map { o ->
                    Pull(
                        name = o.optString("name"),
                        icon = o.optString("icon"),
                        weapon = o.optString("item_type") == "ItemType_Weapon",
                        up = o.optBoolean("is_up"),
                        count = intOf(o, "count"),
                        time = longOf(o, "record_time")?.takeIf { it > 0 },
                    )
                }
            pity += pityRow(k, intOf(stat, "next_s_cur_times"), guaranteed = pulls.firstOrNull()?.up == false, grade = "S급", currency = "폴리크롬")
            val up = longOf(stat, "up_count")
            val avg = stat.optString("avr_up_count").trim().takeIf { it.toDoubleOrNull() != null }
            kinds += GachaKindBlock(
                name = k.name,
                stats = listOf(
                    GachaStat(longOf(stat, "s_count")?.let { num(it) } ?: DASH, "S급"),
                    GachaStat(up?.let { num(it) } ?: DASH, "픽업"),
                    GachaStat(if (up != null && up > 0 && avg != null) "${avg}회" else DASH, "픽업 1장당 평균"),
                ),
                notice = when {
                    hist == null -> ZZZ_NOTICE
                    pool.optBoolean("histFailed") -> ZZZ_HIST_FAILED_NOTICE
                    longOf(stat, "s_count")?.let { pulls.size < it } == true -> ZZZ_PARTIAL_NOTICE
                    else -> ""
                },
                recordTitle = "S급 기록",
                records = pullRows(pulls, k.limited, tz),
                banners = entries.map { e ->
                    val period = listOfNotNull(longOf(e, "start_ts"), longOf(e, "end_ts")).map { md(it, tz) }
                    GachaBannerRow(
                        title = bannerTitle(e),
                        subtitle = listOf(e.optString("version"), if (period.size == 2) "${period[0]} ~ ${period[1]}" else "")
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        value = if (e.optString("gacha_state") == "GACHA_STATE_IN_PROGRESS") "진행 중" else "종료",
                        caption = "S급 ${objects(e.optJSONArray("cur_records")).size}",
                    )
                },
            )
        }
        return HoyoGachaView(pity, kinds, zzzWallet(index.optJSONArray("cur_tickets")))
    }

    /** 젠레스 배너 이름 — 픽업 아이템 이름을 「 · 」로 잇는다. */
    private fun bannerTitle(e: JSONObject): String =
        objects(e.optJSONArray("cur_item_list")).map { it.optString("name") }.filter { it.isNotBlank() }.joinToString(" · ")

    /**
     * 젠레스 「보유 재화」 — 「한정 채널 N회분」 = 기밀 마스터 테이프 + ⌊(폴리크롬 + 충전 모노크롬) ÷ 160⌋, 이어서 아는 재화만.
     * 셋 중 하나라도 숫자를 못 읽으면 한정 채널은 「—」.
     */
    internal fun zzzWallet(tickets: JSONArray?): List<GachaStat> {
        if (tickets == null) return emptyList()
        val counts = objects(tickets).associate { it.optString("ticket_type") to longOf(it, "ticket_cnt") }
        val known = ZZZ_TICKETS.filter { it.first in counts }
        if (known.isEmpty()) return emptyList()
        fun n(type: String): Long? = if (type in counts) counts[type] else 0L
        val tape = n("GACHA_TICKET_TYPE_ENCRYPTED_MASTER_TAPE")
        val poly = n("GACHA_TICKET_TYPE_POLYCHROME")
        val mono = n("GACHA_TICKET_TYPE_RECHARGE_MONOCHROME")
        val channel = if (tape == null || poly == null || mono == null) DASH else "${num(tape + (poly + mono) / PER_PULL)}회분"
        return listOf(GachaStat(channel, "한정 채널")) +
            known.map { (type, label) -> GachaStat(counts[type]?.let { num(it) } ?: DASH, label) }
    }

    // ── 도우미 ──

    private fun objects(arr: JSONArray?): List<JSONObject> =
        (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optJSONObject(it) }

    /** 숫자 · 문자열 숫자 둘 다 읽는다(젠레스는 문자열로 온다). 못 읽으면 null — 0 이 아니다. */
    internal fun longOf(o: JSONObject, key: String): Long? = o.optString(key).trim().toLongOrNull()

    private fun intOf(o: JSONObject, key: String): Int? = longOf(o, key)?.toInt()

    // ── 받은 시각 ──

    /** 「현재 천장」 trailing — 기기 시간대. Swift 는 기본 인자를 못 받아 둘로 나눴다. */
    fun fetchedLabel(fetchedAt: Long?, now: Long): String = fetchedLabel(fetchedAt, now, DateUtil.timeZone)

    /**
     * 「방금 전 기준」(1분 미만 · 기기 시계가 어긋나 음수) · 「N분 전 기준」 · 「N시간 전 기준」(내림) · 24시간부터 「12/1 기준」.
     * 모르면(null · 0 이하) 빈 값 — 그리지 않는다.
     */
    internal fun fetchedLabel(fetchedAt: Long?, now: Long, tz: TimeZone): String {
        if (fetchedAt == null || fetchedAt <= 0) return ""
        val min = (now - fetchedAt) / 60_000
        return when {
            min < 1 -> "방금 전 기준"
            min < 60 -> "${min}분 전 기준"
            min < 24 * 60 -> "${min / 60}시간 전 기준"
            else -> local(fetchedAt / 1000, tz).let { "${it.month.number}/${it.day} 기준" }
        }
    }

    /** "4.7.0" → "4.7" */
    private fun shortVersion(v: String): String = v.split('.').take(2).joinToString(".")

    @OptIn(ExperimentalTime::class)
    private fun local(epochSec: Long, tz: TimeZone): LocalDateTime = Instant.fromEpochSeconds(epochSec).toLocalDateTime(tz)

    private fun pad2(n: Int): String = if (n < 10) "0$n" else "$n"

    /** "2026.11.16" */
    private fun ymd(epochSec: Long, tz: TimeZone): String =
        local(epochSec, tz).let { "${it.year}.${pad2(it.month.number)}.${pad2(it.day)}" }

    /** "11.11" */
    private fun md(epochSec: Long, tz: TimeZone): String =
        local(epochSec, tz).let { "${pad2(it.month.number)}.${pad2(it.day)}" }
}
