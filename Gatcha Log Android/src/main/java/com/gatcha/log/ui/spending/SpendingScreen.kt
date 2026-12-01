package com.gatcha.log.ui.spending

import com.gatcha.log.ui.components.GldsBottomSheet
import com.gatcha.log.ui.components.GlgHeaderGroupItem
import com.gatcha.log.ui.components.GlgHeaderButtonGroup
import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.ui.components.gldsToastObstacle
import com.gatcha.log.ui.components.glgHeaderSurface
import com.gatcha.log.data.PickupTag
import com.gatcha.log.data.SpendingViewModel

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.gatcha.log.ui.components.GlgBadge
import com.gatcha.log.ui.components.GlgChip
import com.gatcha.log.ui.components.GlgChipVariant
import com.gatcha.log.ui.components.GlgDropdownItem
import com.gatcha.log.ui.components.GlgDropdownMark
import com.gatcha.log.ui.components.GlgDropdownMenu
import com.gatcha.log.ui.components.GldsChip
import com.gatcha.log.ui.components.GlgLineIcons
import com.gatcha.log.ui.components.GlgTabBarCircleButton
import com.gatcha.log.ui.components.glgAboveTabBarFabBottom
import com.gatcha.log.ui.components.glgTabContentBottom
import com.gatcha.log.ui.components.glgAboveTabBarFabEnd
import com.gatcha.log.ui.components.GlgDatePickerDialog
import com.gatcha.log.ui.components.GlgDialog
import com.gatcha.log.ui.components.GlgPullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gatcha.log.data.DateUtil
import com.gatcha.log.data.GameData
import com.gatcha.log.data.Spending
import com.gatcha.log.ui.components.GlassCard
import com.gatcha.log.ui.components.GldsButton
import com.gatcha.log.ui.components.GldsSize
import com.gatcha.log.ui.components.GldsVariant
import com.gatcha.log.ui.components.GlgTabHeader
import com.gatcha.log.ui.components.GlgTabHeaderHeight
import com.gatcha.log.ui.components.GlgTopScrimFadeExtra as ScrimFadeExtra
import com.gatcha.log.ui.theme.*
import com.gatcha.log.util.won
import java.util.Calendar

private enum class PeriodFilter(val label: String) { ALL("전체"), THIS_MONTH("이번 달"), LAST_MONTH("지난 달"), THIS_YEAR("올해"), CUSTOM("기간 지정") }

/** 하루의 시작(00:00) 밀리초 — 기간 지정 경계 계산용. */
private fun startOfDay(millis: Long): Long = DateUtil.localTimeOnDay(millis, 0)
private const val DAY_MS = 86_400_000L
private enum class SortOrder(val label: String) { DATE_DESC("최신순"), DATE_ASC("오래된순"), AMOUNT_DESC("금액 높은순") }

/** 지출 탭 내 하위 페이지 네비게이션 상태 (List=목록, Insight=인사이트(연간 리포트 포함), Detail=지출 상세). */
private sealed interface SpendingScreenNav {
    data object List : SpendingScreenNav
    data object Insight : SpendingScreenNav
    data object Calendar : SpendingScreenNav
    data class Detail(val spending: Spending) : SpendingScreenNav
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpendingScreen(
    viewModel: SpendingViewModel,
    onEditSpending: (Spending) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onSubPageChange: (Boolean) -> Unit = {},
) {
    val spendings by viewModel.spendings.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val compact by viewModel.spendingCompact.collectAsStateWithLifecycle()
    // 게임 필터 — 다중 선택(빈 Set = 전체). 필터 바텀시트에서 토글.
    // 필터 · 정렬은 rememberSaveable — 지출을 추가 · 수정하고 돌아오거나 탭을 오가면 이 화면이 컴포지션에서
    // 빠졌다 들어오는데, remember 라 그때마다 초기화됐다(2026-09-28 점검). 탭의 SaveableStateProvider 가 지켜 준다.
    var selectedGames by rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.listSaver<Set<String>, String>({ it.toList() }, { it.toSet() }),
    ) { mutableStateOf(emptySet()) }
    var period by rememberSaveable { mutableStateOf(PeriodFilter.ALL) }
    // 기간 지정(직접 범위) — 기본값 '최근 한 달'. 시작>끝이면 판정에서 뒤집어 쓴다.
    var customStart by rememberSaveable { mutableStateOf(System.currentTimeMillis() - 30 * DAY_MS) }
    var customEnd by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    // 기간 지정 줄에서 연 날짜 선택 대상 — null=닫힘, 0=시작, 1=종료.
    var quickPickTarget by remember { mutableStateOf<Int?>(null) }
    var paymentFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var sortOrder by rememberSaveable { mutableStateOf(SortOrder.DATE_DESC) }
    // 선택 모드(다중 선택) — 일괄 편집/삭제용.
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 아래 필터 바 — 기본 닫힘, 헤더 필터 버튼으로만 열고 닫는다. remember 라 탭을 떠나면(컴포지션에서 빠지면) 닫힌다.
    // 회전은 액티비티가 configChanges 로 받아 remember 가 그대로 산다 — rememberSaveable 은 탭의 SaveableStateProvider 가 살려 둬 쓰지 않는다.
    var filterBarOpen by remember { mutableStateOf(false) }
    val showBulkEdit = remember { mutableStateOf(false) }
    // 일괄 삭제 확인 — 예전엔 누르는 즉시 지워졌다(단건 삭제는 묻는데 여기만 빠져 있었다).
    val confirmBulkDelete = remember { mutableStateOf(false) }
    fun exitSelection() { selectionMode = false; selectedIds = emptySet() }
    // 걸린 조건을 모두 푼다(정렬 포함) — 결과 줄 「초기화」와 빈 상태 「필터 초기화」가 같이 쓴다.
    fun resetFilters() { selectedGames = emptySet(); period = PeriodFilter.ALL; paymentFilter = null; sortOrder = SortOrder.DATE_DESC }
    // 지출 추가/수정 에디터는 루트 페이지 전환이라 이 화면이 컴포지션에서 빠진다 → 상세 진입 후
    // 에디터를 그냥 닫으면 nav 가 List 로 초기화돼 리스트로 튕기던 문제. 열린 상세 id 를
    // rememberSaveable 로 보존해, 재진입(에디터 닫힘·탭 복귀) 시 상세로 복원한다(iOS 내비 스택과 동일).
    var savedDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    var nav by remember {
        val restored: SpendingScreenNav = savedDetailId
            ?.let { id -> spendings.firstOrNull { it.id == id } }
            ?.let { sp -> SpendingScreenNav.Detail(sp) }
            ?: SpendingScreenNav.List
        mutableStateOf(restored)
    }
    // 하위 페이지(연간 리포트·지출 상세)에서 시스템 뒤로가기 시 앱 종료가 아니라 목록으로 복귀
    BackHandler(enabled = nav != SpendingScreenNav.List) { nav = SpendingScreenNav.List }
    BackHandler(enabled = selectionMode) { exitSelection() }
    // 하위 페이지가 열리면 상위(Scaffold)에 알려 하단바·FAB를 숨김 + 상세 id 보존. (선택 모드는 탭바 유지 — 그 위에 선택 바 노출)
    LaunchedEffect(nav) {
        onSubPageChange(nav != SpendingScreenNav.List)
        savedDetailId = (nav as? SpendingScreenNav.Detail)?.spending?.id
    }


