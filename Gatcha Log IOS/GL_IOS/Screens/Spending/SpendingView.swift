import SwiftUI
import UIKit
import Shared

// ════════════════════════════════════════════════════════════════════════════
// 지출 분석 — 월 요약 + 필터(게임·기간·결제·구분·정렬) + 날짜 그룹 내역 + 분석 진입.
// (Compose SpendingScreen 대응) 분석 서브페이지는 NavigationStack push(시스템 back).
// ════════════════════════════════════════════════════════════════════════════

/// 지출 탭 스택의 경로. **하나의 NavigationStack(path:)** 이 이 값들로 밀고 당긴다.
///
/// 뷰 기반 `NavigationLink { ... }` 와 목적지 안의 `navigationDestination` 을 섞어 쓰다
/// 스택이 교체되거나 루트로 튕기는 버그를 반복해서 냈다 — 경로 한 곳에서만 관리한다.
/// 지출 탭 스택에 쌓이는 것 — **상세뿐**이다.
/// 추가·수정은 경로가 아니라 화면 전체를 덮는 페이지로 연다(`ContentView.spendingEditorPage`).
enum SpendingRoute: Hashable {
    case detail(String)   // 지출 id
}

private enum PeriodFilter: String, CaseIterable { case all="전체", thisMonth="이번 달", lastMonth="지난 달", thisYear="올해", custom="기간 지정" }
private enum SortOrder: String, CaseIterable { case dateDesc="최신순", dateAsc="오래된순", amountDesc="금액 높은순" }

struct SpendingView: View {
    var store: SpendingStore
    /// 지출 수정 진입 — ContentView 가 편집 대상 설정 + AddSpending 모달을 연다.
    let onEdit: (Spending) -> Void
    /// 선택 모드(다중 선택) — 일괄 편집/삭제.
    ///
    /// **ContentView 가 들고 있다.** 선택 하단바가 뜨는 동안에는 그쪽의 '추가' 버튼을 감춰야 하는데,
    /// 그 버튼은 TabView 오버레이라 이 화면의 로컬 @State 를 볼 수 없다. 실제로 겹쳐서
    /// '일괄 편집'이 '+' 에 가려 눌리지 않았다.
    @Binding var selectionMode: Bool
    /// 아래 필터 바 — 기본 닫힘, 헤더 필터 버튼으로만 열고 닫는다. ContentView 가 들고 지출 탭을 떠나면 닫는다.
    @Binding var filterBarOpen: Bool
    @Environment(\.glgAccent) private var accent
    @Environment(\.horizontalSizeClass) private var hSizeClass
    @Environment(\.glgCanvasWidth) private var canvasWidth
    @Environment(\.scenePhase) private var scenePhase
    /// 지금 좌/우로 갈려 있는가 — GLGSplitDetail 이 돌려주는 값(폭 기준, iPadOS 26 자유 창 대응).
    @State private var isWide = false
    /// 우측 상세에 띄울 지출. iPhone 에서는 쓰지 않는다(기존대로 push).
    @State private var selectedId: String? = nil

    @State private var gameFilters: Set<String> = []
    @State private var period: PeriodFilter = .all
    // 기간 지정(직접 범위) — 기본값은 '최근 한 달'. 시작>끝이면 판정에서 뒤집어 쓴다.
    @State private var customStart: Date = Calendar.current.date(byAdding: .month, value: -1, to: Date()) ?? Date()
    @State private var customEnd: Date = Date()
    @State private var showStartPicker = false
    @State private var showEndPicker = false
    @State private var showScrollTop = false
    @State private var paymentFilter: String? = nil
    @State private var sortOrder: SortOrder = .dateDesc
    @State private var selectedIds: Set<String> = []
    @State private var showBulkEdit = false
    /// 일괄 삭제 확인 — 예전엔 누르는 즉시 지워졌다(단건 삭제는 묻는데 여기만 빠져 있었다).
    @State private var confirmBulkDelete = false
    // 성능: 필터/정렬/그룹 결과를 캐시 — 스크롤(콜랩스)로 body 가 매 프레임 재평가돼도 리스트를
    // 다시 필터·정렬·그룹하지 않는다. 데이터/필터/정렬이 바뀔 때만 recompute 로 갱신.
    @State private var displayGroups: [DayGroup] = []
    @State private var listIsEmpty = true
    /// 결과 줄 — 지금 보이는 건수 · 합계(recompute 가 같이 채운다).
    @State private var resultCount = 0
    @State private var resultTotal: Int64 = 0

    /// iPad = 좌 목록 / 우 상세. iPhone = 기존 단일 목록(누르면 push).
    var body: some View {
        GLGSplitDetail(isSplit: $isWide) { listContent } detail: { detailPane }
            // 우측에 띄운 지출이 지워지면(상세의 삭제·일괄 삭제) 빈 화면이 남는다 → 선택 해제.
            .onChange(of: store.spendings) { _, new in
                if let id = selectedId, !new.contains(where: { $0.id == id }) { selectedId = nil }
            }
    }

    /// 넓은 창인가 — 좌/우로 갈리는 폭인지.
    private var isWideCanvas: Bool { glgIsWideCanvas(width: canvasWidth, sizeClass: hSizeClass) }
    /// iPhone Duo 인가 — 접었든 펼쳤든. 제목을 두지 않는다.
    private var isDuo: Bool { GLGFormFactor.current == .duo }

    /// 우측 상세 — 고른 게 없으면 안내만.
    @ViewBuilder
    private var detailPane: some View {
        if let id = selectedId, store.spendings.contains(where: { $0.id == id }) {
            NavigationStack {
                // 갈린 오른쪽 자리라고 알려 준다 — 수정·삭제를 본문에 세운다(툴바는 공용 바로
                // 옮겨 가 `•••` 안에 접혀 열리지 않는다).
                SpendingDetailView(store: store, spendingId: id, onEdit: onEdit,
                                   inSplitPane: true, onClose: { selectedId = nil })
            }
            .id(id)   // 다른 지출을 고르면 상세를 새로 세운다(스크롤·히어로 상태가 남지 않게)
        } else {
            GLGSplitPlaceholder(systemImage: "creditcard", text: "왼쪽에서 지출을 선택하세요")
        }
    }

    private var calendarPage: some View {
        CalendarView(store: store)
    }

    private var insightPage: some View {
        SpendingInsightView(store: store)
    }

