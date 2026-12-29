package com.gatcha.log.ui.game

import com.gatcha.log.ui.components.GlgHeaderGroupItem
import com.gatcha.log.ui.components.GlgHeaderButtonGroup
import com.gatcha.log.ui.components.GldsSection
import com.gatcha.log.ui.components.GldsBand
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.gatcha.log.ui.components.GlgTabHeaderHeight
import com.gatcha.log.ui.components.glgTabContentBottom
import com.gatcha.log.ui.components.GlgTopScrimFadeExtra as ScrimFadeExtra
import com.gatcha.log.ui.components.GlgPullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.data.CombatClearLogic
import com.gatcha.log.data.DateUtil
import com.gatcha.log.data.GachaReport
import com.gatcha.log.data.Game
import com.gatcha.log.data.GameChallenge
import com.gatcha.log.data.GameData
import com.gatcha.log.data.GameEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gatcha.log.ui.components.ListSkeleton
import com.gatcha.log.ui.components.GlassCard
import com.gatcha.log.ui.components.shareText
import com.gatcha.log.ui.components.openExternalLink
import com.gatcha.log.ui.components.GlgBackButton
import com.gatcha.log.ui.components.GlgDetailHeaderOverlay
import com.gatcha.log.ui.components.glgDetailContentTop
import com.gatcha.log.ui.components.GlgTopScrimFadeExtra
import com.gatcha.log.ui.components.GlgHeaderTitlePill
import com.gatcha.log.ui.components.GlgCircleIconButton
import com.gatcha.log.ui.components.GlgLineIcons
import com.gatcha.log.ui.components.GlgTabHeader
import com.gatcha.log.data.AttendanceLogic
import com.gatcha.log.data.GameInfoAnchor
import com.gatcha.log.data.HoyoGachaLogic
import com.gatcha.log.data.NewsLogic
import com.gatcha.log.data.ScheduleLogic
import com.gatcha.log.data.SpendingViewModel
import com.gatcha.log.data.api.EnkaChar
import com.gatcha.log.data.api.NewsItem
import com.gatcha.log.util.SafIO
import com.gatcha.log.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 게임정보 탭의 풀스크린 하위 페이지 (열리면 하단바·FAB 숨김) */
private enum class GiSub { Main, HoyoLink, Dashboard, Report, Gift, Schedule, News, NewsDetail, CharStats, CharRoster, Hoyoland, GameContent, CombatClear, Attendance, HoyoGacha }

/** 화면 전환 push/pop 방향용 계층 깊이. Main=0, 하위 페이지=1, 상세(목록서 진입)=2. */
private fun subDepth(s: GiSub): Int = when (s) {
    GiSub.Main -> 0
    // 호요랜드는 **일정 페이지에서도** 들어온다(Schedule=1). 같은 깊이로 두면 돌아올 때도
    // push 로 밀려, 뒤로가기인데 화면이 앞으로 나가는 것처럼 보였다.
    // 상세 대시보드는 **가챠 효율 리포트(1)의 하위**다 — 같은 깊이로 두면 리포트로 돌아올 때 push 로 밀린다.
    // 뽑기 기록은 데일리 퀵버튼에서 바로 들어가는 하위 페이지(1)다 — 2 로 두면 연동(1)으로 갈 때 pop 으로 밀리고 페이지 상태가 버려진다.
    GiSub.CharStats, GiSub.NewsDetail, GiSub.CombatClear, GiSub.Hoyoland, GiSub.Dashboard -> 2
    else -> 1
}

/**
 * 뒤로 가는 전환인가 — 얕은 쪽으로 가거나 **연동에서 나올 때**. 연동은 들어온 곳(linkReturn)으로만 돌아가는데,
 * 뽑기 기록(1)에서 들어오면 같은 깊이라 깊이만 보면 push 로 밀렸다(11/30 Grace).
 */
