package com.gatcha.log.data.api

import com.gatcha.log.data.AccountStats
import com.gatcha.log.data.ErrorBus
import com.gatcha.log.data.CombatAvatar
import com.gatcha.log.data.CombatClear
import com.gatcha.log.data.CombatMode
import com.gatcha.log.data.CombatRoom
import com.gatcha.log.data.DateUtil
import com.gatcha.log.data.Game
import com.gatcha.log.data.HoyoGachaFailure
import com.gatcha.log.data.HoyoGachaLogic
import com.gatcha.log.data.HoyolabConfig
import com.gatcha.log.data.LedgerEntry
import com.gatcha.log.data.LiveNote
import com.gatcha.log.data.MonthlyLedger
import com.gatcha.log.data.NoteStat
import com.gatcha.log.json.JSONArray
import com.gatcha.log.json.JSONObject
import com.gatcha.log.util.currentTimeMillis
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.gatcha.log.util.md5Hex
import kotlinx.datetime.toInstant
import kotlin.random.Random

/**
 * 실시간 노트 조회 결과.
 *
 * @param transient 실패가 **일시적**인가(네트워크·파싱). 쿠키 만료 같은 지속 실패와 갈라야 한다 —
 *   지속 실패에 재시도를 걸면 탭을 오갈 때마다 HoYoLAB 을 두드리고, 일시 실패에 안 걸면
 *   한 번 놓친 행동력이 신선도 캐시가 끝날 때까지 낡은 값으로 남는다.
 */
data class NoteResult(val note: LiveNote?, val error: String?, val transient: Boolean = false)
/**
 * 자동 출석 결과. [reason] 으로 실패 사유를 구분해 알림 본문을 사유별로 분기한다.
 * - [Reason.AUTH] 쿠키 인증 만료 — HoYoLAB 재연동 필요
 * - [Reason.NETWORK] 네트워크 오류 — 잠시 후 자동 재시도
 * - [Reason.OTHER] 기타 retcode 실패 — 메시지·코드 그대로 노출
 */
data class CheckInResult(
    val success: Boolean,
    val already: Boolean,
    val message: String,
    val retcode: Int = 0,
    val reason: CheckInResult.Reason = Reason.NONE,
) {
    /** CAPTCHA = HoYoLAB 이 보안 인증(지오테스트)을 요구해 서명이 안 됐다 — 사용자가 HoYoLAB 에서 직접 출석해야 한다. */
    enum class Reason { NONE, AUTH, NETWORK, CAPTCHA, OTHER }
}
/** [alreadyRedeemed] = 이미 계정에 귀속(수령)된 코드(retcode -2017/-2018). '받음' 처리 분기에 사용 — 메시지 문자열 매칭 금지. */
/**
 * @param alreadyRedeemed 이 계정에 이미 귀속된 코드 — 실패지만 '받음'으로 표시한다.
 * @param unusable **다시 시도해도 소용없는 코드**(만료·무효·수량 마감). 목록에서 아예 뺀다.
 *   재시도 가치가 있는 실패(쿠키 만료·레이트리밋·네트워크)와 구분하는 게 핵심 — 그쪽을 빼버리면
 *   멀쩡한 코드가 영영 사라진다.
 */
data class CodeResult(
    val success: Boolean,
    val message: String,
    val alreadyRedeemed: Boolean = false,
    val unusable: Boolean = false,
    /** 서버 retcode. 일괄 교환이 **계정 단위 사유**(같은 코드가 연달아 나옴)를 알아채는 데 쓴다. */
    val retcode: Int = 0,
)

/**
 * HoYoLAB(OS) 실시간 노트 + 출석체크.
 * ltuid/ltoken 쿠키 + Latte Helper(OSX6) salt 기반 DS 토큰을 사용한다.
 * (웹앱 GLG_Hoyolab.gs 의 getLiveNote / doHoyolabCheckIn 을 그대로 이식)
 */
object HoyolabApi {

    private const val DS_SALT = "okr4obncj8bw5a65hbnn5oo6ixjc3l9w"

    /** 혼돈의 기억 스타라이즈 모드 층 이름에 들어가는 말 — 이 층은 만점 1별이다. */
    internal const val STARRISE = "스타라이즈"

    /** 혼돈의 기억 시즌 만점 — 일반 층 9별 + 스타라이즈 1별(스타라이즈 도입 이후). */
    private const val MOC_MAX_STARS = 10

    // 공통 헤더 값 — 호출별로 흩어져 있던 매직 문자열을 단일 출처로 모은다.
    private const val APP_VERSION = "2.55.0"
    private const val LANG = "ko-kr"