    /// 목록 스크롤뷰 + 데이터 갱신 수정자 — listContent 한 식이 길어 타입 검사가 시간 초과돼(iOS 27.1 SDK · Xcode 27.1) 갈랐다. 수정자 순서는 그대로.
    private var listScroll: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                // 맨 위로 버튼이 되돌아올 지점.
                Color.clear.frame(height: 0).id(Self.topAnchor)
                // 결과 줄 — 리스트와 함께 스크롤된다. 조건은 아래 떠 있는 필터 바에서 건다(11/30 시안 F, Android 와 같다).
                // 선택 모드에서도 치우지 않는다 — 사라지면 리스트가 위로 밀려 올라가 화면이 튄다.
                //
                // iPhone Duo 는 제목을 **어디에도 두지 않는다**(2026-09-28 지시). 바 제목은 걷고(아래
                // `toolbar(removing:)`), 위쪽 안전 영역이 없어(상태 표시는 옆 레일) 결과 줄이 화면 모서리 곡선에
                // 닿지 않게 직접 띄운다.
                // 선택 모드의 「취소」는 하단 선택 바 안에 있다(Android 와 같이 — 취소 · 삭제 · 일괄 편집).
                resultBlock
                    .padding(.top, isDuo ? 20 : 0)
                // "N월 지출" 요약은 지출 인사이트 월간 탭 맨 위 섹션으로 이동(전월 대비와 합침).
                if listIsEmpty {
                    emptyState.padding(.horizontal, 16)
                } else {
                    // 지출 리스트 2.0 — 카드를 걷어 화면 폭 그대로 날짜 묶음을 띠로 가른다(마이페이지 3.0 과 같은 규격).
                    // 묶음 사이: 날짜순은 띠(위 6 여백 포함), 금액순(머리 없음)은 헤어라인만. iPad 도 1열.
                    // 미리 계산된 displayGroups 순회만(매 프레임 재필터·재정렬·재그룹 없음).
                    LazyVStack(spacing: 0) {
                        ForEach(Array(displayGroups.enumerated()), id: \.element.key) { gi, group in
                            if gi > 0 {
                                if group.dateLabel == nil { spendingHair }
                                // 띠 위 여백은 20 − 줄 vertical(14 · 컴팩트 11) — 마지막 줄 끝 → 띠가 눈으로 20.
                                else { spendingBand.padding(.top, store.spendingCompact ? 9 : 6) }
                            }
                            dayGroup(dateLabel: group.dateLabel, total: group.total, items: group.items)
                        }
                    }
                }
            }
        }
        .scrollIndicators(.hidden)
        // 메뉴 · 글래스 하이라이트가 스크롤뷰 바깥으로 잘리지 않게(9/30) — 자르지 않는다.
        .scrollClipDisabled()
        .refreshable {
            store.refreshSpending()
            // 동기화가 끝날 때까지 스피너를 붙잡는다 — 바로 돌아오면 끝나기도 전에 스피너가 걷혔다.
            // isRefreshing 은 코루틴 안에서 켜지므로 한 박자 쉬고 본다. 최대 10초.
            for _ in 0..<100 {
                try? await Task.sleep(nanoseconds: 100_000_000)
                if !store.isRefreshing { break }
            }
        }
        // 그룹 재계산 — 데이터/필터/정렬 변화 시에만(스크롤과 무관). $spendings 는 새 값을 전달받아 사용.
        .onAppear { recompute(store.spendings) }
        .onChange(of: store.spendings) { _, new in recompute(new) }
        .onChange(of: gameFilters) { _, _ in recompute(store.spendings) }
        .onChange(of: period) { _, _ in recompute(store.spendings) }
        .onChange(of: customStart) { _, _ in if period == .custom { recompute(store.spendings) } }
        .onChange(of: customEnd) { _, _ in if period == .custom { recompute(store.spendings) } }
        .onChange(of: paymentFilter) { _, _ in recompute(store.spendings) }
        .onChange(of: sortOrder) { _, _ in recompute(store.spendings) }
        // 앱에 돌아올 때도 — '이번 달/지난 달/올해' 는 오늘 기준이라 달이 넘어가면 캐시가 옛 달에 머문다.
        .onChange(of: scenePhase) { _, phase in if phase == .active { recompute(store.spendings) } }
    }

    /// 내비 바 버튼 — 좌 캘린더 · 인사이트, 우 필터 · 선택. listContent 식에서 빼 타입 검사를 가볍게 둔다.
    @ToolbarContentBuilder
    private var listToolbar: some ToolbarContent {
        if !selectionMode {
            ToolbarItem(placement: .topBarLeading) {
                NavigationLink {
                    calendarPage
                } label: { GLGLineIcon("IconCalendar", label: "캘린더") }
            }
            ToolbarSpacer(.fixed, placement: .topBarLeading)
            ToolbarItem(placement: .topBarLeading) {
                NavigationLink {
                    insightPage
                } label: { GLGLineIcon("IconInsight", label: "인사이트") }
            }
        }

        // 선택 모드의 「취소」는 하단 선택 바에 있다 — 여기엔 아무것도 두지 않는다.
        // [필터 | 선택] — 사이에 ToolbarSpacer 를 두지 않아 시스템이 글래스 캡슐 하나로 묶는다(보유 캐릭터 헤더와 같은 방식 · 같은 IconFilter, 11/30).
        // 필터는 아래 필터 바를 열고 닫는다. 열려 있으면 짙은 강조색, 걸린 필터 수(정렬 제외)는 닫혀 있을 때만 배지 — 열려 있으면 바가 값을 보여 준다(Android 와 같다).
        if !selectionMode {
            ToolbarItem(placement: .topBarTrailing) {
                Button { filterBarOpen.toggle() } label: {
                    GLGLineIcon("IconFilter", label: filterBarOpen ? "필터 닫기" : "필터")
                        .foregroundStyle(filterBarOpen ? accent.deep : Color.primary)
                }
                // ToolbarItem 에는 badge 가 없어(iOS 27.1 SDK · Xcode 27.1) 안의 Button 에 건다.
                .badge(filterBadgeCount)
            }
            // 선택 모드에선 선택 바가 그 자리에 들어오고, 끝나도 필터 바는 닫힌 채로 둔다.
            ToolbarItem(placement: .topBarTrailing) {
                Button { filterBarOpen = false; selectionMode = true; selectedIds = [] } label: { GLGLineIcon("IconSelect", label: "선택") }
            }
        }
    }

    private var listContent: some View {
        ScrollViewReader { proxy in
        listScroll
        // 카드를 걷었으니 바탕은 흰 면 — 띠(F2F4F6)와 헤어라인이 구분을 맡는다(Android 와 같다).
        .background(Color.white)
        // 화면에는 안 보이지만 제목은 채운다 — 비우면 뒤로가기 길게 누르기 메뉴가 공백 줄이 된다.
        .navigationTitle("지출")
        // 제목 자리를 **빈 뷰로 덮는** 수법은 좁은 화면에서만 쓴다. 넓은 창(iPad·펼친 듀오)에서는
        // 이 더미가 내비 바를 살려 둬, 아이콘이 위쪽 탭바 줄로 합쳐진 뒤에도 빈 바가 자리를
        // 그대로 먹었다(2026-09-21 iPad 여백 지적).
        .toolbar {
            if !isWideCanvas && !isDuo {
                ToolbarItem(placement: .principal) { Color.clear.frame(width: 1, height: 1) }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        // 넓은 창에서는 **제목 자리를 아예 없앤다.**
        //
        // ⚠️ 바를 통째로 걷는 방법(`toolbarVisibility(.hidden, for: .navigationBar)`)은 쓰지 않는다 —
        // 그 바에 매달린 툴바 아이콘(캘린더·인사이트·선택·필터)까지 같이 사라진다. iPad 에서 한 번,
        // 펼친 iPhone Duo 에서 또 한 번 그렇게 잃었다(2026-09-21). 지우는 건 **제목 하나**다. iPadOS 26+ 는 툴바 아이콘을 위쪽 탭바 줄로
        // 끌어올리는데, 제목이 남아 있으면 그 아래 내비 바가 빈 채로 높이를 그대로 차지한다
        // (2026-09-21 iPad — 필터 위에 100pt 가까운 빈칸). 항목은 위 줄에 그대로 있다.
        //
        // iPhone Duo 는 접었든 펼쳤든 바 제목을 걷는다 — 제목은 두지 않는다(listContent 참고).
        .toolbar(removing: isWideCanvas || isDuo ? .title : nil)
        // 좌측 = 보기 전환(캘린더·인사이트), 우측 = 목록 조작(선택·필터).
        // 성격이 다른 버튼 4개가 우측에 뭉쳐 있어 무엇이 무엇인지 구분되지 않던 걸 갈랐다.
        //
        // 버튼마다 ToolbarItem 을 따로 두고 그 사이에 ToolbarSpacer 를 넣는다 —
        // iOS 26 은 인접한 툴바 아이템을 **하나의 글래스 캡슐로 묶어** 버리므로, 스페이서로 갈라야
        // 버튼이 각각 독립된 원형으로 떨어진다.
        .toolbar { listToolbar }
        // 하단 필터 바 · 선택 바 — overlay 가 아닌 safeAreaInset 으로 배치해 스크롤 콘텐츠를 그만큼 위로 인셋한다.
        // (overlay 는 콘텐츠를 안 밀어 최하단 항목이 바에 가려져 선택 불가였음)
        // 같은 자리에서 바꿔 끼운다 — 선택 모드에선 필터 바가 숨고 선택 바가 들어온다(11/30 시안 F). 필터 바는 열었을 때만.
        // 인셋은 바가 보일 때만 [barInset](높은 쪽 선택 바 기준, 윗변에서 8)으로 잡는다 — 두 바를 오가도 목록이 튀지 않는다(Android 와 같다).
        // 둘 다 없으면 0 — 필터 바 없이 아래 여백이 남던 것(11/30). 켜고 끌 때는 아래 .animation 으로 줄고 는다.
        .safeAreaInset(edge: .bottom, spacing: 0) {
            ZStack(alignment: .bottom) {
                Color.clear.frame(height: selectionMode || filterBarOpen ? Self.barInset : 0).allowsHitTesting(false)
                if selectionMode {
                    // 토스트는 이 바 위 12 에 선다(「선택된 항목이 없어요」가 바를 덮지 않게).
                    selectionBar.gldsToastObstacle().transition(.move(edge: .bottom).combined(with: .opacity))
                } else if filterBarOpen {
                    filterBar.gldsToastObstacle().transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
        }
        .animation(GLGMotion.standard(), value: selectionMode)
        .animation(GLGMotion.standard(), value: filterBarOpen)
        .sheet(isPresented: $showBulkEdit) {
            BulkEditSheet(store: store, count: selectedIds.count) { game, dateMillis, tags in
                store.bulkEditSpendings(ids: selectedIds, gameName: game, dateMillis: dateMillis, addTags: tags)
                showBulkEdit = false; selectionMode = false; selectedIds = []
            }
        }
        // 맨 위로 — 한참 내려간 뒤에만 뜬다. 지출은 날짜 카드가 길어 아래로 많이 내려가는데,
        // 되돌아오려면 계속 쓸어올려야 했다.
        // 스크롤량 = contentOffset.y 를 **상단 인셋 기준으로 0 에 맞춘 값**.
        // (최상단에서 contentOffset.y == -contentInsets.top 이므로 더하면 0 이 된다 →
        //  내비바 높이가 기기마다 달라도 임계값이 흔들리지 않는다)
        //
        // ⚠️ 이 수정자는 **하위의 모든 스크롤뷰**에 걸린다. 예전 퀵필터 줄 같은 가로 ScrollView 도 걸려서
        // 그쪽 contentOffset.y(항상 0)가 값을 덮어써 버튼이 영영 안 떴다.
        // 세로로 넘치는 스크롤뷰만 취하고(가로 줄은 세로로 안 넘친다) 나머지는 NaN 으로 버린다.
        .onScrollGeometryChange(for: CGFloat.self) { geo in
            geo.contentSize.height > geo.containerSize.height + 1
                ? geo.contentOffset.y + geo.contentInsets.top
                : .nan
        } action: { _, travelled in
            guard !travelled.isNaN else { return }
            let show = travelled > 240
            if show != showScrollTop { withAnimation(GLGMotion.standard()) { showScrollTop = show } }
        }
        .overlay(alignment: .bottomTrailing) {
            if showScrollTop && !selectionMode {
                Button {
                    withAnimation(GLGMotion.standard()) { proxy.scrollTo(Self.topAnchor, anchor: .top) }
                } label: {
                    // 콘텐츠 위에 떠 있는 단독 버튼이라 헤더 아이콘보다 크게 잡는다(누르기 쉬워야 한다).
                    Image(systemName: "chevron.up")
                        .font(.pretendard(size: 18, weight: .bold))
                        .frame(width: 26, height: 26)
                }
                // 시스템 글래스 원형(→ glgFloatingCircleButton). 아이콘은 강조색(Android 와 같다, 10/14).
                .modifier(ScrollTopStyle(tint: accent.primary))
                .gldsToastObstacle()
                // 우측 자리도 '추가' 버튼에 맞춘다 — 두 원이 세로로 정확히 겹쳐 보여야 한다.
                // 아이폰은 '추가'가 탭 바 옆의 시스템 원이고 이 버튼(시스템 글래스)과 지름이 달라, 오른쪽 여백만
                // 같게 두면 가운데가 4pt 어긋났다(10/12 지적). '추가' 원과 같은 폭의 칸을 잡고 그 가운데에 세운다.
                .frame(width: alignsScrollTopWithTabBarAdd ? GLGTabBarAddButton.diameter : nil)
                .padding(.trailing, alignsScrollTopWithTabBarAdd ? GLGTabBarAddButton.trailingInset : GLGLegacyAddButton.trailingInset)
                // 아래 바는 safeAreaInset 이고 이 overlay 는 그 바깥이라 바 높이를 직접 비킨다([scrollTopAboveBar]).
                // 선택 모드에선 이 버튼이 숨으니 비킬 바는 필터 바뿐 — 닫혀 있으면 기본 자리 12(11/30 필터 바 없이 떠 보이던 것).
                .padding(.bottom, filterBarOpen ? Self.scrollTopAboveBar : Self.scrollTopBase)
                .animation(GLGMotion.standard(), value: filterBarOpen)
                .transition(.opacity.combined(with: .scale(scale: 0.8)))
            }
        }
        }
    }

    /// 맨 위로 버튼 모양 — 떠 있는 원(지름 48).
    private struct ScrollTopStyle: ViewModifier {
        let tint: Color
        func body(content: Content) -> some View {
            content.glgFloatingCircleButton(tint: tint, diameter: GLGLegacyAddButton.size)
        }
    }

    /// 아래 바가 보일 때 목록 인셋 — 바 아래 12 + 높은 쪽(선택 바) 52 + 윗변에서 8. 필터 바(48)와는 12(Android 와 같다).
    private static let barInset: CGFloat = 12 + 52 + 8
    /// 맨 위로 기본 자리(바 없음) — 탭 화면 바닥에서 12.
    private static let scrollTopBase: CGFloat = 12
    /// 필터 바가 열렸을 때 맨 위로 자리 — 바 아래 12 + 필터 바 48 + 12. 필터 바 윗변과 12, 탭 바 ↔ 필터 바(12)와 같은 간격(Android 는 8).
    private static let scrollTopAboveBar: CGFloat = 12 + 48 + 12

    /// 맨 위로 버튼이 되돌아갈 앵커 id.
    private static let topAnchor = "spendingTop"

    /// '맨 위로'를 탭 바의 '추가' 원에 가운데 맞추는가 — **아이폰만**. 듀오 · 아이패드는 '추가'가 옆 · 위에 있다.
    private var alignsScrollTopWithTabBarAdd: Bool {
        GLGFormFactor.current == .phone
    }


    private var spendingBand: some View { GldsBand() }
    /// 줄 사이 헤어라인 — 좌우 20 들여서(줄 글자 시작선과 맞춘다).
    private var spendingHair: some View { GldsHairline(inset: 20) }

    /// 같은 날짜 지출 묶음 — 날짜·합계 머리(first-end) + 헤어라인으로 가른 줄들. 카드 없이 화면 폭 그대로.
    /// dateLabel 이 nil 이면 머리 없이 줄만(금액순 평면 리스트의 단일 항목).
    private func dayGroup(dateLabel: String?, total: Int64, items: [Spending]) -> some View {
        VStack(spacing: 0) {
            if let dateLabel {
                HStack {
                    Text(dateLabel).font(.pretendard(size: 12, weight: .bold)).foregroundStyle(GLGColor.textSecondary)
                    Spacer()
                    Text(won(total)).font(.pretendard(size: 12, weight: .bold)).foregroundStyle(accent.primary)
                }
                .padding(.horizontal, 20).padding(.top, 18).padding(.bottom, 8)
            }
            ForEach(Array(items.enumerated()), id: \.element.id) { idx, s in
                if idx > 0 { spendingHair }
                historyRow(s)
            }
        }
    }

    /// 지출 한 건 행 — 일반 모드=상세로 NavigationLink, 선택 모드=선택 토글.
    @ViewBuilder
    private func historyRow(_ s: Spending) -> some View {
        if selectionMode {
            Button {
                if selectedIds.contains(s.id) { selectedIds.remove(s.id) } else { selectedIds.insert(s.id) }
            } label: {
                SpendingRow(spending: s, selectionMode: true, selected: selectedIds.contains(s.id), compact: store.spendingCompact)
                    // 고른 줄은 **줄 전체를 꽉 채운 면**으로(9/30) — 카드가 없어 화면 폭 끝까지 채운다.
                    .background(selectedIds.contains(s.id) ? accent.primary.opacity(0.10) : .clear)
            }
            .buttonStyle(.plain)
        } else if isWide {
            // iPad — 밀어 넣지 않고 **오른쪽 상세를 갈아 끼운다**. 지금 보고 있는 행은 배경으로 표시.
            Button { selectedId = s.id } label: {
                SpendingRow(spending: s, compact: store.spendingCompact)
                    // 고른 행 표시는 **줄 전체를 꽉 채운 면**(9/30 지시). 예전엔 카드가 내용을 자르지 않아
                    // 첫 줄·마지막 줄에서 둥근 모서리 밖으로 삐져나와 안쪽으로 물렸었다 — 지금은 카드가 없어 화면 폭 그대로.
                    .background(selectedId == s.id ? accent.primary.opacity(0.10) : .clear)
            }
            .buttonStyle(.plain)
        } else {
            // 값 기반 링크 — 목적지는 스택 루트가 한 번만 등록한다(ContentView).
            NavigationLink(value: SpendingRoute.detail(s.id)) {
                SpendingRow(spending: s, compact: store.spendingCompact)
            }
            .buttonStyle(.plain)
        }
    }

    // 선택 모드 하단 액션 바 — 선택 개수 + 취소/삭제/일괄 편집(GLDS S — Android 와 같은 세트).
    private var selectionBar: some View {
        HStack(spacing: 8) {
            Text("\(selectedIds.count)건").font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
            Spacer()
            GldsButton(title: "취소", variant: .neutral, size: .s, fullWidth: false) { selectionMode = false; selectedIds = [] }
            GldsButton(title: "삭제", variant: .danger, size: .s, fullWidth: false) {
                if selectedIds.isEmpty { store.showStatus("선택된 항목이 없어요") }
                else { glgDialogStill { confirmBulkDelete = true } }
            }
            // 가운데 모달(10/14) — Android 의 GlgDialog 와 같은 모양 · 같은 글. 그 전에는 액션 시트였는데,
            // iPad · Duo 에서는 누른 자리 옆 팝오버로 떠 위치가 기기마다 달랐다(입력 버리기 확인과 같은 이유).
            .glgDialogCover(isPresented: $confirmBulkDelete) {
                GlgDialog(
                    title: "\(selectedIds.count)건을 삭제할까요?", confirmText: "삭제",
                    onDismiss: { glgDialogStill { confirmBulkDelete = false } },
                    onConfirm: {
                        glgDialogStill { confirmBulkDelete = false }
                        store.deleteSpendings(selectedIds); selectionMode = false; selectedIds = []
                    }
                ) {
                    Text("삭제한 지출은 되돌릴 수 없어요.").font(.pretendard(size: 14)).foregroundStyle(GLGColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            GldsButton(title: "일괄 편집", size: .s, fullWidth: false) {
                if selectedIds.isEmpty { store.showStatus("선택된 항목이 없어요") } else { showBulkEdit = true }
            }
        }
        // 왼쪽 18 · 오른쪽 12 · 세로 8 — 버튼 S 36 + 16 = 52, Android 선택 바와 같은 값(11/30).
        .padding(.leading, 18).padding(.trailing, 12).padding(.vertical, 8)
        .modifier(SystemGlassBar())
        .padding(.horizontal, 16)
        // 하단 툴바와 사이 — 「맨 위로」 원과 같은 12(10/15 — 예전엔 8 을 더 띄워 넓었다).
        .padding(.bottom, 12)
    }


    private var emptyState: some View {
        VStack(spacing: 6) {
            Image(systemName: "doc.text").font(.pretendard(size: 44)).foregroundStyle(Color(.systemGray3))
            // 기록은 있는데 필터에 다 걸렸으면 "없어요" 가 아니라 필터를 풀 길을 준다.
            if !store.spendings.isEmpty {
                Text("조건에 맞는 지출이 없어요").font(.pretendard(size: 14)).foregroundStyle(GLGColor.textSecondary)
                GldsButton(title: "필터 초기화", variant: .secondary, size: .s, fullWidth: false) { resetFilters() }
                .padding(.top, 6)
            } else {
                Text("아직 기록된 지출이 없어요").font(.pretendard(size: 14)).foregroundStyle(GLGColor.textSecondary)
                Text("+ 버튼으로 첫 지출을 기록해보세요").font(.pretendard(size: 12)).foregroundStyle(Color(.systemGray3))
            }
        }
        .frame(maxWidth: .infinity).padding(.vertical, 48)
    }

    // ── 결과 줄 (리스트 상단) ──
    //
    // 「N건 · 합계」 15 Bold + 「필터 N개」 12(0개면 숨김) + 오른쪽 「초기화」(Text · S). 높이 36 고정(11/30 시안 F, Android 와 같은 값).
    // 기간 지정 날짜 두 칸은 결과 줄 바로 아래로 펼치고, 아래 12 → 띠.
    // 0건이면(기록 없음 · 필터 탓 모두) 결과 줄과 띠를 숨겨 빈 상태가 바로 온다. 날짜 줄은 날짜를 바꿔야 하니 남긴다.
    private var resultBlock: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !listIsEmpty {
            HStack(spacing: 8) {
                Text("\(resultCount)건 · \(won(resultTotal))").font(.pretendard(size: 15, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                if filterCount > 0 {
                    Text("필터 \(filterCount)개").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).lineLimit(1)
                }
                Spacer(minLength: 0)
                if showReset {
                    GldsButton(title: "초기화", variant: .text, size: .s, fullWidth: false) { resetFilters() }
                }
            }
            .frame(height: 36)
            .padding(.horizontal, 20).padding(.top, 8)
            }

            // '기간 지정'을 고르면 아래로 펼쳐진다 — 평소엔 줄 자체가 없다.
            //
            // 닫힘은 **페이드만** 준다. 슬라이드로 닫으면 강조색으로 채워진 날짜 알약이 위쪽 줄을
            // 타고 올라가며 색 덩어리로 스쳐 보였다(자리는 이미 접혔는데 그림만 남아 지나감).
            if period == .custom {
                customRangeRow
                    // 결과 줄이 없으면 결과 줄 자리의 위 8 에서 시작한다(Android 와 같다).
                    .padding(.top, listIsEmpty ? 2 : 0)
                    .transition(
                    .asymmetric(
                        insertion: .move(edge: .top).combined(with: .opacity),
                        removal: .opacity,
                    ),
                )
            }
            if !listIsEmpty { spendingBand.padding(.top, 12) }
        }
        .animation(GLGMotion.standard(), value: period)
    }

    /// 걸린 필터 수 — 기간 · 게임 · 결제(정렬은 세지 않는다).
    private var filterCount: Int {
        (period != .all ? 1 : 0) + (gameFilters.isEmpty ? 0 : 1) + (paymentFilter != nil ? 1 : 0)
    }

    /// 헤더 필터 배지 — 필터 바가 닫혀 있을 때만 걸린 수(열려 있으면 바가 값을 보여 준다).
    private var filterBadgeCount: Int { filterBarOpen ? 0 : filterCount }

    /// 결과 줄 「초기화」 — 걸린 것(정렬 포함)이 있을 때만. 선택 중엔 숨긴다(필터 바도 숨어 필터를 바꾸지 않는다).
    /// 0건이면 결과 줄 자체가 숨어 빈 상태의 「필터 초기화」 하나만 남는다.
    private var showReset: Bool {
        (filterCount > 0 || sortOrder != .dateDesc) && !selectionMode
    }

    /// 걸린 조건을 모두 푼다(정렬 포함) — 결과 줄 「초기화」와 빈 상태 「필터 초기화」가 같이 쓴다.
    private func resetFilters() { gameFilters = []; period = .all; paymentFilter = nil; sortOrder = .dateDesc }

    // ── 필터 바 (아래 떠 있음) ──
    //
    // [기간 ▾ | 게임 ▾ | 결제 ▾ | 정렬] — 지출 목록에 거는 조건은 **여기가 전부다**(11/30 시안 F, Android `SpendingFilterBar` 와 같은 값).
    // 선택 바와 같은 자리(좌우 16 · 탭 바 위 12) · 높이 48 캡슐 · Liquid Glass(`SystemGlassBar`). 글자 칸 셋은 균등, 정렬 칸 48 × 48.
    // 칸 라벨은 **기본값이면 축 이름, 아니면 고른 값** — 접힌 상태에서도 지금 뭐가 걸렸는지 읽힌다.
    private var filterBar: some View {
        HStack(spacing: 0) {
            periodMenu
            filterBarDivider
            gameMenu
            filterBarDivider
            paymentMenu
            filterBarDivider
            sortMenu
        }
        .padding(.horizontal, 4)
        .frame(height: 48)
        .modifier(SystemGlassBar())
        .padding(.horizontal, 16)
        .padding(.bottom, 12)
    }

    /// 필터 바 칸 사이 세로선 — 1 × 20 #E3E5EA.
    private var filterBarDivider: some View {
        Rectangle().fill(Color(hex: 0xFFE3E5EA)).frame(width: 1, height: 20)
    }

    // 기간 — 단일 선택. 날짜 두 칸은 결과 줄 아래에 둔다.
    private var periodMenu: some View { quickMenu("period", label: period == .all ? "기간" : period.rawValue, active: period != .all) }
    // 게임 — 다중 선택이라 고를 때마다 닫지 않는다(Android 와 같다).
    private var gameMenu: some View { quickMenu("game", label: gameMenuLabel, active: !gameFilters.isEmpty) }
    // 결제 수단 — 단일 선택.
    private var paymentMenu: some View { quickMenu("payment", label: paymentFilter ?? "결제", active: paymentFilter != nil) }
    // 정렬 — 48 × 48 아이콘 칸(선 아이콘 Sort 24). 최신순이 아니면 짙은 강조색. 읽기 도구엔 지금 값까지 읽힌다.
    private var sortMenu: some View {
        Menu {
            quickMenuItems("sort")
        } label: {
            GLGLineIcon("IconSort", size: 24)
                .foregroundStyle(sortOrder != .dateDesc ? accent.deep : GLGColor.textPrimary)
                .frame(width: 48, height: 48)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("정렬, \(sortOrder.rawValue)")
    }

    /// 기간 지정 줄 — 시작 ~ 종료.
    ///
    /// 시스템 compact DatePicker 를 그대로 쓰면 **자기 크기를 스스로 정해서** 옆의 글래스 알약보다
    /// 크게 뜬다(한 줄에 두 높이가 섞임). 날짜도 같은 알약으로 만들고 탭하면 달력을 팝오버로
    /// 띄운다 — 크기가 구조적으로 같아진다.
    private var customRangeRow: some View {
        HStack(spacing: 6) {
            GldsChip(label: dateChipLabel(customStart), selected: true) { showStartPicker = true }
                .popover(isPresented: $showStartPicker) { datePopover($customStart) }
            Text("~").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
            GldsChip(label: dateChipLabel(customEnd), selected: true) { showEndPicker = true }
                .popover(isPresented: $showEndPicker) { datePopover($customEnd) }
        }
        .padding(.top, 6)
        .padding(.horizontal, 20)
    }

    /// 달력 팝오버 — iPhone 도 시트가 아니라 팝오버로 붙인다(칩 바로 아래에서 고르고 닫는다).
    private func datePopover(_ selection: Binding<Date>) -> some View {
        DatePicker("", selection: selection, displayedComponents: .date)
            .datePickerStyle(.graphical)
            .labelsHidden()
            .tint(accent.primary)
            // 달력은 자기 고유 크기가 꽤 작아서, 그대로 두면 팝오버가 쪼그라들어 날짜를 찍기 어렵다.
            // 시스템 달력이 편하게 보이는 최소치를 준다(가장 좁은 iPhone 폭에도 들어간다).
            .frame(width: 320, height: 340)
            .padding(12)
            .presentationCompactAdaptation(.popover)
    }

    private static let dateChipFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ko_KR")
        f.dateFormat = "yyyy.MM.dd"
        return f
    }()
    private func dateChipLabel(_ d: Date) -> String { Self.dateChipFormatter.string(from: d) }

    /// 필터 바 글자 칸 하나 — 누르면 **시스템 메뉴**가 열린다([quickMenuItems]). 방향은 시스템에 맡긴다.
    /// 높이 48(누름 영역) · 좌우 8 · 라벨 + 4 + ▾(chevron.down 11 Bold). 기본 14 SemiBold 본문색 · ▾ 보조색,
    /// 걸리면 14 Bold 짙은 강조색(▾ 도). 한 줄 · 끝 말줄임. 항목 글자는 시스템 크기(17) — 10/14 지시.
    private func quickMenu(_ id: String, label: String, active: Bool) -> some View {
        Menu {
            quickMenuItems(id)
        } label: {
            HStack(spacing: 4) {
                Text(label).font(.pretendard(size: 14, weight: active ? .bold : .semibold))
                    .foregroundStyle(active ? accent.deep : GLGColor.textPrimary)
                    .lineLimit(1).truncationMode(.tail)
                Image(systemName: "chevron.down").font(.system(size: 11, weight: .bold))
                    .foregroundStyle(active ? accent.deep : GLGColor.textSecondary)
            }
            .padding(.horizontal, 8)
            .frame(maxWidth: .infinity, minHeight: 48, maxHeight: 48)
            .contentShape(Rectangle())
        }
        .frame(maxWidth: .infinity)
    }

    /// 필터 바 메뉴 항목 — Android `SpendingFilterBar` 와 같은 목록 · 같은 닫힘 규칙
    /// (단일 선택 축은 고르면 닫고, 게임은 여러 개를 연달아 켜도록 열어 둔다). 고른 항목은 시스템 체크 표시로 보인다.
    @ViewBuilder
    private func quickMenuItems(_ id: String) -> some View {
        switch id {
        case "period":
            Picker("기간", selection: $period) {
                ForEach(PeriodFilter.allCases, id: \.self) { p in Text(p.rawValue).tag(p) }
            }
        case "game":
            Button { gameFilters = [] } label: {
                if gameFilters.isEmpty { Label("전체", systemImage: "checkmark") } else { Text("전체") }
            }
            ForEach(GLGGames.keys, id: \.self) { key in
                if let g = GameData.shared.byNameOrNull(name: key) {
                    Toggle(g.shortName, isOn: Binding(
                        get: { gameFilters.contains(g.displayName) },
                        set: { on in if on { gameFilters.insert(g.displayName) } else { gameFilters.remove(g.displayName) } },
                    ))
                    .menuActionDismissBehavior(.disabled)
                }
            }
        case "payment":
            Picker("결제 수단", selection: $paymentFilter) {
                Text("전체").tag(String?.none)
                ForEach(GameData.shared.paymentMethods, id: \.self) { m in Text(m).tag(Optional(m)) }
            }
        default:
            Picker("정렬", selection: $sortOrder) {
                ForEach(SortOrder.allCases, id: \.self) { s in Text(s.rawValue).tag(s) }
            }
        }
    }

    /// 접힌 상태에서도 몇 개가 걸렸는지 보이게 — 0개=축 이름, 1개=게임 약칭, 그 이상=개수.
    private var gameMenuLabel: String {
        if gameFilters.isEmpty { return "게임" }
        if gameFilters.count == 1, let n = gameFilters.first {
            return GameData.shared.byNameOrNull(name: n)?.shortName ?? n
        }
        return "게임 \(gameFilters.count)"
    }

    private func millis(_ d: Date) -> Int64 { Int64(d.timeIntervalSince1970 * 1000) }

    /// 기간 지정 범위를 밀리초 [시작, 끝) 으로. 시작>끝이면 뒤집어 준다(빈 결과 대신 의도대로).
    private var customRangeMillis: (Int64, Int64) {
        let cal = Calendar.current
        let a = cal.startOfDay(for: customStart)
        let b = cal.startOfDay(for: customEnd)
        let lo = min(a, b)
        let hiDay = max(a, b)
        let hi = cal.date(byAdding: .day, value: 1, to: hiDay) ?? hiDay
        return (Int64(lo.timeIntervalSince1970 * 1000), Int64(hi.timeIntervalSince1970 * 1000))
    }

    // ── 필터링 ──
    private func filteredList(_ list: [Spending]) -> [Spending] {
        // 기간 판정에 쓸 연/월을 **항목 밖에서 한 번만** 읽는다.
        // store.displayYear·displayMonth 는 KMP 게터라(시계 읽기 + 시각→로컬 변환) 항목마다 부르면
        // 브리지 2회 + 변환 2회가 isSameMonth 비용 위에 그대로 얹힌다.
        let dy = store.displayYear
        let dm = store.displayMonth
        let (ly, lm) = prevYM(dy, dm)
        // 기간 지정 범위도 항목 밖에서 한 번만 — 항목마다 Calendar 연산을 반복할 이유가 없다.
        let range = period == .custom ? customRangeMillis : (Int64(0), Int64(0))
        return list.filter { s in
            (gameFilters.isEmpty || gameFilters.contains(s.gameName)) &&
            (paymentFilter == nil || s.paymentMethod == paymentFilter) &&
            periodMatch(s, dy, dm, ly, lm, range)
        }
    }
    // 필터→정렬→그룹→합계를 한 번에 계산해 캐시(displayGroups). 스크롤이 아니라 데이터/필터 변화 때만 호출.
    private func recompute(_ list: [Spending]) {
        let items = filteredList(list)
        listIsEmpty = items.isEmpty
        resultCount = items.count
        resultTotal = items.reduce(0) { $0 + $1.amount }
        // 선택은 **보이는 것만** — 필터로 가려진 기록이 선택된 채 남으면 일괄 삭제 · 편집이 안 보이는 것까지 건드렸다.
        if !selectedIds.isEmpty { selectedIds.formIntersection(items.map(\.id)) }
        switch sortOrder {
        case .amountDesc:
            displayGroups = items.sorted { $0.amount > $1.amount }
                .map { DayGroup(key: $0.id, items: [$0], dateLabel: nil, total: 0) }
        // store.spendings 는 이미 날짜 내림차순(VM loadAll)이고 filter 는 순서를 지킨다 — 다시 정렬하지 않는다.
        case .dateAsc:
            displayGroups = groupByDay(items.reversed())
        default:
            displayGroups = groupByDay(items)
        }
    }
    private func periodMatch(_ s: Spending, _ dy: Int, _ dm: Int, _ ly: Int, _ lm: Int, _ range: (Int64, Int64)) -> Bool {
        switch period {
        case .all: return true
        case .thisMonth: return DateMillis.isSameMonth(s.dateMillis, dy, dm)
        case .lastMonth: return DateMillis.isSameMonth(s.dateMillis, ly, lm)
        case .thisYear: return DateMillis.isSameYear(s.dateMillis, dy)
        case .custom: return s.dateMillis >= range.0 && s.dateMillis < range.1
        }
    }

    private struct DayGroup { let key: String; let items: [Spending]; let dateLabel: String?; let total: Int64 }
    private func groupByDay(_ list: [Spending]) -> [DayGroup] {
        var order: [String] = []
        var map: [String: [Spending]] = [:]
        for s in list {
            // dayKey 는 게터라 읽을 때마다 브리지 + 날짜 변환 + 문자열 조립이다. 항목당 한 번만 읽는다.
            let key = s.dayKey
            if map[key] == nil { order.append(key) }
            map[key, default: []].append(s)
        }
        return order.map { key in
            let its = map[key] ?? []
            return DayGroup(key: key, items: its, dateLabel: its.first?.dateLabel, total: its.reduce(0) { $0 + $1.amount })
        }
    }
}

private func prevYM(_ y: Int, _ m: Int) -> (Int, Int) { m == 1 ? (y - 1, 12) : (y, m - 1) }

// ── 재사용 컴포넌트 ──────────────────────────────────────────────────────────


struct GamePill: View {
    let label: String; let selected: Bool; let accent: Color; let action: () -> Void
    var body: some View {
        GldsChip(label: label, selected: selected, color: accent, action: action)
    }
}

/// 지출 한 건 행(first-end) — 좌측: 게임색 배지 + 게임명·아이템·태그, 우측: 금액·셰브론. 카드(SpendingDayCard) 안에 들어가는 행.
struct SpendingRow: View {
    let spending: Spending
    var selectionMode: Bool = false
    var selected: Bool = false
    var compact: Bool = false
    @Environment(\.glgAccent) private var accent

    private var gameColor: Color { Color(argb64: spending.gameColor) }
    private var abbr: String {
        GameData.shared.byNameOrNull(name: spending.gameName)?.abbr ?? String(spending.gameName.prefix(2))
    }
    private var subtitle: String {
        [spending.itemName.isEmpty ? nil : spending.itemName, spending.paymentMethod.isEmpty ? nil : spending.paymentMethod]
            .compactMap { $0 }.joined(separator: " · ")
    }
    /// 컴팩트: 게임명 · 아이템 한 줄.
    private var compactTitle: String {
        let item = spending.itemName.isEmpty ? nil : spending.itemName
        return spending.gameName + (item != nil ? "  ·  \(item!)" : "")
    }

    var body: some View {
        HStack(spacing: compact ? 10 : 13) {
            if selectionMode {
                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                    .font(.pretendard(size: 22)).foregroundStyle(selected ? accent.primary : Color(.systemGray3))
            }
            // 게임 색 배지 (약칭)
            Text(abbr)
                .font(.pretendard(size: compact ? 11 : 13, weight: .heavy)).foregroundStyle(gameColor)
                .frame(width: compact ? 30 : 40, height: compact ? 30 : 40)
                .background(gameColor.opacity(0.14), in: RoundedRectangle(cornerRadius: compact ? 9 : 12, style: .continuous))

            if compact {
                // 한 줄(태그·결제수단 숨김)
                Text(compactTitle).font(.pretendard(size: 13, weight: .bold)).lineLimit(1)
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(spending.gameName).font(.pretendard(size: 15, weight: .bold)).lineLimit(1)
                    }
                    if !subtitle.isEmpty {
                        Text(subtitle).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).lineLimit(1)
                    }
                    if !spending.tags.isEmpty {
                        HStack(spacing: 5) {
                            ForEach(spending.tags.prefix(3), id: \.self) { TagChip(tag: $0) }
                        }
                        .padding(.top, 1)
                    }
                }
            }

            Spacer(minLength: 8)

            HStack(spacing: 4) {
                Text(won(spending.amount)).font(.pretendard(size: compact ? 14 : 16, weight: .bold)).lineLimit(1)
                if !selectionMode {
                    Image(systemName: "chevron.right").font(.pretendard(size: 12, weight: .semibold))
                        .foregroundStyle(Color(.tertiaryLabel))
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, compact ? 11 : 14)
        .contentShape(Rectangle())
    }
}

struct TagChip: View {
    let tag: String
    var body: some View {
        // 픽업 태그(「누구를 뽑으려고 썼는지」)는 **장식된 모양**으로 그린다(10/13) — 일반 태그(#)와 같은 크기에 금색 면 · 별.
        // 색은 게임 일정의 최고 등급 뱃지와 같다(면 #D8A12E 14% · 글자 #9C6F12).
        if PickupTag.shared.isPickup(tag: tag) {
            Text("★ \(PickupTag.shared.nameOf(tag: tag))")
                .font(.pretendard(size: 11, weight: .semibold)).foregroundStyle(Color(hex: 0xFF9C6F12))
                .lineLimit(1)
                .padding(.horizontal, 7).padding(.vertical, 3)
                .background(Color(hex: 0xFFD8A12E).opacity(0.14), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
        } else {
            GLGChip(label: tag, variant: .tag)
        }
    }
}

/// 지출 일괄 편집 시트 — 게임/날짜 변경 + 태그 추가. ‘변경 안 함’으로 둔 항목은 미변경.
private struct BulkEditSheet: View {
    var store: SpendingStore
    let count: Int
    let onApply: (String?, Int64?, [String]) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.glgAccent) private var accent
    @State private var game: String? = nil
    @State private var date: Date? = nil
    @State private var tags: Set<String> = []
    @State private var showDate = false

    private func label(_ d: Date) -> String {
        let f = DateFormatter(); f.locale = Locale(identifier: "ko_KR"); f.dateFormat = "M월 d일"
        return f.string(from: d)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("선택한 \(count)건만 바뀌고, ‘변경 안 함’으로 둔 항목은 그대로예요.")
                        .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                    section("게임") {
                        FlexibleRow([""] + GLGGames.keys) { key in
                            if key.isEmpty {
                                GamePill(label: "변경 안 함", selected: game == nil, accent: accent.primary) { game = nil }
                            } else if let g = GameData.shared.byNameOrNull(name: key) {
                                GamePill(label: g.shortName, selected: game == g.displayName, accent: Color(argb64: g.color)) { game = g.displayName }
                            }
                        }
                    }
                    section("날짜") {
                        HStack(spacing: 8) {
                            GamePill(label: date.map { label($0) } ?? "변경 안 함", selected: date != nil, accent: accent.primary) { glgDialogStill { showDate = true } }
                            if date != nil { GamePill(label: "지우기", selected: false, accent: accent.primary) { date = nil } }
                        }
                    }
                    section("태그 추가") {
                        FlexibleRow(GameData.shared.suggestedTags) { t in
                            GamePill(label: t, selected: tags.contains(t), accent: accent.primary) {
                                if tags.contains(t) { tags.remove(t) } else { tags.insert(t) }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .background(Color.white)
            .navigationTitle("일괄 편집").navigationBarTitleDisplayMode(.inline)
            // iOS 는 저장(적용)을 헤더 시스템 버튼으로(9/30 사용자 지정).
            // 아무것도 안 바꿨으면 적용할 게 없다 — 예전엔 눌리면 선택만 풀렸다.
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("취소") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("적용") { onApply(game, date.map { Int64($0.timeIntervalSince1970 * 1000) }, Array(tags)) }
                        .disabled(game == nil && date == nil && tags.isEmpty)
                }
            }
            // 날짜 선택 — 앱 공통 달력 모달이 시트 위에 뜬다(10/14, Android 일괄 편집과 같다). 그 전에는 시스템 달력 시트였다.
            // 보이는 값(오늘)을 그대로 확인해도 적용된다 — 취소하면 '변경 안 함' 그대로다.
            .glgDialogCover(isPresented: $showDate) {
                GLGDatePickerDialog(
                    initialMillis: Int64((date ?? Date()).timeIntervalSince1970 * 1000),
                    onDismiss: { glgDialogStill { showDate = false } },
                    onConfirm: { m in
                        date = Date(timeIntervalSince1970: Double(m) / 1000)
                        glgDialogStill { showDate = false }
                    }
                )
            }
        }
        .presentationDetents([.medium, .large])
        .presentationBackground(Color.white)
    }

    @ViewBuilder
    private func section<C: View>(_ title: String, @ViewBuilder content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            Text(title).font(.pretendard(size: 13, weight: .semibold)).foregroundStyle(GLGColor.textSecondary).padding(.leading, 4)
            content()
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .glgGlass(in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
    }
}

/// 간단한 가로 래핑 행(칩 그룹). iOS16 호환 — 고정 줄바꿈 없이 가로 스크롤로 대체.
struct FlexibleRow<Data: RandomAccessCollection, Content: View>: View where Data.Element: Hashable {
    let data: Data
    @ViewBuilder let content: (Data.Element) -> Content
    init(_ data: Data, @ViewBuilder content: @escaping (Data.Element) -> Content) {
        self.data = data; self.content = content
    }
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) { ForEach(Array(data), id: \.self) { content($0) } }
        }
    }
}

/// 화면 · 시트 아래 GLDS 버튼 쌍 — 보조(Secondary) : 주(Primary) 폭을 Android Row weight 와 같은 비율로 나눈다.
struct SpendingButtonPair: View {
    let secondary: String
    let primary: String
    var ratio: CGFloat = 1.4
    var primaryEnabled = true
    var verticalPadding: CGFloat = 12
    let onSecondary: () -> Void
    let onPrimary: () -> Void
    /// 줄 폭 — 비율 나눔용. 높이는 버튼 최소 높이를 따른다(글자가 칸보다 커지면 커진다).
    @State private var width: CGFloat = 0

    var body: some View {
        HStack(spacing: 12) {
            GldsButton(title: secondary, variant: .secondary, action: onSecondary)
                .frame(width: width > 0 ? (width - 12) / (1 + ratio) : nil)
            GldsButton(title: primary, action: onPrimary).disabled(!primaryEnabled)
        }
        .frame(maxWidth: .infinity)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .padding(.horizontal, 20).padding(.vertical, verticalPadding)
        .glgReadableWidth(640)
        .background(Color.white)
    }
}