    // 지난 달 연/월 — 「이번 달」과 **같은 시계**(displayYear/Month)에서 뺀다. 예전엔 처음 그릴 때 한 번만 계산해
    // 앱을 켠 채 달이 바뀌면 틀린 달을 가리켰다.
    val (lastY, lastM) = if (viewModel.displayMonth == 1) (viewModel.displayYear - 1) to 12
                         else viewModel.displayYear to (viewModel.displayMonth - 1)

    AnimatedContent(
        targetState = nav,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState !is SpendingScreenNav.List) {
                // 하위 페이지 열기: 오른쪽에서 슬라이드 인 (push)
                (slideInHorizontally(glgStandardSpec()) { w -> w } + fadeIn(glgStandardSpec())) togetherWith
                    (slideOutHorizontally(glgStandardSpec()) { w -> -w / 4 } + fadeOut(glgShortSpec()))
            } else {
                // 목록으로 복귀: 오른쪽으로 슬라이드 아웃 (pop)
                (slideInHorizontally(glgStandardSpec()) { w -> -w / 4 } + fadeIn(glgStandardSpec())) togetherWith
                    (slideOutHorizontally(glgStandardSpec()) { w -> w } + fadeOut(glgShortSpec()))
            }
        },
        label = "spendingNav",
    ) { navState ->
        when (navState) {
            is SpendingScreenNav.Insight -> {
                SpendingInsightScreen(viewModel, onBack = { nav = SpendingScreenNav.List })
                return@AnimatedContent
            }
            is SpendingScreenNav.Calendar -> {
                CalendarScreen(viewModel, onBack = { nav = SpendingScreenNav.List })
                return@AnimatedContent
            }
            is SpendingScreenNav.Detail -> {
                // 편집 반영을 위해 라이브 목록에서 재조회(삭제됐으면 스냅샷으로 폴백 → 종료 애니 동안 표시 유지)
                val live = spendings.firstOrNull { it.id == navState.spending.id } ?: navState.spending
                SpendingDetailScreen(
                    spending = live,
                    // 상대값(비중·평소·같은 항목 이력)의 모집단 — 상세 화면은 계산하지 않고 받기만 한다.
                    all = spendings,
                    onBack = { nav = SpendingScreenNav.List },
                    onEdit = { onEditSpending(live) },
                    onDelete = { viewModel.deleteSpending(live.id); nav = SpendingScreenNav.List },
                )
                return@AnimatedContent
            }
            SpendingScreenNav.List -> Unit
        }

    // 헤더(액션 바)를 리스트 위 오버레이로 고정하고, 리스트 첫 항목에 '헤더 자리'((상태바+헤더) 높이)를 둔다.
    // 다른 탭(게임정보/마이페이지)과 동일한 고정 인셋 방식 — 예전엔 월지출 히어로(가변 높이)라 측정했지만
    // 이제 고정 헤더뿐이라 측정 폐기(측정값이 인셋과 얽혀 탭마다 간격이 어긋나던 문제 해결).
    val statusBarDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val heroSpacerDp = GlgTabHeaderHeight + statusBarDp
    // 로드인 스태거 — 앱 진입 후 1회만 등장(인덱스=정렬 리스트 내 위치). 탭 재진입 재생 방지(세션 영속).

    // 성능: 필터/정렬/그룹은 입력이 바뀔 때만 재계산(remember). 스크롤 콜랩스로 화면이 매 프레임
    // 재구성돼도 리스트 전체를 다시 훑지 않는다 — 지출 항목이 많을수록 스크롤 버벅임을 크게 줄인다.
    val filtered = remember(spendings, selectedGames, paymentFilter, period, customStart, customEnd, viewModel.displayYear, viewModel.displayMonth, lastY, lastM) {
        // 기간 지정 경계는 항목 밖에서 한 번만 — 종료일은 **그날 전체를 포함**한다(자정 경계에서 하루가 빠지지 않게).
        val rangeLo = minOf(startOfDay(customStart), startOfDay(customEnd))
        val rangeHi = maxOf(startOfDay(customStart), startOfDay(customEnd)) + DAY_MS
        spendings.filter { s ->
            (selectedGames.isEmpty() || s.gameName in selectedGames) &&
                (paymentFilter == null || s.paymentMethod == paymentFilter) &&
                when (period) {
                    PeriodFilter.ALL -> true
                    PeriodFilter.THIS_MONTH -> DateUtil.isSameMonth(s.dateMillis, viewModel.displayYear, viewModel.displayMonth)
                    PeriodFilter.LAST_MONTH -> DateUtil.isSameMonth(s.dateMillis, lastY, lastM)
                    PeriodFilter.THIS_YEAR -> DateUtil.isSameYear(s.dateMillis, viewModel.displayYear)
                    PeriodFilter.CUSTOM -> s.dateMillis in rangeLo until rangeHi
                }
        }
    }
    // 선택은 **보이는 것만** — 필터로 가려진 기록이 선택된 채 남으면 일괄 삭제 · 편집이 안 보이는 것까지 건드렸다.
    LaunchedEffect(filtered) {
        if (selectedIds.isNotEmpty()) {
            val visible = filtered.mapTo(HashSet()) { it.id }
            selectedIds = selectedIds.filterTo(HashSet()) { it in visible }
        }
    }
    // 표시 그룹 — 금액순=항목별 단일 그룹, 날짜순=같은 날짜 묶음. 정렬/필터 바뀔 때만 재계산.
    val amountMode = sortOrder == SortOrder.AMOUNT_DESC
    val dayGroups: List<List<Spending>> = remember(filtered, sortOrder) {
        when (sortOrder) {
            SortOrder.AMOUNT_DESC -> filtered.sortedByDescending { it.amount }.map { listOf(it) }
            SortOrder.DATE_ASC -> filtered.sortedBy { it.dateMillis }.groupBy { it.dayKey }.values.toList()
            // filtered 는 VM 목록(날짜 내림차순)을 순서 그대로 거른 것이라 다시 정렬하지 않는다.
            else -> filtered.groupBy { it.dayKey }.values.toList()
        }
    }

    // 결과 줄 — 건수 · 합계 · 걸린 필터 수(정렬은 세지 않는다).
    val filteredTotal = remember(filtered) { filtered.sumOf { it.amount } }
    val filterCount = (if (period != PeriodFilter.ALL) 1 else 0) + (if (selectedGames.isNotEmpty()) 1 else 0) + (if (paymentFilter != null) 1 else 0)
    // 선택 중엔 필터를 바꾸지 않는다(필터 바도 숨는다). 0건이면 결과 줄 자체가 숨는다.
    val showReset = (filterCount > 0 || sortOrder != SortOrder.DATE_DESC) && !selectionMode

    // 상단 스크림 — 리스트가 액션 바 아래로 스크롤될 때만 배경색 그라데이션으로 페이드(최상단에선 숨김).
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    val topScrimAlpha by animateFloatAsState(if (scrolled) 0.88f else 0f, label = "topScrim")
    // 아래 떠 있는 바(필터 바 48 · 선택 바 52)가 보일 때만 큰 쪽(52) 윗변에서 8 까지 비킨다(필터 바와는 12, iOS 와 같다) — 두 바를 오가도 목록이 튀지 않는다.
    // 둘 다 없으면 다른 탭과 같은 기본 여백(11/30 필터 바 없이 여백이 남던 것). 켜고 끌 때는 모션 토큰으로 줄고 는다.
    val listBottomPadding by animateDpAsState(
        if (filterBarOpen || selectionMode) glgAboveTabBarFabBottom() + 52.dp + 8.dp else glgTabContentBottom(),
        glgStandardSpec(),
        label = "listBottom",
    )

    // 지출 리스트 2.0 — 카드를 걷어 흰 바탕에 날짜 묶음을 띠로 가른다(마이페이지 3.0 과 같은 규격).
    Box(Modifier.fillMaxSize().background(Color.White)) {
        GlgPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refreshSpending() },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = listBottomPadding),
            ) {
                // 히어로 자리(고정) — 위에 히어로 오버레이가 뜬다.
                item(contentType = "heroSpacer") { Spacer(Modifier.height(heroSpacerDp)) }

                // 결과 줄 — 리스트와 함께 스크롤된다. 조건은 아래 떠 있는 필터 바에서 건다(11/30 시안 F).
                // 기간 지정 날짜 두 칸은 결과 줄 바로 아래로 펼친다. 선택 모드에서도 치우지 않는다(리스트가 튀지 않게).
                // 0건이면(기록 없음 · 필터 탓 모두) 결과 줄과 띠를 숨겨 빈 상태가 바로 온다. 날짜 줄은 날짜를 바꿔야 하니 남긴다.
                item(contentType = "resultRow") {
                    val empty = filtered.isEmpty()
                    Column {
                        if (!empty) {
                            SpendingResultRow(
                                count = filtered.size, total = filteredTotal, filterCount = filterCount,
                                showReset = showReset, onReset = { resetFilters() },
                            )
                        }
                        SpendingCustomRange(
                            visible = period == PeriodFilter.CUSTOM,
                            customStart = customStart, customEnd = customEnd,
                            onPickStart = { quickPickTarget = 0 }, onPickEnd = { quickPickTarget = 1 },
                            // 결과 줄이 없으면 결과 줄 자리의 위 8 에서 시작한다.
                            top = if (empty) 8.dp else 6.dp,
                        )
                        if (!empty) {
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.fillMaxWidth().height(10.dp).background(SpendingBandColor))
                        }
                    }
                }

            val onItemClick: (Spending) -> Unit = { sp ->
                if (selectionMode) {
                    selectedIds = if (sp.id in selectedIds) selectedIds - sp.id else selectedIds + sp.id
                } else nav = SpendingScreenNav.Detail(sp)
            }
            if (filtered.isEmpty()) {
                // 기록은 있는데 필터에 다 걸렸으면 "없어요" 가 아니라 필터를 풀 길을 준다.
                item(contentType = "empty") {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        EmptyState(filteredOut = spendings.isNotEmpty()) { resetFilters() }
                    }
                }
            } else {
                // 미리 계산된 dayGroups 를 순회만 한다(매 프레임 재정렬·재그룹 없음).
                dayGroups.forEachIndexed { gi, dayItems ->
                    // contentType 을 나눠 둬야 스크롤 중 날짜 카드끼리만 컴포지션을 재사용한다.
                    item(key = if (amountMode) dayItems.first().id else dayItems.first().dayKey, contentType = "dayCard") {
                        Column {
                            // 묶음 사이 — 날짜순은 띠, 금액순은 헤어라인만.
                            // 띠 위 여백은 20 − 줄 vertical(13 · 컴팩트 10) — 마지막 줄 끝 → 띠가 눈으로 20.
                            if (gi > 0) {
                                if (amountMode) SpendingHair()
                                else Box(Modifier.padding(top = if (compact) 10.dp else 7.dp).fillMaxWidth().height(10.dp).background(SpendingBandColor))
                            }
                            SpendingDayGroup(
                                dateLabel = if (amountMode) null else dayItems.first().dateLabel,
                                dayTotal = if (amountMode) 0L else dayItems.sumOf { it.amount },
                                items = dayItems,
                                selectionMode = selectionMode, selectedIds = selectedIds,
                                compact = compact, onItemClick = onItemClick,
                            )
                        }
                    }
                }
            }
        }
    }
        // 상단 스크림 — **상태바 영역만** 덮는다. 스크롤될 때만 나타나 상태바 글자와 콘텐츠가 겹쳐 읽히는 걸 막는다.
        // (헤더 버튼 줄은 덮지 않는다 — 콘텐츠가 버튼 아래로 지나가는 연출을 유지)
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .height(statusBarDp + ScrimFadeExtra)
                .graphicsLayer { alpha = topScrimAlpha }
                .background(
                    Brush.verticalGradient(
                        0f to Color.White,
                        0.35f to Color.White,
                        1f to Color.Transparent,
                    ),
                ),
        )
        // 헤더 오버레이 — 액션 바(보기 전환/목록 조작)만. 헤더만 불투명(버튼), 좌우·하단 투명 →
        // 리스트가 버튼 아래로 자연스럽게 슬라이드되며 비친다. 높이 측정 → 리스트 첫 항목 자리(spacer).
        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding(),
        ) {
            // 헤더 바 배경 없음(투명) — 리스트가 버튼 아래로 지나가고, 버튼만 불투명(헤더 면 — glgHeaderSurface).
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                // 좌측 = 보기 전환(캘린더·인사이트), 우측 = 목록 조작(선택·필터).
                GlgTabHeader(
                    "",
                    leading = {
                        // 나가기 전에 선택 모드를 푼다(27.52.0) — 켠 채로 나가면 선택 바는 안 보이는데 뒤로가기 첫 번째가
                        // 그 안 보이는 선택 모드를 푸는 데 먹혀, 두 번 눌러야 목록으로 돌아왔다.
                        // 보기 전환 둘은 붙어 있으니 캡슐 하나로 묶는다(C 「묶음 캡슐」, 10/15).
                        GlgHeaderButtonGroup {
                            GlgHeaderGroupItem(GlgLineIcons.Calendar, "캘린더") { exitSelection(); nav = SpendingScreenNav.Calendar }
                            GlgHeaderGroupItem(GlgLineIcons.Insight, "인사이트") { exitSelection(); nav = SpendingScreenNav.Insight }
                        }
                    },
                ) {
                    // [필터 | 선택] — 붙어 있는 둘은 묶음 캡슐(보유 캐릭터 헤더와 같은 부품 · 같은 필터 아이콘, 11/30).
                    // 필터는 아래 필터 바를 열고 닫는다. 열려 있으면 짙은 강조색, 걸린 필터 수(정렬 제외)는 닫혀 있을 때만 배지 — 열려 있으면 바가 값을 보여 준다(11/30 사용자 결정).
                    // 선택 모드에선 묶음을 통째로 숨긴다 — 끝내기는 아래 선택 바의 「취소」가 맡는다(iOS 와 같다, 11/30).
                    if (!selectionMode) {
                        GlgHeaderButtonGroup {
                            GlgHeaderGroupItem(
                                GlgLineIcons.Filter,
                                if (filterBarOpen) "필터 닫기" else "필터",
                                badgeCount = if (filterBarOpen) 0 else filterCount,
                                tint = if (filterBarOpen) LocalAccentDeep.current else null,
                            ) { filterBarOpen = !filterBarOpen }
                            // 선택 모드에선 선택 바가 그 자리에 들어오고, 끝나도 필터 바는 닫힌 채로 둔다.
                            GlgHeaderGroupItem(GlgLineIcons.Select, "선택") { filterBarOpen = false; selectionMode = true; selectedIds = emptySet() }
                        }
                    }
                }
            }
        }
        // 맨 위로 — 한참 내려간 뒤에만 뜬다. 우하단(탭바 FAB 바로 위).
        // 지출은 날짜 카드가 길어 아래로 많이 내려가는데, 되돌아오려면 계속 쓸어올려야 했다.
        val scrollScope = rememberCoroutineScope()
        // 히어로 자리(0) · 결과 줄(1) 을 지나 실제 내역까지 내려왔을 때 뜬다.
        // 예전엔 `>= 5` 였는데, 그건 날짜 카드가 5장 이상 있어야 한다는 뜻이라 **기록이 적으면
        // 끝까지 내려도 안 떴다**. 되돌아갈 거리가 생겼는지로 판단해야 한다.
        val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }
        // 선택 모드에선 이 버튼이 숨으니 비킬 바는 필터 바뿐 — 닫혀 있으면 기본 자리(11/30 필터 바 없이 떠 보이던 것).
        val scrollTopBarClearance by animateDpAsState(if (filterBarOpen) 48.dp + 8.dp else 0.dp, glgStandardSpec(), label = "scrollTopBar")
        AnimatedVisibility(
            visible = showScrollTop && !selectionMode,
            enter = fadeIn(glgStandardSpec()) + scaleIn(glgStandardSpec(), initialScale = 0.8f),
            exit = fadeOut(glgShortSpec()) + scaleOut(glgShortSpec(), targetScale = 0.8f),
            // + 원과 가운데를 맞추고, 필터 바가 열려 있으면 필터 바(48) 윗변에서 8 위에 선다(11/30).
            // 탭바 ↔ 필터 바(8)와 같은 간격이다. iOS 와 통일(iOS 는 탭바 모양이 달라 12).
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = glgAboveTabBarFabEnd, bottom = glgAboveTabBarFabBottom() + scrollTopBarClearance),
        ) {
            GlgTabBarCircleButton(Icons.Default.KeyboardArrowUp, "맨 위로") {
                scrollScope.launch { listState.animateScrollToItem(0) }
            }
        }
        // 필터 바 — 목록에서만, 헤더 필터 버튼으로 열렸을 때만. 선택 모드에선 숨고 선택 바가 같은 자리에 들어온다(같은 들고 나는 움직임).
        AnimatedVisibility(
            visible = filterBarOpen && !selectionMode,
            enter = slideInVertically(glgStandardSpec()) { it } + fadeIn(glgStandardSpec()),
            exit = slideOutVertically(glgShortSpec()) { it } + fadeOut(glgShortSpec()),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            SpendingFilterBar(
                period = period,
                onPeriod = { period = it },
                selectedGames = selectedGames,
                onGameToggle = { g -> selectedGames = if (g in selectedGames) selectedGames - g else selectedGames + g },
                onGamesClear = { selectedGames = emptySet() },
                sortOrder = sortOrder,
                onSort = { sortOrder = it },
                paymentFilter = paymentFilter,
                onPayment = { paymentFilter = it },
            )
        }
        AnimatedVisibility(
            visible = selectionMode,
            enter = slideInVertically(glgStandardSpec()) { it } + fadeIn(glgStandardSpec()),
            exit = slideOutVertically(glgShortSpec()) { it } + fadeOut(glgShortSpec()),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            SelectionActionBar(
                count = selectedIds.size,
                onEdit = { if (selectedIds.isNotEmpty()) showBulkEdit.value = true else viewModel.showStatus("선택된 항목이 없어요") },
                onDelete = {
                    if (selectedIds.isNotEmpty()) confirmBulkDelete.value = true
                    else viewModel.showStatus("선택된 항목이 없어요")
                },
                onCancel = { exitSelection() },
            )
        }
    }
    }

    if (confirmBulkDelete.value) {
        GlgDialog(
            title = "${selectedIds.size}건을 삭제할까요?",
            onDismiss = { confirmBulkDelete.value = false },
            confirmText = "삭제",
            onConfirm = {
                viewModel.deleteSpendings(selectedIds)
                confirmBulkDelete.value = false
                exitSelection()
            },
        ) {
            Text("삭제한 지출은 되돌릴 수 없어요.", fontSize = 14.sp, color = TextSecondary)
        }
    }

    // 기간 지정 줄의 날짜 선택 — 시트를 거치지 않고 리스트에서 바로 연다.
    quickPickTarget?.let { target ->
        GlgDatePickerDialog(
            initialMillis = if (target == 0) customStart else customEnd,
            onDismiss = { quickPickTarget = null },
            onConfirm = { m ->
                if (target == 0) customStart = m else customEnd = m
                quickPickTarget = null
            },
        )
    }

    if (showBulkEdit.value) {
        BulkEditSheet(
            count = selectedIds.size,
            onApply = { game, dateMillis, tags ->
                viewModel.bulkEditSpendings(selectedIds, game, dateMillis, tags)
                showBulkEdit.value = false
                exitSelection()
            },
            onDismiss = { showBulkEdit.value = false },
        )
    }
}

