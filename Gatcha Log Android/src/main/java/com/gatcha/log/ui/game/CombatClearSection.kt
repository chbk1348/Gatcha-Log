package com.gatcha.log.ui.game

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gatcha.log.data.ClearValue
import com.gatcha.log.data.CombatAvatar
import com.gatcha.log.data.CombatClear
import com.gatcha.log.data.CombatClearLogic
import com.gatcha.log.data.CombatModeClears
import com.gatcha.log.data.CombatRoom
import com.gatcha.log.data.GameData
import com.gatcha.log.ui.components.GldsButton
import com.gatcha.log.ui.components.GldsChip
import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.ui.components.GldsSection
import com.gatcha.log.ui.components.GldsSize
import com.gatcha.log.ui.components.GldsTabs
import com.gatcha.log.ui.components.GldsVariant
import com.gatcha.log.ui.components.GlgCircleIconButton
import com.gatcha.log.ui.components.GlgDetailHeaderOverlay
import com.gatcha.log.ui.components.GlgDropdownItem
import com.gatcha.log.ui.components.GlgDropdownMark
import com.gatcha.log.ui.components.GlgDropdownMenu
import com.gatcha.log.ui.components.GlgHeaderDropdownPill
import com.gatcha.log.ui.components.GlgLineIcons
import com.gatcha.log.ui.components.RosterSkeleton
import com.gatcha.log.ui.components.SkeletonBox
import com.gatcha.log.ui.components.glgDetailContentTop
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary
import com.gatcha.log.ui.theme.toColor

// ============================================================
// 엔드콘텐츠(27.60.0 「클리어 편성」에서 이름을 바꿨다) — 엔드 콘텐츠를 어떤 캐릭터로 깼는지.
//
// 데이터는 나선 비경·혼돈의 기억 응답에 원래 들어 있던 층별 투입 캐릭터다(GL_Shared CombatClear).
// **한 번에 한 모드**(27.60.0 새 구조) — 게임은 헤더 드롭다운 알약, 모드는 히어로 아래 칩으로 고른다.
// 히어로(게임색 파스텔 — 지출 상세 히어로와 같은 규칙)에 모드 결과 큰 값 + 이 시즌 주력, 아래 「편성」 장부는
// 층마다 [층 · 결과 | 편성들]을 늘 펼쳐 둔다(층별 접기 · 펴기를 걷었다).
// 이번/지난 시즌은 「편성」 머리의 세그먼트로 바꿔 본다 — 히어로도 같은 시즌을 따라간다.
// (iOS CombatClearSection 패리티)
// ============================================================

/** 별 아이콘 금색 — GLDS 5성 금색(#D8A12E). */
private val StarGold = Color(0xFFD8A12E)

/** 층 줄 사이 헤어라인 · 초상 테두리 — 다른 화면과 같은 #EEF0F2(10/1). */
private val RowDivider = Color(0xFFEEF0F2)
private val PortraitBg = Color(0xFFF7F8FA)

/** 처음 보여 줄 장부 줄 수 — 나머지는 「N개 {단위} 더 보기」 뒤로. */
private const val VisibleFloors = 4

/**
 * 페이지 상태(미연동 · 첫 로딩 · 전부 실패 · 기록 없음) — 시안이 없어 예전 모양 그대로다.
 * 기록이 있으면 호출부가 [CombatClearPage] 를 띄운다.
 */
