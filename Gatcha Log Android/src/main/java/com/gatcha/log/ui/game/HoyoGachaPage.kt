package com.gatcha.log.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.gatcha.log.data.GachaBannerRow
import com.gatcha.log.data.GachaKindBlock
import com.gatcha.log.data.GachaPityRow
import com.gatcha.log.data.GachaPullRow
import com.gatcha.log.data.GachaStat
import com.gatcha.log.data.HoyoGachaLogic
import com.gatcha.log.data.HoyoGachaScreen
import com.gatcha.log.data.HoyoGachaView
import com.gatcha.log.data.SpendingViewModel
import com.gatcha.log.ui.components.GldsBadge
import com.gatcha.log.ui.components.GldsBadgeTone
import com.gatcha.log.ui.components.GldsBand
import com.gatcha.log.ui.components.GldsButton
import com.gatcha.log.ui.components.GldsChip
import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.ui.components.GldsSection
import com.gatcha.log.ui.components.GldsSize
import com.gatcha.log.ui.components.GldsVariant
import com.gatcha.log.ui.components.GlgCircleIconButton
import com.gatcha.log.ui.components.GlgLineIcons
import com.gatcha.log.ui.components.SkeletonBox
import com.gatcha.log.ui.theme.LocalAccent
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary

// ════════════════════════════════════════════════════════════════════════════
// HoYoLAB 뽑기 기록(스타레일 도약 · 젠레스 변조) — 가챠 효율 리포트 맨 위 진입 행에서 들어온다.
// 현재 천장 → 띠 → 배너 종류 칩 · 통계 · 5성(S급) 기록 · 배너 회차 → (젠레스) 띠 → 보유 재화.
// 값 · 글자 · 갈래는 전부 Shared HoyoGachaLogic 이 만든다. iOS `HoyoGachaPage.swift` 와 같은 값 · 같은 구성.
// ════════════════════════════════════════════════════════════════════════════

private val BarTrack = Color(0xFFEDEFF3)
private val PortraitFill = Color(0xFFF7F8FA)

/** 기록 · 배너 회차를 처음 보여 줄 줄 수 — 나머지는 「N개 더 보기」 뒤로. */
private const val VisibleRows = 5

/** 숫자는 고정폭(tnum) — 자릿수가 바뀌어도 열이 흔들리지 않게. */
@Composable
private fun tnum() = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

@Composable
internal fun HoyoGachaPage(viewModel: SpendingViewModel, onBack: () -> Unit, onLink: () -> Unit) {
    val hoyolab by viewModel.hoyolabConfig.collectAsStateWithLifecycle()
    // 구독 전에 기기 캐시부터 채운다 — 첫 프레임이 캐시 값을 읽어 스켈레톤이 비치지 않는다(LaunchedEffect 는 첫 프레임 뒤에 돈다).
    remember { viewModel.seedHoyoGacha() }
    val states by viewModel.hoyoGachaStates.collectAsStateWithLifecycle()
    val games = remember(hoyolab) { HoyoGachaLogic.games(hoyolab) }
    // null = 첫 게임(고른 게임의 UID 가 사라져도 첫 게임).
    var gameSel by rememberSaveable { mutableStateOf<String?>(null) }
    val game = gameSel?.takeIf { it in games } ?: games.firstOrNull()
    val state = game?.let { states[it] }
    val screen = HoyoGachaLogic.screen(hoyolab, state)
    val loading = state?.loading == true
    // 지금 고른 게임만 받는다 — 게임 · UID · 이메일 쿠키가 바뀌면 다시(30분 안엔 캐시).
    LaunchedEffect(game, game?.let { hoyolab.uidByGame[it] }, hoyolab.webCookie.isNotBlank()) {
        game?.let { viewModel.refreshHoyoGacha(it) }
    }
    SectionPage(
        "뽑기 기록",
        onBack = onBack, flat = true,
        actions = {
            // UID 있는 게임이 둘일 때만 알약 — 고를 게 없으면 할 일이 없다.
            if (game != null && games.size >= 2) GameMenu(games, game, null, null) { gameSel = it }
            // 미연동 · UID 없음이면 숨긴다 — 받을 게임이 없어 눌러도 할 일이 없다.
            if (screen != HoyoGachaScreen.UNLINKED && screen != HoyoGachaScreen.NO_UID) {
                GlgCircleIconButton(
                    GlgLineIcons.Refresh, "새로고침",
                    loading = loading,
                    enabled = game != null && !loading,
                ) { game?.let { viewModel.refreshHoyoGacha(it, force = true) } }
            }
        },
    ) {
        val view = state?.view
        when (screen) {
            HoyoGachaScreen.UNLINKED -> GrState("HoYoLAB을 연동하면 뽑기 기록을 볼 수 있어요", "HoYoLAB 연동", GldsVariant.Inverse, onLink)
            HoyoGachaScreen.NO_UID -> GrState("연동한 계정에서 스타레일 · 젠레스 UID를 찾지 못했어요")
            HoyoGachaScreen.RELINK -> GrState(HoyoGachaLogic.RELINK_MESSAGE, "다시 연동", GldsVariant.Inverse, onLink)
            HoyoGachaScreen.FAILED -> GrState(HoyoGachaLogic.FAILED_MESSAGE, "다시 시도", GldsVariant.Secondary) {
                game?.let { viewModel.refreshHoyoGacha(it, force = true) }
            }
            HoyoGachaScreen.EMPTY -> GrState("아직 뽑기 기록이 없어요")
            HoyoGachaScreen.LOADING -> GrSkeleton()
            HoyoGachaScreen.CONTENT -> if (view != null) GrContent(game, view, state.fetchedAt)
        }
    }
}