@Composable
internal fun FilterPill(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    GldsChip(label, onClick, selected = selected, color = accent.takeIf { it != LocalAccent.current })
}

/**
 * 결과 줄 — 「N건 · 합계」 15 Bold + 「필터 N개」 12(0개면 숨김) + 오른쪽 「초기화」(Text · S). 높이 36 고정(11/30 시안 F).
 * iOS `SpendingView.resultBlock` 과 같은 값.
 */
@Composable
private fun SpendingResultRow(count: Int, total: Long, filterCount: Int, showReset: Boolean, onReset: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp).height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${count}건 · ${won(total)}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
        if (filterCount > 0) {
            Spacer(Modifier.width(8.dp))
            Text("필터 ${filterCount}개", fontSize = 12.sp, color = TextSecondary, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        if (showReset) GldsButton("초기화", onReset, variant = GldsVariant.Text, size = GldsSize.S)
    }
}

/** 기간 지정 날짜 두 칸 — '기간 지정'일 때만 결과 줄 아래로 스르륵 펼쳐진다. 평소엔 줄 자체가 없다. */
@Composable
private fun SpendingCustomRange(
    visible: Boolean, customStart: Long, customEnd: Long, onPickStart: () -> Unit, onPickEnd: () -> Unit,
    top: androidx.compose.ui.unit.Dp,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(glgStandardSpec()) + fadeIn(glgStandardSpec()),
        exit = shrinkVertically(glgShortSpec()) + fadeOut(glgShortSpec()),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = top),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GldsChip(DateUtil.dayKey(customStart), onPickStart, selected = true)
            Text("~", fontSize = 12.sp, color = TextSecondary)
            GldsChip(DateUtil.dayKey(customEnd), onPickEnd, selected = true)
        }
    }
}

