package com.gatcha.log.ui.game

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.data.GameData
import com.gatcha.log.data.HoyoLinkPage
import com.gatcha.log.data.HoyoLinkState
import com.gatcha.log.data.HoyoLinkStatus
import com.gatcha.log.data.HoyolabConfig
import com.gatcha.log.ui.components.GldsBadge
import com.gatcha.log.ui.components.GldsBadgeTone
import com.gatcha.log.ui.components.GldsBand
import com.gatcha.log.ui.components.GldsButton
import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.ui.components.GldsSection
import com.gatcha.log.ui.components.GldsSize
import com.gatcha.log.ui.components.GldsTextField
import com.gatcha.log.ui.components.GldsVariant
import com.gatcha.log.ui.components.GlgDetailHeaderOverlay
import com.gatcha.log.ui.components.GlgDialog
import com.gatcha.log.ui.components.GlgGameTag
import com.gatcha.log.ui.components.SecureWindow
import com.gatcha.log.ui.components.glgDetailContentTop
import com.gatcha.log.ui.theme.LocalAccent
import com.gatcha.log.ui.theme.LocalAccentDeep
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary
import com.gatcha.log.ui.theme.WarningBackground
import com.gatcha.log.ui.theme.WarningText

/**
 * HoYoLAB 계정 연동 **페이지** — 상태 · 할 일 → 게임별 현황 → 직접 입력(접힘) → 안내 → 연결 해제(12/29 시안 A + C). iOS `HoyolabLinkView` 와 같은 구성.
 */
@Composable
fun HoyolabLinkScreen(config: HoyolabConfig, status: HoyoLinkStatus, onSave: (HoyolabConfig) -> Unit, onBack: () -> Unit) {
    // 저장된 토큰이 칸에 채워지는 화면이다 — 스크린샷 한 장으로 세션이 넘어가지 않게 캡처를 막고 값은 가린다(27.51.1).
    SecureWindow()
    var ltuid by remember { mutableStateOf(config.ltuid) }
    var ltoken by remember { mutableStateOf(config.ltoken) }
    var cookieToken by remember { mutableStateOf(config.cookieToken) }
    var webCookie by remember { mutableStateOf(config.webCookie) }
    var gi by remember { mutableStateOf(config.genshinUid) }
    var hsr by remember { mutableStateOf(config.hsrUid) }
    var zzz by remember { mutableStateOf(config.zzzUid) }
    var showLogin by remember { mutableStateOf(false) }
    var showEmailGuide by remember { mutableStateOf(false) }
    var showDirect by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    BackHandler { onBack() }
    // 저장 — 「직접 입력」의 「저장」과 로그인으로 가져온 직후가 같은 길을 탄다. 검증 · 안내 · 게임 UID 조회는 뷰모델이 한다.
    val save = {
        onSave(
            HoyolabConfig(
                ltuid = ltuid.trim(), ltoken = ltoken.trim(),
                genshinUid = gi.trim(), hsrUid = hsr.trim(), zzzUid = zzz.trim(),
                cookieToken = cookieToken.trim(), webCookie = webCookie,
            ),
        )
    }

    // 탭 페이지와 같은 구조 — 콘텐츠는 상태바 뒤까지 스크롤되고, 헤더는 그 위에 고정된다.
    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize().background(Color.White)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scrollState).navigationBarsPadding().padding(top = glgDetailContentTop()),
        ) {
            LinkStatusSection(status, onLogin = { showEmailGuide = true })
            GldsBand()
            GldsSection(
                title = "게임", bottom = 6.dp, titleGap = 0.dp,
                trailing = status.gameCount?.let { { Text(it, fontSize = 12.sp, color = TextSecondary) } },
            ) {
                GameData.attendanceGames.forEachIndexed { i, game ->
                    if (i > 0) GldsHairline()
                    LinkGameRow(game.displayName, config.uidByGame[game.key].orEmpty(), status.state)
                }
            }
            GldsBand()
            GldsSection(top = 4.dp, bottom = if (showDirect) 20.dp else 4.dp) {
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = if (showDirect) "접기" else "펼치기") { showDirect = !showDirect }
                        .heightIn(min = 48.dp).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("직접 입력", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.weight(1f))
                    Text("토큰 · 게임 UID", fontSize = 12.sp, color = TextSecondary)
                    Icon(
                        if (showDirect) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null,
                        tint = TextSecondary, modifier = Modifier.size(18.dp),
                    )
                }
                if (showDirect) {
                    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GldsTextField(ltuid, { ltuid = it }, label = "ltuid", modifier = Modifier.fillMaxWidth())
                        GldsTextField(ltoken, { ltoken = it }, label = "ltoken", modifier = Modifier.fillMaxWidth(), secure = true)
                        GldsTextField(cookieToken, { cookieToken = it }, label = "cookie_token (리딤코드 교환용 · 선택)", modifier = Modifier.fillMaxWidth(), secure = true)
                        GldsTextField(gi, { gi = it }, label = "원신 UID", modifier = Modifier.fillMaxWidth())
                        GldsTextField(hsr, { hsr = it }, label = "스타레일 UID", modifier = Modifier.fillMaxWidth())
                        GldsTextField(zzz, { zzz = it }, label = "젠레스 UID", modifier = Modifier.fillMaxWidth())
                    }
                    GldsButton("저장", save, Modifier.padding(top = 16.dp).fillMaxWidth())
                }
            }
            GldsBand()
            GldsSection(title = "알아 두세요", titleGap = 10.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoyoLinkPage.notes.forEach { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = TextSecondary) }
                }
            }
            if (status.state != HoyoLinkState.NOT_LINKED) {
                GldsButton(
                    "연결 해제", { confirmDisconnect = true },
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp).fillMaxWidth(),
                    variant = GldsVariant.Neutral, size = GldsSize.L,
                )
            }
        }
        GlgDetailHeaderOverlay("HoYoLAB 계정 연동", onBack, scrollState = scrollState)
    }

    if (showLogin) {
        HoyolabLoginDialog(
            onCollected = { u, t, c, raw ->
                ltuid = u; ltoken = t
                if (c.isNotBlank()) cookieToken = c
                webCookie = raw // 전체 쿠키 보존 → 교환 인증에 그대로 사용
                showLogin = false
                // 가져오면 바로 저장한다(27.52.0) — 예전엔 칸만 채우고 「자동 입력 완료」라고 알려서, 저장을 누르지 않고
                // 나가면 방금 받은 토큰이 버려졌다. 게임 UID 조회와 결과 안내는 저장 쪽(updateHoyolabConfig)이 한다 —
                // 여기서 따로 조회하거나 알리지 않는다. 저장에 실패하면 화면이 남고, 칸에는 가져온 값이 그대로 있다.
                save()
            },
            onDismiss = { showLogin = false },
        )
    }

    if (confirmDisconnect) {
        GlgDialog(
            title = HoyoLinkPage.DISCONNECT_TITLE,
            onDismiss = { confirmDisconnect = false },
            confirmText = "연결 해제",
            onConfirm = { confirmDisconnect = false; onSave(HoyolabConfig()) },
            danger = true,
        ) {
            Text(HoyoLinkPage.DISCONNECT_BODY, fontSize = 14.sp, lineHeight = 20.sp, color = TextSecondary)
        }
    }

    // 이메일 로그인 강제 안내 — 온보딩 ④와 같은 창([HoyolabEmailLoginGuide]).
    if (showEmailGuide) {
        HoyolabEmailLoginGuide(
            onDismiss = { showEmailGuide = false },
            onConfirm = { showEmailGuide = false; showLogin = true },
        )
    }
}

