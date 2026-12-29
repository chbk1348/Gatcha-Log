package com.gatcha.log.data

/** HoYoLAB 연동 만료 배너의 글자 — 홈 · 게임 정보 탭 맨 위, Android · iOS 가 같은 값을 그린다. */
data class HoyoLinkAlert(val title: String, val body: String)

/**
 * 지금 띄울 만료 배너. 없으면 null.
 *
 * 토큰이 **두 벌**이라 따로 만료된다 — [tokenExpired] 는 ltoken(출석 · 행동력 · 전투), [redeemExpired] 는
 * 리딤코드 교환에만 쓰는 cookie_token. 뒤쪽만 끊긴 것을 「연동 만료」라고 하면 멀쩡한 출석까지 끊긴 줄 안다.
 */
fun hoyoLinkAlertOf(config: HoyolabConfig, tokenExpired: Boolean, redeemExpired: Boolean): HoyoLinkAlert? = when {
    !config.isLinked -> null
    tokenExpired -> HoyoLinkAlert("HoYoLAB 연동이 만료되었어요", "다시 연동할 때까지 출석 · 행동력 · 리딤코드를 쓸 수 없어요")
    redeemExpired -> HoyoLinkAlert("리딤코드 교환 연동이 만료되었어요", "출석은 그대로 돼요. 코드를 받으려면 다시 연동해 주세요")
    else -> null
}