/** 상태 화면 공통 틀 — 제목 없는 섹션(위 40 · 아래 20) · 가운데 · 안내 13 → 10 → S 버튼. */
@Composable
private fun GrState(message: String, button: String? = null, variant: GldsVariant = GldsVariant.Secondary, onClick: () -> Unit = {}) {
    GldsSection(top = 40.dp, bottom = 20.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center)
            if (button != null) {
                Spacer(Modifier.height(10.dp))
                GldsButton(button, onClick, variant = variant, size = GldsSize.S)
            }
        }
    }
}

/** 첫 로딩 — 「현재 천장」 자리에 줄 3개(이름 90×14 · 값 44×18 · 막대 전체×6 · 보조 160×12). */
@Composable
private fun GrSkeleton() {
    GldsSection(bottom = 8.dp) {
        SkeletonBox(Modifier.size(90.dp, 20.dp))
        Spacer(Modifier.height(14.dp))
        repeat(3) { i ->
            if (i > 0) GldsHairline()
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBox(Modifier.size(90.dp, 14.dp))
                    Spacer(Modifier.weight(1f))
                    SkeletonBox(Modifier.size(44.dp, 18.dp))
                }
                Spacer(Modifier.height(10.dp))
                SkeletonBox(Modifier.fillMaxWidth().height(6.dp))
                Spacer(Modifier.height(8.dp))
                SkeletonBox(Modifier.size(160.dp, 12.dp))
            }
        }
    }
}