/**
 * 아래 떠 있는 필터 바(11/30 시안 F) — [기간 ▾ | 게임 ▾ | 결제 ▾ | 정렬]. 지출 목록에 거는 조건은 **여기가 전부다**.
 * 선택 바와 같은 자리(좌우 16 · 탭바 위 8) · 높이 48 캡슐 · 헤더 면([glgHeaderSurface]). iOS `SpendingView.filterBar` 와 같은 값.
 *
 * 칸 라벨은 **기본값이면 축 이름, 아니면 고른 값** — 접힌 상태에서도 지금 뭐가 걸렸는지 읽힌다.
 * 메뉴는 아래 자리가 모자라 바 위로 열린다([GlgDropdownMenu]).
 */
@Composable
private fun SpendingFilterBar(
    period: PeriodFilter,
    onPeriod: (PeriodFilter) -> Unit,
    selectedGames: Set<String>,
    onGameToggle: (String) -> Unit,
    onGamesClear: () -> Unit,
    sortOrder: SortOrder,
    onSort: (SortOrder) -> Unit,
    paymentFilter: String?,
    onPayment: (String?) -> Unit,
) {
    Row(
        // 토스트는 이 바 위 8 에 선다(가리는 것). 등록은 바깥 여백 뒤, 바 면 자체다.
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = glgAboveTabBarFabBottom()).gldsToastObstacle()
            // 면이 터치를 받는다 — 안쪽 여백 · 세로선 자리를 누르면 뒤 목록 줄이 눌렸다(M3 Surface 와 같은 차단).
            .glgHeaderSurface().pointerInput(Unit) {}.height(48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 기간 — 단일 선택. 날짜 두 칸은 결과 줄 아래에 둔다.
        FilterBarMenu(
            label = if (period == PeriodFilter.ALL) "기간" else period.label,
            active = period != PeriodFilter.ALL,
            modifier = Modifier.weight(1f),
        ) { close ->
            PeriodFilter.entries.forEach { p ->
                GlgDropdownItem(text = p.label, selected = period == p, mark = GlgDropdownMark.Radio, onClick = { onPeriod(p); close() })
            }
        }
        FilterBarDivider()
        // 게임 — 다중 선택이라 **고를 때마다 닫지 않는다**(여러 개를 연달아 켜는 게 정상 사용).
        FilterBarMenu(
            label = when {
                selectedGames.isEmpty() -> "게임"
                selectedGames.size == 1 -> GameData.byNameOrNull(selectedGames.first())?.shortName ?: selectedGames.first()
                else -> "게임 ${selectedGames.size}"
            },
            active = selectedGames.isNotEmpty(),
            modifier = Modifier.weight(1f),
        ) { close ->
            GlgDropdownItem(text = "전체", selected = selectedGames.isEmpty(), mark = GlgDropdownMark.Check, onClick = { onGamesClear(); close() })
            GameData.games.forEach { g ->
                GlgDropdownItem(
                    text = g.shortName,
                    selected = g.displayName in selectedGames,
                    mark = GlgDropdownMark.Check,
                    onClick = { onGameToggle(g.displayName) },
                )
            }
        }
        FilterBarDivider()
        // 결제 수단 — 단일 선택.
        FilterBarMenu(label = paymentFilter ?: "결제", active = paymentFilter != null, modifier = Modifier.weight(1f)) { close ->
            GlgDropdownItem(text = "전체", selected = paymentFilter == null, mark = GlgDropdownMark.Radio, onClick = { onPayment(null); close() })
            GameData.paymentMethods.forEach { m ->
                GlgDropdownItem(text = m, selected = paymentFilter == m, mark = GlgDropdownMark.Radio, onClick = { onPayment(m); close() })
            }
        }
        FilterBarDivider()
        // 정렬 — 48 × 48 아이콘 칸. 최신순이 아니면 짙은 강조색. 읽기 도구엔 지금 값까지 읽힌다.
        var sortOpen by remember { mutableStateOf(false) }
        Box {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable { sortOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    GlgLineIcons.Sort, "정렬, ${sortOrder.label}",
                    tint = if (sortOrder != SortOrder.DATE_DESC) LocalAccentDeep.current else TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
            GlgDropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }, alignEnd = true) {
                SortOrder.entries.forEach { s ->
                    GlgDropdownItem(text = s.label, selected = sortOrder == s, mark = GlgDropdownMark.Radio, onClick = { onSort(s); sortOpen = false })
                }
            }
        }
    }
}