private fun isPop(from: GiSub, to: GiSub): Boolean = subDepth(to) < subDepth(from) || from == GiSub.HoyoLink

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameInfoScreen(
    viewModel: SpendingViewModel,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onSubPageChange: (Boolean) -> Unit = {},
) {
    val accent = LocalAccent.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val banners by viewModel.activeBanners.collectAsStateWithLifecycle()
    val events by viewModel.gameEvents.collectAsStateWithLifecycle()
    val notes by viewModel.liveNotes.collectAsStateWithLifecycle()
    val noteErrors by viewModel.noteErrors.collectAsStateWithLifecycle()
    val gameNews by viewModel.gameNews.collectAsStateWithLifecycle()
    val newsFailed by viewModel.newsFailed.collectAsStateWithLifecycle()
    val ledgers by viewModel.ledgers.collectAsStateWithLifecycle()
    val combat by viewModel.combat.collectAsStateWithLifecycle()
    val accountStats by viewModel.accountStats.collectAsStateWithLifecycle()
    val combatClears by viewModel.combatClears.collectAsStateWithLifecycle()
    val combatClearsLoading by viewModel.combatClearsLoading.collectAsStateWithLifecycle()
    val combatClearsFailed by viewModel.combatClearsFailed.collectAsStateWithLifecycle()
    val attendanceToday by viewModel.attendanceToday.collectAsStateWithLifecycle()
    val attendanceHistory by viewModel.attendanceHistory.collectAsStateWithLifecycle()
    val attendanceGames by viewModel.trackedAttendanceGames.collectAsStateWithLifecycle()
    val hoyolab by viewModel.hoyolabConfig.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val challenges by viewModel.challenges.collectAsStateWithLifecycle()
    val pity by viewModel.pity.collectAsStateWithLifecycle()
    val checkingIn by viewModel.checkingIn.collectAsStateWithLifecycle()
    val attendanceStreak by viewModel.attendanceStreak.collectAsStateWithLifecycle()
    // 토스트는 앱 루트(MainActivity)의 GldsToastRoot 가 처리(창이 떠 있으면 그 창의 GldsToastLayer)
    val enkaGiUid by viewModel.enkaGiUid.collectAsStateWithLifecycle()
    val enkaHsrUid by viewModel.enkaHsrUid.collectAsStateWithLifecycle()
    val enkaResult by viewModel.enkaResult.collectAsStateWithLifecycle()
    val enkaLoading by viewModel.enkaLoading.collectAsStateWithLifecycle()
    val gachaStats by viewModel.gachaStats.collectAsStateWithLifecycle()
    val gachaDashboard by viewModel.gachaDashboard.collectAsStateWithLifecycle()
    val spendings by viewModel.spendings.collectAsStateWithLifecycle()
    val gachaSpendByGame = remember(spendings) { GachaReport.spendByGameKey(spendings) }
    // 통합 게임 일정(패치·이벤트·콘텐츠 병합) — 데일리 아래 첫 섹션.
    val schedule = remember(banners, events, challenges) { ScheduleLogic.buildSchedule(banners, events, challenges) }
    val taskStats by viewModel.taskStats.collectAsStateWithLifecycle()
    val keyStatOverrides by viewModel.keyStatOverrides.collectAsStateWithLifecycle()
    val weaponRefinements by viewModel.weaponRefinement.collectAsStateWithLifecycle()
    val charCamps by viewModel.charCamp.collectAsStateWithLifecycle()
    val gameVersions by viewModel.gameVersions.collectAsStateWithLifecycle()
    val gameVersionsLoading by viewModel.gameVersionsLoading.collectAsStateWithLifecycle()
    // 게임정보 하위 풀스크린 페이지(연동 / 가챠 통계) — 열리면 상위(Scaffold)에 알려 하단바·FAB 숨김
    var subPage by remember { mutableStateOf(GiSub.Main) }
    // Enka 캐릭터 스탯 페이지 랜딩 대상
    var statChar by remember { mutableStateOf<EnkaChar?>(null) }
    var statCharGame by remember { mutableStateOf("genshin") }
    var rosterGame by remember { mutableStateOf("genshin") }
    // 스탯 상세에서 뒤로 갈 위치(섹션=Main, 보유목록=CharRoster)
    var statReturn by remember { mutableStateOf(GiSub.Main) }
    // 공지 상세 — 대상 글과, 뒤로 갈 위치(섹션=Main, 전체목록=News)
    var newsItem by remember { mutableStateOf<NewsItem?>(null) }
    var newsReturn by remember { mutableStateOf(GiSub.Main) }
    /** 상세 대시보드를 연 게임 — 리포트에서 누른 게임 블록의 키. */
    var dashboardGame by remember { mutableStateOf<String?>(null) }
    // 호요랜드 상세 — 뒤로 갈 위치(섹션=Main, 일정 페이지=Schedule).
    // 늘 Main 으로 돌아가던 시절엔 일정 페이지에서 들어간 사람이 한 번의 뒤로가기로
    // 두 페이지를 건너뛰었다(일정 → 게임정보 메인).
    var hoyolandReturn by remember { mutableStateOf(GiSub.Main) }
    // 호요랜드 상세에 들어가며 곧장 열 하위 페이지(섹션의 바로가기 4칸). 다른 진입점은 None.
    var hoyolandInitial by remember { mutableStateOf(HoyolandSub.None) }
    // HoYoLAB 연동에서 돌아갈 위치 — 뽑기 기록의 「HoYoLAB 연동 · 다시 연동」에서 들어오면 그 페이지로. 다른 진입점은 Main.
    var linkReturn by remember { mutableStateOf(GiSub.Main) }
    val openNews: (NewsItem, GiSub) -> Unit = { n, from ->
        newsItem = n
        newsReturn = from
        subPage = GiSub.NewsDetail
    }
    LaunchedEffect(subPage) { onSubPageChange(subPage != GiSub.Main) }

    // 내 캐릭터(Enka) — 탭에 들어오는 순간 시작한다. 섹션에 맡기면 스크롤로 그 항목이
    // 화면에 가까워질 때까지 조회가 시작되지 않는다(디스크 캐시 적중분은 즉시 표시).
    LaunchedEffect(hoyolab.isLinked) {
        if (hoyolab.isLinked) viewModel.autoLoadEnkaSection(listOf("genshin", "hsr", "zzz"))
    }
    // 신규 콘텐츠 — 진입 카드의 점 표시를 위해 목록까지 미리 받는다(내부에서 1회만 실제로 돈다).
    LaunchedEffect(Unit) { viewModel.loadGameVersions() }

    // 공지 알림 딥링크 — 알림에 실린 id 로 목록에서 글을 찾아 상세를 연다.
    // 알림을 탭한 직후엔 목록이 아직 비어 있을 수 있어(콜드 스타트) news 가 도착할 때까지 기다렸다 연다.
    val pendingNewsId by viewModel.pendingNewsId.collectAsStateWithLifecycle()
    LaunchedEffect(pendingNewsId, gameNews) {
        val id = pendingNewsId ?: return@LaunchedEffect
        val target = gameNews.firstOrNull { it.id == id } ?: return@LaunchedEffect
        viewModel.consumePendingNews()
        openNews(target, GiSub.Main)
    }
    val redeemState by viewModel.redeemState.collectAsStateWithLifecycle()
    val activeCodes by viewModel.activeCodes.collectAsStateWithLifecycle()
    val codesLoading by viewModel.codesLoading.collectAsStateWithLifecycle()
    val codesFailed by viewModel.codesFailed.collectAsStateWithLifecycle()
    val redeemedCodes by viewModel.redeemedCodes.collectAsStateWithLifecycle()
    val unusableCodes by viewModel.unusableCodes.collectAsStateWithLifecycle()

    // 홈 대시보드 카드에서 넘어온 경우 해당 섹션으로 스크롤 앵커링(1회성).
    //
    // 섹션은 아래 LazyColumn 에 [스페이서, 본문] 2칸씩 쌓이고 일부는 조건부(미연동·일정 없음)라,
    // 앞 섹션이 빠지면 뒤 인덱스가 통째로 당겨진다. 그래서 하드코딩하지 않고 같은 순서로 누적 계산한다.
    // (예전엔 하드코딩이라 호요랜드 섹션이 끼어든 뒤 NEWS 앵커가 호요랜드로 어긋나 있었다)
    val pendingAnchor by viewModel.pendingGameInfoAnchor.collectAsStateWithLifecycle()
    LaunchedEffect(pendingAnchor) {
        val anchor = pendingAnchor ?: return@LaunchedEffect
        val linked = hoyolab.isLinked
        val scheduleShown = schedule.isNotEmpty()
        var cursor = 1                                       // 0 헤더 스페이서 · 1 데일리
        val notesIdx = cursor                                // 섹션이 없을 때의 공통 폴백
        cursor += 2                                          // 호요랜드(데일리 바로 밑)
        if (linked) cursor += 2                              // 내 캐릭터
        val scheduleIdx = if (scheduleShown) cursor + 2 else notesIdx
        if (scheduleShown) cursor += 2                       // 게임 일정
        // ⚠️ 여기서 '주년'을 한 칸 더 세고 있었다. 주년은 게임 일정 상세의 탭으로 옮겨져
        // 이 목록에 없는데도 계산에만 남아, NEWS 앵커가 두 칸 밀려 계산기 자리로 스크롤됐다.
        val newsIdx = cursor + 2
        cursor += 2                                          // 공지
        // 전투 진행도는 본문 섹션이 아니라 데일리에서 들어가는 상세 페이지로 옮겼다 → 스크롤 대신 페이지 진입.
        if (anchor == GameInfoAnchor.COMBAT) {
            subPage = GiSub.GameContent
            viewModel.consumeGameInfoAnchor()
            return@LaunchedEffect
        }
        // 호요랜드도 스크롤이 아니라 페이지 진입이다 — 홈 카드에서 온 사람이 보려는 건
        // 게임정보 목록의 그 자리가 아니라 상세 내용이다.
        if (anchor == GameInfoAnchor.HOYOLAND) {
            hoyolandReturn = GiSub.Main
            hoyolandInitial = HoyolandSub.None
            subPage = GiSub.Hoyoland
            viewModel.consumeGameInfoAnchor()
            return@LaunchedEffect
        }
        val index = when (anchor) {
            GameInfoAnchor.SCHEDULE -> scheduleIdx
            GameInfoAnchor.NEWS -> newsIdx
            else -> notesIdx
        }
        listState.animateScrollToItem(index)
        viewModel.consumeGameInfoAnchor()
    }

    // HoYoLAB 연동 페이지 — 화면 스왑(게임정보 ↔ 연동) 슬라이드 push/pop
    val subPageStateHolder = rememberSaveableStateHolder()
    // ── 하위 페이지에서 **빠져나올 때** 그 페이지가 남긴 상태를 버린다.
    //
    // [rememberSaveableStateHolder] 는 키마다 상태를 들고 있어, 하위 페이지를 스크롤한 뒤
    // 메인으로 나왔다 다시 들어가면 **스크롤 위치가 그대로 복원됐다**(2026-09-17 제보).
    // 목록을 다시 여는 것은 "이어 보기" 가 아니라 처음부터 보는 일이라 맨 위에서 시작해야 한다.
    // iOS 는 NavigationLink 가 pop 할 때 뷰를 버리므로 이미 그렇게 동작한다 — 파리티도 맞는다.
    //
    // **얕은 쪽으로 나갈 때만** 버린다. 목록 → 상세 → 목록처럼 더 깊이 들어갔다 돌아오는
    // 경우는 보던 자리에 남아야 한다(그 자리로 돌아오려고 뒤로 간 것이다).
    var prevSub by remember { mutableStateOf(subPage) }
    LaunchedEffect(subPage) {
        val from = prevSub
        prevSub = subPage
        if (isPop(from, subPage)) {
            // 전환이 끝난 뒤에 버린다 — 도중에 지우면 밀려 나가는 화면이 빈 채로 깜빡인다.
            delay(GlgMotion.DurationStandard + 140L)
            subPageStateHolder.removeState(from)
        }
    }
    AnimatedContent(
        targetState = subPage,
        transitionSpec = {
            // 계층 깊이로 push/pop 방향 결정 (Main=0 < 하위=1 < 상세(CharStats)=2)
            if (!isPop(initialState, targetState)) {
                (slideInHorizontally(glgStandardSpec()) { it } + fadeIn(glgStandardSpec())) togetherWith
                    (slideOutHorizontally(glgStandardSpec()) { -it / 4 } + fadeOut(glgShortSpec()))
            } else {
                (slideInHorizontally(glgStandardSpec()) { -it / 4 } + fadeIn(glgStandardSpec())) togetherWith
                    (slideOutHorizontally(glgStandardSpec()) { it } + fadeOut(glgShortSpec()))
            }
        },
        label = "giSubPage",
    ) { page ->
        subPageStateHolder.SaveableStateProvider(page) {
            when (page) {
            GiSub.HoyoLink -> HoyolabLinkScreen(
                config = hoyolab,
                status = viewModel.hoyoLinkStatus.collectAsStateWithLifecycle().value,
                onSave = {
                    // 검증·저장에 실패하면(안내는 VM 이 띄운다) 폼을 닫지 않는다 — 입력을 다시 치게 하지 않는다.
                    if (viewModel.updateHoyolabConfig(it)) {
                        subPage = linkReturn
                        linkReturn = GiSub.Main
                        viewModel.refreshGameInfo(force = true)
                    }
                },
                onBack = { subPage = linkReturn; linkReturn = GiSub.Main },
            )
            // 리포트에서만 들어온다 — 뒤로가기는 들어온 곳(리포트)으로. 예전엔 게임 정보 첫 화면까지 한 번에 빠졌다(10/6).
            GiSub.Dashboard -> GachaDashboardScreen(
                dashboard = gachaDashboard,
                spendByGameKey = gachaSpendByGame,
                onBack = { subPage = GiSub.Report },
                initialGame = dashboardGame,
            )
            GiSub.CharStats -> {
                val c = statChar
                if (c != null) {
                    // 순위는 **같은 게임** 로스터 안에서만 낸다 — 게임마다 점수 지표가 다르다.
                    val enkaAll by viewModel.enkaResults.collectAsStateWithLifecycle()
                    val elementFxOn by viewModel.charElementFx.collectAsStateWithLifecycle()
                    val roster = enkaAll[statCharGame]?.profile?.chars.orEmpty()
                    val back = { subPage = statReturn }
                    // 뒤로가기는 페이저 **바깥에서 한 번만** 건다 — 안에 걸면 인접 페이지 몫까지
                    // 중복 등록된다.
                    BackHandler { back() }

                    val w = c.weapon
                    // ⚠️ 좌우 스와이프(HorizontalPager)는 걷어냈다. iOS 는 앱 최상위가 이미 TabView 라
                    // 페이지 컨테이너를 중첩하면 safe area 전파가 깨졌고(실기기 실측: 히어로가
                    // 상태바까지 못 올라가고 탭바가 본문을 덮음), 한쪽만 남기면 패리티가 갈린다.
                    EnkaStatPage(
                        c, statCharGame,
                        roster = roster,
                        elementFxEnabled = elementFxOn,
                        overrides = keyStatOverrides,
                        onSetOverride = { k, v -> viewModel.setKeyStatOverride(k, v) },
                        refinement = weaponRefinements["$statCharGame:${w?.id ?: 0}:${w?.refinement ?: 0}"],
                        onNeedRefinement = { id, lv -> viewModel.loadWeaponRefinement(statCharGame, id, lv) },
                        camp = charCamps["$statCharGame:${c.id}"],
                        onNeedCamp = { id -> viewModel.loadCharCamp(statCharGame, id) },
                        onBack = back,
                    )
                }
            }
            GiSub.CharRoster -> EnkaRosterPage(
                viewModel, rosterGame,
                onBack = { subPage = GiSub.Main },
                onOpenStats = { c, g -> statChar = c; statCharGame = g; statReturn = GiSub.CharRoster; subPage = GiSub.CharStats },
            )
            GiSub.Report -> SectionPage("가챠 효율 리포트", onBack = { subPage = GiSub.Main }, flat = true) {
                GachaReportSection(
                    stats = gachaStats,
                    spendByGameKey = gachaSpendByGame,
                    onImport = { uris -> scope.launch { viewModel.importGachaFromContents(SafIO.readTexts(context, uris)) } },
                    onClear = { viewModel.clearGachaRecords() },
                    onOpenDashboard = { gk -> dashboardGame = gk; subPage = GiSub.Dashboard },
                )
            }
            // 데일리 퀵버튼에서만 들어온다 — 뒤로가기는 메인으로.
            GiSub.HoyoGacha -> HoyoGachaPage(
                viewModel,
                onBack = { subPage = GiSub.Main },
                onLink = { linkReturn = GiSub.HoyoGacha; subPage = GiSub.HoyoLink },
            )
            GiSub.Gift -> GiftCodePage(
                hoyolab = hoyolab,
                state = redeemState,
                activeCodes = activeCodes,
                codesLoading = codesLoading,
                codesFailed = codesFailed,
                redeemedCodes = redeemedCodes,
                unusableCount = unusableCodes.size,
                onLoadCodes = { key, force -> viewModel.loadActiveCodes(key, force) },
                onRedeem = { key, c -> viewModel.redeemGiftCode(key, c) },
                onRedeemTyped = { key, c -> viewModel.redeemTypedCode(key, c) },
                onRedeemAll = { key -> viewModel.redeemAllCodes(key) },
                onRestoreUnusable = { key -> viewModel.restoreUnusableCodes(key) },
                onBack = { subPage = GiSub.Main; viewModel.resetRedeem() },
            )
            GiSub.GameContent -> SectionPage("전투 · 수입 일지", onBack = { subPage = GiSub.Main }, flat = true) {
                GameTabbedSection(
                    banners = banners,
                    combat = combat,
                    stats = accountStats,
                    ledgers = ledgers,
                    isRefreshing = isRefreshing,
                    linked = hoyolab.isLinked,
                )
            }
            // 진입은 데일리 카드 한 곳뿐이라 뒤로는 항상 메인이다(예전엔 '전투 · 수입 일지' 안에도
            // 같은 진입 행이 있어 돌아갈 곳을 기억해야 했는데, 그게 진입점 중복이었다).
            GiSub.CombatClear -> {
                // 진입할 때 받는다 — 시즌 2개치라 무거워서 게임정보 새로고침에 얹지 않았다.
                // 상태 화면 ↔ 본 화면이 갈아 끼워져도 다시 받지 않게 두 갈래 바깥에 둔다.
                LaunchedEffect(Unit) { viewModel.refreshCombatClears() }
                val hasModes = remember(combatClears) { CombatClearLogic.byMode(combatClears).isNotEmpty() }
                if (hoyolab.isLinked && hasModes) {
                    // 기록이 있으면 히어로 화면(27.60.0 엔드콘텐츠) — 히어로가 헤더 뒤까지 올라가 SectionPage 를 쓰지 않는다.
                    CombatClearPage(
                        clears = combatClears,
                        loading = combatClearsLoading,
                        onBack = { subPage = GiSub.Main },
                        onRefresh = { viewModel.refreshCombatClears(force = true) },
                    )
                } else SectionPage(
                    "엔드콘텐츠",
                    onBack = { subPage = GiSub.Main }, flat = true,
                    // 헤더 새로고침 — 진입할 때 한 번 받는 값이라(10분 안엔 캐시) 방금 깬 층을 보려면 직접 당겨야 한다.
                    actions = {
                        GlgCircleIconButton(
                            GlgLineIcons.Refresh, "새로고침",
                            loading = combatClearsLoading,
                            enabled = hoyolab.isLinked && !combatClearsLoading,
                        ) { viewModel.refreshCombatClears(force = true) }
                    },
                ) {
                    CombatClearContent(
                        clears = combatClears,
                        loading = combatClearsLoading,
                        linked = hoyolab.isLinked,
                        failed = combatClearsFailed,
                        onRetry = { viewModel.refreshCombatClears(force = true) },
                    )
                }
            }
            GiSub.Attendance -> SectionPage("출석 체크 현황", onBack = { subPage = GiSub.Main }, flat = true) {
                AttendanceDetailContent(
                    summary = AttendanceLogic.summary(attendanceHistory, attendanceToday, attendanceStreak, games = attendanceGames),
                    history = attendanceHistory,
                    games = attendanceGames,
                    checkingIn = checkingIn,
                    onCheckIn = { viewModel.attemptCheckIn(it) },
                    onCheckInAll = { viewModel.checkInAll() },
                )
            }
            // 일정만 `SectionPage` 를 안 쓴다 — 주간 표를 `stickyHeader` 로 고정해야 하는데
            // 그건 LazyColumn 전용이라, 페이지가 자기 리스트·헤더를 직접 들고 있다.
            GiSub.Schedule -> {
                val collabExpanded by viewModel.collabBannerExpanded.collectAsState()
                GameScheduleFullPage(
                    banners, events, challenges,
                    collabExpanded = collabExpanded,
                    onToggleCollab = { viewModel.setCollabBannerExpanded(!collabExpanded) },
                    onOpenHoyoland = { hoyolandReturn = GiSub.Schedule; hoyolandInitial = HoyolandSub.None; subPage = GiSub.Hoyoland },
                    onBack = { subPage = GiSub.Main },
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.refreshGameInfo(force = true) },
                )
            }
            GiSub.NewsDetail -> SectionPage(
                "공지",
                onBack = { subPage = newsReturn; viewModel.clearNewsArticle() }, flat = true,
                actions = {
                    val n = newsItem
                    if (n != null && n.url.isNotBlank()) {
                        // 공유 — 제목 + 링크(NewsLogic.shareText). 링크만 보내면 메신저에 URL 만
                        // 덩그러니 뜬다 — HoYoLab 은 og: 태그가 없어 미리보기가 안 잡힌다.
                        // 공유 · 브라우저는 붙어 있으니 캡슐 하나(C 「묶음 캡슐」, 10/15). 면은 불투명이라 본문(공지 이미지)이 비치지 않는다.
                        GlgHeaderButtonGroup {
                            GlgHeaderGroupItem(GlgLineIcons.Share, "공유") {
                                shareText(context, NewsLogic.shareText(n))
                            }
                            // 브라우저 — 표·동영상처럼 앱이 못 살리는 요소는 원문에서 봐야 한다.
                            GlgHeaderGroupItem(GlgLineIcons.External, "브라우저에서 보기") {
                                openExternalLink(context, NewsLogic.shareUrl(n))
                            }
                        }
                    }
                },
            ) {
                val n = newsItem
                if (n != null) NewsDetailContent(viewModel, n)
            }

            GiSub.News -> {
                // 칩 상태를 페이지가 쥔다 — 고정줄(칩)과 본문(목록)이 서로 다른 컴포저블이라
                // 목록 안에 두면 필터가 고정줄에 닿지 않는다.
                var newsChip by rememberSaveable { mutableStateOf("all") }
                SectionPage(
                    "공지·뉴스",
                    onBack = { subPage = GiSub.Main }, flat = true,
                    actions = { NewsFilterAction(gameNews, newsChip) { newsChip = it } },
                ) {
                    NewsFullContent(gameNews, newsChip, onOpen = { openNews(it, GiSub.News) })
                }
            }
            GiSub.Hoyoland -> HoyolandDetailPage(viewModel, onBack = { subPage = hoyolandReturn }, initialPage = hoyolandInitial)
            // 흰 바탕 — 앱 공통 배경(강조색 틴트)이 카드 없는 섹션 사이로 비치지 않게(10/1, iOS 와 같다).
            GiSub.Main -> Box(Modifier.fillMaxSize().background(Color.White)) {
            val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            // 상단 스크림 — 콘텐츠가 헤더(버튼) 아래로 스크롤될 때만 배경색 그라데이션으로 살짝 흐린다.
            // 최상단에선 숨겨 화면을 넓게 쓰고, 스크롤 중에는 버튼 뒤로 지나가는 글자가 겹쳐 읽히지 않게 한다.
            // (지출 탭과 같은 규격)
            val scrolled by remember {
                derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
            }
            val topScrimAlpha by animateFloatAsState(if (scrolled) 0.88f else 0f, label = "topScrim")
            GlgPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refreshGameInfo(force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            // 좌우 여백은 **섹션마다** 준다(GiSection). 예전엔 LazyColumn 이 통째로 들고 있었는데,
            // 그러면 데일리 히어로가 화면 끝까지 못 간다 — 히어로는 색이 가장자리까지 닿아야 한다.
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = glgTabContentBottom()),
            ) {
            // 앵커 인덱스 유지용 빈 item — 이 목록의 스크롤 앵커(홈 딥링크)가 인덱스로 계산되므로
            // 없애면 뒤가 전부 하나씩 당겨진다. 상태바+헤더 높이는 히어로가 자기 배경과 함께 가진다.
            item { Spacer(Modifier.height(0.dp)) }
            // 최상단 히어로 — 급한 할 일이 지면을 지배한다
            item {
                val hoyoLinkAlert by viewModel.hoyoLinkAlert.collectAsStateWithLifecycle()
                DailyHeroSection(
                    linkAlert = hoyoLinkAlert,
                    topInset = topInset,
                    notes = notes,
                    noteErrors = noteErrors,
                    attendanceToday = attendanceToday,
                    attendanceHistory = attendanceHistory,
                    hoyolab = hoyolab,
                    checkingIn = checkingIn,
                    streak = attendanceStreak,
                    attendanceGames = attendanceGames,
                    taskStats = taskStats,
                    gameVersions = gameVersions,
                    gameVersionsLoading = gameVersionsLoading,
                    onCheckIn = { viewModel.attemptCheckIn(it) },
                    onCheckInAll = { viewModel.checkInAll() },
                    onConfigClick = { subPage = GiSub.HoyoLink },
                    onOpenAttendance = { subPage = GiSub.Attendance },
                    onOpenGameContent = { subPage = GiSub.GameContent },
                    onOpenClears = { subPage = GiSub.CombatClear },
                    onOpenHoyoGacha = if (HoyoGachaLogic.games(hoyolab).isNotEmpty()) ({ subPage = GiSub.HoyoGacha }) else null,
                )
            }
            // 호요랜드 — 「오늘 할 일」 바로 밑(미연동이면 데일리 자리의 연동 안내 밑). 바로가기 4칸이 하위 페이지로
            // 곧장 들어간다. 폐막 뒤에는 상태 줄(+ 공지)로 줄어든다(HoyolandSection).
            item { GiBand() }
            item {
                // 섹션 틀(좌우 20 · 위 22 · 아래 20)은 HoyolandSection 이 GldsSection 으로 스스로 갖는다(12/1).
                val hoyolandEntry by viewModel.hoyolandEntry.collectAsState()
                HoyolandSection(
                    onOpen = { sub ->
                        hoyolandReturn = GiSub.Main
                        hoyolandInitial = sub
                        subPage = GiSub.Hoyoland
                    },
                    entry = hoyolandEntry,
                )
            }
            // 숙제 완주율은 별도 섹션을 두지 않는다 — 데일리의 게임 줄에 완주율까지 함께 들어간다.
            // 내 캐릭터(보유 전체 로스터) — 데일리 다음. 미연동이면 섹션·상단 여백까지 통째 생략(빈 여백 방지).
            if (hoyolab.isLinked) {
                item { GiBand() }
                item {
                    // 아래 4 — 게임 블록이 스스로 위아래 16 을 가져 띠까지 눈에 20(10/1).
                    GiSection(bottom = 4.dp) {
                    EnkaCharSection(
                        viewModel,
                        onOpenStats = { c, g -> statChar = c; statCharGame = g; statReturn = GiSub.Main; subPage = GiSub.CharStats },
                        // 더보기로 새로 진입 시엔 보유목록 상태(스크롤/필터) 초기화 — 상세→뒤로 복귀는 SaveableStateProvider 가 유지
                        onOpenAll = { g -> rosterGame = g; subPageStateHolder.removeState(GiSub.CharRoster); subPage = GiSub.CharRoster },
                        onOpenHoyolab = { subPage = GiSub.HoyoLink },
                    )
                    }
                }
            }
            // 통합 게임 일정 — 게임 구분 없이 전부. 게임별로 좁혀 보는 건 상세 페이지에서 한다.
            if (schedule.isNotEmpty()) {
                item { GiBand() }
                // 아래 8 — 마지막 게임 줄이 위아래 12 를 가진다(10/1).
                // 섹션 틀(좌우 20 · 위 22 · 아래 8)은 GameScheduleSection 이 GldsSection 으로 스스로 갖는다(12/1 C안 — 머리 「전체 보기」 때문, 호요랜드와 같다).
                item { GameScheduleSection(schedule, banners, onSeeAll = { subPage = GiSub.Schedule }) }
            }
            // 공지·뉴스 — 게임별 최신 공지(탭하면 HoYoLab 열기).
            item { GiBand() }
            // 아래 8 — 마지막 공지 줄이 위아래 12 를 가진다(10/1).
            item {
                GiSection(bottom = 8.dp) {
                    NewsSection(
                        gameNews,
                        onSeeAll = { subPage = GiSub.News },
                        onOpen = { openNews(it, GiSub.Main) },
                        failed = newsFailed,
                        onRetry = { viewModel.refreshGameInfo(force = true) },
                    )
                }
            }
            // 진입 카드 — 다른 섹션과 같은 20dp. 예전엔 [20 · 계산기 · 12 · 리포트] 였는데
            // 계산기를 걷어내면서 두 여백이 붙어 32dp 가 됐다(이 카드만 아래로 떠 보였다).
            item { GiBand() }
            item { GiSection { NavEntryCard(Icons.Default.BarChart, "가챠 효율 리포트", "UIGF/SRGF 분석 · 단가 · 천장 분포") { subPage = GiSub.Report } } }
            // 목록 끝에는 여백을 두지 않는다 — 탭바까지의 간격은 contentPadding 이 전담(예전엔 32dp).
        }
    }
            // 상단 스크림 — **상태바 영역만** 덮는다(헤더 버튼 줄은 그대로 투명).
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(topInset + ScrimFadeExtra)
                    .graphicsLayer { alpha = topScrimAlpha }
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White,
                            0.35f to Color.White,
                            1f to Color.Transparent,
                        ),
                    ),
            )
            // 헤더 오버레이 — 투명 바, 버튼만 불투명. 콘텐츠가 버튼 아래로 지나간다. 상태바 인셋 적용.
            Box(Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp)) {
                GlgTabHeader("") {
                    // 순서: 새로고침 → 리딤코드 → HoYoLAB 연동.
                    // 연동 버튼에 톱니를 쓰면 마이페이지의 '설정'과 같은 아이콘이 되어, 같은 곳으로
                    // 가는 줄 안다. 여기서 여는 건 앱 설정이 아니라 **HoYoLAB 쿠키를 넣는 곳**이라
                    // 맞물린 고리를 쓴다(10/14, 열쇠는 선이 가늘어 보여 바꿨다 — 앱 안에서 이 아이콘은 여기뿐이다).
                    // 셋을 캡슐 하나로 묶는다(C 「묶음 캡슐」, 10/15). 리딤코드가 빠지면 칸과 세로선이 같이 빠진다.
                    GlgHeaderButtonGroup {
                        GlgHeaderGroupItem(GlgLineIcons.Refresh, "새로고침", enabled = !isRefreshing) {
                            viewModel.refreshGameInfo(force = true)
                        }
                        if (hoyolab.isLinked) {
                            GlgHeaderGroupItem(GlgLineIcons.Gift, "리딤코드") { subPage = GiSub.Gift }
                        }
                        GlgHeaderGroupItem(GlgLineIcons.Link, "HoYoLAB 연동") {
                            subPage = GiSub.HoyoLink
                        }
                    }
                }
            }
            }
        }
        }
    }

}