@Composable
private fun GrContent(game: String, view: HoyoGachaView, fetchedAt: Long?) {
    // 받은 시각 — 30분 캐시라 옛 값일 수 있어 「N분 전 기준」을 단다(분마다 다시 센다).
    val fetched = HoyoGachaLogic.fetchedLabel(fetchedAt, rememberStageNow())
    Column(Modifier.fillMaxWidth()) {
        GldsSection(
            title = "현재 천장", bottom = 8.dp,
            trailing = if (fetched.isEmpty()) null else ({ Text(fetched, fontSize = 12.sp, color = TextSecondary, maxLines = 1, style = tnum()) }),
        ) {
            view.pity.forEachIndexed { i, row ->
                if (i > 0) GldsHairline()
                GrPityRow(row)
            }
        }
        if (view.kinds.isNotEmpty()) {
            GldsBand()
            GrKindGroup(game, view.kinds)
        }
        if (view.wallet.isNotEmpty()) {
            GldsBand()
            GldsSection(title = "보유 재화") {
                view.wallet.chunked(2).forEachIndexed { i, pair ->
                    if (i > 0) Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { GrStatCell(it, Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** 「현재 천장」 한 줄 — 이름(+ 다음 픽업 확정) · N / 최대 → 막대 → 보조. */
@Composable
private fun GrPityRow(row: GachaPityRow) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            if (row.guaranteed) {
                Spacer(Modifier.width(6.dp))
                GldsBadge("다음 픽업 확정", tone = GldsBadgeTone.Accent)
            }
            Spacer(Modifier.weight(1f))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)) { append(row.current) }
                    withStyle(SpanStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextSecondary)) { append(" / ${row.max}") }
                },
                style = tnum(),
            )
        }
        Spacer(Modifier.height(10.dp))
        // 채움은 강조색 하나 — 천장이 차도 색을 바꾸지 않는다.
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(BarTrack)) {
            Box(Modifier.fillMaxWidth(row.progress).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(LocalAccent.current))
        }
        if (row.note.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(row.note, fontSize = 12.sp, color = TextSecondary, style = tnum())
        }
    }
}

/** 배너 종류 묶음 — 칩(종류가 둘 이상일 때) → 통계 3열 → 안내 → 5성 · S급 기록 → 배너 회차. */
@Composable
private fun GrKindGroup(game: String, kinds: List<GachaKindBlock>) {
    // 게임이 바뀌면 첫 종류로 돌아간다.
    var kindSel by rememberSaveable(game) { mutableStateOf<String?>(null) }
    val kind = kinds.firstOrNull { it.name == kindSel } ?: kinds.first()
    // 게임마다 칩 줄을 새로 세운다 — 스크롤 위치가 게임 사이에 남지 않는다(엔드콘텐츠 칩과 같다).
    if (kinds.size > 1) key(game) { GrKindChips(kinds, kind) { kindSel = it } }
    // 3칸 고정 — 통계가 둘(상시)이어도 열 위치가 같다.
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = if (kinds.size > 1) 16.dp else 22.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(3) { i ->
            val s = kind.stats.getOrNull(i)
            if (s != null) GrStatCell(s, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        }
    }
    if (kind.notice.isNotEmpty()) {
        Text(kind.notice, fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
    }
    // 묶음 아래 여백 — 줄로 끝나면 8(줄이 위아래 12 를 가진다), 「더 보기」 · 통계 · 안내로 끝나면 20.
    var endsWithRow = false
    var showAllRecords by rememberSaveable(game, kind.name) { mutableStateOf(false) }
    var showAllBanners by rememberSaveable(game, kind.name) { mutableStateOf(false) }
    if (kind.records.isNotEmpty()) {
        GrListHead(kind.recordTitle)
        val visible = if (showAllRecords) kind.records else kind.records.take(VisibleRows)
        Column(Modifier.padding(horizontal = 20.dp)) {
            visible.forEachIndexed { i, r ->
                if (i > 0) GldsHairline(Modifier.padding(start = 48.dp))
                GrPullRow(r)
            }
            endsWithRow = visible.size == kind.records.size
            if (!endsWithRow) GrMore(kind.records.size - visible.size, nameStart = 48.dp) { showAllRecords = true }
        }
    }
    if (kind.banners.isNotEmpty()) {
        GrListHead("배너 회차")
        val visible = if (showAllBanners) kind.banners else kind.banners.take(VisibleRows)
        Column(Modifier.padding(horizontal = 20.dp)) {
            visible.forEachIndexed { i, b ->
                if (i > 0) GldsHairline()
                GrBannerRow(b)
            }
            endsWithRow = visible.size == kind.banners.size
            if (!endsWithRow) GrMore(kind.banners.size - visible.size, nameStart = 0.dp) { showAllBanners = true }
        }
    }
    Spacer(Modifier.height(if (endsWithRow) 8.dp else 20.dp))
}

/** 배너 종류 칩 — 가로 스크롤 한 줄(위 22 · 시작/끝 20 · 사이 6). 고르면 그 칩이 보이게 민다. */
@Composable
private fun GrKindChips(kinds: List<GachaKindBlock>, selected: GachaKindBlock, onSelect: (String) -> Unit) {
    val state = rememberLazyListState()
    val index = kinds.indexOf(selected)
    LaunchedEffect(index) {
        if (index < 0) return@LaunchedEffect
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index }
        // 이미 다 보이면 그대로 — 보이는 칩을 눌렀는데 줄이 움직이면 손가락 밑에서 칩이 달아난다(엔드콘텐츠 칩과 같다).
        if (item == null || item.offset < info.viewportStartOffset || item.offset + item.size > info.viewportEndOffset) {
            state.animateScrollToItem(index)
        }
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(kinds, key = { _, k -> k.name }) { _, k ->
            GldsChip(k.name, onClick = { onSelect(k.name) }, selected = k.name == selected.name)
        }
    }
}