/** 필터 바 칸 사이 세로선 — 1 × 20 #E3E5EA(헤더 묶음 캡슐과 같다). */
@Composable
private fun FilterBarDivider() {
    Box(Modifier.width(1.dp).height(20.dp).background(Color(0xFFE3E5EA)))
}

/**
 * 필터 바 글자 칸 하나(높이 48 · 좌우 8 · 라벨 + 4 + ▾ 18) + 그 칸에서 열리는 드롭다운.
 * 기본 14 SemiBold 본문색 · ▾ 보조색, 걸리면 14 Bold 짙은 강조색(▾ 도). 라벨은 한 줄 · 끝 말줄임.
 *
 * [content] 는 닫기 콜백을 받는다 — 단일 선택 축은 고르면 닫고, 다중 선택(게임)은 열어 둔다.
 */
@Composable
private fun FilterBarMenu(
    label: String,
    active: Boolean,
    modifier: Modifier,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val fg = if (active) LocalAccentDeep.current else TextPrimary
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).clickable { expanded = true }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                label, fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold, color = fg,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.KeyboardArrowDown, null, tint = if (active) fg else TextSecondary, modifier = Modifier.size(18.dp))
        }
        GlgDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            content { expanded = false }
        }
    }
}

/**
 * 같은 날짜 지출을 한 카드로 묶은 그룹 카드 — 상단에 날짜·합계 헤더(first-end), 아래로 지출 행들(구분선 분리).
 * dateLabel 이 null 이면 헤더 없이 행만(금액순 평면 리스트의 단일 항목 카드).
 */