@Composable
fun CombatClearContent(
    clears: List<CombatClear>,
    loading: Boolean,
    linked: Boolean,
    /** 마지막 조회가 전부 실패했다 — 빈 목록이어도 '기록 없음'이 아니다. */
    failed: Boolean = false,
    onRetry: () -> Unit = {},
) {
    if (!linked) {
        EmptyNote("HoYoLAB 을 연동하면 엔드콘텐츠 편성을 볼 수 있어요")
        return
    }
    val modes = remember(clears) { CombatClearLogic.byMode(clears) }
    if (modes.isNotEmpty()) return
    // 불러오는 동안은 **스켈레톤**(9/30) — 다 불러오면 그 자리에 채워진다.
    // 로딩 중이 아닌데 비었다면 정말로 기록이 없는 것 — 둘을 구분해서 안내한다.
    if (loading) {
        CombatClearSkeleton()
    } else if (failed) {
        // 조회 실패를 '기록 없음'으로 보이면 깬 층이 날아간 줄 안다 — 사유를 밝히고 재시도를 준다.
        Column(
            Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("불러오지 못했어요", fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            GldsButton("다시 시도", onClick = onRetry, variant = GldsVariant.Secondary, size = GldsSize.S)
        }
    } else {
        EmptyNote("아직 엔드콘텐츠 기록이 없어요")
    }
}

/**
 * 엔드콘텐츠 본 화면 — 히어로 + 모드 칩 + 「편성」 장부. 기록이 하나라도 있을 때만 그린다(없으면 [CombatClearContent]).
 *
 * 히어로가 상태바 · 헤더 뒤까지 색을 올리므로 [SectionPage] 를 쓰지 않고 지출 상세처럼 직접 깐다.
 */
@Composable
fun CombatClearPage(
    clears: List<CombatClear>,
    loading: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    BackHandler { onBack() }
    val modes = remember(clears) { CombatClearLogic.byMode(clears) }
    val games = remember(modes) { CombatClearLogic.games(modes) }
    // null = 첫 게임. 새로고침 뒤 그 게임 기록이 사라졌으면 첫 게임으로 돌아간다(빈 화면이 남지 않게).
    var gameSel by rememberSaveable { mutableStateOf<String?>(null) }
    val game = gameSel?.takeIf { it in games } ?: games.firstOrNull() ?: return
    val gameModes = remember(modes, game) { modes.filter { it.game == game } }
    // 게임이 바뀌면 키가 바뀌어 첫 모드로 돌아간다.
    var modeSel by rememberSaveable(game) { mutableStateOf<String?>(null) }
    val mode = gameModes.firstOrNull { it.mode == modeSel } ?: gameModes.firstOrNull() ?: return
    var showPrevious by rememberSaveable(mode.game, mode.mode) { mutableStateOf(false) }
    // 지역 변수로 받아야 스마트 캐스트가 된다(모듈이 달라 프로퍼티 직접 참조로는 안 된다).
    val current = mode.current
    val previous = mode.previous
    // 이번 시즌 미도전이면 지난 시즌을 바로 보여 준다 — 빈 화면에 토글만 남으면 고장 난 것처럼 보인다.
    val clear = (if (current == null || (showPrevious && previous != null)) previous else current) ?: return

    val scrollState = rememberScrollState()
    // 맨 위를 벗어났는가 — 헤더 스크림 판정(지출 상세와 같다. 결정 11/29: 히어로 끝 → scroll > 0).
    val pastHero by remember { derivedStateOf { scrollState.value > 0 } }
    val base = mode.gameColor.toColor()
    // 파스텔 위에 얹는 글자색 — 게임색을 검정 쪽으로 눌러 같은 계열을 유지한다(지출 상세 히어로와 같은 값).
    val ink = lerp(base, Color.Black, 0.62f)

    Box(Modifier.fillMaxSize().background(Color.White)) {
        // ⚠️ LazyColumn 금지 — 세로 스크롤 안에 지연 목록을 넣으면 높이 제약이 무한이 되어 크래시한다(2026-08-05).
        // 상단 인셋은 주지 않는다. 히어로가 상태바까지 색을 올리고 **스스로** 내려간다.
        Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(scrollState)) {
            Hero(mode, clear, base, ink, Modifier)
            // 히어로 바로 아래엔 띠를 두지 않는다 — 히어로의 둥근 아래 모서리가 회색 띠 위에 떠 보인다.
            // 게임마다 칩 줄을 새로 세운다 — 스크롤 위치가 게임 사이에 남지 않고, 같은 첫 칸(0 → 0)이어도 맞춰 민다(iOS onChange 와 같다).
            key(game) { ModeChips(gameModes, mode, base, ink) { modeSel = it } }
            // 미도전 모드는 히어로의 안내 한 줄로 끝난다 — 편성 섹션 없음.
            if (mode.emptyNote.isEmpty()) {
                // 시즌마다 「더 보기」 상태를 따로 둔다 — 지난 시즌으로 바꿨을 때 이번 시즌 펼침이 섞이지 않게.
                LineupSection(mode, clear, showPrevious) { showPrevious = it }
            }
        }
        // 히어로 위에서는 버튼도 히어로의 색을 받는다(지출 상세 헤더와 같은 규칙) — 면 흰색 55% · 아이콘 ink.
        // 맨 위를 벗어나면 null 로 기본(흰 면 · 본문색) 버튼으로 돌아간다.
        val heroTint = if (pastHero) null else ink
        val heroBg = if (pastHero) null else Color.White.copy(alpha = 0.55f)
        GlgDetailHeaderOverlay(
            "엔드콘텐츠", onBack, scrolled = pastHero,
            buttonTint = heroTint, buttonBackground = heroBg,
        ) {
            // 게임이 하나뿐이면 고를 게 없어 알약이 할 일이 없다.
            if (games.size >= 2) GameMenu(games, game, heroBg, heroTint) { gameSel = it }
            // 헤더 새로고침 — 진입할 때 한 번 받는 값이라(10분 안엔 캐시) 방금 깬 층을 보려면 직접 당겨야 한다.
            GlgCircleIconButton(
                GlgLineIcons.Refresh, "새로고침",
                loading = loading, enabled = !loading,
                tint = heroTint, background = heroBg,
            ) { onRefresh() }
        }
    }
}