/** 맨 위 상태 — 아이콘 원 48 · 제목 20 · 설명 14 · 할 일 버튼 하나. */
@Composable
private fun LinkStatusSection(status: HoyoLinkStatus, onLogin: () -> Unit) {
    val (icon, circle, tint) = when (status.state) {
        HoyoLinkState.LINKED -> Triple(Icons.Default.Check, LocalAccent.current.copy(alpha = 0.12f), LocalAccentDeep.current)
        HoyoLinkState.NOT_LINKED -> Triple(Icons.Default.Link, Color(0xFFF2F4F6), Color(0xFF4A5159))
        else -> Triple(Icons.Default.WarningAmber, WarningBackground, WarningText)
    }
    GldsSection(top = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(circle, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(status.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(status.body, fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        if (status.state == HoyoLinkState.LINKED) {
            GldsButton("다시 연동", onLogin, Modifier.fillMaxWidth(), variant = GldsVariant.Secondary)
        } else {
            GldsButton("HoYoLAB 로그인", onLogin, Modifier.fillMaxWidth(), variant = GldsVariant.Inverse, size = GldsSize.L)
        }
    }
}

/** 게임 한 줄 — UID 와 되는 일. 전체 만료면 뱃지를 회색으로 식힌다. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkGameRow(game: String, uid: String, state: HoyoLinkState) {
    val found = state != HoyoLinkState.NOT_LINKED && uid.isNotBlank()
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        GlgGameTag(game)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(game, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.weight(1f))
                when {
                    found -> Text(uid, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    state == HoyoLinkState.NOT_LINKED -> Text("연동 전", fontSize = 12.sp, color = TextSecondary)
                    else -> Text("계정에서 찾지 못했어요", fontSize = 12.sp, color = TextSecondary)
                }
            }
            if (found) {
                FlowRow(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val tone = if (state == HoyoLinkState.EXPIRED) GldsBadgeTone.Neutral else GldsBadgeTone.Accent
                    HoyoLinkPage.features.forEach { GldsBadge(it, tone = tone) }
                }
            }
        }
    }
}