private val SpendingBandColor = Color(0xFFF2F4F6)

/** 줄 사이 헤어라인 — 좌우 20 들여서(줄 글자 시작선과 맞춘다). */
@Composable
private fun SpendingHair() {
    GldsHairline(inset = 20.dp)
}

/**
 * 같은 날짜 지출 묶음 — 날짜·합계 머리(first-end) + 헤어라인으로 가른 줄들. 카드 없이 화면 폭 그대로.
 * [dateLabel] 이 null 이면 머리 없이 줄만(금액순 평면 리스트의 단일 항목).
 */
@Composable
private fun SpendingDayGroup(
    dateLabel: String?,
    dayTotal: Long,
    items: List<Spending>,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    compact: Boolean,
    onItemClick: (Spending) -> Unit,
) {
    val accent = LocalAccent.current
    Column(Modifier.fillMaxWidth()) {
        if (dateLabel != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(dateLabel, fontSize = 12.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                Text(won(dayTotal), fontSize = 12.sp, color = accent, fontWeight = FontWeight.Bold)
            }
        }
        items.forEachIndexed { idx, sp ->
            if (idx > 0) SpendingHair()
            SpendingRow(sp, selectionMode, sp.id in selectedIds, compact) { onItemClick(sp) }
        }
    }
}