/** 게임 선택 — 헤더 드롭다운 알약(공지·뉴스 게임 필터와 같은 부품). 고른 게임이 라벨이다. 뽑기 기록 페이지도 쓴다(게임 키). */
@Composable
internal fun GameMenu(games: List<String>, selected: String, background: Color?, tint: Color?, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlgHeaderDropdownPill(
            label = GameData.byNameOrNull(selected)?.shortName ?: selected,
            background = background, tint = tint,
        ) { open = true }
        GlgDropdownMenu(expanded = open, onDismissRequest = { open = false }, alignEnd = true) {
            games.forEach { g ->
                GlgDropdownItem(
                    text = GameData.byNameOrNull(g)?.shortName ?: g, selected = g == selected, mark = GlgDropdownMark.Radio,
                    onClick = { open = false; onSelect(g) },
                )
            }
        }
    }
}

/**
 * 히어로 — 모드 · 시즌 → 큰 값(값 한 모양) → 보조 줄 → 이 시즌 가장 많이 쓴 캐릭터.
 * 배경은 **상태바까지** 이어지고 글자는 헤더 아래 12 에서 시작한다(지출 상세 히어로와 같은 규칙).
 */
@Composable
private fun Hero(m: CombatModeClears, clear: CombatClear, base: Color, ink: Color, modifier: Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(lerp(base, Color.White, 0.80f), lerp(base, Color.White, 0.66f))),
                RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
            )
            .padding(top = glgDetailContentTop() + 12.dp, bottom = 22.dp)
            .padding(horizontal = 20.dp),
    ) {
        Text(
            CombatClearLogic.heroLabel(clear),
            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ink.copy(alpha = 0.72f),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        // 미도전 — 큰 값 자리에 안내 한 줄(27.60.0 시안 밖 기본값). 주력 줄도 없다.
        if (m.emptyNote.isNotEmpty()) {
            Text(m.emptyNote, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = ink)
            return@Column
        }
        val v = remember(clear) { CombatClearLogic.value(clear) }
        // 점수 모드인데 점수가 안 왔으면 큰 값 자리 없이 라벨 · 보조만(「★0」을 그리지 않는다).
        if (v.value.isNotEmpty()) {
            ValueRow(v, ink, star = 24.dp, gap = 6.dp, valueSize = 32.sp, ofSize = 17.sp, ofColor = ink.copy(alpha = 0.55f), big = true)
            Spacer(Modifier.height(4.dp))
        }
        Text(CombatClearLogic.heroSub(clear), fontSize = 13.sp, color = ink.copy(alpha = 0.72f))
        val roster = remember(clear) { clear.roster.take(6) }
        if (roster.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text(CombatClearLogic.rosterTitle(clear), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ink.copy(alpha = 0.72f))
            // 머리 → 링 8(원까지 10) — 시안 .mrow margin-top 10 은 원 기준이고 링 2 는 바깥이다.
            Spacer(Modifier.height(8.dp))
            // 6칸 고정 — 적게 쓴 시즌도 초상이 같은 자리에 선다.
            Row(Modifier.fillMaxWidth()) {
                repeat(6) { i ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        roster.getOrNull(i)?.let { HeroAvatar(it, ink) }
                    }
                }
            }
        }
    }
}