    /**
     * 쿠키의 언어 설정을 한국어로 못박는다.
     *
     * HoYoLAB 웹 API 는 응답 언어를 **쿠키의 mi18nLang** 으로 정하고, 그게 `lang=ko-kr` 쿼리와
     * `x-rpc-language` 헤더를 이긴다. 로그인 WebView 가 캡처한 브라우저 원본 쿠키(webCookie)에는
     * 사이트 언어가 그대로 실려 오는데(대개 en-us), 그 쿠키로 원장을 부르면 재화·수입 항목이 영어로 온다.
     * 쿠키를 보내는 단일 지점에서 갈아끼워 모든 호출이 한국어로 오게 한다.
     */
    private fun koreanCookie(cookie: String): String {
        val lang = Regex("mi18nLang=[^;]*")
        if (lang.containsMatchIn(cookie)) return lang.replace(cookie, "mi18nLang=$LANG")
        val base = cookie.trimEnd().trimEnd(';')
        return if (base.isBlank()) "mi18nLang=$LANG" else "$base; mi18nLang=$LANG"
    }
    /** game_record 계열(dailyNote/note/combat/uid/zzz-ledger)이 쓰는 모바일 BBS UA. */
    private const val UA_BBS = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) miHoYoBBS/2.55.0"
    /** 출석·교환·원신일지 등 웹 act 계열이 쓰는 데스크톱 Chrome UA. */
    private const val UA_WEB = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    private const val ACT_ORIGIN = "https://act.hoyolab.com"
    private const val ACT_REFERER = "https://act.hoyolab.com/"

    /** 응답 에러 매직 문자열 단일 출처. */
    private object Err {
        const val NETWORK = "네트워크 오류"
        const val PARSE = "응답 파싱 실패"
        const val UNSUPPORTED = "지원하지 않는 게임"
        /** retcode -100(범용 거절) — 출석 · 노트 · 로스터가 같은 문구를 쓴다. */
        const val NO_GAME = "이 HoYoLAB 계정에서 찾을 수 없는 게임이에요"
    }

    /**
     * 쿠키 인증 만료를 뜻하는 retcode.
     *
     * ⚠️ **`-100` 은 여기 넣지 않는다**(2026-09-08 실기기 실증). "로그인 필요"라는 뜻이지만
     * HoYoLAB 이 **범용 거절 코드**로 쓴다 — 연동이 멀쩡해도 그 계정에 **없는 게임**을 조회하거나
     * 권한이 없는 엔드포인트를 찌르면 그대로 `-100 请先登录`(중국어)이 온다. 실제로 연동된
     * 계정에서 이게 반복 발생해 "연동 만료" 모달이 계속 떴다.
     *
     * 남긴 셋은 만료에만 쓰이는 코드다 — `-1071` 이 HoYoLAB 표준 쿠키 만료다.
     *
     * `-100` 도 판정 자체에는 쓴다([CheckInResult.Reason.AUTH]) — 출석이 실패한 건 사실이라
     * 화면에 사유는 남겨야 한다. 다만 **전역 모달로 올리지는 않는다.**
     */
    private val AUTH_RETCODES = setOf(-1071, 10001, 10002)

    /** 출석 실패 사유 판정용 — 모달로 올리지 않는 `-100` 까지 포함한다. */
    private val LOGIN_REQUIRED_RETCODES = AUTH_RETCODES + (-100)

    private val NOTE_ENDPOINTS = mapOf(
        "genshin" to "https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/dailyNote",
        "hsr" to "https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/note",
        "zzz" to "https://sg-act-nap-api.hoyolab.com/event/game_record_zzz/api/zzz/note",
    )

    private val SIGN_APIS = mapOf(
        "genshin" to "https://sg-hk4e-api.hoyolab.com/event/sol/sign?act_id=e202102251931481&lang=ko-kr",
        "hsr" to "https://sg-public-api.hoyolab.com/event/luna/os/sign?act_id=e202303301540311&lang=ko-kr",
        "zzz" to "https://sg-act-nap-api.hoyolab.com/event/luna/os/sign?act_id=e202406031448091&lang=ko-kr",
    )

    private val SIGN_GAME = mapOf("genshin" to "hk4e", "hsr" to "hkrpg", "zzz" to "zzz")

    // ----------------------------------------------------------------- HTTP 헤더/응답 공통

    /**
     * HoYoLAB 헤더 빌더 — 호출마다 반복되던 헤더 맵 조립을 일원화한다(값은 호출별로 그대로 주입).
     * Cookie 형식·client_type·UA 가 엔드포인트마다 다르므로 체인으로 필요한 것만 붙인다.
     */
    private class HoyoHeaders {
        private val h = linkedMapOf<String, String>()
        fun withCookie(cookie: String) = apply { h["Cookie"] = koreanCookie(cookie) }
        fun withDS(query: String, body: String = "") = apply { h["DS"] = makeDS(query, body) }
        /** game_record 계열 공통 3종: app_version + client_type + language. */
        fun withRpc(clientType: Int) = apply {
            h["x-rpc-app_version"] = APP_VERSION
            h["x-rpc-client_type"] = clientType.toString()
            h["x-rpc-language"] = LANG
        }
        fun withUserAgent(ua: String) = apply { h["User-Agent"] = ua }
        /** 웹 act 계열의 Origin + Referer. */
        fun withActOrigin() = apply {
            h["Origin"] = ACT_ORIGIN
            h["Referer"] = ACT_REFERER
        }
        fun put(key: String, value: String) = apply { h[key] = value }
        fun build(): Map<String, String> = h
    }

    /**
     * game_record 계열(실시간 노트 · 캐릭터 · 전투 · 젠레스 원장) 요청의 공통 헤더 — 쿠키 · DS · 앱 rpc(2) · BBS UA.
     * 여덟 군데가 같은 네 줄을 따로 적고 있었다(27.52.0). 게임별로 더 붙는 헤더는 돌려받은 것에 [HoyoHeaders.put] 으로 잇는다.
     */
    private fun recordHeaders(cookie: String, query: String, body: String = "") = HoyoHeaders()
        .withCookie(cookie)
        .withDS(query, body)
        .withRpc(2)
        .withUserAgent(UA_BBS)

    /** game_record 조회 한 건 — 성공(retcode 0)이면 data, 아니면(네트워크 · 깨진 응답 포함) null. */
    private suspend fun recordData(cookie: String, base: String, query: String): JSONObject? {
        val res = Net.get("$base?$query", recordHeaders(cookie, query).build())
        return runCatching {
            JSONObject(res.body).takeIf { it.optInt("retcode", -1) == 0 }?.optJSONObject("data")
        }.getOrNull()
    }

    /** ltuid_v2/ltoken_v2 만(실시간 노트). */
    private fun cookieV2(ltuid: String, ltoken: String) = "ltuid_v2=$ltuid; ltoken_v2=$ltoken;"

    /** v1 + v2 (출석·일지 등 대부분). */
    private fun cookieFull(ltuid: String, ltoken: String) =
        "ltuid=$ltuid; ltoken=$ltoken; ltuid_v2=$ltuid; ltoken_v2=$ltoken;"

    /**
     * HoYoLAB JSON 응답 처리 템플릿 — 네트워크 가드 + 파싱 가드 + retcode/message 추출을 일원화.
     * 각 호출부는 [onJson] 의 `when(retcode)` 만 작성한다.
     */
    private inline fun <T> NetResult.parse(
        /**
         * 이 응답의 인증 실패를 **사용자에게 알릴 것인가**.
         *
         * ⚠️ 기본값이 true 라고 아무 데나 두면 안 된다. HoYoLAB 은 기능마다 **쿠키 체계가 다르다** —
         * 선물코드 교환은 `cookie_token`·`account_id` 를 따로 쓰고, 그쪽만 만료돼도
         * `ltoken`(일반 연동)은 멀쩡하다. 그때 "연동 만료" 를 띄우면 **멀쩡한 연동을 만료라고
         * 거짓말하는 셈**이고, 코드를 여러 개 시도하니 모달이 계속 뜬다(2026-09-08 실기기 제보).
         *
         * true 는 **연동이 실제로 끊겼을 때만 실패하는 경로**에만 준다 — 실시간 노트·출석.
         */
        reportAuth: Boolean = true,
        onNetwork: () -> T,
        onParse: () -> T,
        onJson: (retcode: Int, message: String, json: JSONObject) -> T,
    ): T {
        if (code == -1) return onNetwork()   // 네트워크 실패는 Net 이 이미 ErrorBus 로 보고했다
        return runCatching {
            val json = JSONObject(body)
            val retcode = json.optInt("retcode", -1)
            val message = json.optString("message")
            // 인증 만료만 올린다. retcode != 0 을 전부 올리면 "이미 출석했어요"(-5003)나
            // 이미 받은 코드(-2017/-2018) 같은 **정상 흐름**까지 오류로 뜬다.
            // 인증 만료는 성격이 다르다 — 재연동하기 전까지 출석·노트가 계속 실패한다.
            // 진단용 — 로그인 관련 코드는 올리든 말든 전부 남긴다("GatchaHoyo" 로 검색).
            if (retcode in LOGIN_REQUIRED_RETCODES) {
                val willReport = reportAuth && retcode in AUTH_RETCODES
                println("GatchaHoyo: 인증 retcode=$retcode 보고=$willReport msg=$message")
                if (willReport) ErrorBus.report(ErrorBus.Kind.AUTH, "HoYoLAB", message)
            }
            onJson(retcode, message, json)
        }.getOrElse {
            ErrorBus.report(ErrorBus.Kind.PARSE, "HoYoLAB")
            onParse()
        }
    }

    // ----------------------------------------------------------------- 실시간 노트
    suspend fun getLiveNote(ltuid: String, ltoken: String, gameKey: String, uid: String): NoteResult {
        val endpoint = NOTE_ENDPOINTS[gameKey] ?: return NoteResult(null, Err.UNSUPPORTED)
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return NoteResult(null, "쿠키/UID 미설정")

        val server = inferServer(gameKey, uid)
        val query = "role_id=$uid&server=$server"
        val headers = recordHeaders(cookieV2(ltuid, ltoken), query)
            .apply {
                if (gameKey == "zzz") {
                    put("x-rpc-challenge_game", "8")
                    put("x-rpc-challenge_path", "event/game_record_zzz/api/zzz/note")
                }
            }
            .build()

        return Net.get("$endpoint?$query", headers).parse(
            onNetwork = { NoteResult(null, Err.NETWORK, transient = true) },
            onParse = { NoteResult(null, Err.PARSE, transient = true) },
        ) { retcode, message, json ->
            if (retcode != 0) NoteResult(null, hoyoMsg(0, retcode) ?: message.ifBlank { "오류 ($retcode)" })
            else NoteResult(parseNote(gameKey, json.getJSONObject("data")), null)
        }
    }

    /**
     * 게임별 노트 파서 전략 맵 — 새 게임 추가 시 여기 엔트리(+extras 함수) 한 곳만 손대면 된다.
     * 람다 본문은 호출 시점에만 실행되므로 아래 extras/formatRecovery 메서드를 자유롭게 참조한다.
     */
    private val NOTE_PARSERS: Map<String, (game: String, data: JSONObject) -> LiveNote> = mapOf(
        "genshin" to { game, data ->
            LiveNote(
                game = game,
                currentResin = data.optInt("current_resin"),
                maxResin = data.optInt("max_resin"),
                resinFullAtMillis = fullAt(data.optString("resin_recovery_time").toLongOrNull() ?: 0),
                dailyTaskCount = data.optInt("finished_task_num"),
                maxDailyTaskCount = data.optInt("total_task_num"),
                // 주간 보스는 '남은 할인 횟수'로 오므로 사용분으로 뒤집어 담는다(다 쓰면 done == total).
                weeklyDone = data.optInt("resin_discount_num_limit") - data.optInt("remain_resin_discount_num"),
                weeklyTotal = data.optInt("resin_discount_num_limit"),
                extras = genshinExtras(data),
            )
        },
        "hsr" to { game, data ->
            LiveNote(
                game = game,
                currentResin = data.optInt("current_stamina"),
                maxResin = data.optInt("max_stamina"),
                resinFullAtMillis = fullAt(data.optLong("stamina_recover_time")),
                dailyTaskCount = data.optInt("current_train_score"),
                maxDailyTaskCount = data.optInt("max_train_score"),
                weeklyDone = data.optInt("current_rogue_score"),
                weeklyTotal = data.optInt("max_rogue_score"),
                extras = hsrExtras(data),
            )
        },
        "zzz" to { game, data ->
            val energy = data.optJSONObject("energy")
            val progress = energy?.optJSONObject("progress")
            val vitality = data.optJSONObject("vitality")
            LiveNote(
                game = game,
                currentResin = progress?.optInt("current") ?: 0,
                maxResin = progress?.optInt("max") ?: 0,
                resinFullAtMillis = fullAt(energy?.optLong("restore") ?: 0),
                dailyTaskCount = vitality?.optInt("current") ?: 0,
                maxDailyTaskCount = vitality?.optInt("max") ?: 0,
                weeklyDone = data.optJSONObject("weekly_task")?.optInt("cur_point") ?: 0,
                weeklyTotal = data.optJSONObject("weekly_task")?.optInt("max_point") ?: 0,
                extras = zzzExtras(data),
            )
        },
    )

    internal fun parseNote(gameKey: String, data: JSONObject): LiveNote {
        val parser = NOTE_PARSERS[gameKey] ?: NOTE_PARSERS.getValue("genshin")
        return parser(gameFor(gameKey).displayName, data)
    }

    /**
     * 게임별 부가 통계. 이미 호출 중인 dailyNote/note 응답에 들어있지만 그동안 버려지던 필드들.
     * 알 수 없는/없는 필드는 max(또는 키)가 비면 칸을 추가하지 않으므로 응답이 바뀌어도 안전하다.
     */
    private fun genshinExtras(d: JSONObject): List<NoteStat> = buildList {
        d.optInt("max_expedition_num").takeIf { it > 0 }?.let {
            add(NoteStat("파견", "${d.optInt("current_expedition_num")}/$it"))
        }
        d.optInt("resin_discount_num_limit").takeIf { it > 0 }?.let {
            add(NoteStat("주간 보스", "${d.optInt("remain_resin_discount_num")}/$it"))
        }
        d.optInt("max_home_coin").takeIf { it > 0 }?.let {
            add(NoteStat("선계 화폐", "${d.optInt("current_home_coin")}/$it"))
        }
        d.optJSONObject("transformer")?.takeIf { it.optBoolean("obtained") }?.optJSONObject("recovery_time")?.let { rt ->
            if (rt.optBoolean("reached")) {
                add(NoteStat("매개 변환기", "사용 가능", highlight = true))
            } else {
                val label = when {
                    rt.optInt("Day") > 0 -> "${rt.optInt("Day")}일"
                    rt.optInt("Hour") > 0 -> "${rt.optInt("Hour")}시간"
                    else -> "곧"
                }
                add(NoteStat("매개 변환기", label))
            }
        }
    }

    private fun hsrExtras(d: JSONObject): List<NoteStat> = buildList {
        // 예비 개척력(`current_reserve_stamina`)은 여기 있었다. 본 개척력이 넘친 만큼 쌓이는
        // 별도 통이라 함께 보여줬는데, 화면에서 걷어내기로 했다(2026-09-08). 되살릴 때는
        // 캐시 복원(`GatchaRepository.loadLiveNotes`)이 부가 통계를 함께 복원하는지 확인할 것 —
        // 예전엔 그러지 않아 값이 나타났다 사라졌다 했다.
        d.optInt("total_expedition_num").takeIf { it > 0 }?.let {
            add(NoteStat("위탁", "${d.optInt("accepted_epedition_num")}/$it"))
        }
        d.optInt("max_rogue_score").takeIf { it > 0 }?.let {
            add(NoteStat("시뮬레이션 우주", "${d.optInt("current_rogue_score")}/$it"))
        }
    }

    private fun zzzExtras(d: JSONObject): List<NoteStat> = buildList {
        d.optJSONObject("bounty_commission")?.let { b ->
            b.optInt("total").takeIf { it > 0 }?.let { add(NoteStat("현상 의뢰", "${b.optInt("num")}/$it")) }
        }
        d.optJSONObject("weekly_task")?.let { w ->
            w.optInt("max_point").takeIf { it > 0 }?.let { add(NoteStat("주간 임무", "${w.optInt("cur_point")}/$it")) }
        }
        d.optString("card_sign").takeIf { it.isNotBlank() }?.let { sign ->
            val done = sign.equals("CardSignDone", ignoreCase = true)
            add(NoteStat("스크래치 카드", if (done) "완료" else "미완료", highlight = !done))
        }
    }

    // ----------------------------------------------------------------- 출석체크
    suspend fun checkIn(ltuid: String, ltoken: String, gameKey: String): CheckInResult {
        val url = SIGN_APIS[gameKey] ?: return CheckInResult(false, false, Err.UNSUPPORTED, reason = CheckInResult.Reason.OTHER)
        if (ltuid.isBlank() || ltoken.isBlank()) {
            return CheckInResult(false, false, "쿠키 미설정 — HoYoLAB 연동이 필요해요", reason = CheckInResult.Reason.AUTH)
        }

        val headers = HoyoHeaders()
            .withCookie(cookieFull(ltuid, ltoken))
            .withUserAgent(UA_WEB)
            .put("x-rpc-client_type", "5")
            .put("x-rpc-signgame", SIGN_GAME[gameKey] ?: "")
            .withActOrigin()
            .put("Content-Type", "application/json")
            .build()

        // 이미 출석했는지 먼저 본다(GET info) — 서명 POST 를 덜 보낼수록 보안 인증(캡차)에 덜 걸린다.
        // 조회가 실패하면 예전처럼 곧장 서명한다(조회는 보조 수단이다).
        val signed = Net.get(url.replace("/sign?", "/info?"), headers, timeoutMs = 8_000).parse(
            reportAuth = false, onNetwork = { null }, onParse = { null },
        ) { retcode, _, json -> if (retcode == 0) json.optJSONObject("data")?.optBoolean("is_sign") else null }
        if (signed == true) return CheckInResult(true, true, "이미 출석했어요")

        // HoYoLAB sign 응답은 느릴 수 있어 30초까지 대기 (웹앱 GAS 와 동일)
        return Net.post(url, headers, "{}", timeoutMs = 30_000).parse(
            onNetwork = { CheckInResult(false, false, Err.NETWORK, reason = CheckInResult.Reason.NETWORK) },
            onParse = { CheckInResult(false, false, Err.PARSE, reason = CheckInResult.Reason.OTHER) },
        ) { retcode, msg, json -> signResult(retcode, msg, json) }
    }

    /** 출석 서명 응답 판정 — 서버 요청과 떼어 둔 순수 함수(테스트용). */
    internal fun signResult(retcode: Int, msg: String, json: JSONObject): CheckInResult {
        // retcode 0 인데 서명이 안 된 경우 — 보안 인증(지오테스트)을 요구했다. 이걸 성공으로 치면 출석 기록 ·
        // "출석 대신 해 뒀어요" 알림까지 나가고, 그날은 다시 시도하지 않아 보상을 놓친다.
        val gt = json.optJSONObject("data")
        val risky = gt?.optJSONObject("gt_result")?.let { it.optBoolean("is_risk") || it.optInt("risk_code") != 0 } == true ||
            (gt?.optInt("risk_code", 0) ?: 0) != 0
        if (retcode == 0 && risky) {
            return CheckInResult(false, false, "HoYoLAB 보안 인증이 필요해요 — HoYoLAB 에서 직접 출석해 주세요", retcode, CheckInResult.Reason.CAPTCHA)
        }
        return when (retcode) {
            0 -> CheckInResult(true, false, "출석 완료", retcode)
            -5003 -> CheckInResult(true, true, "이미 출석했어요", retcode)
            // 쿠키 인증 만료 — 재연동 필요
            in AUTH_RETCODES -> CheckInResult(false, false, "쿠키 인증 만료", retcode, CheckInResult.Reason.AUTH)
            // -100 은 만료가 아니라 범용 거절이다(위 AUTH_RETCODES 주석) — 이걸 AUTH 로 두면 계정에 없는
            // 게임을 추적할 때 연동이 멀쩡해도 매일 "로그인이 풀렸어요" 알림 · 만료 배너가 떴다.
            -100 -> CheckInResult(false, false, Err.NO_GAME, retcode, CheckInResult.Reason.OTHER)
            else -> CheckInResult(false, false, msg.ifBlank { "출석 실패 ($retcode)" }, retcode, CheckInResult.Reason.OTHER)
        }
    }

    // ----------------------------------------------------------------- 선물코드 교환
    private data class RedeemSpec(val endpoint: String, val gameBiz: String)

    private val REDEEM = mapOf(
        "genshin" to RedeemSpec("https://sg-hk4e-api.hoyolab.com/common/apicdkey/api/webExchangeCdkey", "hk4e_global"),
        "hsr" to RedeemSpec("https://sg-hkrpg-api.hoyolab.com/common/apicdkey/api/webExchangeCdkey", "hkrpg_global"),
        "zzz" to RedeemSpec("https://public-operation-nap.hoyolab.com/common/apicdkey/api/webExchangeCdkey", "nap_global"),
    )

    /**
     * HoYoLAB 선물코드 교환(webExchangeCdkey). 보상은 게임 내 우편함으로 지급.
     * 보유한 ltuid/ltoken 쿠키로 인증. 일부 계정/엔드포인트는 cookie_token 을 요구할 수 있어
     * 그 경우 인증 오류 retcode 를 안내 메시지로 변환한다.
     */
    suspend fun redeemCode(ltuid: String, ltoken: String, cookieToken: String, webCookie: String, gameKey: String, uid: String, code: String): CodeResult {
        val spec = REDEEM[gameKey] ?: return CodeResult(false, Err.UNSUPPORTED)
        if (ltuid.isBlank() || ltoken.isBlank()) return CodeResult(false, "HoYoLAB 쿠키 미설정")
        if (uid.isBlank()) return CodeResult(false, "UID 미설정")
        val c = code.trim().uppercase()
        if (c.isBlank()) return CodeResult(false, "코드를 입력하세요")

        val region = inferServer(gameKey, uid)
        val t = currentTimeMillis()
        val query = "t=$t&lang=ko-kr&game_biz=${spec.gameBiz}&uid=$uid&region=$region&cdkey=$c"
        // 교환 인증: 1순위 = 로그인 시 캡처한 전체 쿠키(account_mid_v2 등 포함 → 브라우저와 동일).
        // 없으면(구버전 연동) 재구성 — account_id_v2 까지 넣어 v2 인증 누락(-1071/-100) 최소화.
        val headers = HoyoHeaders()
            .withCookie(redeemCookie(ltuid, ltoken, cookieToken, webCookie))
            .withUserAgent(UA_WEB)
            .withActOrigin()
            .build()

        // 선물코드는 cookie_token 계열을 쓴다 — 여기서 나는 인증 오류는 '연동 만료'가 아니다.
        return Net.get("${spec.endpoint}?$query", headers).parse(
            reportAuth = false,
            onNetwork = { CodeResult(false, Err.NETWORK) },
            onParse = { CodeResult(false, Err.PARSE) },
        ) { retcode, msg, _ -> redeemResult(retcode, msg) }
    }

    /** 교환 인증 쿠키 — 교환([redeemCode])과 만료 확인([checkRedeemCookie])이 같은 것을 보낸다. */
    private fun redeemCookie(ltuid: String, ltoken: String, cookieToken: String, webCookie: String): String = webCookie.ifBlank {
        buildString {
            append("ltuid=$ltuid; ltuid_v2=$ltuid; account_id=$ltuid; account_id_v2=$ltuid; ")
            append("ltoken=$ltoken; ltoken_v2=$ltoken;")
            if (cookieToken.isNotBlank()) append(" cookie_token=$cookieToken; cookie_token_v2=$cookieToken;")
        }
    }

    /**
     * 교환용 cookie_token 이 살아 있는가 — 코드를 쓰지 않고 계정 역할만 묻는다. 만료면 false, **모르면 null**(오프라인 · 모르는 응답).
     * 교환용 쿠키를 받은 적이 없으면(소셜 로그인) 만료가 아니므로 null.
     */
    suspend fun checkRedeemCookie(cfg: HoyolabConfig): Boolean? {
        if (!cfg.isLinked || (cfg.cookieToken.isBlank() && cfg.webCookie.isBlank())) return null
        val headers = HoyoHeaders()
            .withCookie(redeemCookie(cfg.ltuid, cfg.ltoken, cfg.cookieToken, cfg.webCookie))
            .withUserAgent(UA_WEB)
            .withActOrigin()
            .build()
        return Net.get("https://api-account-os.hoyoverse.com/account/binding/api/getUserGameRolesByCookieToken?game_biz=hk4e_global", headers).parse(
            reportAuth = false,
            onNetwork = { null },
            onParse = { null },
        ) { retcode, _, _ -> redeemCookieAlive(retcode) }
    }

    /** 이 주소의 -100 은 범용 거절이 아니라 「Login expired」다(12/29 실측). */
    internal fun redeemCookieAlive(retcode: Int): Boolean? = when (retcode) {
        0 -> true
        in LOGIN_REQUIRED_RETCODES -> false
        else -> null
    }

    /** 교환 응답 판정 — 서버 요청과 떼어 둔 순수 함수(테스트용). */
    internal fun redeemResult(retcode: Int, msg: String): CodeResult {
        val r = when (retcode) {
            0 -> CodeResult(true, "교환 완료 — 게임 우편함을 확인하세요")
            -2017, -2018 -> CodeResult(false, "이미 사용한 코드예요", alreadyRedeemed = true)
            // ── 코드 자체가 죽은 경우만 영구 차단한다 ──
            -2001 -> CodeResult(false, "만료된 코드예요", unusable = true)
            -2003, -2004, -2014 -> CodeResult(false, "유효하지 않은 코드예요", unusable = true)
            // 재시도 가치가 있는 실패 — 절대 unusable 로 두지 않는다.
            -2016 -> CodeResult(false, "교환이 너무 잦아요. 잠시 후 다시 시도하세요")
            -1071, -100 -> CodeResult(false, "쿠키 인증 필요 — HoYoLAB 재연동(쿠키 갱신)")
            // **모르는 retcode 는 살려 둔다.**
            //
            // 예전엔 `unusable = retcode != -1` 이라 여기 떨어지는 값을 전부 영구 차단했다.
            // 그런데 교환 거절에는 코드가 아니라 **계정 상태** 때문인 것들이 섞여 있다
            // (모험 등급 미달·해당 게임 미연동 등). 그런 코드는 조건을 채우면 받을 수 있는데
            // 목록에서 영영 사라졌고, unusable_codes 는 제거 경로도 초기화 UI 도 없어
            // 재설치 말고는 되돌릴 방법이 없었다. 게다가 '모두 교환'은 활성 코드를 전부 도는지라
            // 계정 사유로 거절되면 그 게임 코드가 **한 번에 통째로** 탔다.
            //
            // 죽은 코드가 목록에 남는 쪽이 멀쩡한 코드가 사라지는 쪽보다 낫다 — 전자는 눈에 보이고
            // 다시 눌러볼 수 있지만, 후자는 사라진 줄도 모른다.
            else -> CodeResult(false, redeemFallbackMessage(retcode, msg))
        }
        return r.copy(retcode = retcode)
    }

    /** 한글이 한 글자라도 있으면 서버가 실제로 한국어화해 준 메시지로 본다. */
    private val RE_HANGUL = Regex("[가-힣]")

    /**
     * 매핑 안 된 retcode 의 사용자 문구.
     *
     * HoYoLAB 교환 API 는 일부 응답을 **한국어화하지 않고** 영문 상용구로 내려준다("Error found!" 등).
     * 쿠키 언어를 ko-kr 로 못박아도(koreanCookie) 이 문구들은 그대로 온다 — 번역 대상이 아니라
     * 서버 내부 기본값이기 때문이다. 그걸 그대로 노출하면 사용자에겐 원인도 조치도 알 수 없는
     * 영어 한 줄만 남는다(2026-08-03 지적).
     *
     * 한글이 섞여 있으면 진짜 번역된 안내이므로 살리고, 아니면 우리 문구로 갈아끼운다.
     * retcode 를 함께 보여줘야 새로 나타난 코드를 매핑 표에 추가할 수 있다.
     */
    private fun redeemFallbackMessage(retcode: Int, msg: String): String =
        if (msg.isNotBlank() && RE_HANGUL.containsMatchIn(msg)) msg
        else "교환할 수 없는 코드예요 (오류 $retcode)"

    // ----------------------------------------------------------------- 게임 UID 자동 조회
    /**
     * ltuid/ltoken 으로 계정에 연결된 게임 UID 를 가져온다.
     * 반환: gameKey(genshin/hsr/zzz) → UID. 서버가 거절하면 빈 맵, **서버에 닿지 못하면 null**.
     *
     * 1순위 바인딩 API(getUserGameRolesByLtoken) — 모든 게임 역할(ZZZ=nap_global 포함)을 나열.
     * 2순위 getGameRecordCard — 바인딩에서 빠진 게임 보강(ZZZ 는 record card 에 없을 수 있음).
     */
    suspend fun fetchGameUids(ltuid: String, ltoken: String): Map<String, String>? {
        if (ltuid.isBlank() || ltoken.isBlank()) return emptyMap()
        val cookie = cookieFull(ltuid, ltoken) + " account_id=$ltuid; account_id_v2=$ltuid;"
        val out = linkedMapOf<String, String>()
        // 서버에 한 번이라도 닿았는가 — 못 닿았으면 null 로 돌려 "토큰 만료" 가 아니라 "연결 확인" 으로 안내하게 한다.
        // 예전엔 오프라인 연동도 빈 맵이라 "토큰이 만료됐을 수 있어요" 가 떠서 멀쩡한 토큰을 다시 뽑게 했다.
        var reached = false

        // 요청은 runCatching 밖에서 보낸다 — 안에 두면 취소(CancellationException)까지 삼켜 "못 닿음"(null)으로 답한다.
        // 1) 바인딩 API — game_biz 로 모든 게임 역할(ZZZ 포함)
        val bindingHeaders = HoyoHeaders()
            .withCookie(cookie)
            .withRpc(2)
            .withUserAgent(UA_BBS)
            .put("Referer", ACT_REFERER)
            .build()
        val binding = Net.get("https://api-account-os.hoyoverse.com/account/binding/api/getUserGameRolesByLtoken?game_biz=", bindingHeaders)
        if (binding.code != -1) reached = true
        runCatching {
            JSONObject(binding.body).optJSONObject("data")?.optJSONArray("list")?.let { out.putAll(pickRoleUids(it)) }
        }

        // 2) getGameRecordCard — 바인딩에 없는 게임 보강
        if (out.size < 3) {
            val query = "uid=$ltuid"
            val res = Net.get("https://bbs-api-os.hoyolab.com/game_record/card/wapi/getGameRecordCard?$query", recordHeaders(cookie, query).build())
            if (res.code != -1) reached = true
            runCatching { JSONObject(res.body).optJSONObject("data")?.optJSONArray("list")?.let { list ->
                for (i in 0 until list.length()) {
                    val o = list.optJSONObject(i) ?: continue
                    val key = when (o.optInt("game_id")) {
                        2 -> "genshin"; 6 -> "hsr"; 8 -> "zzz"; else -> null
                    } ?: continue
                    val roleId = o.optString("game_role_id")
                    // putIfAbsent 는 JVM 전용 → KMP 호환 방식으로 동일 동작
                    if (roleId.isNotBlank() && key !in out) out[key] = roleId
                }
            } }
        }
        return if (out.isEmpty() && !reached) null else out
    }

    /** 바인딩 목록 → 게임별 대표 UID. 서버 요청과 떼어 둔 순수 함수(테스트용). */
    internal fun pickRoleUids(list: JSONArray): Map<String, String> {
        // 한 게임에 여러 역할(지역/부계정)이 올 수 있다 → 게임별 후보를 모은 뒤 대표 1개만 선택
        data class Role(val uid: String, val chosen: Boolean, val level: Int)
        val byKey = linkedMapOf<String, MutableList<Role>>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val key = when (o.optString("game_biz")) {
                "hk4e_global" -> "genshin"; "hkrpg_global" -> "hsr"; "nap_global" -> "zzz"; else -> null
            } ?: continue
            val uid = o.optString("game_uid")
            if (uid.isBlank()) continue
            byKey.getOrPut(key) { mutableListOf() }
                .add(Role(uid, o.optBoolean("is_chosen"), o.optInt("level")))
        }
        // HoYoLAB 대표 계정(is_chosen) 우선, 그다음 레벨 높은 순으로 대표 UID 결정
        return byKey.mapValues { (_, roles) ->
            roles.sortedWith(compareByDescending<Role> { it.chosen }.thenByDescending { it.level }).first().uid
        }
    }

    // ----------------------------------------------------------------- HSR 보유 캐릭터(avatar/info)
    /**
     * HSR avatar/info 의 `data` 객체 — `avatar_list`(보유 전체 캐릭터: 이름·레벨·성흔·원소·스탯·유물·광추)
     * 와 `property_info`(property_type→KR 스탯명 매핑)를 함께 담는다. 본인 계정(ltuid/ltoken) 한정.
     * 비연동/실패 시 null → 호출부는 mihomo 쇼케이스로 폴백(§5 + 전체 로스터).
     */
    suspend fun fetchHsrAvatarInfo(ltuid: String, ltoken: String, uid: String): JSONObject? {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return null
        val query = "role_id=$uid&server=${inferServer("hsr", uid)}"
        val headers = recordHeaders(cookieV2(ltuid, ltoken), query).build()
        // 부가 조회 — 실패해도 mihomo 로 폴백한다. 연동 만료로 단정하지 않는다.
        return Net.get("https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/avatar/info?$query", headers).parse(
            reportAuth = false,
            onNetwork = { null },
            onParse = { null },
        ) { retcode, _, json ->
            if (retcode != 0) null else json.optJSONObject("data")
        }
    }

    // ----------------------------------------------------------------- 젠레스(ZZZ) 보유 에이전트
    private fun zzzHeaders(ltuid: String, ltoken: String, query: String, path: String) = recordHeaders(cookieV2(ltuid, ltoken), query)
        .put("x-rpc-challenge_game", "8")
        .put("x-rpc-challenge_path", "event/game_record_zzz/api/zzz/$path")
        .build()

    /**
     * ZZZ 보유 에이전트 전체 상세(avatar/info). basic 으로 id 수집 → info(id_list) 로 W-엔진·디스크·스탯.
     * 본인 계정(ltuid/ltoken) 한정. 비연동/실패 시 null.
     */
    /**
     * [fetchZzzAvatars] 결과. 예전엔 오류 · 누락을 공용 변수에 담아, 조회 두 건이 겹치면 다른 건의 값이 섞일 수 있었다.
     * @property agents 실패면 null. @property error 실패 시 사용자 메시지(호출부가 그대로 노출).
     * @property missing **상세를 못 받아 기본 정보로 남긴** 에이전트 id. 비어 있으면 전원 상세가 왔다.
     */
    data class ZzzAvatars(val agents: List<JSONObject>?, val error: String? = null, val missing: Set<Int> = emptySet())

    /** HoYoLAB retcode/HTTP → 사용자 메시지 분기. */
    private fun zzzMsg(http: Int, rc: Int): String =
        if (http == -1) Err.NETWORK   // 연결 실패를 "연동 · 공개 설정 확인" 으로 돌려 말하면 멀쩡한 설정을 뒤지게 된다
        else hoyoMsg(http, rc) ?: "젠레스 정보를 불러오지 못했어요 (HoYoLAB 연동·전투 기록 공개 확인) [$rc]"

    /**
     * 사용자가 **할 일이 있는** retcode 를 안내 문구로 바꾼다(노트 · 로스터 공통). 해당 없으면 null.
     *
     * 예전엔 노트 실패가 문구 없이 카드만 사라져서, 공개 설정 하나만 켜면 되는 사람이 그걸 알 길이 없었다.
     */
    fun hoyoMsg(http: Int, rc: Int): String? = when {
        http == 429 || rc == 10101 -> "요청이 많아요. 잠시 후 다시 시도해주세요"
        rc in AUTH_RETCODES -> "HoYoLAB 토큰이 만료됐어요 — 재연동이 필요해요"
        rc == 1034 || rc == 10035 || rc == 5003 -> "HoYoLAB 보안 인증이 필요해요 — HoYoLAB 앱에서 전적을 한 번 열어 주세요"
        rc == 10102 || rc == 10103 || rc == 10104 -> "전적이 비공개예요 — HoYoLAB ▸ 전적 설정에서 공개로 바꿔 주세요"
        rc == -100 -> Err.NO_GAME
        else -> null
    }

    /**
     * **개발자 화면 전용** — 젠레스 전투 콘텐츠(시유 방어전 · 위험 구역) 엔드포인트가 실제로 무엇을 주는지 본다.
     *
     * 경로 · 필드는 공개 라이브러리 기준 추정이라 붙이기 전에 실제 응답 구조를 확인한다. 후보마다 retcode 와
     * 키 구조(두 단계까지)를 돌려주고, 원문 앞부분을 로그("GatchaHoyo zzzProbe")에 남긴다. 토큰은 싣지 않는다.
     */
    suspend fun debugProbeZzzCombat(ltuid: String, ltoken: String, uid: String, hsrUid: String = ""): List<String> {
        val hsr = debugProbeHsrCurrencyWars(ltuid, ltoken, hsrUid)
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return hsr + "HoYoLAB 연동 · 젠레스 UID 가 필요해요"
        val server = inferServer("zzz", uid)
        val base = "https://sg-public-api.hoyolab.com/event/game_record_zzz/api/zzz/"
        // 1차 확인(9/29): 옛 `challenge` 는 404, `hadal_info_v2` · `mem_detail` 이 현행. 이번엔 속 구조를 본다.
        val candidates = listOf(
            Triple("시유 방어전 v2 (이번)", "hadal_info_v2", "role_id=$uid&server=$server&schedule_type=1"),
            Triple("시유 방어전 v2 (지난)", "hadal_info_v2", "role_id=$uid&server=$server&schedule_type=2"),
            Triple("위험 구역 (이번)", "mem_detail", "uid=$uid&region=$server&schedule_type=1"),
            Triple("위험 구역 (지난)", "mem_detail", "uid=$uid&region=$server&schedule_type=2"),
            // 27.60.0: 신호 탐색 기록을 authkey 없이 HoYoLAB 토큰으로 받을 수 있는지 본다(genshin.py 기준 경로 · 값).
            Triple("신호 탐색 기록 (상시)", "gacha_record", "uid=$uid&region=$server&gacha_type=GACHA_TYPE_PERMANENT&end_id=0"),
            Triple("신호 탐색 기록 (독점)", "gacha_record", "uid=$uid&region=$server&gacha_type=GACHA_TYPE_CHARACTER_UP&end_id=0"),
        )
        val out = (hsr + "젠레스 UID $uid · 서버 $server").toMutableList()
        for ((label, path, query) in candidates) {
            val res = Net.get("$base$path?$query", zzzHeaders(ltuid, ltoken, query, path))
            println("GatchaHoyo zzzProbe [$path?${query.substringAfter("server=").substringBefore('&')}] HTTP ${res.code} ${res.body.take(3000)}")
            val json = runCatching { JSONObject(res.body) }.getOrNull()
            if (json == null) { out += "$label — HTTP ${res.code} · JSON 아님"; continue }
            val data = json.optJSONObject("data")
            out += "$label — HTTP ${res.code} · retcode ${json.optInt("retcode", -999)} ${json.optString("message")}"
            if (data != null) out += "  data: ${describeKeys(data, maxDepth = 4)}"
        }
        return out
    }

    /**
     * **개발자 화면 전용** — 스타레일 화폐전쟁 엔드포인트 찾기(27.60.0). 공개 라이브러리에 없어 경로는 **추측**이다
     * (게임 데이터의 내부 이름 GridFight 기준). 대조군으로 동작이 확인된 `challenge_peak` 를 함께 부른다.
     * 404 · retcode ≠ 0 이면 그 경로는 없다. 원문 앞부분을 로그("GatchaHoyo hsrProbe")에 남긴다. 토큰은 싣지 않는다.
     */
    private suspend fun debugProbeHsrCurrencyWars(ltuid: String, ltoken: String, uid: String): List<String> {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return listOf("스타레일 UID 가 없어 화폐전쟁 후보는 건너뛰었어요")
        val server = inferServer("hsr", uid)
        val cookie = "ltuid_v2=$ltuid; ltoken_v2=$ltoken; ltuid=$ltuid; ltoken=$ltoken;"
        val paths = listOf("challenge_peak", "grid_fight", "challenge_grid_fight", "gridfight", "currency_war", "currency_wars", "challenge_currency")
        val out = mutableListOf("스타레일 UID $uid · 서버 $server")
        for (path in paths) {
            val query = "need_all=true&role_id=$uid&schedule_type=1&server=$server"
            val res = Net.get("https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/$path?$query", recordHeaders(cookie, query).build())
            println("GatchaHoyo hsrProbe [$path] HTTP ${res.code} ${res.body.take(3000)}")
            val json = runCatching { JSONObject(res.body) }.getOrNull()
            val label = if (path == "challenge_peak") "이상 중재 (대조군)" else "화폐전쟁 후보 $path"
            if (json == null) { out += "$label — HTTP ${res.code} · JSON 아님"; continue }
            out += "$label — HTTP ${res.code} · retcode ${json.optInt("retcode", -999)} ${json.optString("message")}"
            json.optJSONObject("data")?.let { out += "  data: ${describeKeys(it, maxDepth = 2)}" }
        }
        return out
    }

    // ----------------------------------------------------------------- 뽑기 기록(스타레일 도약 · 젠레스 변조)
    //
    // 2026-11-29 실측(디버그 프로브): 스타레일 `rpg_gacha_record` 는 HoYoLAB 쿠키만으론 -100 — 먼저 배지 로그인으로
    // 게임 전용 쿠키(`e_hkrpg_token` 등)를 받아 합쳐야 한다(genshin.py badge.py 기준). 젠레스 `nap_gacha_record` 는
    // webCookie 그대로 된다. 둘 다 `x-rpc-device_id` 를 붙이면 거절된다(genshin.py 주석). 요청은 순차 · 사이 300ms.

    /** 뽑기 기록 한 게임치 — 성공이면 [raw]([HoyoGachaLogic] 이 읽는 모양), 실패면 [failure]. 토큰 · 쿠키는 싣지 않는다. */
    data class GachaFetch(val raw: JSONObject?, val failure: HoyoGachaFailure?)

    private const val GACHA_HOST = "https://sg-act-public-api.hoyolab.com"
    private const val GACHA_GAP_MS = 300L

    /** 조회를 멈출 사유 — 아래 조회 함수들 안에서만 던지고 받는다(테스트가 사유를 보려고 internal). */
    internal class GachaStop(val failure: HoyoGachaFailure) : Exception()

    private fun gachaHeaders(cookie: String) = HoyoHeaders().withCookie(cookie).withActOrigin()
        .put("x-rpc-lang", LANG).put("x-rpc-language", LANG).withUserAgent(UA_WEB).build()

    /** 요청 하나 — (HTTP, retcode, 성공이면 data). 로그는 경로 끝과 코드만 남긴다(쿠키 · 쿼리 없음). */
    private suspend fun gachaGet(url: String, cookie: String): Triple<Int, Int, JSONObject?> {
        val res = Net.get(url, gachaHeaders(cookie))
        val json = if (res.code == -1) null else runCatching { JSONObject(res.body) }.getOrNull()
        val rc = json?.optInt("retcode", -1) ?: -1
        if (rc != 0) println("GatchaHoyo: 뽑기 기록 ${url.substringBefore('?').substringAfterLast('/')} HTTP ${res.code} retcode=$rc")
        return Triple(res.code, rc, if (rc == 0) json?.optJSONObject("data") else null)
    }

    /** -100 은 다시 연동, 429 · 10101 은 「요청이 많아요」, 나머지는 실패. */
    private fun gachaFailure(http: Int, retcode: Int): HoyoGachaFailure = when {
        retcode == -100 -> HoyoGachaFailure.RELINK
        http == 429 || retcode == 10101 -> HoyoGachaFailure.RATE_LIMITED
        else -> HoyoGachaFailure.FAILED
    }

    /** 간격(300ms)을 두고 요청 하나 — 뽑기 기록 조회는 순차 · 사이 300ms. */
    private suspend fun gachaGetPaced(url: String, cookie: String): Triple<Int, Int, JSONObject?> {
        delay(GACHA_GAP_MS)
        return gachaGet(url, cookie)
    }

    /** 성공이면 data, 아니면 사유를 담아 조회를 멈춘다([GachaStop]). */
    private fun Triple<Int, Int, JSONObject?>.dataOrStop(): JSONObject = third ?: throw GachaStop(gachaFailure(first, second))

    /**
     * 배지 로그인 — 받은 게임 전용 쿠키(`이름=값`). 쿠키는 **메모리에만** 둔다(부른 쪽이 이 조회 동안만 들고 있다).
     * 쿠키는 cookie_token 계열 — [webCookie] 에 cookie_token_v2 가 있으면 그것과 account_id_v2 만, 없으면 전체.
     * 실패해도 홈 「토큰 만료」 배너를 켜지 않는다(ErrorBus 로 올리지 않는다).
     */
    private suspend fun gachaBadge(webCookie: String, gameBiz: String, region: String, uid: String): List<String> {
        val pairs = cookiePairs(webCookie)
        val loginCookie = if (pairs.containsKey("cookie_token_v2")) {
            pairs.filterKeys { it == "cookie_token_v2" || it == "account_id_v2" }.entries.joinToString("; ") { "${it.key}=${it.value}" }
        } else webCookie
        val body = JSONObject().put("game_biz", gameBiz).put("lang", LANG).put("region", region).put("uid", uid).toString()
        val (res, setCookies) = Net.postWithSetCookies("$GACHA_HOST/common/badge/v1/login/account", gachaHeaders(loginCookie), body)
        val rc = runCatching { JSONObject(res.body).optInt("retcode", -1) }.getOrDefault(-1)
        if (res.code == 429 || rc == 10101) throw GachaStop(HoyoGachaFailure.RATE_LIMITED)
        if (!res.isOk) throw GachaStop(HoyoGachaFailure.FAILED)
        val badge = setCookies.map { it.substringBefore(';').trim() }.filter { '=' in it }
        if (rc != 0 || badge.isEmpty()) {
            println("GatchaHoyo: 배지 로그인 실패 HTTP ${res.code} retcode=$rc")
            throw GachaStop(HoyoGachaFailure.RELINK)
        }
        return badge
    }

    /**
     * 스타레일 도약 기록 — 배지 로그인 → 11 · 12 · 21 · 22 · 1 · 2 마다 pool_stat + five_star_list(쪽 넘김).
     * -100 이면 배지를 한 번만 다시 받아 그 요청을 다시 보내고, 또 -100 이면 다시 연동.
     * 필수 필드(cards · list)가 없으면 빈 기록이 아니라 실패다. 하나라도 실패하면 raw 없이 돌려준다(캐시 교체 안 함).
     */
    suspend fun fetchHsrGachaRecord(webCookie: String, uid: String): GachaFetch {
        if (webCookie.isBlank()) return GachaFetch(null, HoyoGachaFailure.RELINK)
        if (uid.isBlank()) return GachaFetch(null, HoyoGachaFailure.FAILED)
        val region = inferServer("hsr", uid)
        val base = "$GACHA_HOST/event/rpg_gacha_record/"
        // gacha_type 을 빼면 retcode 0 에 빈 목록이 온다 — 요청마다 반드시 붙인다.
        val q = "game_biz=hkrpg_global&badge_region=$region&badge_uid=$uid&region=$region&uid=$uid&lang=$LANG"
        val started = currentTimeMillis()
        var requests = 0
        return try {
            requests++
            var cookie = mergeCookies(webCookie, gachaBadge(webCookie, "hkrpg_global", region, uid))
            var badgeRetried = false
            suspend fun call(path: String, extra: String): JSONObject {
                requests++
                var res = gachaGetPaced("$base$path?$q$extra", cookie)
                if (res.second == -100 && !badgeRetried) {
                    badgeRetried = true
                    delay(GACHA_GAP_MS)
                    requests += 2
                    cookie = mergeCookies(webCookie, gachaBadge(webCookie, "hkrpg_global", region, uid))
                    res = gachaGetPaced("$base$path?$q$extra", cookie)
                }
                return res.dataOrStop()
            }
            val pools = JSONArray()
            for (type in HoyoGachaLogic.HSR_TYPES) {
                val cards = call("pool_stat", "&gacha_type=$type").optJSONArray("cards") ?: throw GachaStop(HoyoGachaFailure.FAILED)
                val list = JSONArray()
                val seenIds = mutableSetOf<String>()
                var sent: String? = null
                var page = 1
                var extra = "&gacha_type=$type"
                var truncated: Boolean
                while (true) {
                    val d = call("five_star_list", extra)
                    val items = d.optJSONArray("list") ?: throw GachaStop(HoyoGachaFailure.FAILED)
                    // 쪽 경계에서 같은 기록이 되풀이돼 오면 한 번만 싣는다(id 없는 줄 — 진행 중 천장 — 은 그대로).
                    for (i in 0 until items.length()) items.optJSONObject(i)?.takeIf { it.optString("id").let { id -> id.isEmpty() || seenIds.add(id) } }?.let { list.put(it) }
                    val step = HoyoGachaLogic.pageStep(d, sent, page)
                    truncated = step.truncated
                    val next = step.nextMaxId ?: break
                    extra = "&gacha_type=$type&version_id=${d.optString("version_id")}&max_id=$next"
                    sent = next
                    page++
                }
                pools.put(JSONObject().put("type", type).put("cards", cards).put("list", list).put("truncated", truncated))
            }
            GachaFetch(JSONObject().put("pools", pools), null)
        } catch (e: GachaStop) {
            GachaFetch(null, e.failure)
        } finally {
            println("GatchaHoyo: 뽑기 기록 hsr 요청 ${requests}회 · ${currentTimeMillis() - started}ms")
        }
    }

    /**
     * 젠레스 변조 기록 — index 1 + cur_pool_stat(기록이 있는 종류만, [HoyoGachaLogic.zzzFetchTypes]), 이어서 종류마다
     * hist_pool_stat([zzzPools]). 배지 없이 webCookie 그대로. -100 은 재시도 없이 다시 연동. index · cur 의 필수 필드
     * (type_stats · list)가 없으면 실패, hist 는 일부만 받아도 성공.
     *
     * @param prev 같은 UID 의 직전 raw — 거기서 받아 둔 지난 버전(histVers)은 다시 요청하지 않는다. null 이면 전부 받는다.
     * @param onPartial index · cur 까지 받은 중간 raw(hist 없음)를 받는다 — 첫 진입에 먼저 그릴 때만 넘긴다.
     */
    suspend fun fetchZzzGachaRecord(
        webCookie: String,
        uid: String,
        prev: JSONObject? = null,
        onPartial: (suspend (JSONObject) -> Unit)? = null,
    ): GachaFetch {
        if (webCookie.isBlank()) return GachaFetch(null, HoyoGachaFailure.RELINK)
        if (uid.isBlank()) return GachaFetch(null, HoyoGachaFailure.FAILED)
        val region = inferServer("zzz", uid)
        val base = "$GACHA_HOST/event/nap_gacha_record/api/zzz/"
        val q = "uid=$uid&region=$region&lang=$LANG"
        val started = currentTimeMillis()
        var requests = 0
        return try {
            requests++
            val index = gachaGet("${base}index?$q", webCookie).dataOrStop()
            if (index.optJSONArray("type_stats") == null) throw GachaStop(HoyoGachaFailure.FAILED)
            val cur = HoyoGachaLogic.zzzFetchTypes(index).map { type ->
                requests++
                type to (gachaGetPaced("${base}cur_pool_stat?$q&gacha_type=$type", webCookie).dataOrStop().optJSONArray("list")
                    ?: throw GachaStop(HoyoGachaFailure.FAILED))
            }
            onPartial?.invoke(JSONObject().put("index", index).put("pools", JSONArray().apply { cur.forEach { (type, list) -> put(JSONObject().put("type", type).put("list", list)) } }))
            val pools = zzzPools(index, cur, prev) { type, vers ->
                requests++
                gachaGetPaced("${base}hist_pool_stat?$q&gacha_type=$type&vers=$vers", webCookie)
            }
            GachaFetch(JSONObject().put("index", index).put("pools", pools), null)
        } catch (e: GachaStop) {
            GachaFetch(null, e.failure)
        } finally {
            println("GatchaHoyo: 뽑기 기록 zzz 요청 ${requests}회 · ${currentTimeMillis() - started}ms")
        }
    }

    /**
     * 젠레스 raw 의 pools — 종류마다 `{type, list}` 에 지난 버전 배너 `hist` 와 받은 버전 `histVers` 를 붙인다.
     * 지난 버전은 [HoyoGachaLogic.zzzHistVers](cur_ver 미만). [prev] 의 같은 종류 histVers 에 있는 버전은 요청하지 않고
     * 그 배너를 이어 쓴다(옛 캐시 · histVers 없음이면 전부 받는다). 나머지는 10개씩 묶어 [hist] 한 번(쉼표 그대로).
     * has_data_vers 가 없으면 hist · histVers 키를 두지 않는다. histVers 에는 배너가 실제로 온 버전만 넣고, 이번 cur 배너 버전 ·
     * cur_ver 없는 조회는 넣지 않는다([HoyoGachaLogic.zzzOpenVers]).
     * 묶음 실패(-400005 · list 없음 · 기타)는 그 묶음만 건너뛰고 `histFailed` — 그 버전은 histVers 에 넣지 않아 다음에 다시 받는다.
     * 429 · 10101 이면 남은 hist 를 모두 멈추고 못 받은 종류에 `histFailed`. -100 이면 전체를 다시 연동으로 멈춘다([GachaStop]).
     */
    internal suspend fun zzzPools(
        index: JSONObject,
        cur: List<Pair<Int, JSONArray>>,
        prev: JSONObject? = null,
        hist: suspend (type: Int, vers: String) -> Triple<Int, Int, JSONObject?>,
    ): JSONArray {
        val prevPools = prev?.optJSONArray("pools")
        val open = HoyoGachaLogic.zzzOpenVers(index, cur.map { it.second })
        val pools = JSONArray()
        var stopped = false
        for ((type, list) in cur) {
            val pool = JSONObject().put("type", type).put("list", list)
            HoyoGachaLogic.zzzHistVers(index, type)?.let { want ->
                val old = (0 until (prevPools?.length() ?: 0)).mapNotNull { prevPools?.optJSONObject(it) }.firstOrNull { it.optInt("type") == type }
                val oldVers = old?.optJSONArray("histVers")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty()
                val ask = want.filterNot { it in oldVers }
                val got = JSONArray()
                // 이번에 요청하지 않는 버전의 캐시 배너는 이어 쓴다 — 같은 버전을 새로 받으면 새 것만 남는다.
                old?.optJSONArray("hist")?.let { h -> for (i in 0 until h.length()) h.optJSONObject(i)?.takeIf { it.optString("version") !in ask }?.let { got.put(it) } }
                val gotVers = JSONArray()
                fun record(v: String) { if (open != null && v !in open) gotVers.put(v) }
                want.filter { it in oldVers }.forEach(::record)
                var failed = false
                for (vers in ask.chunked(HoyoGachaLogic.ZZZ_HIST_VERS_MAX)) {
                    if (stopped) { failed = true; break }
                    val (http, rc, data) = hist(type, vers.joinToString(","))
                    val banners = data?.optJSONArray("list")
                    if (banners == null) {
                        when (gachaFailure(http, rc)) {
                            HoyoGachaFailure.RELINK -> throw GachaStop(HoyoGachaFailure.RELINK)
                            HoyoGachaFailure.RATE_LIMITED -> stopped = true
                            HoyoGachaFailure.FAILED -> Unit
                        }
                        failed = true
                        continue
                    }
                    val came = mutableSetOf<String>()
                    for (i in 0 until banners.length()) banners.optJSONObject(i)?.let { got.put(it); came += it.optString("version").trim() }
                    // 배너가 실제로 온 버전만 — 빈 list(rc 0)면 다음 조회에서 다시 받는다.
                    vers.filter { it in came }.forEach(::record)
                }
                pool.put("hist", got).put("histVers", gotVers)
                if (failed) pool.put("histFailed", true)
            }
            pools.put(pool)
        }
        return pools
    }

    /** 쿠키 문자열을 이름 → 값으로 — 같은 이름은 뒤의 것이 이긴다. */
    private fun cookiePairs(cookie: String): LinkedHashMap<String, String> {
        val map = linkedMapOf<String, String>()
        for (part in cookie.split(';')) {
            val p = part.trim()
            if ('=' !in p) continue
            map[p.substringBefore('=').trim()] = p.substringAfter('=')
        }
        return map
    }

    /** [cookie] 에 `이름=값` 들을 합친다 — 같은 이름은 [extra] 쪽으로 갈아끼운다. */
    internal fun mergeCookies(cookie: String, extra: List<String>): String {
        val map = cookiePairs(cookie)
        map.putAll(cookiePairs(extra.joinToString(";")))
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    // ----------------------------------------------------------------- 젠레스 전투(시유 방어전 · 위험 구역)
    //
    // 2026-09-29 실측(개발자 메뉴 「젠레스 전투 API 확인」): 옛 `zzz/challenge` 는 404, 시유 방어전은
    // `hadal_info_v2`, 위험 구역은 `mem_detail` 이 현행이다. 시유 방어전은 별이 아니라 **평가(S+) · 점수**라
    // CombatMode.badge / CombatClear.scoreLabel / CombatRoom.rating 으로 싣는다.

    /** 젠레스 game_record 조회 한 건 — 성공(retcode 0)이면 data, 아니면 null. */
    private suspend fun zzzRecord(ltuid: String, ltoken: String, path: String, query: String): JSONObject? {
        val res = Net.get("https://sg-public-api.hoyolab.com/event/game_record_zzz/api/zzz/$path?$query", zzzHeaders(ltuid, ltoken, query, path))
        return res.parse(reportAuth = false, onNetwork = { null }, onParse = { null }) { rc, _, json ->
            if (rc == 0) json.optJSONObject("data") else null
        }
    }

    /** 전투 진행도 카드용 — 시유 방어전 · 위험 구역 이번 기간 요약. */
    private suspend fun zzzCombat(ltuid: String, ltoken: String, uid: String): List<CombatMode> {
        val server = inferServer("zzz", uid)
        val game = Game.ZZZ.displayName
        return buildList {
            zzzRecord(ltuid, ltoken, "hadal_info_v2", "role_id=$uid&server=$server&schedule_type=1")
                ?.optJSONObject("hadal_info_v2")?.let { h ->
                    val b = h.optJSONObject("brief")
                    val layers = b?.optInt("cur_period_zone_layer_count") ?: 0
                    val score = b?.optInt("score") ?: 0
                    val rank = b?.optInt("rank_percent") ?: 0
                    val detail = listOfNotNull(
                        when { h.optBoolean("pass_fifth_floor") -> "5층 통과"; layers > 0 -> "${layers}층 통과"; else -> null },
                        score.takeIf { it > 0 }?.let { "${thousands(it)}점" },
                        rank.takeIf { it > 0 }?.let { "상위 ${percentLabel(it)}" },
                    ).joinToString(" · ").ifBlank { "이번 기간 미도전" }
                    add(CombatMode(
                        game, "시유 방어전", stars = score, maxStars = b?.optInt("max_score") ?: 0,
                        detail = detail, endMillis = h.optLong("end_time") * 1000, hasData = layers > 0,
                        badge = b?.optString("rating").orEmpty(),
                    ))
                }
            zzzRecord(ltuid, ltoken, "mem_detail", "uid=$uid&region=$server&schedule_type=1")?.let { d ->
                val has = d.optBoolean("has_data")
                add(CombatMode(
                    game, "위험 구역", stars = d.optInt("total_star"), maxStars = DEADLY_ASSAULT_MAX_STARS,
                    detail = if (has) "총점 ${thousands(d.optInt("total_score"))}" else "이번 기간 미도전",
                    endMillis = d.optJSONObject("end_time")?.let { hsrTimeMillis(it, server) } ?: 0L,
                    hasData = has,
                ))
            }
            zzzRecord(ltuid, ltoken, THRESHOLD_BRIEF, "uid=$uid&region=$server&schedule_type=1")
                ?.optJSONObject("void_front_battle_abstract_info_brief")?.let { add(thresholdMode(it)) }
            zzzRecord(ltuid, ltoken, "holo_boss_detail", "uid=$uid&region=$server&schedule_type=1")?.let { add(annihilationMode(it, server)) }
        }
    }

    // ----------------------------------------------------------------- 젠레스 임계 시뮬레이션 · 모의 세계 섬멸전
    //
    // 필드 이름은 genshin.py `ThresholdSimulation` · `AnnihilationSimulacrum` 모델 기준(2026-11-20).
    // shortcut: 실응답으로 확인하지 않았다. 실제 응답을 받으면 픽스처로 바꾼다.
    private const val THRESHOLD = "임계 시뮬레이션"
    private const val THRESHOLD_BRIEF = "void_front_battle_period_abstract_info"
    private const val ANNIHILATION = "모의 세계 섬멸전"

    /** "123,456점 · 상위 15.59%" — 기록이 없으면 빈 문자열. */
    private fun thresholdScore(b: JSONObject): String {
        if (!b.optBoolean("has_ending_record")) return ""
        val rank = b.optInt("rank_percent")
        return listOfNotNull("${thousands(b.optInt("total_score"))}점", rank.takeIf { it > 0 }?.let { "상위 ${percentLabel(it)}" })
            .joinToString(" · ")
    }

    // shortcut: brief 에 절대 마감 시각이 없다(`end_ts` 는 남은 시간이고 단위 미상) — D-day 는 비운다.
    private fun thresholdMode(b: JSONObject): CombatMode {
        val has = b.optBoolean("has_ending_record")
        val rank = b.optInt("rank_percent")
        return CombatMode(
            Game.ZZZ.displayName, THRESHOLD,
            detail = when { !has -> "이번 기간 미도전"; rank > 0 -> "상위 ${percentLabel(rank)}"; else -> "" },
            hasData = has,
            badge = if (has) "${thousands(b.optInt("total_score"))}점" else "",
        )
    }

    /** 보스전 1칸 + 일반 전투 칸들. 칸마다 평가(S/A/B) · 점수 · 편성 하나. 보조 전투(sub_challenge_record)는 뺀다. */
    internal fun thresholdClear(brief: JSONObject, detail: JSONObject?, current: Boolean): CombatClear {
        fun room(c: JSONObject, name: String) = CombatRoom(
            name = name,
            rating = c.optString("star"),
            detail = c.optInt("score").takeIf { it > 0 }?.let { "${thousands(it)} / ${thousands(c.optInt("max_score"))}점" }.orEmpty(),
            firstHalf = zzzTeam(c.optJSONArray("avatar_list"), c.optJSONObject("buddy")),
        )
        val rooms = buildList {
            detail?.optJSONObject("boss_challenge_record")?.let { b ->
                b.optJSONObject("main_challenge_record")?.let { add(room(it, b.optJSONObject("boss_info")?.optString("name").orEmpty())) }
            }
            val list = detail?.optJSONArray("main_challenge_record_list")
            for (i in 0 until (list?.length() ?: 0)) list?.optJSONObject(i)?.let { add(room(it, it.optString("name"))) }
        }.filterNot { it.isEmpty }
        return CombatClear(Game.ZZZ.displayName, THRESHOLD, current = current, rooms = rooms, scoreLabel = thresholdScore(brief))
    }

    private fun annihilationList(d: JSONObject): List<JSONObject> =
        d.optJSONArray("list")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

    // shortcut: 만점을 몰라 진행 막대 없이 별 합계만 보인다.
    private fun annihilationMode(d: JSONObject, server: String): CombatMode {
        val list = annihilationList(d)
        val stars = list.sumOf { it.optInt("star") }
        return CombatMode(
            Game.ZZZ.displayName, ANNIHILATION, stars = stars,
            detail = if (list.isNotEmpty()) dayRange(d.optJSONObject("start_time"), d.optJSONObject("end_time")) else "이번 기간 미도전",
            endMillis = d.optJSONObject("end_time")?.let { hsrTimeMillis(it, server) } ?: 0L,
            hasData = list.isNotEmpty(),
            badge = if (list.isNotEmpty()) "★$stars" else "",
        )
    }

    /** 보스마다 한 칸 — 별 · 편성(에이전트만, 봉플러는 안 온다). */
    internal fun annihilationClear(d: JSONObject, current: Boolean): CombatClear {
        val rooms = annihilationList(d).map { c ->
            CombatRoom(name = c.optJSONObject("boss")?.optString("name").orEmpty(), stars = c.optInt("star"), firstHalf = zzzTeam(c.optJSONArray("avatar_list"), null))
        }.filterNot { it.isEmpty }
        return CombatClear(
            Game.ZZZ.displayName, ANNIHILATION,
            season = dayRange(d.optJSONObject("start_time"), d.optJSONObject("end_time")), current = current, rooms = rooms,
        )
    }

    /** 클리어 편성용 — 시유 방어전 이번 · 지난 기간. 둘 다 못 받으면 null(실패). */
    private suspend fun zzzClears(ltuid: String, ltoken: String, uid: String): List<CombatClear>? {
        val server = inferServer("zzz", uid)
        var anyOk = false
        val out = mutableListOf<CombatClear>()
        for ((type, current) in listOf(1 to true, 2 to false)) {
            val d = zzzRecord(ltuid, ltoken, "hadal_info_v2", "role_id=$uid&server=$server&schedule_type=$type") ?: continue
            anyOk = true
            // 편성이 없어도 사유(note)가 있으면 남긴다 — 화면이 그 한 줄을 그린다.
            d.optJSONObject("hadal_info_v2")?.let { hadalClear(it, current) }
                ?.takeIf { it.hasLineup || it.note.isNotBlank() }?.let { out += it }
        }
        // 임계 시뮬레이션 — 상세는 brief 의 void_front_id 가 있어야 받는다.
        for ((type, current) in listOf(1 to true, 2 to false)) {
            val brief = zzzRecord(ltuid, ltoken, THRESHOLD_BRIEF, "uid=$uid&region=$server&schedule_type=$type")
                ?.optJSONObject("void_front_battle_abstract_info_brief") ?: continue
            anyOk = true
            val id = brief.optInt("void_front_id")
            val detail = if (id != 0 && brief.optBoolean("has_ending_record")) {
                zzzRecord(ltuid, ltoken, "void_front_battle_period_detail", "uid=$uid&region=$server&void_front_id=$id&schedule_type=$type")
                    ?.optJSONObject("void_front_battle_detail")
            } else null
            out += thresholdClear(brief, detail, current).orNoRecord()
        }
        for ((type, current) in listOf(1 to true, 2 to false)) {
            val d = zzzRecord(ltuid, ltoken, "holo_boss_detail", "uid=$uid&region=$server&schedule_type=$type") ?: continue
            anyOk = true
            out += annihilationClear(d, current).orNoRecord()
        }
        return out.takeIf { anyOk }
    }

    /**
     * 시유 방어전 한 기간 → 클리어 편성. 상세는 4층 · 5층만 온다(1~3층은 통과 층 수뿐).
     * 5층은 **방 3개**(방마다 평가 · 점수, 편성 하나), 4층은 **전반 · 후반** 편성 둘에 평가 하나다.
     * `fitfh_layer_detail` 은 API 쪽 오타를 그대로 쓴다.
     */
    private fun hadalClear(h: JSONObject, current: Boolean): CombatClear {
        val rooms = mutableListOf<CombatRoom>()
        h.optJSONObject("fitfh_layer_detail")?.optJSONArray("layer_challenge_info_list")?.let { list ->
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val score = o.optInt("score")
                rooms += CombatRoom(
                    name = "5층 ${i + 1}번 스테이지",   // 인게임 표기(방 = 스테이지)에 맞춘다
                    rating = o.optString("rating"),
                    detail = if (score > 0) "${thousands(score)} / ${thousands(o.optInt("max_score"))}점" else "",
                    firstHalf = zzzTeam(o.optJSONArray("avatar_list"), o.optJSONObject("buddy")),
                )
            }
        }
        h.optJSONObject("fourth_layer_detail")?.let { f ->
            val list = f.optJSONArray("layer_challenge_info_list")
            val first = list?.optJSONObject(0)
            val second = list?.optJSONObject(1)
            rooms += CombatRoom(
                name = "4층",
                rating = f.optString("rating"),
                firstHalf = zzzTeam(first?.optJSONArray("avatar_list"), first?.optJSONObject("buddy")),
                secondHalf = zzzTeam(second?.optJSONArray("avatar_list"), second?.optJSONObject("buddy")),
            )
        }
        val b = h.optJSONObject("brief")
        val score = b?.optInt("score") ?: 0
        val scoreLabel = if (score > 0) {
            listOfNotNull(b?.optString("rating")?.ifBlank { null }, "${thousands(score)} / ${thousands(b?.optInt("max_score") ?: 0)}점")
                .joinToString(" · ")
        } else ""
        // 1~3층은 API 가 편성을 주지 않는다(통과 층 수만) — 말없이 빠져 있으면 누락처럼 보여 한 줄로 밝힌다.
        val layers = b?.optInt("cur_period_zone_layer_count") ?: 0
        val passed = minOf(layers, 3)
        val lineups = rooms.filterNot { it.isEmpty }
        val note = when {
            // 편성이 한 층도 안 왔다 — 4 · 5층 상세가 둘 다 null 인 응답(10/6 실측: 통과 4층인데도 null 이었다).
            lineups.isEmpty() && layers > 0 -> "${layers}층 통과 · HoYoLAB 이 편성을 주지 않았어요"
            lineups.isEmpty() -> noRecordNote(current)
            passed > 0 -> "1~${passed}층 통과 · HoYoLAB 이 이 층들의 편성은 주지 않아요"
            else -> ""
        }
        return CombatClear(
            Game.ZZZ.displayName, "시유 방어전", season = periodLabel(h), current = current,
            rooms = lineups, scoreLabel = scoreLabel, note = note,
        )
    }

    /** 받아 왔지만 편성이 없는 기간의 안내 — 화면이 층 목록 자리에 그린다([CombatClear.hasLineup]). */
    private fun noRecordNote(current: Boolean): String =
        if (current) "이번 기간에는 도전하지 않았어요" else "지난 기간에는 도전하지 않았어요"

    /** 편성이 없으면 '기록 없음' 자리표로 바꾼다 — 버리면 그 모드(하나뿐이면 게임째)가 목록에서 사라진다. */
    private fun CombatClear.orNoRecord(): CombatClear =
        if (hasLineup) this else copy(rooms = emptyList(), note = note.ifBlank { noRecordNote(current) })

    /** 에이전트 3명 + 뱅부(있으면 끝에). 등급은 "S"/"A" 문자열로 온다. */
    /**
     * 젠레스 초상은 원본이 커서(role_square 304×372 PNG ≈ 167KB — 원신 · 스타레일 아이콘의 2배 이상)
     * 클리어 편성에서 젠레스만 한 박자 늦게 떴다(9/29 지적). 같은 CDN 이 축소 · WebP 변환을 받아 주므로
     * 200px WebP(≈13KB)로 받는다. 이미 쿼리가 붙은 주소는 건드리지 않는다.
     */
    private fun zzzIcon(url: String): String =
        if (url.isBlank() || '?' in url) url else "$url?x-oss-process=image/resize,w_200/format,webp"

    private fun zzzTeam(avatars: JSONArray?, buddy: JSONObject?): List<CombatAvatar> = buildList {
        for (i in 0 until (avatars?.length() ?: 0)) {
            val a = avatars?.optJSONObject(i) ?: continue
            val id = a.optInt("id")
            if (id == 0) continue
            add(CombatAvatar(id, iconUrl = zzzIcon(a.optString("role_square_url")), level = a.optInt("level"), rarity = zzzRarity(a.optString("rarity"))))
        }
        buddy?.let { b ->
            val id = b.optInt("id")
            if (id != 0) add(CombatAvatar(id, iconUrl = zzzIcon(b.optString("bangboo_rectangle_url")), level = b.optInt("level"), rarity = zzzRarity(b.optString("rarity")), isBuddy = true))
        }
    }

    private fun zzzRarity(r: String): Int = when (r) { "S" -> 5; "A" -> 4; "B" -> 3; else -> 0 }

    /** "9/18~10/2" — 기간 시작 · 끝(서버가 준 연월일 그대로). */
    private fun periodLabel(h: JSONObject): String = dayRange(h.optJSONObject("hadal_begin_time"), h.optJSONObject("hadal_end_time"))

    private fun dayRange(b: JSONObject?, e: JSONObject?): String =
        if (b == null || e == null) "" else "${b.optInt("month")}/${b.optInt("day")}~${e.optInt("month")}/${e.optInt("day")}"

    private fun thousands(n: Int): String = com.gatcha.log.util.num(n)   // 천 단위 콤마 — 공용 한 벌

    /**
     * 상위 % — API 는 만분율 정수로 준다(1559 → 15.59%). 실측 한 건으로 잡은 단위라 추정이다.
     * ponytail: 단위가 틀렸으면 이 한 곳만 고치면 된다.
     */
    private fun percentLabel(v: Int): String = "${v / 100}.${(v % 100).toString().padStart(2, '0')}%"

    /** 위험 구역 만점 — 보스 3마리 × 3별. */
    private const val DEADLY_ASSAULT_MAX_STARS = 9

    /**
     * 객체의 키 구조를 [maxDepth] 단계까지 — 하위 객체는 {…}, 객체 배열은 첫 원소의 키를 [n개 …] 로.
     * 짧은 문자열 · 숫자 값은 `키=값` 으로 붙인다(평가 등급 · 층 번호 같은 값의 모양을 보려고).
     */
    private fun describeKeys(o: JSONObject, depth: Int = 0, maxDepth: Int = 1): String {
        val parts = mutableListOf<String>()
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            val child = o.optJSONObject(k)
            val arr = o.optJSONArray(k)
            parts += when {
                child != null && depth < maxDepth -> "$k{${describeKeys(child, depth + 1, maxDepth)}}"
                arr != null -> {
                    val first = if (arr.length() > 0) arr.optJSONObject(0) else null
                    if (first != null && depth < maxDepth) "$k[${arr.length()}개 ${describeKeys(first, depth + 1, maxDepth)}]" else "$k[${arr.length()}]"
                }
                else -> o.optString(k).let { v -> if (v.length in 1..12 && !v.startsWith("http")) "$k=$v" else k }
            }
        }
        return parts.joinToString(", ")
    }

    /**
     * @param onBasic 1단계(보유 목록)가 오면 **에이전트별 상세를 기다리지 않고** 그 항목들을 건넨다(27.51.1).
     *   상세는 서버가 다건 조회를 거부해 1명당 1요청이라, 50명이면 50건이 다 끝나야 했다.
     */
    suspend fun fetchZzzAvatars(
        ltuid: String, ltoken: String, uid: String, onBasic: ((List<JSONObject>) -> Unit)? = null,
    ): ZzzAvatars {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return ZzzAvatars(null, "HoYoLAB 연동이 필요해요")
        val server = inferServer("zzz", uid)
        // 1) basic → 보유 에이전트 id (실패 retcode 로 사유 분기)
        val ids = mutableListOf<Int>()
        val basicById = HashMap<Int, JSONObject>()
        var basicHttp = -1
        var basicRc = -999
        // 요청은 runCatching 밖 — 취소까지 삼키면 "연결 실패" 문구로 답한다.
        val q = "lang=ko-kr&role_id=$uid&server=$server"
        val r = Net.get("https://sg-public-api.hoyolab.com/event/game_record_zzz/api/zzz/avatar/basic?$q", zzzHeaders(ltuid, ltoken, q, "avatar/basic"))
        basicHttp = r.code
        runCatching {
            val j = JSONObject(r.body)
            basicRc = j.optInt("retcode", -999)
            if (basicRc == 0) j.optJSONObject("data")?.optJSONArray("avatar_list")?.let { l ->
                val items = (0 until l.length()).mapNotNull { l.optJSONObject(it) }.filter { it.optInt("id") != 0 }
                items.forEach { ids.add(it.optInt("id")); basicById[it.optInt("id")] = it }
                if (items.isNotEmpty()) runCatching { onBasic?.invoke(items) }
            }
        }
        if (ids.isEmpty()) return ZzzAvatars(null, zzzMsg(basicHttp, basicRc))
        // 2) info — id_list 다건은 -400005 → 에이전트별 단건 병합. 호출량 제어: **동시 4건**.
        //
        // ⚠️ 예전엔 `ids.chunked(4)` 를 for 로 돌며 청크마다 `awaitAll` 했다. 동시 4건이라는 목표는
        // 같지만 **청크가 배리어**라, 4건 중 하나가 느리면 나머지 3개 자리가 그 요청이 끝날 때까지
        // 논다. 에이전트가 50명이면 배리어를 13번 넘고, 한 번의 비용이 '4건 중 최댓값'이라
        // 지연이 최악값 13개의 합으로 쌓였다 — '내 캐릭터'가 느리던 가장 큰 원인.
        //
        // 세마포어로 바꾸면 **끝나는 즉시 다음 것이 들어간다.** 서버가 보는 동시 요청 수는 그대로 4다.
        val gate = Semaphore(4)
        val details = coroutineScope {
            ids.map { id -> async { gate.withPermit { fetchZzzOne(ltuid, ltoken, uid, server, id) } } }.awaitAll()
        }
        if (details.all { it == null }) return ZzzAvatars(null, "젠레스 상세를 불러오지 못했어요. 잠시 후 다시 시도해주세요")
        // **상세를 못 받은 에이전트는 기본 정보로 남긴다**(27.52.0). 예전엔 버렸다 — 50명 중 10건이 실패하면 먼저 그려진
        // 50명이 40명으로 줄고 그대로 캐시됐다. 누가 빠졌는지는 [ZzzAvatars.missing] 으로 알린다.
        val missing = HashSet<Int>()
        val agents = ids.mapIndexedNotNull { i, id -> details[i] ?: basicById[id]?.also { missing += id } }
        return ZzzAvatars(agents, missing = missing)
    }

    private suspend fun fetchZzzOne(ltuid: String, ltoken: String, uid: String, server: String, id: Int): JSONObject? {
        val q = "id_list[]=$id&lang=ko-kr&role_id=$uid&server=$server"
        val body = Net.get("https://sg-public-api.hoyolab.com/event/game_record_zzz/api/zzz/avatar/info?$q", zzzHeaders(ltuid, ltoken, q, "avatar/info")).body
        return runCatching {
            val j = JSONObject(body)
            if (j.optInt("retcode", -1) == 0) j.optJSONObject("data")?.optJSONArray("avatar_list")?.optJSONObject(0) else null
        }.getOrNull()
    }

    // ----------------------------------------------------------------- 원신 보유 캐릭터(character/list+detail, POST)
    /**
     * 원신 보유 전체 캐릭터 상세(HoYoLAB). list 로 id 수집 → detail 로 스탯·무기·성유물.
     * POST 라 DS 서명에 body 포함. 본인 계정 한정. 비연동/실패 시 null → Enka 쇼케이스 폴백.
     */
    /**
     * @param onList 1단계(보유 목록)가 오면 **상세를 기다리지 않고** 그 배열을 건넨다 — 화면이 목록부터 그리게 한다(27.51.1).
     *   상세(2단계)는 보유 전원의 스탯 · 무기 · 성유물을 한 번에 받아 훨씬 무겁다.
     */
    suspend fun fetchGenshinCharDetail(
        ltuid: String, ltoken: String, uid: String, onList: ((JSONArray) -> Unit)? = null,
    ): JSONObject? {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return null
        val server = inferServer("genshin", uid)
        fun headersFor(body: String) = recordHeaders(cookieV2(ltuid, ltoken), "", body)
            .put("Content-Type", "application/json")
            .build()
        // 1) 보유 캐릭터 id 목록
        val listBody = "{\"role_id\":\"$uid\",\"server\":\"$server\"}"
        val ids = mutableListOf<Int>()
        // 요청은 runCatching 밖 — 취소까지 삼키면 실패(null)로 답한다.
        val listRes = Net.post("https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/character/list", headersFor(listBody), listBody).body
        runCatching {
            val j = JSONObject(listRes)
            if (j.optInt("retcode", -1) == 0) j.optJSONObject("data")?.optJSONArray("list")?.let { l ->
                for (i in 0 until l.length()) {
                    val id = l.optJSONObject(i)?.optInt("id") ?: 0
                    if (id != 0) ids.add(id)
                }
                if (ids.isNotEmpty()) runCatching { onList?.invoke(l) }
            }
        }
        if (ids.isEmpty()) return null
        // 2) 상세(스탯·무기·성유물 + property_map)
        val detailBody = "{\"character_ids\":[${ids.joinToString(",")}],\"role_id\":\"$uid\",\"server\":\"$server\"}"
        val detailRes = Net.post("https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/character/detail", headersFor(detailBody), detailBody).body
        return runCatching {
            val j = JSONObject(detailRes)
            if (j.optInt("retcode", -1) == 0) j.optJSONObject("data") else null
        }.getOrNull()
    }

    // ----------------------------------------------------------------- 월간 수입 일지
    /** 게임별 일지 엔드포인트 + 재화 필드. 동일 응답 구조(month_data.current_*)를 공유하는 게임만. */
    /** data_month 정규화 — YYYYMM(예: 202607)이면 월(7)만, 이미 월(1~12)이면 그대로. */
    private fun normalizeLedgerMonth(raw: Int): Int = if (raw > 12) raw % 100 else raw

    private data class LedgerSpec(
        val endpoint: String,
        val premiumField: String,   // 예: "current_primogems"
        val premiumLabel: String,
        val goldField: String?,     // null 이면 골드 없음
        val goldLabel: String,
    )

    // 응답 구조(month_data.current_*)를 공유하는 게임들. 스타레일도 같은 구조다 — 예전엔 "ltoken 인증 거부(-100)"
    // 라는 이유로 빼뒀는데, 실제 원인은 **재구성 쿠키에 v2 신원(account_mid_v2·cookie_token_v2)이 없는 것**이었다.
    // 선물코드 교환(redeemCode)이 이미 같은 이유로 로그인 WebView 가 캡처한 원본 쿠키를 쓰고 있다.
    private val LEDGER = mapOf(
        "genshin" to LedgerSpec(
            "https://sg-hk4e-api.hoyolab.com/event/ysledgeros/month_info",
            "current_primogems", "원석", "current_mora", "모라",
        ),
        "hsr" to LedgerSpec(
            "https://sg-public-api.hoyolab.com/event/srledger/month_info",
            "current_hcoin", "성옥", "current_rails_pass", "성궤 통행증",
        ),
    )

    /**
     * 이번 달 재화 수입 통계. 원신=여행자의 일지, 스타레일=개척 월력, 젠레스=폴리크롬 일지(별도 shape).
     *
     * 인증은 **후보를 순서대로 시도**한다:
     *  1순위 [webCookie] — 로그인 WebView 가 캡처한 브라우저 원본 쿠키(account_mid_v2·cookie_token_v2 포함).
     *  2순위 재구성 쿠키(ltuid/ltoken + account_id_v2) — 구버전 연동으로 원본 쿠키가 없는 경우.
     * 스타레일은 1순위가 아니면 -100 으로 거부된다. 원신·젠레스는 어느 쪽이든 통과하므로 순서가 무해하다.
     *
     * 응답이 비거나 모든 후보가 실패하면 null → 호출부에서 무시(해당 게임 카드 미표시).
     */
    suspend fun getMonthlyLedger(ltuid: String, ltoken: String, webCookie: String, gameKey: String, uid: String): MonthlyLedger? {
        if (gameKey == "zzz") return getZzzLedger(ltuid, ltoken, uid)
        val spec = LEDGER[gameKey] ?: return null
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return null

        val region = inferServer(gameKey, uid)
        val query = "month=&lang=ko-kr&region=$region&uid=$uid" // month 비우면 이번 달

        val cookies = listOfNotNull(
            webCookie.takeIf { it.isNotBlank() },
            cookieFull(ltuid, ltoken) + " account_id=$ltuid; account_id_v2=$ltuid;",
        )
        for (cookie in cookies) {
            val headers = HoyoHeaders()
                .withCookie(cookie)
                .withDS(query)
                .withRpc(5)
                .withUserAgent(UA_WEB)
                .build()

            var code = -999
            // 원장은 쿠키 후보를 차례로 시도한다 — 첫 후보(webCookie)의 cookie_token 만 만료돼도 -1071 이 오는데,
            // 다음 후보로는 성공한다. 그걸 전역 "연동 만료" 로 올리면 멀쩡한 연동을 만료라고 알린다.
            val ledger = Net.get("${spec.endpoint}?$query", headers).parse<MonthlyLedger?>(
                reportAuth = false,
                onNetwork = { null },
                onParse = { null },
            ) { retcode, _, json ->
                code = retcode
                if (retcode != 0) return@parse null
                val data = json.getJSONObject("data")
                val md = data.optJSONObject("month_data") ?: return@parse null

                val lastField = "last_" + spec.premiumField.removePrefix("current_")
                val breakdown = md.optJSONArray("group_by")?.let { arr ->
                    (0 until arr.length()).mapNotNull { j ->
                        val o = arr.optJSONObject(j) ?: return@mapNotNull null
                        // 수입 항목명이 게임마다 다른 필드에 담겨 온다:
                        //   원신    action="모험"          (한국어, action_name 없음)
                        //   스타레일 action="abyss_reward" (영어 키) · action_name="망각의 정원 보상" (한국어)
                        // action 만 읽으면 스타레일이 영어 키로 노출된다. 한국어를 담은 쪽을 우선한다.
                        val label = o.optString("action_name").ifBlank { o.optString("action") }
                        LedgerEntry(label, o.optLong("num"), o.optInt("percent"))
                    }
                }.orEmpty()

                MonthlyLedger(
                    game = gameFor(gameKey).displayName,
                    // 원신 data_month=7(월) · 스타레일 data_month=202607(YYYYMM). YYYYMM 이면 월만 뽑는다.
                    month = normalizeLedgerMonth(data.optInt("data_month")),
                    premium = md.optLong(spec.premiumField),
                    premiumLabel = spec.premiumLabel,
                    premiumLastMonth = md.optLong(lastField),
                    gold = spec.goldField?.let { md.optLong(it) } ?: 0L,
                    goldLabel = spec.goldLabel,
                    breakdown = breakdown.sortedByDescending { it.num },
                )
            }
            if (ledger != null) return ledger
            // 인증 거부(-100/-1071)면 다음 쿠키 후보로. 그 외 오류는 재시도해도 같은 답이 온다.
            if (code != -100 && code != -1071) return null
        }
        return null
    }

    /** 젠레스 폴리크롬 일지 (nap_ledger). month_data.list[] + income_components[] 의 별도 shape. */
    private suspend fun getZzzLedger(ltuid: String, ltoken: String, uid: String): MonthlyLedger? {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return null
        val region = inferServer("zzz", uid)
        val query = "lang=ko-kr&month=&region=$region&uid=$uid"
        val headers = recordHeaders(cookieFull(ltuid, ltoken), query).build()
        return Net.get("https://sg-public-api.hoyolab.com/event/nap_ledger/month_info?$query", headers).parse<MonthlyLedger?>(
            reportAuth = false,
            onNetwork = { null },
            onParse = { null },
        ) { retcode, _, json ->
            if (retcode != 0) return@parse null
            val data = json.getJSONObject("data")
            val md = data.optJSONObject("month_data") ?: return@parse null

            var premium = 0L
            var premiumLabel = "폴리크롬"
            md.optJSONArray("list")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("data_type") == "PolychromesData") {
                        premium = o.optLong("count")
                        premiumLabel = o.optString("data_name").ifBlank { "폴리크롬" }
                    }
                }
            }
            val breakdown = md.optJSONArray("income_components")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    LedgerEntry(zzzIncomeLabel(o.optString("action")), o.optLong("num"), o.optInt("percent"))
                }
            }.orEmpty()
            MonthlyLedger(
                game = gameFor("zzz").displayName,
                month = data.optString("data_month").takeLast(2).toIntOrNull() ?: 0, // "202605" → 5
                premium = premium,
                premiumLabel = premiumLabel,
                breakdown = breakdown.sortedByDescending { it.num },
            )
        }
    }

    /** nap_ledger income_components 액션 키 → KR 라벨 (API가 키만 줘서 앱 매핑). */
    private fun zzzIncomeLabel(action: String): String = when (action) {
        "shiyu_rewards" -> "시들지 않는 전쟁"
        "daily_activity_rewards" -> "일일 활동"
        "mail_rewards" -> "우편"
        "hollow_rewards" -> "공동 작전"
        "event_rewards" -> "이벤트"
        "growth_rewards" -> "성장 보상"
        "other_rewards" -> "기타"
        else -> action
    }

    // ----------------------------------------------------------------- 전투 콘텐츠 진행도
    /**
     * 전투 콘텐츠 진행도. game_record 계열은 x-rpc-client_type=2 필수(5는 HSR/ZZZ 거부).
     * 모드 명칭은 인게임 공식 KR (API는 시즌명만 줌). ZZZ 전투는 엔드포인트 미해결 → 제외.
     */
    suspend fun getCombat(ltuid: String, ltoken: String, gameKey: String, uid: String): List<CombatMode> {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return emptyList()
        if (gameKey == "zzz") return zzzCombat(ltuid, ltoken, uid)
        val server = inferServer(gameKey, uid)
        val cookie = "ltuid_v2=$ltuid; ltoken_v2=$ltoken; ltuid=$ltuid; ltoken=$ltoken;"
        suspend fun fetch(base: String, query: String): JSONObject? = recordData(cookie, base, query)
        val game = gameFor(gameKey).displayName
        return when (gameKey) {
            "genshin" -> buildList {
                fetch("https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/spiralAbyss", "role_id=$uid&schedule_type=1&server=$server")?.let { d ->
                    var stars = 0
                    d.optJSONArray("floors")?.let { f -> for (i in 0 until f.length()) stars += f.optJSONObject(i)?.optInt("star") ?: 0 }
                    val battles = d.optInt("total_battle_times")
                    add(CombatMode(game, "나선 비경", stars, 36,
                        detail = "최고 ${d.optString("max_floor").ifBlank { "-" }} · 승 ${d.optInt("total_win_times")}/$battles",
                        endMillis = d.optString("end_time").toLongOrNull()?.times(1000) ?: 0L,
                        hasData = battles > 0))
                }
                fetch("https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/role_combat", "need_detail=true&role_id=$uid&server=$server")?.let { d ->
                    // data[0] = 현재 기간 (미도전이면 has_data=false)
                    val cur = d.optJSONArray("data")?.optJSONObject(0)
                    val has = cur?.optBoolean("has_data") == true
                    val stat = cur?.optJSONObject("stat")
                    add(CombatMode(game, "현실 속 환상극",
                        stars = if (has) stat?.optInt("medal_num") ?: 0 else 0, maxStars = 0,
                        detail = if (has) "최고 ${stat?.optInt("max_round_id")}막" else "이번 기간 미도전",
                        endMillis = cur?.optJSONObject("schedule")?.optString("end_time")?.toLongOrNull()?.times(1000) ?: 0L,
                        hasData = has))
                }
                fetch(HARD_CHALLENGE_URL, "need_detail=true&role_id=$uid&server=$server")?.let { add(hardChallengeMode(game, it)) }
            }
            "hsr" -> buildList {
                fetch("https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/challenge","role_id=$uid&schedule_type=1&server=$server")?.let { add(hsrMode(game, "혼돈의 기억", it, MOC_MAX_STARS, server)) }
                fetch("https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/challenge_story", "need_all=true&role_id=$uid&schedule_type=1&server=$server")?.let { add(hsrMode(game, "허구 이야기", it, 12, server)) }
                fetch("https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/challenge_boss", "need_all=true&role_id=$uid&schedule_type=1&server=$server")?.let { add(hsrMode(game, "종말의 환영", it, 12, server)) }
                fetch("https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/challenge_peak", "need_all=true&role_id=$uid&schedule_type=1&server=$server")?.let { add(peakMode(game, it, server)) }
                fetch(GRID_FIGHT_URL, "need_all=true&role_id=$uid&schedule_type=1&server=$server")?.let { add(gridFightMode(game, it)) }
            }
            else -> emptyList()
        }
    }

    // ----------------------------------------------------------------- 계정 통계(index)
    /**
     * 활동 일수 · 업적 · 보유 캐릭터 수. 실패 · 미연동이면 null.
     * 키 이름이 게임마다 다르다 — genshin.py 모델 기준(2026-11-20).
     * shortcut: 실응답으로 확인하지 않았다. 실제 응답을 받으면 픽스처로 바꾼다.
     */
    suspend fun getAccountStats(ltuid: String, ltoken: String, gameKey: String, uid: String): AccountStats? {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return null
        val q = "role_id=$uid&server=${inferServer(gameKey, uid)}"
        val cookie = "ltuid_v2=$ltuid; ltoken_v2=$ltoken; ltuid=$ltuid; ltoken=$ltoken;"
        val data = when (gameKey) {
            "genshin" -> recordData(cookie, "https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/index", "avatar_list_type=0&$q")
            "hsr" -> recordData(cookie, "https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/index", q)
            "zzz" -> zzzRecord(ltuid, ltoken, "index", q)
            else -> null
        } ?: return null
        return accountStats(gameFor(gameKey).displayName, data)
    }

    internal fun accountStats(game: String, d: JSONObject): AccountStats? {
        val s = d.optJSONObject("stats") ?: return null
        fun pick(vararg keys: String) = keys.firstNotNullOfOrNull { k -> s.optInt(k, -1).takeIf { it >= 0 } } ?: 0
        return AccountStats(
            game,
            activeDays = pick("active_day_number", "active_days"),
            achievements = pick("achievement_number", "achievement_num", "achievement_count"),
            characters = pick("avatar_number", "avatar_num"),
        )
    }

    // ----------------------------------------------------------------- 엔드 콘텐츠 클리어 상세
    /**
     * **어떤 캐릭터로 깼는지** — 층·간별 편성. 이번 시즌(schedule_type=1)과 지난 시즌(=2)을 함께 받는다.
     *
     * [getCombat] 이 쓰는 것과 **같은 엔드포인트**다. 응답에 층별 투입 캐릭터가 이미 들어 있는데
     * 그쪽은 별 개수만 뽑고 버렸다. 요약과 상세를 한 번에 만들지 않고 따로 두는 이유는,
     * 상세는 지난 시즌까지 두 배로 받아야 해서 홈·게임정보 진입마다 부를 게 못 되기 때문이다.
     *
     * ZZZ 는 [getCombat] 과 마찬가지로 제외 — 엔드포인트가 다르고 challenge 헤더가 따로 필요하다.
     */
    /** null = 요청이 하나도 성공하지 못함(네트워크·인증). 빈 목록은 '정말 기록이 없다'. */
    suspend fun getCombatClears(ltuid: String, ltoken: String, gameKey: String, uid: String): List<CombatClear>? {
        if (ltuid.isBlank() || ltoken.isBlank() || uid.isBlank()) return emptyList()
        if (gameKey == "zzz") return zzzClears(ltuid, ltoken, uid)
        var anyOk = false
        val server = inferServer(gameKey, uid)
        val cookie = "ltuid_v2=$ltuid; ltoken_v2=$ltoken; ltuid=$ltuid; ltoken=$ltoken;"
        suspend fun fetch(base: String, query: String): JSONObject? = recordData(cookie, base, query)?.also { anyOk = true }
        val game = gameFor(gameKey).displayName
        // 시즌 2개(이번·지난)를 순차로 받는다. 병렬로 붙이면 HoYoLAB 이 레이트리밋을 걸어 통째로 비는 편이다.
        val schedules = listOf(1 to true, 2 to false)
        return when (gameKey) {
            "genshin" -> buildList {
                schedules.forEach { (type, current) ->
                    fetch(
                        "https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/spiralAbyss",
                        "role_id=$uid&schedule_type=$type&server=$server",
                    )?.let { add(abyssClear(game, it, current)) }
                }
                // 환상극은 지난 기간을 schedule_type 으로 나누지 않는다 — data 배열에 함께 온다.
                fetch(
                    "https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/role_combat",
                    "need_detail=true&role_id=$uid&server=$server",
                )?.let { d ->
                    val arr = d.optJSONArray("data")
                    for (i in 0 until (arr?.length() ?: 0)) {
                        arr?.optJSONObject(i)?.let { add(roleCombatClear(game, it, current = i == 0)) }
                    }
                }
                // 지맥 제압전도 지난 기간을 data 배열에 함께 준다.
                fetch(HARD_CHALLENGE_URL, "need_detail=true&role_id=$uid&server=$server")?.let { addAll(hardChallengeClears(game, it)) }
            }
            "hsr" -> buildList {
                val modes = listOf(
                    "challenge" to "혼돈의 기억",
                    "challenge_story" to "허구 이야기",
                    "challenge_boss" to "종말의 환영",
                )
                modes.forEach { (path, name) ->
                    schedules.forEach { (type, current) ->
                        fetch(
                            "https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/$path",
                            "need_all=true&role_id=$uid&schedule_type=$type&server=$server",
                        )?.let { add(hsrClear(game, name, it, current, starMax = if (path == "challenge") 3 else 0)) }
                    }
                }
                // 이상 중재는 schedule_type=2 가 없다 — 3 한 번에 최근 시즌 여럿이 온다.
                fetch(
                    "https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/challenge_peak",
                    "need_all=true&role_id=$uid&schedule_type=3&server=$server",
                )?.let { addAll(peakClears(game, it)) }
                // 화폐전쟁은 시즌으로 나뉘지 않은 최근 판 기록만 온다 — 카드 하나.
                fetch(GRID_FIGHT_URL, "need_all=true&role_id=$uid&schedule_type=1&server=$server")?.let { add(gridFightClear(game, it)) }
            }
            else -> emptyList<CombatClear>()
        }.map { it.orNoRecord() }.takeIf { anyOk }
    }

    /** 나선 비경: floors[] → levels[] → battles[](1=상반, 2=하반). */
    private fun abyssClear(game: String, d: JSONObject, current: Boolean): CombatClear {
        val rooms = mutableListOf<CombatRoom>()
        var last = 0L   // 히어로 「마지막 기록」 — 간마다 받은 시각의 최댓값
        val floors = d.optJSONArray("floors")
        for (fi in 0 until (floors?.length() ?: 0)) {
            val floor = floors?.optJSONObject(fi) ?: continue
            val levels = floor.optJSONArray("levels")
            for (li in 0 until (levels?.length() ?: 0)) {
                val level = levels?.optJSONObject(li) ?: continue
                val halves = level.optJSONArray("battles")
                var first = emptyList<CombatAvatar>()
                var second = emptyList<CombatAvatar>()
                var stamp = 0L
                for (bi in 0 until (halves?.length() ?: 0)) {
                    val b = halves?.optJSONObject(bi) ?: continue
                    val team = avatars(b.optJSONArray("avatars"))
                    if (b.optInt("index") == 2) second = team else first = team
                    stamp = maxOf(stamp, b.optString("timestamp").toLongOrNull() ?: 0L)
                }
                val room = CombatRoom(
                    // 표기를 지어내지 않는다 — HoYoLAB 자신이 `max_floor` 를 "12-3" 으로 주고,
                    // 앱의 전투 진행도 카드도 이미 그 문자열을 그대로 보여준다("최고 12-3").
                    // 여기서만 "12층 3간" 같은 말을 만들면 같은 화면 안에서 표기가 갈린다.
                    name = "${floor.optInt("index")}-${level.optInt("index")}",
                    stars = level.optInt("star"),
                    maxStars = level.optInt("max_star", 3),
                    detail = if (stamp > 0) DateUtil.shortDateTime(stamp * 1000) else "",
                    firstHalf = first,
                    secondHalf = second,
                )
                if (!room.isEmpty) { rooms += room; last = maxOf(last, stamp) }
            }
        }
        return CombatClear(game, "나선 비경", d.optString("start_time").seasonLabel(), current, rooms, lastMillis = last * 1000)
    }

    /** 현실 속 환상극: detail.rounds_data[] — 막마다 편성 하나. */
    private fun roleCombatClear(game: String, cur: JSONObject, current: Boolean): CombatClear {
        val rounds = cur.optJSONObject("detail")?.optJSONArray("rounds_data")
        val rooms = mutableListOf<CombatRoom>()
        for (i in 0 until (rounds?.length() ?: 0)) {
            val r = rounds?.optJSONObject(i) ?: continue
            val room = CombatRoom(
                // 전투 진행도 카드가 이미 "최고 4막" 으로 쓰는 표기에 맞춘다.
                name = "${r.optInt("round_id")}막",
                stars = if (r.optBoolean("is_get_medal")) 1 else 0,
                maxStars = 1,
                detail = r.optString("finish_time").takeIf { it.isNotBlank() } ?: "",
                firstHalf = avatars(r.optJSONArray("avatars")),
            )
            if (!room.isEmpty) rooms += room
        }
        val season = cur.optJSONObject("schedule")?.optString("schedule_id").orEmpty()
        return CombatClear(game, "현실 속 환상극", season, current, rooms)
    }

    /**
     * 원신 지맥 제압전(Stygian Onslaught, `hard_challenge`). 별이 없고 **난이도 · 소요 시간**으로 매긴다 —
     * 시유 방어전처럼 CombatMode.badge / CombatClear.scoreLabel / CombatRoom.rating 에 싣는다.
     * `data[]` 한 항목이 한 기간이고 `schedule.is_valid` 가 이번 기간이다. 1인 기록(`single`)만 쓴다.
     * 필드 이름은 genshin.py `HardChallenge` 모델 기준(2026-11-20).
     * shortcut: 실응답으로 확인하지 않았다. 실제 응답을 받으면 픽스처로 바꾸고, 멀티(`mp`)를 보일지 정한다.
     */
    private const val HARD_CHALLENGE_URL = "https://bbs-api-os.hoyolab.com/game_record/app/genshin/api/hard_challenge"
    private const val HARD_CHALLENGE = "지맥 제압전"

    private fun hardChallengeSeasons(d: JSONObject): List<JSONObject> =
        d.optJSONArray("data")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

    private fun hardBest(item: JSONObject?): JSONObject? =
        item?.optJSONObject("single")?.takeIf { it.optBoolean("has_data") }?.optJSONObject("best")

    private fun hardLabel(best: JSONObject?): String =
        best?.let { "난이도 ${it.optInt("difficulty")} · ${it.optInt("second")}초" }.orEmpty()

    private fun hardChallengeMode(game: String, d: JSONObject): CombatMode {
        val seasons = hardChallengeSeasons(d)
        val cur = seasons.firstOrNull { it.optJSONObject("schedule")?.optBoolean("is_valid") == true } ?: seasons.firstOrNull()
        val best = hardBest(cur)
        return CombatMode(
            game, HARD_CHALLENGE,
            detail = if (best != null) "최단 ${best.optInt("second")}초" else "이번 기간 미도전",
            endMillis = cur?.optJSONObject("schedule")?.optString("end_time")?.toLongOrNull()?.times(1000) ?: 0L,
            hasData = best != null,
            badge = best?.let { "난이도 ${it.optInt("difficulty")}" }.orEmpty(),
        )
    }

    /** 이번 기간(is_valid, 없으면 첫 항목)과 그 다음 하나를 지난 기간으로. 다른 모드처럼 2개까지만. */
    internal fun hardChallengeClears(game: String, d: JSONObject): List<CombatClear> {
        val seasons = hardChallengeSeasons(d)
        val cur = seasons.firstOrNull { it.optJSONObject("schedule")?.optBoolean("is_valid") == true } ?: seasons.firstOrNull()
        val past = seasons.firstOrNull { it !== cur }
        return listOfNotNull(cur?.let { hardChallengeClear(game, it, true) }, past?.let { hardChallengeClear(game, it, false) })
    }

    private fun hardChallengeClear(game: String, item: JSONObject, current: Boolean): CombatClear {
        val list = item.optJSONObject("single")?.optJSONArray("challenge")
        val rooms = buildList {
            for (i in 0 until (list?.length() ?: 0)) {
                val c = list?.optJSONObject(i) ?: continue
                add(CombatRoom(name = c.optString("name"), rating = "${c.optInt("second")}초", firstHalf = avatars(c.optJSONArray("teams"))))
            }
        }.filterNot { it.isEmpty }
        return CombatClear(
            game, HARD_CHALLENGE, item.optJSONObject("schedule")?.optString("name").orEmpty(), current, rooms,
            scoreLabel = hardLabel(hardBest(item)),
        )
    }

    /** 스타레일 3종 공통: all_floor_detail[] → node_1 / node_2. */
    /**
     * 스타레일 3종 공통: all_floor_detail[] → node_1 / node_2.
     *
     * [starMax] 는 층당 만점. 혼돈의 기억은 3별이고, 허구 이야기·종말의 환영은 점수 기반이라
     * 층마다 별 수가 다르다(0 을 넘기면 화면이 "★4/3" 같은 엉터리 분모 대신 "★4" 로 그린다).
     *
     * 혼돈의 기억은 스타라이즈 모드가 들어오며 **일반 층 9별 + 스타라이즈 1별 = 10별**이 됐다. 스타라이즈 층은
     * 만점 1, 그 층이 있는 시즌은 총합 만점 10 으로 둔다(예전엔 층당 3 · 시즌 36 고정이라 "★1/3", "35/36" 이 됐다).
     * 스타라이즈가 없는 옛 시즌(지난 시즌 기록)은 층 만점의 합으로 센다.
     */
    private fun hsrClear(game: String, mode: String, d: JSONObject, current: Boolean, starMax: Int): CombatClear {
        val floors = d.optJSONArray("all_floor_detail")
        val rooms = mutableListOf<CombatRoom>()
        for (i in 0 until (floors?.length() ?: 0)) {
            val f = floors?.optJSONObject(i) ?: continue
            val room = CombatRoom(
                name = f.optString("name").ifBlank { "${i + 1}층" },
                stars = f.optInt("star_num"),
                maxStars = if (starMax > 0 && f.optString("name").contains(STARRISE)) 1 else starMax,
                firstHalf = avatars(f.optJSONObject("node_1")?.optJSONArray("avatars")),
                secondHalf = avatars(f.optJSONObject("node_2")?.optJSONArray("avatars")),
            )
            if (!room.isEmpty) rooms += room
        }
        // groups 에는 진행 중 시즌과 지난 시즌이 함께 온다. 지난 시즌 응답에 진행 중 시즌명을 붙이면
        // 카드 제목과 층 이름이 어긋난다("창날과 기사 · 지난 시즌" 인데 층은 "망각과 한풍").
        val groups = d.optJSONArray("groups")?.let { g ->
            (0 until g.length()).mapNotNull { g.optJSONObject(it) }
        }.orEmpty()
        val group = if (current) {
            groups.firstOrNull { it.optString("status") == "Running" } ?: groups.firstOrNull()
        } else {
            groups.firstOrNull { it.optString("status") != "Running" } ?: groups.lastOrNull()
        }
        return CombatClear(
            game, mode, group?.optString("name_mi18n").orEmpty(), current, rooms,
            maxTotal = if (rooms.any { it.name.contains(STARRISE) }) MOC_MAX_STARS else 0,
        )
    }

    /**
     * 스타레일 이상 중재(challenge_peak). 다른 세 모드와 모양이 다르다 — `challenge_peak_records[]` 한 항목이
     * 한 시즌이고, 그 안에 잡몹 기록 여럿(`mob_records`)과 보스 기록 하나(`boss_record`)가 있다.
     * 필드 이름은 genshin.py `AnomalyArbitration` 모델 기준(2026-11-20).
     * shortcut: 실응답으로 확인하지 않았고 만점도 몰라 0(분모 없이 ★N). 실제 응답을 받으면 픽스처로 바꾼다.
     */
    private fun peakRecords(d: JSONObject): List<JSONObject> =
        d.optJSONArray("challenge_peak_records")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

    private fun peakMode(game: String, d: JSONObject, server: String): CombatMode {
        val r = peakRecords(d).firstOrNull()
        val group = r?.optJSONObject("group")
        return CombatMode(
            game, "이상 중재",
            stars = (r?.optInt("boss_stars") ?: 0) + (r?.optInt("mob_stars") ?: 0), maxStars = 0,
            detail = group?.optString("name_mi18n").orEmpty().ifBlank { "기록 없음" },
            endMillis = group?.optJSONObject("end_time")?.let { hsrTimeMillis(it, server) } ?: 0L,
            hasData = r?.optBoolean("has_challenge_record") == true,
        )
    }

    /** 이번 시즌(status=Running, 없으면 첫 항목)과 그 다음 하나를 지난 시즌으로. 다른 모드처럼 2개까지만. */
    internal fun peakClears(game: String, d: JSONObject): List<CombatClear> {
        val records = peakRecords(d)
        val cur = records.firstOrNull { it.optJSONObject("group")?.optString("status") == "Running" } ?: records.firstOrNull()
        val past = records.firstOrNull { it !== cur }
        return listOfNotNull(cur?.let { peakClear(game, it, true) }, past?.let { peakClear(game, it, false) })
    }

    private fun peakClear(game: String, r: JSONObject, current: Boolean): CombatClear {
        val mobNames = r.optJSONArray("mob_infos")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.associate { it.optInt("maze_id") to it.optString("name") }
        }.orEmpty()
        val rooms = buildList {
            val mobs = r.optJSONArray("mob_records")
            for (i in 0 until (mobs?.length() ?: 0)) {
                val m = mobs?.optJSONObject(i) ?: continue
                add(CombatRoom(name = mobNames[m.optInt("maze_id")].orEmpty(), stars = m.optInt("star_num"), firstHalf = avatars(m.optJSONArray("avatars"))))
            }
            r.optJSONObject("boss_record")?.let { b ->
                add(CombatRoom(
                    name = r.optJSONObject("boss_info")?.optString("name_mi18n").orEmpty(),
                    stars = b.optInt("star_num"), firstHalf = avatars(b.optJSONArray("avatars")),
                ))
            }
        }.filterNot { it.isEmpty }
        return CombatClear(game, "이상 중재", r.optJSONObject("group")?.optString("name_mi18n").orEmpty(), current, rooms)
    }

    /**
     * 스타레일 화폐전쟁(`grid_fight`). 2026-11-20 실측(개발자 메뉴 후보 확인 — 공개 라이브러리에는 없다).
     * `grid_fight_brief` 에 주간 점수(`weekly_score_cur/max`) · 등급(`division`) · 시즌 레벨, `grid_fight_archive_list`
     * 에 최근 판(시각 · 평가 · 앞줄 3 / 뒷줄 5 편성)이 온다. 숫자는 전부 문자열로 온다(optInt 가 읽는다).
     * 주간 마감 시각 필드가 없어 D-day · 마감 알림은 없다.
     */
    private const val GRID_FIGHT_URL = "https://bbs-api-os.hoyolab.com/game_record/app/hkrpg/api/grid_fight"
    private const val GRID_FIGHT = "화폐전쟁"

    /** "재물의 창조주 8 · 시즌 레벨 70" */
    private fun gridFightRank(b: JSONObject?): String = listOfNotNull(
        b?.optJSONObject("division")?.optString("name_with_num")?.ifBlank { null },
        b?.optInt("season_level")?.takeIf { it > 0 }?.let { "시즌 레벨 $it" },
    ).joinToString(" · ")

    private fun gridFightMode(game: String, d: JSONObject): CombatMode {
        val b = d.optJSONObject("grid_fight_brief")
        val has = b?.optBoolean("has_played") == true
        return CombatMode(
            game, GRID_FIGHT,
            stars = b?.optInt("weekly_score_cur") ?: 0, maxStars = b?.optInt("weekly_score_max") ?: 0,
            detail = gridFightRank(b).ifBlank { if (has) "" else "기록 없음" },
            hasData = has,
        )
    }

    /** 최근 판마다 한 칸 — 시각 · 평가(A) · 앞줄 / 뒷줄 편성. */
    internal fun gridFightClear(game: String, d: JSONObject): CombatClear {
        val list = d.optJSONArray("grid_fight_archive_list")
        val rooms = buildList {
            for (i in 0 until (list?.length() ?: 0)) {
                val a = list?.optJSONObject(i) ?: continue
                val brief = a.optJSONObject("brief")
                val ts = brief?.optLong("archive_time_ts") ?: 0L
                val lineup = a.optJSONObject("lineup")
                add(CombatRoom(
                    name = if (ts > 0) DateUtil.shortDateTime(ts * 1000) else "${i + 1}",
                    rating = brief?.optString("archive_rank").orEmpty().removePrefix("GridFightArchiveRank"),
                    firstHalf = avatars(lineup?.optJSONArray("front_roles")),
                    secondHalf = avatars(lineup?.optJSONArray("back_roles")),
                    firstLabel = "앞줄", secondLabel = "뒷줄",
                ))
            }
        }.filterNot { it.isEmpty }
        val b = d.optJSONObject("grid_fight_brief")
        val score = b?.optInt("weekly_score_max")?.takeIf { it > 0 }?.let { "주간 ${thousands(b.optInt("weekly_score_cur"))} / ${thousands(it)}" }
        return CombatClear(
            game, GRID_FIGHT, current = true, rooms = rooms,
            scoreLabel = listOfNotNull(b?.optJSONObject("division")?.optString("name_with_num")?.ifBlank { null }, score).joinToString(" · "),
        )
    }

    /** 전투 응답의 avatars 배열 → 모델. 원신·스타레일이 같은 필드명을 쓴다(id·icon·level·rarity). */
    private fun avatars(arr: JSONArray?): List<CombatAvatar> = buildList {
        for (i in 0 until (arr?.length() ?: 0)) {
            val a = arr?.optJSONObject(i) ?: continue
            // 환상극(role_combat)은 필드명이 다르다 — `avatar_id` · `image`. `id` 만 보면
            // 0 으로 읽혀 그 막의 파티원이 통째로 빠졌다.
            val id = a.optInt("id").takeIf { it != 0 } ?: a.optInt("avatar_id")
            if (id == 0) continue
            add(
                CombatAvatar(
                    id = id,
                    iconUrl = a.optString("icon").ifBlank { a.optString("image") },
                    level = a.optInt("level"),
                    rarity = a.optInt("rarity"),
                ),
            )
        }
    }

    /** 나선 비경은 시즌명을 안 주고 시작 시각(epoch 초)만 준다 — "M월 상/하반" 으로 만든다. */
    private fun String.seasonLabel(): String {
        val ms = toLongOrNull()?.times(1000) ?: return ""
        return "${DateUtil.month(ms)}월 ${if (DateUtil.dayOfMonth(ms) < 16) "상반" else "하반"}"
    }

    private fun hsrMode(game: String, name: String, d: JSONObject, max: Int, server: String): CombatMode {
        val group = d.optJSONArray("groups")?.let { g ->
            val list = (0 until g.length()).mapNotNull { g.optJSONObject(it) }
            list.firstOrNull { it.optString("status") == "Running" } ?: list.firstOrNull()
        }
        val season = group?.optString("name_mi18n").orEmpty()
        val end = group?.optJSONObject("end_time")?.let { hsrTimeMillis(it, server) } ?: 0L
        // max_floor 가 시즌명을 이미 포함("연극의 종결•12")하므로 시즌명 중복 표시 안 함
        val detail = d.optString("max_floor").takeIf { it.isNotBlank() }?.let { "최고 $it" }
            ?: season.ifBlank { "기록 없음" }
        return CombatMode(game, name, d.optInt("star_num"), max, detail, end, d.optBoolean("has_data", d.optInt("star_num") > 0))
    }

    /**
     * 스타레일 · 젠레스 위험 구역의 end_time(연/월/일/시/분 객체) → epoch millis.
     *
     * **이 객체는 서버 시각이다**(27.52.0). 예전엔 기기 시간대로 읽어서, 한국(UTC+9)에서는 아시아 서버(UTC+8)의
     * 마감이 1시간 이르게 나왔다. 실제 값으로 확인했다(10/12): 같은 응답 묶음에서 epoch 로 오는 젠레스 시유 방어전은
     * 04:59 KST 인데, 객체로 오는 위험 구역은 03:59 로 저장돼 있었다 — 두 모드는 같은 시각(서버 04:00)에 바뀐다.
     */
    private fun hsrTimeMillis(t: JSONObject, server: String): Long = serverTimeMillis(
        t.optInt("year"), t.optInt("month"), t.optInt("day"), t.optInt("hour"), t.optInt("minute"), server,
    )

    /** 서버 시각(연/월/일/시/분) → epoch millis. 못 읽으면 0. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    internal fun serverTimeMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int, server: String): Long = runCatching {
        kotlinx.datetime.LocalDateTime(year, month, day, hour, minute)
            .toInstant(kotlinx.datetime.UtcOffset(hours = serverUtcOffsetHours(server))).toEpochMilliseconds()
    }.getOrDefault(0L)

    /**
     * 서버 키([inferServer]) → 그 서버의 시간대(UTC 기준 시). 아시아 · 대만/홍콩/마카오 +8, 미주 −5, 유럽 +1 —
     * 게임이 공지하는 서버 시각 그대로다. 아시아는 실제 응답으로 확인했고, 미주 · 유럽은 같은 규칙으로 본 것이다.
     */
    internal fun serverUtcOffsetHours(server: String): Int = when {
        server.endsWith("_usa") || server.endsWith("_us") -> -5
        server.endsWith("_euro") || server.endsWith("_eu") -> 1
        else -> 8
    }

    // ----------------------------------------------------------------- 헬퍼
    private fun gameFor(key: String): Game =
        Game.entries.firstOrNull { it.key == key } ?: Game.GENSHIN

    internal fun inferServer(game: String, uid: String): String {
        val first = uid.firstOrNull()?.toString() ?: ""
        return when (game) {
            "genshin" -> when (first) {
                "6" -> "os_usa"; "7" -> "os_euro"; "9" -> "os_cht"; else -> "os_asia"
            }
            "hsr" -> when (first) {
                "6" -> "prod_official_usa"; "7" -> "prod_official_euro"; "9" -> "prod_official_cht"; else -> "prod_official_asia"
            }
            "zzz" -> when (uid.dropLast(8)) {
                // 젠레스 UID 는 앞자리(끝 8자리를 뺀 부분)가 서버다: 10 미주 · 13 아시아 · 15 유럽 · 17 대만·홍콩·마카오.
                // 예전 표(11=유럽 · 14=대만)는 틀려서 유럽 · 대만 계정이 전부 아시아 서버로 요청해 실패했다.
                "10" -> "prod_gf_us"; "15" -> "prod_gf_eu"; "17" -> "prod_gf_sg"; else -> "prod_gf_jp"
            }
            else -> ""
        }
    }

    private fun makeDS(query: String, body: String = ""): String {
        val t = currentTimeMillis() / 1000
        val r = Random.nextInt(100000, 200000)
        val raw = "salt=$DS_SALT&t=$t&r=$r&b=$body&q=$query"
        // md5Hex 는 com.gatcha.log.util 의 순수 Kotlin 구현 (JVM MessageDigest 와 동일 출력)
        return "$t,$r,${md5Hex(raw)}"
    }

    /** 남은 초 → 가득 차는 시각(epoch millis). 0 이하면 0(이미 가득/미상). */
    private fun fullAt(seconds: Long): Long =
        if (seconds <= 0) 0L else currentTimeMillis() + seconds * 1000

}