/** 지출 한 건 행(first-end) — 좌측: 재화 아이콘/게임색 + 게임명·아이템·태그, 우측: 금액·셰브론. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpendingRow(spending: Spending, selectionMode: Boolean, selected: Boolean, compact: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val iconSize = if (compact) 30.dp else 40.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 고른 줄은 **줄 전체를 꽉 채운 면**으로(9/30) — iOS 와 같다. 카드가 없어 화면 폭 끝까지 채운다.
            .background(if (selectionMode && selected) accent.copy(alpha = 0.10f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = if (compact) 10.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Icon(
                if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                null, tint = if (selected) accent else TextSecondary, modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        // 리딩 — 게임색 약칭 배지(iOS SpendingRow 와 통일: 라운드 사각 + 게임색 14% 배경 + 약칭).
        val abbr = GameData.byNameOrNull(spending.gameName)?.abbr ?: spending.gameName.take(2)
        Box(
            Modifier.size(iconSize).clip(RoundedCornerShape(if (compact) 9.dp else 12.dp)).background(spending.gameColor.toColor().copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(abbr, fontSize = if (compact) 11.sp else 13.sp, fontWeight = FontWeight.Black, color = spending.gameColor.toColor())
        }
        Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
        if (compact) {
            // 컴팩트: 게임명 · 아이템 한 줄(태그·결제수단·정기뱃지 숨김).
            val sub = spending.itemName.ifBlank { null }
            Text(
                spending.gameName + (if (sub != null) "  ·  $sub" else ""),
                fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(spending.gameName, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    listOfNotNull(spending.itemName.ifBlank { null }, spending.paymentMethod).joinToString(" · "),
                    fontSize = 11.sp, color = TextSecondary,
                )
                if (spending.tags.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        spending.tags.forEach { tag -> TagChip(tag) }
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(won(spending.amount), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (!selectionMode) {
            Spacer(Modifier.width(4.dp))
            // 상세 진입은 행 전체 클릭(.clickable)으로 처리 — iOS 처럼 chevron 인디케이터만 표시.
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

/** 지출 내역 태그 칩 — 강조색 옅은 배경 + 강조색 글자로 가독성 확보. */
@Composable
internal fun TagChip(tag: String) {
    // 픽업 태그(「누구를 뽑으려고 썼는지」)는 **장식된 모양**으로 그린다(10/13) — 일반 태그(#)와 같은 크기에 금색 면 · 별.
    // 색은 게임 일정의 최고 등급 뱃지와 같다(면 #D8A12E 14% · 글자 #9C6F12).
    if (PickupTag.isPickup(tag)) {
        Surface(color = Color(0xFFD8A12E).copy(alpha = 0.14f), shape = RoundedCornerShape(7.dp)) {
            Text(
                "★ ${PickupTag.nameOf(tag)}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF9C6F12),
                maxLines = 1, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
        return
    }
    GlgChip(label = tag, variant = GlgChipVariant.Tag)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(title: String, content: @Composable FlowRowScope.() -> Unit) {
    // 섹션 카드형 — 제목(카드 위) + 연회색 카드 안에 칩 FlowRow. 지출 추가 모달 SectionCard 와 동일 규격.
    Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary, modifier = Modifier.padding(start = 2.dp))
    Spacer(Modifier.height(8.dp))
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
    Spacer(Modifier.height(14.dp))
}

/** 선택 모드 하단 액션 바 — 떠 있는 알약(Capsule) 형태. 선택 개수 + 취소/삭제/일괄 편집. */
@Composable
private fun SelectionActionBar(
    count: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 하단 탭바 바로 위에 붙도록 띄우고, 좌우 16dp 마진의 넓은 알약. 면은 필터 바와 같은 헤더 면([glgHeaderSurface] — 그림자 · 안쪽 1, 11/30).
    // 탭바와 사이 = 캡슐과 + 원 사이(8) — 「맨 위로」 원과 같은 높이 계산([glgAboveTabBarFabBottom], 10/15). 예전엔 내비 바 위 80 고정이라
    // 넓었다. 토스트는 이 알약 위 8 에 선다(가리는 것). 등록은 바깥 여백 뒤, 알약 면 자체다.
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = glgAboveTabBarFabBottom()).gldsToastObstacle()
            // 면이 터치를 받는다 — Surface 를 걷은 뒤 빈 곳을 누르면 뒤에 가린 목록 줄의 선택이 켜지고 꺼졌다(Grace 11/30).
            .glgHeaderSurface().pointerInput(Unit) {}.padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("${count}건", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.weight(1f))
        GldsButton("취소", onCancel, variant = GldsVariant.Neutral, size = GldsSize.S)
        GldsButton("삭제", onDelete, variant = GldsVariant.Danger, size = GldsSize.S)
        GldsButton("일괄 편집", onEdit, size = GldsSize.S)
    }
}

