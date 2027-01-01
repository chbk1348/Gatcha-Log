package com.gatcha.log.data

/** HoYoLAB 연동 만료 배너의 글자 — 홈 · 게임 정보 탭 맨 위, Android · iOS 가 같은 값을 그린다. */
data class HoyoLinkAlert(val title: String, val body: String)

/**
 * 지금 띄울 만료 배너. 없으면 null.
 *
 * 토큰이 **두 벌**이라 따로 만료된다 — [tokenExpired] 는 ltoken(출석 · 행동력 · 전투), [redeemExpired] 는
 * 리딤코드 교환에만 쓰는 cookie_token. 뒤쪽만 끊기면 출석은 그대로 된다고 본문에 적는다.
 */
fun hoyoLinkAlertOf(config: HoyolabConfig, tokenExpired: Boolean, redeemExpired: Boolean): HoyoLinkAlert? = when (hoyoLinkStateOf(config, tokenExpired, redeemExpired)) {
    HoyoLinkState.EXPIRED -> HoyoLinkAlert("HoYoLAB 연동이 만료되었어요", "다시 연동할 때까지 출석 · 행동력 · 리딤코드를 쓸 수 없어요")
    HoyoLinkState.REDEEM_EXPIRED -> HoyoLinkAlert("HoYoLAB 연동이 끊겼어요", "출석은 그대로 돼요. 리딤코드를 받으려면 다시 연동해 주세요")
    else -> null
}

enum class HoyoLinkState { LINKED, REDEEM_EXPIRED, EXPIRED, NOT_LINKED }

fun hoyoLinkStateOf(config: HoyolabConfig, tokenExpired: Boolean, redeemExpired: Boolean): HoyoLinkState = when {
    !config.isLinked -> HoyoLinkState.NOT_LINKED
    tokenExpired -> HoyoLinkState.EXPIRED
    redeemExpired -> HoyoLinkState.REDEEM_EXPIRED
    else -> HoyoLinkState.LINKED
}

/** 연동 페이지 맨 위 상태 — [gameCount] 는 「게임」 제목 오른쪽 글자(연동 전이면 null). */
data class HoyoLinkStatus(val state: HoyoLinkState, val title: String, val body: String, val gameCount: String?)

/** HoYoLAB 연동 페이지(12/29 시안 A + C)의 글자 — Android · iOS 가 같은 값을 그린다. */
object HoyoLinkPage {

    /** UID 를 찾은 게임에서 되는 일. */
    val features: List<String> = listOf("출석", "실시간 재화", "전투 기록")

    val notes: List<String> = listOf(
        "비공식 연동이에요. 토큰은 이 기기에만 저장되고 백업 · 동기화되지 않아요.",
        "게임 UID 만 계정에 동기화돼요. 새 기기에서는 다시 로그인해 주세요.",
        "토큰은 개인 정보예요. 다른 사람과 공유하지 마세요.",
    )

    const val DISCONNECT_TITLE = "HoYoLAB 연결을 해제할까요?"
    const val DISCONNECT_BODY = "출석 · 실시간 재화 · 리딤코드 교환이 멈추고, 이 기기에 저장한 토큰을 지워요. 지출 기록은 그대로 남아요."

    fun status(config: HoyolabConfig, tokenExpired: Boolean, redeemExpired: Boolean): HoyoLinkStatus {
        val count = config.linkedUids.size
        return when (val state = hoyoLinkStateOf(config, tokenExpired, redeemExpired)) {
            HoyoLinkState.LINKED -> HoyoLinkStatus(
                state, "연동돼 있어요",
                // ltuid · ltoken 만 직접 넣으면 교환용 쿠키가 없다 — 교환까지 된다고 적지 않는다.
                if (config.cookieToken.isBlank() && config.webCookie.isBlank()) "리딤코드 교환은 로그인으로 연동해야 쓸 수 있어요" else "리딤코드 교환까지 쓸 수 있어요",
                "${count}개 연결됨",
            )
            HoyoLinkState.REDEEM_EXPIRED -> HoyoLinkStatus(state, "HoYoLAB 연동이 끊겼어요", "출석은 그대로 돼요. 리딤코드를 받으려면 다시 연동해 주세요", "${count}개 연결됨")
            HoyoLinkState.EXPIRED -> HoyoLinkStatus(state, "연동이 만료되었어요", "다시 연동할 때까지 아래 기능이 멈춰요", "${count}개 멈춤")
            HoyoLinkState.NOT_LINKED -> HoyoLinkStatus(state, "아직 연동하지 않았어요", "로그인하면 게임 UID 를 자동으로 찾아요", null)
        }
    }
}