/**
 * 게임 정보 탭 섹션의 좌우 여백.
 *
 * 예전엔 LazyColumn 이 `padding(horizontal = 16.dp)` 를 통째로 들고 있었다. 그러면 어떤 섹션도
 * 화면 끝까지 못 간다 — 데일리 히어로는 색이 가장자리에 닿아야 해서 이 방식으로 바꿨다.
 * 히어로만 이 래퍼 없이 전폭으로 그린다.
 */
@Composable
private fun GiSection(bottom: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    // ⚠️ Column 이어야 한다. Box 로 두면 섹션이 내보내는 형제들(제목 Text · 카드)이 **같은 자리에
    // 겹쳐** 쌓이고, 나중에 그려지는 카드가 제목을 덮는다 — '게임 일정'·'공지·뉴스' 제목이
    // 통째로 안 보이던 원인이다. 섹션 하나가 한 덩어리(Column)만 내보낸다는 보장이 없다.
    // 카드 없이 화면 폭 섹션 — 좌우 20 · 위 22 · 아래 20, 섹션 사이는 [GiBand](마이페이지 · 지출과 같은 규격).
    // [bottom] — 마지막 줄이 스스로 아래 여백을 가지면 그만큼 덜어 띠까지 눈에 20(10/1). 맨 아래 섹션은 20.
    GldsSection(bottom = bottom, content = content)
}