/** 일괄 편집 시트 — 게임/날짜 변경 + 태그 추가. 비워둔 항목은 미변경. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BulkEditSheet(count: Int, onApply: (String?, Long?, List<String>) -> Unit, onDismiss: () -> Unit) {
    val accent = LocalAccent.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var game by remember { mutableStateOf<String?>(null) }
    var dateMillis by remember { mutableStateOf<Long?>(null) }
    var tags by remember { mutableStateOf<Set<String>>(emptySet()) }
    val showDate = remember { mutableStateOf(false) }

    GldsBottomSheet(
        onDismiss = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        // 시트는 별도 창 — 토스트도 이 창 위에, 아래 취소 · 적용 줄 위에 선다(GLDS 2.1 토스트, 10/15).
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp).navigationBarsPadding(),
        ) {
            // 제목 줄 32 — 위 12 는 시트 틀(GldsBottomSheet)이 둔다(11/30, 필터 시트와 같은 값).
            Box(Modifier.height(32.dp), contentAlignment = Alignment.CenterStart) {
                Text("일괄 편집 · ${count}건", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text("선택한 항목만 바뀌고, ‘변경 안 함’으로 둔 항목은 그대로예요.", fontSize = 12.sp, color = TextSecondary)
            Spacer(Modifier.height(18.dp))
            FilterGroup("게임") {
                FilterPill("변경 안 함", game == null, accent) { game = null }
                GameData.games.forEach { g -> FilterPill(g.shortName, game == g.displayName, g.color.toColor()) { game = g.displayName } }
            }
            FilterGroup("날짜") {
                FilterPill(dateMillis?.let { DateUtil.label(it) } ?: "변경 안 함", dateMillis != null, accent) { showDate.value = true }
                if (dateMillis != null) FilterPill("지우기", false, accent) { dateMillis = null }
            }
            FilterGroup("태그 추가") {
                GameData.suggestedTags.forEach { t -> FilterPill(t, t in tags, accent) { tags = if (t in tags) tags - t else tags + t } }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.gldsToastObstacle(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GldsButton("취소", onDismiss, Modifier.weight(1f), variant = GldsVariant.Secondary)
                // 아무것도 안 바꿨으면 적용할 게 없다 — 예전엔 눌리면 선택만 풀렸다.
                GldsButton(
                    "적용", { onApply(game, dateMillis, tags.toList()) }, Modifier.weight(1.4f),
                    enabled = game != null || dateMillis != null || tags.isNotEmpty(),
                )
            }
        }
    }
    if (showDate.value) {
        // 앱 공용 날짜 선택기 — M3 DatePicker 는 UTC 자정을 돌려줘 날짜가 하루 밀릴 수 있었다.
        GlgDatePickerDialog(
            initialMillis = dateMillis ?: System.currentTimeMillis(),
            onDismiss = { showDate.value = false },
            onConfirm = { m -> dateMillis = m; showDate.value = false },
        )
    }
}

@Composable
private fun EmptyState(filteredOut: Boolean = false, onClearFilters: () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.AutoMirrored.Filled.ReceiptLong, null, tint = Color.LightGray, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        if (filteredOut) {
            Text("조건에 맞는 지출이 없어요", color = TextSecondary, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            GldsButton("필터 초기화", { onClearFilters() }, variant = GldsVariant.Secondary, size = GldsSize.S)
        } else {
            Text("아직 기록된 지출이 없어요", color = TextSecondary, fontSize = 14.sp)
            Text("+ 버튼으로 첫 지출을 기록해보세요", color = Color.LightGray, fontSize = 12.sp)
        }
    }
}