/** 값 15 Bold / 2 / 라벨 12 — 통계 3열 · 보유 재화 칸. 면 없음 · 왼쪽 정렬. */
@Composable
private fun GrStatCell(s: GachaStat, modifier: Modifier) {
    Column(modifier) {
        Text(s.value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, style = tnum())
        Spacer(Modifier.height(2.dp))
        Text(s.label, fontSize = 12.sp, color = TextSecondary)
    }
}

/** 목록 머리 — 헤어라인(좌우 20 안, 위 20) → 제목 17 Bold(위 22 · 아래 12). */
@Composable
private fun GrListHead(title: String) {
    GldsHairline(Modifier.padding(top = 20.dp), inset = 20.dp)
    Text(
        title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 12.dp),
    )
}

/** 5성 · S급 기록 한 줄 — 초상 38 → 10 → 이름 14 Bold(+ 배지) · 오른쪽 N회 / 날짜. */
@Composable
private fun GrPullRow(r: GachaPullRow) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        GrPortrait(r)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary, lineHeight = 20.sp)
            if (r.badge.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                GldsBadge(r.badge)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(r.count, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, lineHeight = 22.sp, style = tnum())
            if (r.date.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(r.date, fontSize = 12.sp, color = TextSecondary, lineHeight = 16.sp, style = tnum())
            }
        }
    }
}

/** 초상 원 38(#F7F8FA) — 아이콘을 받기 전 · 없거나 못 받으면 실루엣 17(무기는 별). iOS 자리표시와 같다. */
@Composable
private fun GrPortrait(r: GachaPullRow) {
    var loaded by remember(r.iconUrl) { mutableStateOf(false) }
    Box(Modifier.size(38.dp).clip(CircleShape).background(PortraitFill), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Icon(if (r.weapon) Icons.Default.Star else Icons.Default.Person, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(17.dp))
        }
        if (r.iconUrl.isNotBlank()) {
            AsyncImage(
                model = r.iconUrl, contentDescription = null,
                modifier = Modifier.size(38.dp), contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
            )
        }
    }
}

/** 배너 회차 한 줄 — 이름 14 Bold / 2 / 부제 12 · 오른쪽 15 Bold / 2 / 12. 아이콘 없음. */
@Composable
private fun GrBannerRow(b: GachaBannerRow) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(b.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary, lineHeight = 20.sp)
            if (b.subtitle.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(b.subtitle, fontSize = 12.sp, color = TextSecondary, lineHeight = 16.sp, style = tnum())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(b.value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, lineHeight = 22.sp, style = tnum())
            if (b.caption.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(b.caption, fontSize = 12.sp, color = TextSecondary, lineHeight = 16.sp, style = tnum())
            }
        }
    }
}

/** 「N개 더 보기」(위 4) — 글자 시작선을 이름 시작선([nameStart])에 맞춘다(버튼 좌우 여백 12 만큼 당긴다). */
@Composable
private fun GrMore(remaining: Int, nameStart: Dp, onClick: () -> Unit) {
    GldsButton(
        "${remaining}개 더 보기", onClick, Modifier.padding(top = 4.dp).offset(x = nameStart - 12.dp),
        variant = GldsVariant.Text, size = GldsSize.XS,
    )
}