/** 히어로 주력 초상 — 44 · 흰 72% 면 · 흰 링 2 + 이름 12 ink. */
@Composable
private fun HeroAvatar(a: CombatAvatar, ink: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 링은 원 바깥 2 — 링까지 48 칸, 이름은 원에서 6 아래(링 2 + 4).
        Box(Modifier.size(48.dp).background(Color.White.copy(alpha = 0.9f), CircleShape).padding(2.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.72f))) {
            if (a.iconUrl.isNotBlank()) {
                AsyncImage(model = a.iconUrl, contentDescription = a.name.ifBlank { null }, modifier = Modifier.size(44.dp), contentScale = ContentScale.Crop)
            }
        }
        if (a.name.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            // 최대 2줄 · 가운데(11/29) — 1줄 말줄임은 「은랑 LV....」처럼 이름을 잘랐다. 3줄 넘는 이름만 2줄에서 말줄임(안전장치).
            // 줄 수가 칸마다 달라도 초상은 위 정렬(Box TopCenter)이라 같은 자리에 선다.
            Text(
                a.name, fontSize = 12.sp, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

/**
 * 값 한 모양 — [별 아이콘] V [/D]. 히어로(32 · 별 24)와 장부(15 · 별 14)가 같이 쓴다.
 * 아이콘엔 설명을 달지 않는다 — 숫자만 읽히면 무엇의 개수인지 알 수 없어 줄 전체에 하나만 준다.
 */
@Composable
private fun ValueRow(
    v: ClearValue, color: Color,
    star: Dp, gap: Dp,
    valueSize: TextUnit, ofSize: TextUnit, ofColor: Color, big: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) {
            if (v.star) contentDescription = if (v.of.isNotEmpty()) "별 ${v.value} / ${v.of.drop(1)}" else "별 ${v.value}"
        },
    ) {
        if (v.star) {
            Icon(Icons.Default.Star, contentDescription = null, tint = StarGold, modifier = Modifier.size(star))
            Spacer(Modifier.width(gap))
        }
        Text(
            v.value,
            fontSize = valueSize,
            fontWeight = if (big) FontWeight.Black else FontWeight.Bold,
            letterSpacing = if (big) (-0.5).sp else TextUnit.Unspecified,
            color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.alignByBaseline().weight(1f, fill = false),
        )
        if (v.of.isNotEmpty()) {
            if (big) Spacer(Modifier.width(4.dp))
            Text(v.of, fontSize = ofSize, fontWeight = if (big) FontWeight.Bold else FontWeight.Medium, color = ofColor, maxLines = 1, modifier = Modifier.alignByBaseline())
        }
    }
}

/** 모드 칩 — 가로 스크롤 한 줄. 고른 칩은 게임색 12% 면 + 히어로 글자색. 선택이 바뀌면 그 칩이 보이게 민다. */
@Composable
private fun ModeChips(modes: List<CombatModeClears>, selected: CombatModeClears, base: Color, ink: Color, onSelect: (String) -> Unit) {
    val state = rememberLazyListState()
    val index = modes.indexOf(selected)
    LaunchedEffect(index) {
        if (index < 0) return@LaunchedEffect
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index }
        // 이미 다 보이면 그대로 — 보이는 칩을 눌렀는데 줄이 움직이면 손가락 밑에서 칩이 달아난다.
        if (item == null || item.offset < info.viewportStartOffset || item.offset + item.size > info.viewportEndOffset) {
            state.animateScrollToItem(index)
        }
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(modes, key = { it.mode }) { m ->
            GldsChip(m.mode, onClick = { onSelect(m.mode) }, selected = m.mode == selected.mode, color = base, selectedContentColor = ink)
        }
    }
}