/** 게임 정보 섹션 사이 10 띠. */
@Composable
internal fun GiBand() = GldsBand()

/** 페이지로 분류된 섹션 진입 카드 (아이콘 + 제목 + 설명 + 셰브론). */
@Composable
private fun NavEntryCard(
    icon: ImageVector,
    title: String,
    sub: String,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    // 카드 없이 한 줄 — 줄 전체가 눌린다.
    run {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(sub, fontSize = 13.sp, color = TextSecondary, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * 페이지로 분류된 섹션 래퍼 — 뒤로가기 + 섹션 자체 콘텐츠 스크롤. (섹션 내부 헤더 사용)
 *
 * 홈도 쓴다(호요랜드 배너 → 상세). 홈에서 같은 모양의 래퍼를 따로 만들면 헤더 높이·스크롤
 * 연동이 두 벌이 되므로 여기 하나를 공유한다.
 */
@Composable
internal fun SectionPage(
    title: String,
    onBack: () -> Unit,
    /** 헤더 우측 액션(공유·브라우저 등). 없으면 제목만. */
    actions: @Composable RowScope.() -> Unit = {},
    /**
     * 당겨서 새로고침 — 주면 붙고, 안 주면 없다(기본).
     *
     * 원격 데이터를 그리는 페이지에만 필요하다. 호요랜드가 대표적이다 —
     * 운영 어드민에서 고친 값을 **기다리지 않고 지금 확인**하는 통로가 있어야 한다.
     */
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    /**
     * 스크롤 상태 — 주지 않으면 이 페이지가 직접 만든다(기본).
     *
     * 밖에서 주는 경우는 하나다: **하위 페이지를 다녀와도 스크롤이 남아야 할 때.** 페이지가
     * `AnimatedContent` 로 갈아 끼워지면 안에서 만든 상태는 매번 새로 생겨 맨 위로 돌아간다.
     */
    scrollState: androidx.compose.foundation.ScrollState? = null,
    /**
     * 화면 아래에 **고정으로 붙는 줄** — 스크롤과 무관하게 늘 보인다.
     * 굿즈 목록의 합계 바처럼 "지금까지 고른 결과"를 계속 보여줘야 하는 자리에 쓴다.
     */
    bottomBar: (@Composable () -> Unit)? = null,
    /**
     * 헤더 **바로 아래에 붙박이로 서는 줄** — [bottomBar] 의 짝이다.
     *
     * 굿즈 목록의 게임 탭처럼 "지금 무엇으로 거르고 있는가" 를 스크롤 내내 보여야 하는 자리에
     * 쓴다. 목록이 100줄이라 탭이 같이 밀려 올라가면, 거르는 중이라는 사실도 바꾸는 방법도
     * 화면에서 사라진다.
     *
     * 높이는 재서 콘텐츠 위 여백으로 되돌린다 — 숫자로 박아 두면 탭이 한 줄에서 두 줄이 되는
     * 순간(게임이 늘거나 글자가 길어지면) 첫 항목이 가린다.
     */
    stickyTop: (@Composable () -> Unit)? = null,
    /**
     * 본문을 **게으른 목록**으로 그린다 — 주면 [content] 대신 쓴다.
     *
     * 기본 본문은 Column 스크롤이라 항목이 몇 개든 진입 첫 프레임에 전부 합성된다. 굿즈 105장처럼
     * 카드마다 애니메이션 · 사진 요청이 걸린 목록은 들어갈 때와 첫 스크롤에서 버벅였다(2026-09-15 갤럭시).
     * 당겨서 새로고침은 이 모드에서 붙지 않는다(쓰는 곳이 굿즈 목록뿐이고 거기엔 없다).
     */
    lazyContent: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
    /**
     * 스크롤하면 헤더 뒤에 차오르는 바탕판. 기본은 꺼짐 — **다른 상세 페이지처럼** 콘텐츠가 투명 헤더 밑으로
     * 지나간다(켜 두면 흰 판에 본문이 잘려 보였다, 11/29). 붙박이 줄(탭)이 있는 페이지만 켠다 — 판이 없으면 목록이
     * 헤더 · 탭 사이로 비쳐 지나간다. [lazyContent] 갈래는 이 값과 상관없이 판을 깐다(쓰는 곳이 붙박이 탭 있는 굿즈 목록뿐).
     */
    showBackdrop: Boolean = false,
    /**
     * 본문을 스크롤하지 않는다 — 본문이 헤더 아래 **남은 화면 전체**를 받는다(`fillMaxSize` 로 채운다).
     * 화면에 꼭 맞춰 그리는 페이지(배치도 가로 보기)에 쓴다. 당겨서 새로고침과 함께 쓰지 않는다.
     */
    scrollable: Boolean = true,
    /**
     * 카드 없는 페이지(10/1) — 흰 바탕 · 좌우 여백 없음(섹션이 스스로 좌우 20 을 둔다) · 차오르는 바탕판도 흰색.
     * 카드를 걷은 페이지부터 하나씩 켠다 — 기본값(false)은 예전 그대로(좌우 16 · 강조색 틴트 바탕).
     */
    flat: Boolean = false,
    content: @Composable () -> Unit = {},
) {
    BackHandler { onBack() }
    val sidePad = if (flat) 0.dp else 16.dp
    // 맨 아래 여백 — flat 은 마지막 섹션이 아래 20 을 스스로 두므로 틀은 더하지 않는다(GLDS 2.0, 10/1).
    // 남는 건 겹쳐 그려지는 것(제스처 바 · 하단 고정 바)을 비키는 만큼뿐이다. 카드형(옛) 페이지는 예전 24 그대로.
    val endPad = if (flat) 0.dp else 24.dp
    val pageBg = if (flat) Color.White else Color.Transparent
    val backdropColor = if (flat) Color.White else LocalAccentTint.current
    // 탭 페이지와 같은 구조 — 콘텐츠는 상태바 뒤까지 스크롤되고, 헤더는 그 위에 고정된다.
    @Suppress("NAME_SHADOWING")
    val scrollState = scrollState ?: rememberScrollState()
    val density = LocalDensity.current
    var stickyHeight by remember { mutableStateOf(0.dp) }
    // 헤더 + 붙박이 줄 뒤에 깔리는 바탕 — **스크롤할 때만 찬다.**
    //
    // 늘 깔아 두면 탭 둘레로 네모난 판이 서서 화면이 거기서 잘린 것처럼 보이고, 아예 없애면
    // 목록이 헤더·탭 사이 틈으로 비쳐 지나간다. 맨 위에서는 투명, 내리면 차오르게 해서 둘 다
    // 피한다(헤더 스크림이 상태바에 쓰는 방식과 같은 규칙이다).
    //
    // 공용 부품인 GlgDetailHeaderOverlay 를 고치지 않는 이유: 거긴 "콘텐츠가 헤더 밑으로
    // 지나가는 연출" 을 일부러 유지하는 자리라, 손대면 상세 페이지 전부가 같이 바뀐다.
    val scrolled = scrollState.value > 0
    val backdropAlpha by animateFloatAsState(if (scrolled) 1f else 0f, label = "sectionBackdrop")
    val backdrop: @Composable BoxScope.() -> Unit = {
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .height(glgDetailContentTop() + stickyHeight)
                .graphicsLayer { alpha = backdropAlpha }
                .background(backdropColor),
        )
    }
    val stickyBar: (@Composable BoxScope.() -> Unit)? = stickyTop?.let { slot ->
        {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = glgDetailContentTop())
                    .padding(horizontal = if (flat) 20.dp else 16.dp)
                    .onSizeChanged { stickyHeight = with(density) { it.height.toDp() } },
            ) { slot() }
        }
    }
    if (lazyContent != null) {
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val listScrolled by remember {
            derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
        }
        val listBackdropAlpha by animateFloatAsState(if (listScrolled) 1f else 0f, label = "sectionBackdropList")
        Box(Modifier.fillMaxSize().background(pageBg)) {
            // 제스처 바 **밑까지** 스크롤된다(다른 상세 페이지와 같다). 대신 그 높이를 아래 여백에 한 번만 넣는다 —
            // navigationBarsPadding 으로 목록을 잘라 두고 하단 바 여백에 또 더하면 바 위가 제스처 바만큼 더 비었다.
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = sidePad, end = sidePad,
                    top = glgDetailContentTop() + stickyHeight, bottom = endPad + navBottom,
                ),
            ) { lazyContent() }
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(glgDetailContentTop() + stickyHeight)
                    .graphicsLayer { alpha = listBackdropAlpha }
                    .background(backdropColor),
            )
            GlgDetailHeaderOverlay(title, onBack, listScrolled, actions = actions)
            stickyBar?.invoke(this)
            bottomBar?.let { Box(Modifier.align(Alignment.BottomCenter)) { it() } }
        }
        return
    }
    if (!scrollable) {
        Box(Modifier.fillMaxSize().background(pageBg)) {
            Column(
                Modifier.fillMaxSize().navigationBarsPadding()
                    .padding(horizontal = sidePad)
                    .padding(top = glgDetailContentTop() + stickyHeight, bottom = 16.dp),
            ) { content() }
            GlgDetailHeaderOverlay(title, onBack, scrollState = scrollState, actions = actions)
        }
        return
    }
    Box(Modifier.fillMaxSize().background(pageBg)) {
        if (onRefresh != null) {
            GlgPullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(scrollState)
                        .padding(horizontal = sidePad)
                        .padding(top = glgDetailContentTop() + stickyHeight),
                ) {
                    content()
                    Spacer(Modifier.height(endPad))
                }
            }
            if (showBackdrop) backdrop()
            GlgDetailHeaderOverlay(title, onBack, scrollState = scrollState, actions = actions)
            stickyBar?.invoke(this)
            bottomBar?.let { Box(Modifier.align(Alignment.BottomCenter)) { it() } }
            return@Box
        }
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(scrollState)
                .padding(horizontal = sidePad)
                .padding(top = glgDetailContentTop() + stickyHeight),
        ) {
            content()
            Spacer(Modifier.height(endPad))
        }
        if (showBackdrop) backdrop()
        GlgDetailHeaderOverlay(title, onBack, scrollState = scrollState, actions = actions)
        stickyBar?.invoke(this)
        bottomBar?.let { Box(Modifier.align(Alignment.BottomCenter)) { it() } }
    }
}