/** 「편성」 섹션 — 머리(+ 두 시즌이 다 있으면 시즌 탭) → 장부 줄 → 더 보기 → 안내 한 줄. */
@Composable
private fun LineupSection(m: CombatModeClears, clear: CombatClear, showPrevious: Boolean, onSeason: (Boolean) -> Unit) {
    val rooms = remember(clear) { CombatClearLogic.displayRooms(clear) }
    var showAll by rememberSaveable(m.game, m.mode, clear.current) { mutableStateOf(false) }
    val visible = if (showAll) rooms else rooms.take(VisibleFloors)
    // 한 모드 안에 라벨 있는 줄(전반 · 후반)이 하나라도 있으면 모든 줄이 라벨 칸 28 을 비워 초상 세로축을 맞춘다.
    val labeled = remember(rooms) { rooms.any { it.secondHalf.isNotEmpty() } }
    GldsSection(
        title = "편성",
        trailing = if (m.current != null && m.previous != null) {
            { SeasonSegment(showPrevious, onSeason) }
        } else null,
    ) {
        visible.forEach { LedgerRow(it, clear.season, labeled) }
        if (visible.size < rooms.size) {
            // 버튼 글자 시작선을 방 이름 시작선에 맞춘다 — 버튼 좌우 여백 12 만큼 왼쪽으로 당긴다.
            GldsButton(
                CombatClearLogic.moreLabel(m.mode, rooms.size - visible.size),
                onClick = { showAll = true },
                modifier = Modifier.padding(top = 4.dp).offset(x = (-12).dp),
                variant = GldsVariant.Text, size = GldsSize.XS,
            )
        }
        // 편성 상세가 안 오는 층(시유 방어전 1~3층) 안내 — 목록에서 말없이 빠지면 누락처럼 보인다.
        if (clear.note.isNotBlank()) {
            GldsHairline()
            Text(clear.note, fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

/** 이번 시즌 | 지난 시즌. 둘 다 있을 때만 그린다. GLDS 탭(보기 방식 전환). */
@Composable
private fun SeasonSegment(showPrevious: Boolean, onChange: (Boolean) -> Unit) {
    GldsTabs(
        listOf("이번 시즌", "지난 시즌"), if (showPrevious) 1 else 0,
        Modifier.width(168.dp),
    ) { onChange(it == 1) }
}

/**
 * 장부 한 줄 — 타이틀 줄 [방 이름 6 보조(스타라이즈 · 시각/점수) … 값] → 10 → 편성들(전체 폭). 위에 헤어라인.
 * 층 표기는 시즌명 접두 · 스타라이즈 꼬리만 뗀다 — 규칙은 [CombatClearLogic.roomLabel].
 */
@Composable
private fun LedgerRow(room: CombatRoom, season: String, labeled: Boolean) {
    GldsHairline()
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // 값은 줄지 않는다 — 가중치 없는 칸이 먼저 재지고, 남은 폭을 이름 → 보조 순서로 나눈다(보조가 먼저 줄어든다).
            Row(Modifier.weight(1f)) {
                Text(
                    CombatClearLogic.roomLabel(room.name, season),
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline(),
                )
                val meta = CombatClearLogic.roomMeta(room, season)
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        meta, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alignByBaseline().weight(1f, fill = false),
                    )
                }
            }
            val v = CombatClearLogic.roomValue(room)
            if (v.value.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                ValueRow(v, TextPrimary, star = 14.dp, gap = 3.dp, valueSize = 15.sp, ofSize = 13.sp, ofColor = TextSecondary, big = false)
            }
        }
        Spacer(Modifier.height(10.dp))
        // 편성은 늘 펼친다 — "누구로 깼는지"가 이 화면의 전부라 접어 두면 한 번 더 눌러야 보였다.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 두 줄의 초상 칸 수를 맞춘다 — 화폐전쟁 앞줄 4 · 뒷줄 5 도 세로로 줄이 선다.
            val slots = maxOf(room.firstHalf.count { !it.isBuddy }, room.secondHalf.count { !it.isBuddy })
            val split = room.secondHalf.isNotEmpty()
            // 한 편성뿐인 모드(현실 속 환상극)는 라벨이 없다 — '전반' 이 붙으면 후반이 빠진 것처럼 읽힌다.
            TeamRow(room.firstLabel.takeIf { split }, labeled, room.firstHalf, slots)
            if (split) TeamRow(room.secondLabel, labeled, room.secondHalf, slots)
        }
    }
}

/**
 * 편성 한 줄 — [라벨 칸 28] + 초상 칸(균등 폭).
 * 젠레스 뱅부는 **세로 구분선 뒤**에 따로 둔다(9/30) — 요원과 같은 줄에 섞이면 네 번째 요원처럼 읽혔다.
 * 칸은 **모두 같은 폭**(요원 · 뱅부 모두 weight 1) — 구분선은 1dp 라 간격을 흐트러뜨리지 않는다.
 */
@Composable
private fun TeamRow(label: String?, reserveLabel: Boolean, team: List<CombatAvatar>, slots: Int) {
    if (team.isEmpty()) return
    Row(verticalAlignment = Alignment.Top) {
        if (reserveLabel) {
            Box(Modifier.width(28.dp).height(36.dp), contentAlignment = Alignment.CenterStart) {
                if (label != null) Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary, maxLines = 1)
            }
        }
        val agents = team.filterNot { it.isBuddy }
        val buddy = team.firstOrNull { it.isBuddy }
        Row(Modifier.weight(1f)) {
            repeat(slots) { i ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { agents.getOrNull(i)?.let { Portrait(it) } }
            }
            if (buddy != null) {
                // 세로선 1 × 20 — 초상 36 의 가운데(위 8).
                Box(Modifier.padding(top = 8.dp).size(width = 1.dp, height = 20.dp).background(BuddyDivider))
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { Portrait(buddy) }
            }
        }
    }
}

/**
 * 초상 하나 — 원 36(#F7F8FA · 테두리 1 #EEF0F2) + 이름 12(위 4). 뱅부는 둥근 사각 36 · 반경 10.
 * 이름이 이 화면의 요점이라 보조색이 아니라 본문색으로. HoYoLAB 이 이름을 안 주면(캐시 미보유) 아이콘만 남는다.
 */
@Composable
private fun Portrait(a: CombatAvatar) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (a.isBuddy) {
            // 배경을 깔지 않는다 — 뱅부 그림은 바탕이 투명해 회색 면이 그대로 비쳤다.
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))) {
                if (a.iconUrl.isNotBlank()) {
                    AsyncImage(model = a.iconUrl, contentDescription = a.name.ifBlank { "뱅부" }, modifier = Modifier.size(36.dp), contentScale = ContentScale.Crop)
                }
            }
        } else {
            Box(Modifier.size(36.dp).clip(CircleShape).background(PortraitBg).border(1.dp, RowDivider, CircleShape)) {
                if (a.iconUrl.isNotBlank()) {
                    AsyncImage(model = a.iconUrl, contentDescription = a.name.ifBlank { null }, modifier = Modifier.size(36.dp), contentScale = ContentScale.Crop)
                }
            }
        }
        if (a.name.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            // 최대 2줄 · 가운데(11/29) — 1줄 말줄임은 「에이언즈…」처럼 이름을 잘랐다. 3줄 넘는 이름만 2줄에서 말줄임(안전장치).
            // 줄 수가 칸마다 달라도 초상은 위 정렬(TeamRow Top · Box TopCenter)이라 같은 자리에 선다.
            Text(
                a.name, fontSize = 12.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

private val BuddyDivider = Color(0xFFE3E5EA)

@Composable
private fun EmptyNote(text: String) {
    // fillMaxSize 금지 — 스크롤 컨테이너 안에서 높이 제약이 무한이다.
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center)
    }
}

/**
 * 엔드콘텐츠 첫 로딩 스켈레톤 — 예전 모드 카드(게임 칩 · 모드명 · 점수 · 주력 6명 · 층 줄 2개)와 같은 뼈대 2장.
 * 새 구조(히어로 · 칩 · 장부)의 로딩 시안이 없어 예전 모양 그대로 둔다(27.60.0). iOS `CombatClearSkeleton` 과 같다.
 */
@Composable
private fun CombatClearSkeleton() {
    // 카드 없이 섹션 둘 + GiBand(10/1) — 실물 모드 섹션과 같은 여백.
    Column(Modifier.fillMaxWidth()) {
        repeat(2) { i ->
            if (i > 0) GiBand()
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBox(Modifier.size(width = 40.dp, height = 18.dp))
                    SkeletonBox(Modifier.size(width = 110.dp, height = 16.dp))
                }
                Spacer(Modifier.height(12.dp))
                SkeletonBox(Modifier.size(width = 180.dp, height = 22.dp))
                Spacer(Modifier.height(14.dp))
                SkeletonBox(Modifier.size(width = 64.dp, height = 10.dp))
                Spacer(Modifier.height(8.dp))
                RosterSkeleton()
                repeat(2) {
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SkeletonBox(Modifier.size(width = 90.dp, height = 14.dp))
                        Spacer(Modifier.weight(1f))
                        SkeletonBox(Modifier.size(width = 44.dp, height = 18.dp))
                    }
                }
            }
        }
    }
}
