import SwiftUI
import Shared

// 게임 정보 탭 — 데일리(노트+출석)·배너/전투/일지·패치·위시·천장·이벤트·정기콘텐츠.
// (Compose GameInfoScreen 대응) ⚠️ chunk ② — 가챠 계산기/리포트/대시보드/프로필/확률표·리딤코드 다이얼로그는 chunk ③.
// HoYoLAB 연동은 네이티브 HoyolabLinkView 를 시트로 호스팅.
struct GameInfoView: View {
    var store: SpendingStore
    @Environment(\.glgAccent) private var accent
    @Environment(\.horizontalSizeClass) private var hSizeClass
    @Environment(\.glgCanvasWidth) private var canvasWidth
    @State private var showHoyolab = false
    @State private var showGift = false
    @State private var showDashboard = false
    /// HoYoLAB 뽑기 기록 — 데일리 퀵버튼에서 들어간다.
    @State private var showHoyoGacha = false
    /// 상세 대시보드를 연 게임 — 리포트에서 누른 게임 블록의 키.
    @State private var dashboardGame: String? = nil
    // 페이지로 분류된 섹션(계산기·리포트·프로필) — 진입 카드 탭 시 푸시.
    @State private var showReport = false
    @State private var showSchedule = false
    @State private var showNews = false
    @State private var showHoyoland = false
    /// 호요랜드 상세에 들어가며 곧장 열 하위 페이지(섹션의 바로가기 4칸). 다른 진입점은 `.none`.
    @State private var hoyolandInitial: HoyolandSubPage = .none
    /// 출석 체크 상세(데일리 타일에서 진입).
    @State private var showAttendance = false
    /// 전투 진행도·수입 일지 상세(데일리에서 진입).
    @State private var showGameContent = false
    /// '어떤 캐릭터로 깼는지'(층·간별 편성) — 전투 진행도에서 한 단계 더 들어간다.
    @State private var showCombatClears = false
    @State private var statChar: EnkaChar? = nil
    @State private var statGame = "genshin"
    @State private var showStats = false
    @State private var rosterGame = "genshin"
    @State private var showRoster = false
    // 공지 상세 — 뉴스 행 탭 시 선택 후 push(destination형 NavigationLink 혼용 버그 회피, 파일 내 다른 페이지와 동일 패턴).
    @State private var selectedNews: NewsItem? = nil
    @State private var showNewsDetail = false
    /// 통합 일정 집계 — 원본 3종이 바뀔 때만 만든다(아래 `.task`).
    /// 예전엔 LazyVStack 본문에서 계산해, 이 탭이 다시 그려질 때마다(구독 30개가 물려 있다) 반복됐다.
    @State private var schedule: [ScheduleEntry] = []

    private struct HomeScheduleKey: Equatable {
        let banners: [GachaBanner]
        let events: [GameEvent]
        let challenges: [GameChallenge]
    }

    private var homeScheduleKey: HomeScheduleKey {
        HomeScheduleKey(banners: store.activeBanners, events: store.gameEvents, challenges: store.challenges)
    }

    /// 알림으로 요청된 공지가 목록에 도착했으면 상세를 연다.
    private func openPendingNewsIfReady() {
        guard let id = store.pendingNewsId,
              let target = store.gameNews.first(where: { $0.id == id }) else { return }
        store.consumePendingNews()
        selectedNews = target
        showNewsDetail = true
    }

    var body: some View {
        ScrollViewReader { proxy in
            // ⚠️ 본문과 화면 이동을 **두 식으로 나눈다.** 한 줄로 이어 붙이면 수정자 사슬 전체가
            // 하나의 식이 되어 타입 추론이 폭발하고("unable to type-check"), 에러는 마지막에
            // 붙인 줄이 아니라 사슬 중간 아무 데나 찍힌다 — 이 파일에서 세 번 겪었다.
            mainScroll(proxy)
        .navigationDestination(isPresented: $showHoyolab) {
            HoyolabLinkView(store: store) { showHoyolab = false }
        }
        .navigationDestination(isPresented: $showReport) {
            sectionPage("가챠 효율 리포트", flat: true) { GachaReportSection(store: store, onOpenDashboard: { dashboardGame = $0; showDashboard = true }) }
                // 상세 대시보드는 **리포트의 하위 페이지**다 — 리포트 위에 쌓는다.
                // 예전엔 리포트와 나란히 이 화면 뿌리에 걸려 있어, 리포트를 띄운 채 열면 리포트가 대시보드로
                // 갈아 끼워졌다: 밀려 들어오는 애니메이션이 없고 뒤로가면 게임 정보 첫 화면까지 빠졌다(10/6). (Android 와 같다)
                .navigationDestination(isPresented: $showDashboard) { GachaDashboardView(store: store, initialGame: dashboardGame) }
        }
        // 뽑기 기록 — 데일리 퀵버튼에서 바로 들어가는 하위 페이지라 뿌리에 건다(Android GiSub.HoyoGacha 와 같다).
        .navigationDestination(isPresented: $showHoyoGacha) { HoyoGachaPage(store: store) }
        .navigationDestination(isPresented: $showGift) { GiftCodePage(store: store) }
        .navigationDestination(isPresented: $showSchedule) { GameSchedulePage(store: store) }
        .navigationDestination(isPresented: $showNews) { NewsPage(store: store) }
        .navigationDestination(isPresented: $showNewsDetail) {
            if let n = selectedNews { NewsDetailView(store: store, item: n) }
        }
        .navigationDestination(isPresented: $showHoyoland) {
            // 바로가기 4칸은 상세를 거치지 않고 **그 페이지를 곧장** 띄운다 — 상세 위에 올리면 뒤로가기에
            // 상세가 끼어들어 게임정보 탭으로 한 번에 못 돌아왔다(2026-09-15 지적).
            switch hoyolandInitial {
            case .stage: HoyolandStageView(event: HoyolandApi.shared.current, entry: store.hoyolandEntry)
            case .goods: HoyolandGoodsView(event: HoyolandApi.shared.current, store: store)
            case .booth: HoyolandBoothView(event: HoyolandApi.shared.current)
            case .food: HoyolandFoodView(event: HoyolandApi.shared.current)
            case .map: HoyolandMapView(event: HoyolandApi.shared.current, store: store)
            case .none: HoyolandDetailView(store: store)
            }
        }
        .navigationDestination(isPresented: $showAttendance) { AttendanceDetailView(store: store) }
        .navigationDestination(isPresented: $showGameContent) {
            sectionPage("전투 · 수입 일지", flat: true) {
                GameTabbedSection(store: store)
            }
        }
        // ⚠️ 이 destination 은 **최상위에** 있어야 한다. 예전엔 위 `showGameContent` 안에 중첩돼
        // 있어서, 일지 페이지에 들어가 있을 때만 등록됐다 — 데일리 카드에서 눌러도 아무 일이
        // 일어나지 않던 원인이다(상태만 true 로 바뀌고 push 할 destination 이 없었다).
        .navigationDestination(isPresented: $showCombatClears) { combatClearsPage }
        .navigationDestination(isPresented: $showStats) {
            if let c = statChar {
                EnkaStatPage(char: c, game: statGame,
                             // 순위는 **같은 게임** 로스터 안에서만 낸다 — 게임마다 점수 지표가 다르다.
                             roster: store.enkaResults[statGame]?.profile?.chars ?? [],
                             overrides: store.keyStatOverrides,
                             onSetOverride: { k, v in store.setKeyStatOverride(k, v) },
                             refinement: store.weaponRefinement[refinementKey(c)],
                             onNeedRefinement: { id, lv in
                                 store.loadWeaponRefinement(game: statGame, weaponId: id, level: lv)
                             },
                             camp: store.charCamp["\(statGame):\(c.id)"],
                             onNeedCamp: { id in store.loadCharCamp(statGame, id) },
                             elementFxEnabled: store.charElementFx,
                             // 고른 탭은 앱 실행 중에만 기억한다(상세 B안, 11/30 — 저장 안 함).
                             initialTab: store.charDetailTab,
                             onTabChange: { store.setCharDetailTab($0) })
                    // 캐릭터가 바뀌면 **다른 뷰**로 취급한다.
                    // navigationDestination 은 같은 자리의 목적지를 재사용해서, A 를 보고 나온 뒤 B 로
                    // 들어가면 A 의 유효옵션 칩이 한 번 그려졌다가 B 로 바뀌었다. id 를 걸면 새로 만든다.
                    .id(c.id)
            }
        }
        .navigationDestination(isPresented: $showRoster) {
            EnkaRosterPage(store: store, game: rosterGame)
        }
        }  // ScrollViewReader
    }

    /// 정련 캐시 키. **본문 안에서 문자열을 조립하지 않는다** — SwiftUI 뷰 빌더 안의 보간은
    /// 타입 추론을 폭발시켜 "unable to type-check in reasonable time" 을 내고, 에러는 엉뚱한
    /// 줄에 찍힌다(이 파일에서 두 번째다).
    private func refinementKey(_ c: EnkaChar) -> String {
        let id: Int32 = c.weapon?.id ?? 0
        let lv: Int32 = c.weapon?.refinement ?? 0
        return "\(statGame):\(id):\(lv)"
    }

    // 대기 중인 앵커가 있으면 해당 섹션으로 스크롤 후 소비(1회성). 탭 전환 직후 레이아웃 완료를 위해 다음 런루프에 실행.
    private func scrollToPendingAnchor(_ proxy: ScrollViewProxy) {
        guard let anchor = store.pendingGameInfoAnchor else { return }
        // 전투 진행도는 본문 섹션이 아니라 데일리에서 들어가는 상세 페이지로 옮겼다 → 스크롤 대신 페이지 진입.
        if anchor == .combat {
            showGameContent = true
            store.consumeGameInfoAnchor()
            return
        }
        // 호요랜드도 스크롤이 아니라 페이지 진입이다 — 홈 카드에서 온 사람이 보려는 건
        // 게임정보 목록의 그 자리가 아니라 상세 내용이다.
        if anchor == .hoyoland {
            hoyolandInitial = .none
            showHoyoland = true
            store.consumeGameInfoAnchor()
            return
        }
        DispatchQueue.main.async {
            withAnimation(.easeInOut(duration: 0.35)) { proxy.scrollTo(anchor.name, anchor: .top) }
            store.consumeGameInfoAnchor()
        }
    }

    /// 헤더 버튼 — **본문에서 뺀다.** body 가 길어질수록 타입 추론이 폭발해
    /// "unable to type-check" 가 나는데, 에러는 손대지도 않은 줄에 찍혀 원인을 가린다.
    @ToolbarContentBuilder private var toolbarContent: some ToolbarContent {
            // 버튼마다 ToolbarItem 을 따로 두고 사이에 ToolbarSpacer 를 넣는다 —
            // iOS 26 은 인접한 툴바 아이템을 하나의 글래스 캡슐로 묶어버리므로, 스페이서로 갈라야
            // 버튼이 각각 독립된 원형으로 떨어진다. (지출 탭 헤더와 동일)
            // 순서: 새로고침 → 리딤코드 → 설정.
            // iPhone Duo — 새로고침은 **옆 레일에 상시 고정**한다(2026-09-28 지시). 스피너로 바뀌는 순간이나
            // 접어서 레일이 짧아질 때 레일 밖으로 밀려나지 않게, 세로 배치를 우선하고 가장 늦게 접히게 한다.
            if GLGFormFactor.current == .duo, #available(iOS 27.1, *) {
                refreshItem
                    .axisBehavior(.verticalPreferred)
                    .visibilityPriority(.high)
            } else {
                refreshItem
            }
            ToolbarSpacer(.fixed, placement: .topBarTrailing)
            if isFoldedDuo {
                // 접은 iPhone Duo — 레일이 짧아 세 버튼이 다 서지 못하고, 시스템이 새로고침을 레일 밖으로
                // 밀어냈다(2026-09-28 지적). 리딤코드 · 연동을 **우리 메뉴 하나로 접어** 새로고침이 레일에 남게 한다.
                // (시스템 `•••` 로 접히게 두면 그 메뉴가 열리지 않는다 — 지출 탭과 같은 처리)
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        if store.hoyolabConfig.isLinked {
                            Button { showGift = true } label: { Label("리딤코드", image: "IconGift") }
                        }
                        Button { showHoyolab = true } label: { Label("HoYoLAB 연동", image: "IconLink") }
                    } label: {
                        GLGLineIcon("IconMore", label: "더보기")
                    }
                }
            } else {
            if store.hoyolabConfig.isLinked {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showGift = true } label: { GLGLineIcon("IconGift", label: "리딤코드") }
                }
                ToolbarSpacer(.fixed, placement: .topBarTrailing)
            }
            ToolbarItem(placement: .topBarTrailing) {
                // 톱니는 마이페이지의 '설정'과 겹친다 — 여기서 여는 건 앱 설정이 아니라 HoYoLAB 연동이라
                // 맞물린 고리 둘을 쓴다(10/14, 열쇠는 선이 가늘어 보여 바꿨다). Android `GlgLineIcons.Link` 와 같은 그림.
                Button { showHoyolab = true } label: { GLGLineIcon("IconLink", label: "HoYoLAB 연동") }
            }
            }
    }

    @ToolbarContentBuilder private var refreshItem: some ToolbarContent {
        ToolbarItem(placement: .topBarTrailing) {
            // 새로고침 중에는 아이콘 자리를 스피너로 바꾼다 — 당겨서 새로고침과 달리
            // 버튼을 눌렀을 때는 화면 어디에도 진행 표시가 없어, 눌린 건지 알 수 없었다.
            Button { store.refreshGameInfo(force: true) } label: {
                // 아이콘과 스피너를 **겹쳐 두고 보이기만** 바꾼다 — 내용을 갈아 끼우면 헤더 글래스 버튼이
                // 지웠다 다시 그려져 사라졌다 나타났다(9/30). 스피너는 Android 와 같은 GldsSpinner.
                ZStack {
                    GLGLineIcon("IconRefresh", label: "새로고침").opacity(store.isRefreshing ? 0 : 1)
                    if store.isRefreshing { GldsSpinner(size: 17, lineWidth: 2) }
                }
            }
            .disabled(store.isRefreshing)
        }
    }

    /// 데일리 퀵버튼 「뽑기 기록」 — 연동 + 스타레일 · 젠레스 UID 가 있을 때만(nil 이면 칸이 없다). 본문 식에서 빼 타입 추론을 가볍게 둔다.
    private var openHoyoGacha: (() -> Void)? {
        HoyoGachaLogic.shared.games(config: store.hoyolabConfig).isEmpty ? nil : { showHoyoGacha = true }
    }

    /// 접은 iPhone Duo 인가 — 레일이 짧아 툴바 버튼을 줄여야 하는 자리.
    private var isFoldedDuo: Bool {
        GLGFormFactor.current == .duo && !glgIsWideCanvas(width: canvasWidth, sizeClass: hSizeClass)
    }

    /// 탭 본문 — 스크롤 + 섹션 + 수집 트리거 + 헤더.
    @ViewBuilder private func mainScroll(_ proxy: ScrollViewProxy) -> some View {
        ScrollView {
            // LazyVStack — 화면 밖 섹션(주년·뉴스·게임탭·계산기/리포트 진입)은 스크롤 시 지연 생성.
            // (VStack 이면 탭 전환 순간 7개 섹션 전부를 한꺼번에 빌드해 전환이 버벅였음)
            LazyVStack(alignment: .leading, spacing: 0) {
                // 홈 카드 딥링크 스크롤 앵커 — id 문자열은 Kotlin GameInfoAnchor 의 .name(NOTES/SCHEDULE/NEWS)과 일치해야 함.
                // 히어로는 section 래퍼 없이 전폭 — 배경색이 화면 가장자리까지 닿는다.
                DailyHeroSection(store: store,
                                 onConfig: { showHoyolab = true },
                                 onOpenAttendance: { showAttendance = true },
                                 onOpenGameContent: { showGameContent = true },
                                 onOpenClears: { showCombatClears = true },
                                 onOpenHoyoGacha: openHoyoGacha).id("NOTES")
                // 호요랜드 — 「오늘 할 일」 바로 밑(미연동이면 데일리 자리의 연동 안내 밑). 바로가기 4칸이
                // 하위 페이지로 곧장 들어간다. 폐막 뒤에는 상태 줄(+ 공지)로 줄어든다(HoyolandSection).
                GiBand()
                // 섹션 틀(좌우 20 · 위 22 · 아래 20)은 HoyolandSection 이 GldsSection 으로 스스로 갖는다(12/1).
                HoyolandSection(onOpen: { sub in hoyolandInitial = sub; showHoyoland = true },
                                entry: store.hoyolandEntry)
                // 숙제 완주율은 별도 섹션을 두지 않는다 — 데일리의 게임 줄에 완주율까지 들어간다.
                // 내 캐릭터(보유 전체 로스터) — 데일리 다음 핵심 콘텐츠로 상단 배치
                // 미연동이면 섹션·상단 여백까지 통째 생략(빈 여백 방지).
                if store.hoyolabConfig.isLinked {
                    // 아래 4 — 게임 블록이 스스로 위아래 16 을 가진다(10/1).
                    section(bottom: 4) {
                        EnkaCharSection(store: store,
                                        onOpen: { c, g in statChar = c; statGame = g; showStats = true },
                                        onOpenAll: { g in rosterGame = g; showRoster = true },
                                        onOpenHoyolab: { showHoyolab = true })
                    }
                }
                // 통합 게임 일정 — 패치·이벤트·정기 콘텐츠. 게임 구분 없이 전부 싣는다.
                // 집계는 원본 3종이 바뀔 때만(아래 .task) — 예전엔 여기서 body 평가마다 다시 만들었다.
                if !schedule.isEmpty {
                    // 아래 8 — 마지막 게임 줄이 위아래 12 를 가진다(10/1).
                    section(bottom: 8) { GameScheduleSection(entries: schedule, banners: store.activeBanners, onSeeAll: { showSchedule = true }) }.id("SCHEDULE")
                }
                // 공지·뉴스 — 게임별 최신 공지(탭하면 HoYoLab 열기). 더보기로 전체 페이지.
                // 아래 8 — 마지막 공지 줄이 위아래 12 를 가진다(10/1).
                section(bottom: 8) { NewsSection(store: store, onSeeAll: { showNews = true }, onOpenNews: { selectedNews = $0; showNewsDetail = true }) }.id("NEWS")
                // 진입 카드 — 가챠 도구.
                entryCards
            }
            // 좌우 여백은 **섹션마다** 준다(section 헬퍼). 통짜로 걸면 데일리 히어로가
            // 화면 끝까지 못 간다 — 히어로는 색이 가장자리에 닿아야 한다.
            // 넓은 화면(iPad)에서 섹션이 끝까지 늘어나지 않도록 최대폭 제한+중앙정렬(iPhone 영향 없음).
            .glgReadableWidth(640)
        }
        .scrollIndicators(.hidden)
        // 홈 카드 딥링크 — 진입 시점(onAppear)·이미 떠 있는 상태에서 재요청(onChange) 모두 처리.
        .onAppear { scrollToPendingAnchor(proxy) }
        .onChange(of: store.pendingGameInfoAnchor) { _, _ in scrollToPendingAnchor(proxy) }
        // 공지 알림 딥링크 — 알림에 실린 id 로 목록에서 글을 찾아 상세를 연다.
        // 콜드 스타트면 목록이 아직 비어 있어, 도착(gameNews 갱신)할 때까지 기다렸다 연다.
        .onAppear { openPendingNewsIfReady() }
        .onChange(of: store.pendingNewsId) { _, _ in openPendingNewsIfReady() }
        .onChange(of: store.gameNews) { _, _ in openPendingNewsIfReady() }
        // 카드를 걷었으니 바탕은 흰 면 — 띠(F2F4F6)와 헤어라인이 구분을 맡는다(Android 와 같다).
        .background(Color.white)
        .refreshable { await store.refreshGameInfoAndWait() }
        // 초기 진입 시 로드 + HoYoLAB 연동(config)이 늦게 링크되면 그 순간 강제 갱신(실시간 노트 표출)
        .task { store.refreshGameInfo() }
        // 내 캐릭터(Enka) — 탭에 들어오는 순간 시작한다. 섹션에 맡기면 스크롤로 그 항목이
        // 만들어질 때까지 조회가 시작되지 않는다(디스크 캐시 적중분은 즉시 표시).
        .task(id: store.hoyolabConfig.isLinked) {
            if store.hoyolabConfig.isLinked {
                store.autoLoadEnkaSection(games: ["genshin", "hsr", "zzz"], force: false)
            }
        }
        // 현재 게임 버전 — 데일리 타일 아래 한 줄(내부에서 1회만 실제로 돈다).
        .task { store.loadGameVersions() }
        .task(id: homeScheduleKey) {
            schedule = ScheduleLogic.shared.buildSchedule(
                banners: store.activeBanners, events: store.gameEvents, challenges: store.challenges)
        }
        .onChange(of: store.hoyolabConfig.isLinked) { _, linked in
            if linked { store.refreshGameInfo(force: true) }
        }
        // 화면에는 안 보이지만 제목은 채운다 — 비우면 뒤로가기 길게 누르기 메뉴가 공백 줄이 된다.
        .glgHiddenTitle("게임 정보")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { toolbarContent }
    }

    /// 하단 진입 카드(가챠 도구).
    ///
    /// ⚠️ 본문에 늘어놓지 않고 여기 모은다 — LazyVStack 자식이 늘수록 타입 추론 비용이 커져
    /// "unable to type-check" 가 나는데, 에러는 손대지도 않은 줄에 찍혀 원인을 가린다.
    @ViewBuilder private var entryCards: some View {
        section {
            navEntry(icon: "chart.bar.xaxis", title: "가챠 효율 리포트",
                     sub: "UIGF/SRGF 분석 · 단가 · 천장 분포") { showReport = true }
        }
    }

    /// 카드 없이 화면 폭 섹션 — 앞 섹션과 10 띠로 가르고 좌우 20 · 위 22 · 아래 20(Android GiSection · GiBand 와 같다).
    /// bottom — 마지막 줄이 스스로 아래 여백을 가지면 그만큼 덜어 띠까지 눈에 20(10/1). 맨 아래 섹션은 20.
    @ViewBuilder private func section<C: View>(bottom: CGFloat = 20, @ViewBuilder _ content: () -> C) -> some View {
        GiBand()
        content().padding(.horizontal, 20).padding(.top, 22).padding(.bottom, bottom)
    }

    // 페이지 진입 카드 — 아이콘 + 제목 + 설명 + 셰브론(글래스 카드).
    @ViewBuilder private func navEntry(icon: String, title: String, sub: String,
                                       action: @escaping () -> Void) -> some View {
        // 카드 없이 한 줄 — 줄 전체가 눌린다.
        Button(action: action) {
            VStack(spacing: 0) {
                HStack(spacing: 14) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 12, style: .continuous).fill(accent.primary.opacity(0.12)).frame(width: 44, height: 44)
                        Image(systemName: icon).font(.pretendard(size: 18, weight: .semibold)).foregroundStyle(accent.primary)
                    }
                    VStack(alignment: .leading, spacing: 3) {
                        Text(title).font(.pretendard(size: 16, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                        Text(sub).font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary).lineLimit(1).minimumScaleFactor(0.85)
                    }
                    Spacer(minLength: 8)
                    Image(systemName: "chevron.right").font(.pretendard(size: 14, weight: .semibold)).foregroundStyle(GLGColor.textSecondary)
                }
                .padding(.vertical, 4)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // 페이지로 분류된 섹션을 감싸는 페이지 래퍼 — 섹션 자체 헤더를 그대로 쓰고 시스템 뒤로가기 제공.
    /// flat=true — 카드 없는 페이지(10/1): 흰 바탕 · 좌우 여백 없음(섹션이 스스로 좌우 20). Android SectionPage(flat) 와 같다.
    @ViewBuilder private func sectionPage<C: View>(_ title: String, flat: Bool = false, @ViewBuilder _ content: () -> C) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) { content() }
                // flat 은 아래 여분 없음 — 마지막 섹션이 아래 20 을 두고, 홈 인디케이터는 ScrollView 가 비킨다(GLDS 2.0, 10/1).
                .padding(flat ? 0 : 16)
                .glgReadableWidth(640)
        }
        .scrollIndicators(.hidden)
        .background { if flat { Color.white } else { GLGBackground { Color.clear } } }
        .glgPageTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }

    /// 엔드콘텐츠(27.60.0 「클리어 편성」에서 이름을 바꿨다) — 기록이 있으면 히어로 화면, 없으면 상태 화면(예전 모양 그대로).
    /// 히어로 화면은 히어로가 헤더 뒤까지 올라가 [sectionPage] 를 쓰지 않는다(Android GiSub.CombatClear 와 같은 갈래).
    @ViewBuilder private var combatClearsPage: some View {
        // Group 이 아니라 ZStack — Group 에 단 수식어는 갈래마다 붙어, 갈래가 바뀔 때 .task 가 다시 돌았다.
        ZStack {
            if store.hoyolabConfig.isLinked && !CombatClearLogic.shared.byMode(clears: store.combatClears).isEmpty {
                CombatClearHeroPage(store: store)
            } else {
                sectionPage("엔드콘텐츠", flat: true) { CombatClearSection(store: store) }
                // 헤더 새로고침 — 진입할 때 한 번 받는 값이라(10분 안엔 캐시) 방금 깬 층을 보려면 직접 당겨야 한다.
                .toolbar {
                    ToolbarItem(placement: .topBarTrailing) {
                        // 아이콘과 스피너를 **겹쳐 두고 보이기만** 바꾼다(9/30) — 내용을 갈아 끼우면 헤더 글래스 버튼이
                        // 지웠다 다시 그려져 누를 때마다 사라졌다 나타났다.
                        Button { store.refreshCombatClears(force: true) } label: {
                            ZStack {
                                GLGLineIcon("IconRefresh", label: "새로고침").opacity(store.combatClearsLoading ? 0 : 1)
                                if store.combatClearsLoading { GldsSpinner(size: 17, lineWidth: 2) }
                            }
                        }
                        .disabled(store.combatClearsLoading || !store.hoyolabConfig.isLinked)
                        .accessibilityLabel("새로고침")
                    }
                }
            }
        }
        // 진입할 때 받는다 — 시즌 2개치라 무거워서 게임정보 새로고침에 얹지 않았다.
        // 상태 화면 ↔ 히어로 화면이 갈아 끼워져도 다시 받지 않게 두 갈래 바깥에 둔다.
        .task { store.refreshCombatClears() }
    }
}

// ── 통합 게임 일정 (패치·이벤트·정기 콘텐츠) ──
// 모델(ScheduleEntry·VersionGroup)과 산출 로직(buildSchedule·filteredPickups·buildVersionGroups)은
// GL_Shared ScheduleLogic 이 단일 소스 — 전반/후반 페이즈 판정이 Android 와 갈리지 않도록.
// 여기엔 SwiftUI 렌더링과 ARGB→Color 변환만 남는다.

/// ForEach 식별자 — (종류, 제목, 대상시각) 조합으로 일정 한 줄을 구분한다.
extension ScheduleEntry: @retroactive Identifiable {
    public var id: String { "\(kind)|\(title)|\(target)" }
}

private let glChar = Color(hex: 0xFF5B8DEF)
private let glWeap = Color(hex: 0xFFE0883B)

/// 현재 시각(ms) — 공유 로직(`isImminent`·`hmsLabel`)과 같은 단위로 맞춘다.
private func nowMS() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

private extension View {
    /**
     마감 임박 표시의 '사이렌' — 투명도를 천천히 오가게 해 시선을 끈다.

     색을 번갈아 칠하거나 크기를 키우는 방법도 있지만, 매초 숫자가 바뀌는 글자에 그걸 얹으면
     흔들려 읽기 어렵다. 투명도만 움직이면 글자 위치·폭이 그대로라 카운트다운을 읽는 데 방해가 없다.
     0.45 아래로는 내리지 않는다 — 사라졌다 나타나는 것처럼 보이면 경고가 아니라 결함처럼 읽힌다.

     ⚠️ `active` 가 false 면 애니메이션을 아예 걸지 않는다. `repeatForever` 는 값이 안 바뀌어도
     계속 돌기 때문에, 임박하지 않은 카드까지 붙이면 화면 전체가 쉬지 않고 다시 그려진다.
     */
    @ViewBuilder
    func sirenPulse(active: Bool) -> some View {
        if active {
            self.modifier(GLGSirenPulse())
        } else {
            self
        }
    }
}

private struct GLGSirenPulse: ViewModifier {
    @State private var dim = false
    func body(content: Content) -> some View {
        content
            .opacity(dim ? 0.45 : 1)
            .animation(.easeInOut(duration: 0.65).repeatForever(autoreverses: true), value: dim)
            .onAppear { dim = true }
    }
}
private let glTrack = Color(hex: 0xFFEDEFF3)
/// 카드 없는 일정 페이지의 줄 구분 헤어라인(10/1) — 마이페이지 · 지출과 같은 #EEF0F2. Android `ScheduleHair`.
private let glHair = Color(hex: 0xFFEEF0F2)
private let glCollab = Color(hex: 0xFF6D5AE6)

// 콜라보 배너 표식 — 이름 옆 작은 알약. (스타레일 × Fate 등)
private struct CollabChip: View {
    var body: some View {
        Text("콜라보").font(.pretendard(size: 9, weight: .bold)).foregroundStyle(.white)
            .padding(.horizontal, 6).padding(.vertical, 1).background(glCollab, in: Capsule())
    }
}
// ── 섹션 진입 카드 ──────────────────────────────────────────────────────────

/// 게임 정보 탭의 '게임 일정' 섹션 — 호요랜드 카드와 같은 규격의 진입 카드 한 장.
/// 게임당 한 줄만 남기고(색 바 + 게임명 + 요약 + 잔여), 자세한 목록은 탭해서 상세로 간다.
struct GameScheduleSection: View {
    let entries: [ScheduleEntry]
    let banners: [GachaBanner]
    let onSeeAll: () -> Void
    @Environment(\.glgAccent) private var accent

    var body: some View {
        let lines = ScheduleLogic.shared.gameLines(banners: banners, entries: entries, nowMillis: nowMs())
        let summary = ScheduleLogic.shared.summarize(banners: banners, entries: entries, nowMillis: nowMs())
        VStack(alignment: .leading, spacing: 0) {
            Text("게임 일정").font(.pretendard(size: 17, weight: .bold)).padding(.bottom, 4)
            Text("픽업 배너와 이벤트 마감을 한곳에서.")
                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary).padding(.bottom, 14)
            Button(action: onSeeAll) {
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 12) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 13, style: .continuous).fill(accent.primary.opacity(0.12))
                            Image(systemName: "calendar").font(.pretendard(size: 20, weight: .semibold))
                                .foregroundStyle(accent.primary)
                        }
                        .frame(width: 44, height: 44)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("픽업 · 이벤트 · 정기 콘텐츠")
                                .font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                            Text(summaryLabel(summary))
                                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary).lineLimit(1)
                        }
                        Spacer(minLength: 8)
                        Image(systemName: "chevron.right").font(.pretendard(size: 13, weight: .semibold))
                            .foregroundStyle(GLGColor.textSecondary)
                    }
                    .padding(.top, 2)

                    if lines.isEmpty {
                        Text("진행 중인 픽업이 없어요.")
                            .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                            .padding(.top, 12)
                    } else {
                        Spacer().frame(height: 13)
                        ForEach(Array(lines.enumerated()), id: \.offset) { i, line in
                            Divider().opacity(i > 0 ? 0.6 : 1)
                            GameLineRow(line: line)
                        }
                    }
                }
                // 카드는 걷었다(10/1) — 덩어리 전체가 눌려 일정 페이지로 간다(기능 그대로).
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }
}

/// 진입 카드 부제 — "이번 주 마감 2건 · 진행 중 픽업 6".
private func summaryLabel(_ s: ScheduleSummary) -> String {
    "이번 주 마감 \(s.weekDeadlines)건 · 진행 중 픽업 \(s.activePickups)"
}

/// 진입 카드 한 줄에 세울 얼굴 수 — Android `LINE_FACE_MAX` 와 같이 고쳐야 한다.
private let lineFaceMax = 3

// 게임 한 줄 — 색 바 + 게임명(+콜라보) + 픽업 얼굴·이름 + 잔여.
private struct GameLineRow: View {
    let line: GameScheduleLine
    var body: some View {
        let c = Color(argb64: line.colorArgb)
        HStack(spacing: 9) {
            RoundedRectangle(cornerRadius: 2).fill(c).frame(width: 3, height: 26)
            Text(line.shortName).font(.pretendard(size: 13.5, weight: .bold)).foregroundStyle(c).lineLimit(1)
            if line.hasCollab { CollabChip() }
            if line.faces.isEmpty {
                // 픽업이 없는 게임(젠존제)은 얼굴이 없다 — 일정 건수 요약("이벤트 5")이 그 자리를 지킨다.
                Text(line.summary).font(.pretendard(size: 11.5)).foregroundStyle(GLGColor.textSecondary)
                    .lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            } else {
                HStack(spacing: 6) {
                    // 얼굴끼리는 겹쳐 세운다 — 석 장을 따로 놓으면 이름 자리가 남지 않는다.
                    HStack(spacing: -7) {
                        ForEach(Array(line.faces.prefix(lineFaceMax).enumerated()), id: \.offset) { _, b in
                            LineFace(banner: b)
                        }
                    }
                    Text(line.pickupNames).font(.pretendard(size: 11.5))
                        .foregroundStyle(GLGColor.textSecondary).lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            Text(line.remainLabel).font(.pretendard(size: 12.5, weight: .bold))
                .foregroundStyle(line.urgent ? GLGColor.urgent : GLGColor.textPrimary).lineLimit(1)
        }
        .padding(.vertical, 12)
    }
}

/// 진입 카드 줄의 얼굴 한 장.
///
/// 겹쳐 세우므로 **흰 테두리**로 뒤 장과 경계를 만든다(테두리가 없으면 어두운 초상끼리
/// 한 덩어리로 뭉쳐 보인다). 지름은 상세의 `PickupSlot`(38)보다 작다 —
/// 여기서는 한 줄에 딸린 부가 정보다. Android `LineFace`(22dp)와 같이 고쳐야 한다.
private struct LineFace: View {
    let banner: GachaBanner
    private let side: CGFloat = 22

    var body: some View {
        let isWeapon = banner.type == "weapon"
        ZStack {
            Circle().fill(glPickupGold.opacity(0.14))
            if banner.iconUrl.isEmpty {
                fallback(isWeapon)
            } else {
                AsyncImage(url: URL(string: banner.iconUrl)) { phase in
                    switch phase {
                    case .success(let img): img.resizable().aspectRatio(contentMode: .fill)
                    case .failure: fallback(isWeapon)
                    default: Color.clear
                    }
                }
                .frame(width: side, height: side)
                .clipShape(Circle())
            }
        }
        .frame(width: side, height: side)
        .overlay(Circle().stroke(Color.white, lineWidth: 1.5))
    }

    /// 초상을 못 받았을 때 세우는 실루엣 — 무기 픽업이면 사람 대신 별.
    @ViewBuilder
    private func fallback(_ isWeapon: Bool) -> some View {
        Image(systemName: isWeapon ? "star.fill" : "person.fill")
            .font(.system(size: 10, weight: .semibold))
            .foregroundStyle(glPickupGold)
    }
}

// ── 상세 페이지: 마감 날짜 타임라인 ─────────────────────────────────────────

/// 전체 게임 일정 페이지 — [일정 | 주년] 세그먼트 탭.
/// 일정=요약 3칸 + 종료 미정 카드 + 마감일 타임라인, 주년=다가오는 게임 주년.
///
/// 주년은 원래 게임 정보 탭 본문의 독립 섹션이었다. 1년에 몇 번 볼 정보가 상시 자리를 차지하고 있었고,
/// 성격도 '언제 뭐가 있나'라 일정과 같아서 여기 탭으로 합쳤다.
struct GameSchedulePage: View {
    var store: SpendingStore
    @State private var tab = 0
    @State private var sched = SchedulePageData()
    @State private var showHoyoland = false
    /// 게임 드롭다운 — 화면 안에서만 기억한다(탭 전환 · 새로고침엔 유지, 페이지를 나가면 「전체」). Android `rememberSaveable game`.
    @State private var game = "all"
    /// 보상 목록을 펼쳐 둔 일정들(열쇠는 게임 · 제목 · 시각 — Android `rememberSaveable(e.gameKey, e.title, e.target)` 과 같다).
    ///
    /// **줄이 아니라 페이지가 든다**(10/13). 줄은 `LazyVStack` 안에 있어 화면 밖으로 나가거나 목록이 다시 짜이면 새로 만들어지는데,
    /// 펼침을 줄의 `@State` 로 두면 그때 접힌 값으로 되돌아간다 — iOS 18 에서 「N개 더 보기」를 눌러도 펼쳐지지 않는다는 지적이 있었다.
    @State private var openRewards: Set<String> = []
    /// 열려 있는 상세 시트(12/01) — 연 때의 일정 값을 그대로 든다.
    @State private var sheetItem: ScheduleSheetItem? = nil

    private var scheduleTitle: some View {
        Text("시작 · 종료")
            .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary).padding(.bottom, 14)
    }

    var body: some View {
        ScrollView {
            // `pinnedViews` 를 쓰려면 Lazy 컨테이너여야 한다 — 주차 헤더(라벨 + 일~토 그리드)를
            // 상단에 붙여 두려는 것. 그 주 항목을 훑는 동안 **지금 몇 주차의 무엇을 보고 있는지**가
            // 화면에서 사라지지 않는다(주가 넘어가면 다음 헤더가 밀어 올린다).
            LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                // 페이지 타이틀은 네비게이션 바(뒤로가기 + 타이틀)로 — Android 상세 헤더와 동일 형식.
                GldsTabs(labels: ["일정", "주년"], selection: $tab)
                // 카드 없는 페이지(10/1) — 좌우 20 은 섹션마다 스스로 둔다. 탭 아래 22 가 첫 섹션의 위 여백.
                .padding(.horizontal, 20).padding(.top, 8).padding(.bottom, 22)

                if tab == 1 {
                    AnniversaryContent()
                } else {
                // 첫 섹션(배너 · 요약)은 헤더 바로 아래라 위에 띠를 두지 않는다(10/1).
                // 호요랜드 배너는 D-60 밖이면 스스로 사라져서 따로 섹션을 세우면 빈 섹션이 남는다 — 요약과 한 덩어리로 둔다.
                VStack(alignment: .leading, spacing: 0) {
                // 오프라인 행사는 **콜라보보다도 위**다. 주간 표는 게임 안에서 벌어지는 일만
                // 다루는데, 이건 날짜를 비워 두고 움직여야 하는 유일한 일정이다(게다가 나흘 하고
                // 끝난다). 개막 D-60 안쪽에만 끼어들고 그 밖엔 뷰가 스스로 사라진다.
                // 호요랜드는 특정 게임 일정이 아니라 「전체」에서만.
                if game == "all" { HoyolandScheduleBanner(onOpen: { showHoyoland = true }) }
                // 콜라보는 **맨 위**. 종료 시각이 미공지라 시간 축에 못 올리는데, 맨 아래에 두면
                // 진행 중인 한정 콜라보를 스크롤 끝까지 내려야 본다 — 놓치면 되돌릴 수 없는
                // 일정이 가장 늦게 읽혔다.
                if !sched.undated.isEmpty {
                    CollabPromoBanner(pickups: sched.undated, expanded: store.collabBannerExpanded) {
                        withAnimation(.easeInOut(duration: 0.22)) {
                            store.setCollabBannerExpanded(!store.collabBannerExpanded)
                        }
                    }
                    Spacer().frame(height: 16)
                }
                scheduleTitle
                if let summary = sched.summary { SummaryStrip(s: summary) }
                }
                .padding(.horizontal, 20).padding(.bottom, 20)
                if !sched.weeks.isEmpty { GiBand() }
                // 고른 게임 일정이 새로고침 뒤 0건 — 빈 주 넷을 늘어놓지 않고 한 줄로 알린다. 선택은 그대로 둔다.
                if sched.selectedEmpty {
                    gameEmpty
                } else {
                    weekSections
                }
                }
            }
            // 아래 여분 없음 — 마지막 주(섹션)가 아래 20 을 둔다(GLDS 2.0, 10/1).
            .glgReadableWidth(640)
            // 이벤트 · 콘텐츠 상세 시트(12/01) — 연 때의 값을 들고 있는다(새로고침돼도 유지). Android `ScheduleDetailSheet`.
            .sheet(item: $sheetItem) { ScheduleDetailSheet(entry: $0.entry) }
        }
        .scrollIndicators(.hidden)
        .background(Color.white)
        // 상세로 들어온 뒤에도 여기서 바로 당겨 받는다 — 게임 정보 탭까지 되돌아가지 않아도 되게.
        // (Android GameScheduleFullPage 의 GlgPullToRefreshBox 와 파리티)
        .refreshable { await store.refreshGameInfoAndWait() }
        .glgPageTitle("게임 일정")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { gameMenu }
        .navigationDestination(isPresented: $showHoyoland) { HoyolandDetailView(store: store) }
        // 일정 집계는 필터/원본이 바뀔 때만. 예전엔 body 첫 줄에서 5종을 조건 없이 계산해,
        // '주년' 탭을 보고 있어도(그때는 하나도 안 쓰는데) 세그먼트를 누를 때마다 전부 다시 돌았다.
        .task(id: scheduleKey) { sched = Self.buildSchedule(store: store, game: game) }
    }

    /// 일정 탭의 **게임 드롭다운** — 툴바 우측 메뉴. 공지 `filterMenu` 와 같은 모양(Android `ScheduleGameAction`).
    /// `sched.games` 가 비면(일정 있는 게임이 둘 미만) 세우지 않는다. 주년 탭에선 숨기되 값은 기억한다.
    @ToolbarContentBuilder
    private var gameMenu: some ToolbarContent {
        if tab == 0 && !sched.games.isEmpty {
            ToolbarItem(placement: .topBarTrailing) {
                let selected = sched.games.first { $0.key == game }
                Menu {
                    Picker("게임 선택", selection: $game.animation(.easeInOut(duration: 0.2))) {
                        Text("전체").tag("all")
                        ForEach(sched.games, id: \.key) { g in
                            Text(g.shortName).tag(g.key)
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        if let selected {
                            Circle().fill(Color(argb64: selected.color)).frame(width: 8, height: 8)
                        }
                        Text(selected?.shortName ?? "전체")
                            .font(.pretendard(size: 13, weight: .semibold))
                        Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold))
                    }
                    .foregroundStyle(selected != nil ? GLGColor.textPrimary : GLGColor.textSecondary)
                }
                .accessibilityLabel("게임 선택 · \(selected?.shortName ?? "전체")")
            }
        }
    }

    /// 주간 보드 + 「기간 미정」 섹션 — body 의 타입 검사를 가볍게 하려고 뺐다(12/01).
    @ViewBuilder
    private var weekSections: some View {
        ForEach(Array(sched.weeks.enumerated()), id: \.offset) { i, w in
            Section {
                WeekEntries(entries: w.entries, openRewards: $openRewards, onOpen: openEntry)
                // 주 사이 띠는 **앞 주의 몸 끝**에 둔다(10/1) — 헤더 앞에 두면 고정 헤더와 같이 붙어 버린다.
                // 마지막 주도 「기간 미정」 섹션이 이어지면 띠를 둔다 — 띠와 섹션은 한 조건(12/01).
                if i < sched.weeks.count - 1 || !sched.undatedEntries.isEmpty { GiBand() }
            } header: {
                WeekHeader(week: w)
            }
        }
        // 「기간 미정」 — 머리도 Section 헤더(붙박이)다. 안 그러면 마지막 주 머리가 미정 줄 위에 계속 붙어 있다.
        if !sched.undatedEntries.isEmpty {
            Section {
                WeekEntries(entries: sched.undatedEntries, openRewards: $openRewards, onOpen: openEntry)
            } header: {
                WeekHeader(title: "기간 미정", sub: "\(sched.undatedEntries.count)건")
            }
        }
    }

    /// 상세 시트 열기 — 이미 열려 있으면 다시 열지 않는다(빠른 중복 탭에도 시트 하나).
    private func openEntry(_ e: ScheduleEntry) {
        if sheetItem == nil { sheetItem = ScheduleSheetItem(entry: e) }
    }

    /// 고른 게임 일정이 0건일 때 목록 자리 — 안내 한 줄 + 「전체 보기」. Android `ScheduleGameEmpty`.
    private var gameEmpty: some View {
        let name = GLGGames.all.first { $0.key == game }?.shortName ?? game
        return VStack(spacing: 12) {
            Text("진행 중인 \(name) 일정이 없어요")
                .font(.pretendard(size: 14)).foregroundStyle(GLGColor.textSecondary)
                .multilineTextAlignment(.center)
            GldsButton(title: "전체 보기", variant: .secondary, size: .s, fullWidth: false) { game = "all" }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 20).padding(.top, 22).padding(.bottom, 20)
    }

    /// 일정 탭이 쓰는 집계 묶음.
    struct SchedulePageData {
        var weeks: [ScheduleWeek] = []
        var undated: [GachaBanner] = []
        /// 종료 미정 이벤트 · 콘텐츠 — 「기간 미정」 섹션(12/01).
        var undatedEntries: [ScheduleEntry] = []
        var summary: ScheduleSummary? = nil
        /// 드롭다운 게임(「전체」 제외). 비면 알약을 숨긴다.
        var games: [Game] = []
        /// 고른 게임의 일정이 0건 — 주 넷 대신 안내 한 줄.
        var selectedEmpty = false
    }

    /// 재계산 트리거 — 원본 3종이 바뀔 때만 다시 만든다.
    ///
    /// ⚠️ 개수가 아니라 **목록 자체**를 키로 쓴다. 개수로 잡으면 새로고침이 같은 **개수의 새 배너**를
    /// 내려줬을 때(종료 시각만 바뀐 경우 등) 일정 탭이 옛 값을 그대로 유지한다.
    /// Swift `Array.==` 는 버퍼가 같으면 O(1)이라 변화 없는 평가에서는 비용이 없다.
    private struct ScheduleKey: Equatable {
        let banners: [GachaBanner]
        let events: [GameEvent]
        let challenges: [GameChallenge]
        let game: String
    }

    private var scheduleKey: ScheduleKey {
        ScheduleKey(banners: store.activeBanners,
                    events: store.gameEvents, challenges: store.challenges, game: game)
    }

    private static func buildSchedule(store: SpendingStore, game: String) -> SchedulePageData {
        let now = nowMs()
        // 요약 · 주간 보드 · 콜라보가 같은 거른 원천을 쓴다(Android 와 같다).
        let src = ScheduleLogic.shared.sourcesFor(
            banners: store.activeBanners, events: store.gameEvents, challenges: store.challenges, gameKey: game)
        // 마감 + **시작**을 한 축에. 예전엔 종료만 모아서 다음 픽업이 언제 시작하는지 알 수 없었다.
        let entries = (
            ScheduleLogic.shared.buildSchedule(
                banners: src.banners, events: src.events, challenges: src.challenges)
            + ScheduleLogicKt.buildStartEntries(banners: src.banners, nowMillis: now)
        ).sorted { $0.target < $1.target }
        // 주 수 — 앞 4주(빈 주 포함) + 그 뒤 일정이 있는 주만(12/01). Android 와 같은 함수.
        let weeks = ScheduleLogicKt.buildWeeks(
            entries: entries, nowMillis: now,
            weeks: ScheduleLogicKt.scheduleWeekCount(entries: entries, nowMillis: now))
        let undated = ScheduleLogic.shared.undatedPickups(banners: src.banners)
        // 종료 미정 이벤트 · 콘텐츠 — 마지막 주 아래 「기간 미정」 섹션(12/01). 요약 · 주 건수에는 넣지 않는다.
        let undatedEntries = ScheduleLogic.shared.undatedEntries(events: src.events, challenges: src.challenges)
        return SchedulePageData(
            weeks: weeks,
            undated: undated,
            undatedEntries: undatedEntries,
            summary: ScheduleLogic.shared.summarize(banners: src.banners, entries: entries, nowMillis: now),
            games: ScheduleLogic.shared.scheduleGames(
                banners: store.activeBanners, events: store.gameEvents, challenges: store.challenges,
                selected: game, nowMillis: now),
            selectedEmpty: ScheduleLogic.shared.isSelectedEmpty(
                gameKey: game, weeks: weeks, undated: undated, undatedEntries: undatedEntries)
        )
    }
}

/// 한 주의 **머리** — 라벨·기간·건수 + 일~토 7칸 그리드. 스크롤 중 상단에 고정된다.
///
/// 칸이 좁아 제목은 못 담는다. 그리드는 **어느 날이 바쁜지**만 점으로 알리고,
/// 무엇인지는 아래 목록([WeekEntries])이 말한다. 목록이 길어도 이 표가 붙어 있어야
/// "지금 보는 줄이 몇 일자인지"를 되짚으러 위로 올라가지 않는다.
private struct WeekHeader: View {
    let title: String
    let sub: String
    /// 일~토 7칸 — nil 이면 그리드 없이 머리만(「기간 미정」 섹션, 12/01 — 주 머리에서 7칸 그리드만 뺀 모양). Android `ScheduleSectionHeader`.
    let days: [WeekDay]?
    @Environment(\.glgAccent) private var accent

    /// 지금 **고정돼 있는가.** 붙어 있는 동안만 아래 헤어라인에 강조색을 준다 —
    /// 흐르는 헤더와 붙어 있는 헤더를 색 하나로 구분한다.
    @State private var pinned = false

    init(week: ScheduleWeek) {
        title = week.label
        sub = "\(week.rangeLabel) · \(week.entries.isEmpty ? "일정 없음" : "\(week.entries.count)건")"
        days = week.days
    }

    init(title: String, sub: String) {
        self.title = title
        self.sub = sub
        days = nil
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 0) {
                // 주 라벨이 이 섹션의 제목이다 — 섹션 제목 규격 17 굵게, 보조 글자 13(10/1).
                HStack(alignment: .bottom, spacing: 8) {
                    Text(title).font(.pretendard(size: 17, weight: .bold))
                        .foregroundStyle(GLGColor.textPrimary)
                    Text(sub)
                        .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                }
                .padding(.bottom, days == nil ? 0 : 10)

                if let days {
                    HStack(spacing: 4) {
                        ForEach(Array(days.enumerated()), id: \.offset) { _, d in
                            WeekCell(day: d)
                        }
                    }
                }
            }
            .padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 12)
            // 카드 대신 흰 바탕 + 아래 헤어라인(10/1). 흰 바탕이라 아래 목록이 비치지 않고,
            // 줄 하나로 고정 헤더와 흐르는 목록의 경계가 선다. Android `WeekHeaderCard` 와 같다.
            Rectangle().fill(pinned ? accent.primary : glHair).frame(height: 1)
        }
        .background(Color.white)
        .background { pinDetector }
    }

    /// 고정 여부 감지 — 스크롤뷰 좌표계에서 이 헤더의 윗변이 0 까지 올라왔으면 붙은 것이다.
    ///
    /// SwiftUI 는 "이 Section 헤더가 지금 pin 됐는가"를 알려주지 않는다. 스크롤 오프셋 하나로
    /// 재려 해도 주마다 위치가 달라 못 쓴다 — **헤더 자신의 위치**를 봐야 한다.
    /// 주는 넷뿐이라 헤더마다 하나씩 둬도 부담이 없다.
    private var pinDetector: some View {
        GeometryReader { geo in
            Color.clear.onChange(of: geo.frame(in: .scrollView(axis: .vertical)).minY, initial: true) { _, y in
                let now = y <= 0.5
                if now != pinned { withAnimation(.easeInOut(duration: 0.18)) { pinned = now } }
            }
        }
    }
}

/// 한 주의 **몸** — 그 주 항목 목록. 헤더가 고정된 채 이쪽만 흐른다.
private struct WeekEntries: View {
    /// 그 주 항목 — 「기간 미정」 섹션도 같은 몸을 쓴다(12/01).
    let entries: [ScheduleEntry]
    /// 보상 목록을 펼쳐 둔 일정들 — 페이지가 들고 있다(`GameSchedulePage.openRewards`).
    @Binding var openRewards: Set<String>
    /// 이벤트 · 콘텐츠 줄을 눌렀을 때 — 상세 시트(12/01).
    let onOpen: (ScheduleEntry) -> Void

    /// 한 일정의 펼침 — 페이지의 묶음에서 그 열쇠만 읽고 쓴다.
    private func rewardsOpen(_ e: ScheduleEntry) -> Binding<Bool> {
        let key = "\(e.gameKey)|\(e.title)|\(e.target)"
        return Binding(
            get: { openRewards.contains(key) },
            set: { open in if open { openRewards.insert(key) } else { openRewards.remove(key) } }
        )
    }

    var body: some View {
        // 빈 주도 **말을 해야 한다.** buildWeeks 는 일부러 빈 주를 남기는데(언제 한가한지도 정보다)
        // 본문이 그냥 비어 있으면 헤더 카드 사이 여백처럼 읽힌다.
        // (Android `WeekEntries` 와 같이 고쳐야 한다)
        if entries.isEmpty {
            Text("예정된 일정이 없어요")
                .font(.pretendard(size: 13))
                .foregroundStyle(GLGColor.textSecondary)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 20).padding(.top, 18).padding(.bottom, 20)
        } else {
            // 카드 나열 대신 헤어라인 목록(10/1) — 줄 위아래 12 + 끝 8 = 섹션 아래 20.
            // 일정과 일정 사이는 **한 단 진한 선**(`glEntryHair`)으로 가른다(10/13) — 일정 안쪽의 옅은 선과 급을 나눈다.
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(entries.enumerated()), id: \.offset) { i, e in
                    if i > 0 { Rectangle().fill(glEntryHair).frame(height: 1) }
                    ScheduleRow(entry: e, rewardsOpen: rewardsOpen(e), onOpen: onOpen)
                }
            }
            .padding(.horizontal, 20).padding(.bottom, 8)
        }
    }
}

private struct WeekCell: View {
    let day: WeekDay
    @Environment(\.glgAccent) private var accent

    var body: some View {
        let dim = day.isPast && !day.isToday
        VStack(spacing: 0) {
            // 날짜 11 → 12 · 요일 8.5 → 10(10/1 가독성). 칸 높이 46 은 그대로 — 안에 여유가 있다.
            Text("\(day.day)").font(.pretendard(size: 12, weight: .bold))
                .foregroundStyle(dim ? GLGColor.textSecondary.opacity(0.45) : GLGColor.textPrimary)
            Text(day.weekdayKo).font(.pretendard(size: 10))
                .foregroundStyle(GLGColor.textSecondary.opacity(dim ? 0.35 : 1))
            Spacer().frame(height: 3)
            HStack(spacing: 2) {
                ForEach(Array(day.dotColors.enumerated()), id: \.offset) { _, c in
                    Circle().fill(Color(argb64: c.int64Value)).frame(width: 5, height: 5)
                }
            }
            .frame(height: 5)
        }
        .frame(maxWidth: .infinity)
        // 높이는 **못 박는다.** 내용에 맡기면 글꼴 줄 상자 높이가 Android 와 달라 칸 크기가
        // 어긋난다(2026-08-18 지적). Android `WeekCellHeight` 와 **같이 고쳐야 한다.**
        .frame(height: 46)
        .background(day.isToday ? accent.primary.opacity(0.08) : Color(hex: 0xFFF6F7F9),
                    in: RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10)
            .stroke(day.isToday ? accent.primary.opacity(0.45) : Color(hex: 0xFFE0E0E0), lineWidth: 1))
    }
}

/// 5성 픽업 바탕색 — '내 캐릭터' 로스터와 같은 값.
private let glPickupGold = Color(hex: 0xFFD8A12E)

/// 픽업 한 칸 — 원형 초상 + 이름 한 줄. '내 캐릭터' `RosterSlot` 과 같은 형식이되,
/// 일정 줄 안에 들어가야 하므로 초상만 44 → 32 로 줄인다.
///
/// 이름은 **좌측 정렬**이다. 로스터는 칸 폭이 고정이라 가운데 정렬이 맞지만, 여기서는
/// 칸이 글자 길이만큼만 커져서 가운데로 두면 초상과 이름의 축이 이름마다 어긋난다.
/// 젠존제 픽업 줄 우상단의 안내 — **W-엔진이 왜 안 보이는지**.
///
/// 카드 안에 글로 적지 않고 **툴팁(팝오버)** 으로 두는 이유: 이 설명은 한 번 읽으면 그만인데
/// 픽업 줄마다 두 줄씩 붙으면 정작 얼굴과 마감을 밀어낸다.
///
/// iPhone 에서 `.popover` 는 기본이 시트로 바뀐다 — `presentationCompactAdaptation(.popover)`
/// 로 말풍선을 유지해야 Android 툴팁과 같은 모양이 된다.
private struct WEngineInfoTip: View {
    @State private var open = false

    var body: some View {
        Button { open = true } label: {
            Image(systemName: "info.circle")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(GLGColor.textSecondary.opacity(0.7))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("W-엔진이 안 보이는 이유")
        .popover(isPresented: $open) {
            VStack(alignment: .leading, spacing: 6) {
                Text("W-엔진 픽업 미표시").font(.pretendard(size: 12.5, weight: .bold))
                Text("제공처가 신규 W-엔진의 이름을 비워서 보내거나 원문 그대로 보내옵니다. "
                     + "실제와 다른 이름이 뜨는 것을 막기 위해 캐릭터 픽업만 싣습니다.")
                    .font(.pretendard(size: 11.5))
                    .foregroundStyle(GLGColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(14)
            .frame(width: 260)
            .presentationCompactAdaptation(.popover)
        }
    }
}

/// 표시할 수 있는 최대 픽업 수 — 이보다 많으면 뒤는 자른다.
private let pickupSlots = 5

/// **한 줄**에 세우는 칸 수. 이보다 많으면 줄을 나눈다.
///
/// 5 였다가 3 으로 줄였다 — 다섯 칸이면 칸 폭이 51pt 라, 캐릭터(3~4자)는 몰라도
/// 광추·W-엔진 이름(7~16자)이 3~4줄로 깨져 줄 높이가 들쭉날쭉했다.
/// Android `PICKUP_LINE_SLOTS` 와 같이 고쳐야 한다.
private let pickupLineSlots = 3

/// 픽업 한 줄 — 남은 폭을 **인원수만큼 균등하게** 나눈다(최대 `pickupSlots` 칸).
///
/// 칸마다 폭이 같으므로 픽업이 하나든 넷이든 칸 사이 간격이 일정하고, 초상·이름은 각 칸의
/// 가운데에 선다. 인원이 적으면 칸이 그만큼 넓어져 이름도 덜 접힌다.
private struct PickupRow: View {
    let label: String
    let list: [GachaBanner]
    /// 왼쪽 뱃지 칸의 폭(`pickupLabelWidth`) — 5성 줄과 4성 줄, 캐릭터 줄과 무기 줄이 같은 값을 써야 초상이 세로로 맞는다.
    let labelWidth: CGFloat
    /// 이 종류의 4성 박스 묶음 — 5성 초상 아래에 잇는다(10/13). 없으면 줄을 만들지 않는다.
    var lineup: LineupGroup? = nil
    /// 우측 안내 버튼을 세울지(젠존제 W-엔진 미표시 안내).
    var showInfo: Bool = false

    var body: some View {
        let shown = Array(list.prefix(pickupSlots))
        VStack(alignment: .leading, spacing: 0) {
        HStack(alignment: .top, spacing: 6) {
            // 뱃지 칸의 폭은 **고정**이다("5성 캐릭터"·"5성 광추"·"S급 에이전트" 길이가 제각각) — 안 그러면
            // 캐릭터 줄과 무기 줄, 5성 줄과 4성 줄의 초상이 세로로 어긋난다(`pickupLabelWidth`).
            // 뱃지를 초상(38)의 세로 가운데에 — (38 − 20) / 2.
            GradeBadge(label: label, topGrade: true)
                .frame(width: labelWidth, alignment: .leading)
                .padding(.top, 9)
            // 칸 수에 따라 짜임을 바꾼다 — 균등 분할 하나로 1~5 를 다 감당하면 양끝이 다 무너진다.
            //
            //  1개  : 초상 **옆에** 이름(가로). 폭이 통째로 남는데 38pt 상자에 이름을 접을 이유가 없다.
            //  2~4개: 한 줄 균등 분할. 칸이 66pt 이상이라 이름이 1~2줄에 들어온다.
            //  5개  : **3+2 두 줄.** 한 줄에 다섯이면 칸이 51pt 로 좁아, 광추·W-엔진 이름
            //         (실측 7~16자 — "무지개가 영원히 하늘에 머물길")이 3~4줄로 깨졌다.
            //         두 줄 다 **3칸 기준**으로 놓는다(뒷줄은 빈 칸을 채워 둔다) — 칸 폭을 맞춰야
            //         위아래 얼굴이 같은 세로선에 선다. 뒷줄만 2등분하면 축이 어긋난다.
            if shown.count == 1 {
                PickupSlot(banner: shown[0], style: .wide)
            } else if shown.count > pickupLineSlots {
                VStack(alignment: .leading, spacing: 10) {
                    pickupLine(Array(shown.prefix(pickupLineSlots)))
                    pickupLine(Array(shown.dropFirst(pickupLineSlots)))
                }
            } else {
                pickupLine(shown)
            }
            // 안내 버튼은 **자리를 차지한다**(겹쳐 얹지 않는다). 예전엔 줄 위에 오버레이로
            // 올려서 맨 오른쪽 초상과 겹쳤다 — 칸이 넓어질수록 더 파고들었다.
            if showInfo {
                WEngineInfoTip().padding(.top, 10)
            }
        }
        // 5성 초상 아래에 그 종류의 4성을 잇는다(10/13). 사이는 캐릭터 · 무기 사이와 같은 안쪽 구분선(위아래 9) —
        // 뱃지가 줄마다 「등급 + 종류」를 말하므로 네 줄이 같은 급의 표 줄로 읽힌다.
        if let lineup {
            pickupInnerHair(labelWidth: labelWidth)
            LineupBoxes(group: lineup, labelWidth: labelWidth, reserveInfo: showInfo)
        }
        }
    }

    /// 한 줄 — 언제나 `pickupLineSlots` 칸으로 나눈다.
    ///
    /// 모자란 칸은 **빈 자리로 남긴다**(칸을 넓히지 않는다). 두 줄로 나뉜 뒷줄이 제 수만큼만
    /// 등분하면 앞줄과 칸 폭이 달라져 위아래 얼굴이 어긋난다.
    @ViewBuilder
    private func pickupLine(_ items: [GachaBanner]) -> some View {
        HStack(alignment: .top, spacing: 8) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, b in
                PickupSlot(banner: b).frame(maxWidth: .infinity)
            }
            if items.count < pickupLineSlots {
                ForEach(items.count..<pickupLineSlots, id: \.self) { _ in
                    Color.clear.frame(maxWidth: .infinity, maxHeight: 0)
                }
            }
        }
    }
}

private struct PickupSlot: View {
    let banner: GachaBanner

    /// 칸의 짜임.
    enum Style {
        /// 격자 한 칸 — 초상 위, 이름 아래. 칸 폭이 균등하므로 중심축이 저절로 맞는다.
        case grid
        /// 픽업이 **하나뿐일 때** — 초상 오른쪽에 이름을 둔다. 줄 전체가 제 칸이라
        /// 세로로 쌓으면 38pt 상자에 긴 이름이 접히면서 폭은 폭대로 남는다.
        case wide
    }
    var style: Style = .grid

    /// 초상 지름 — '내 캐릭터' 로스터(44)보다 한 단계 작다.
    ///
    /// 로스터는 캐릭터를 **고르는** 화면이라 얼굴이 주인공이지만, 여기서는 일정 한 줄에 딸린
    /// 부가 정보다. 같은 크기로 두니 얼굴이 카드의 주인공이 돼 제목·마감이 뒤로 밀렸다.
    /// Android `PickupAvatarSize` 와 같이 고쳐야 한다.
    private let avatar: CGFloat = 38

    var body: some View {
        switch style {
        case .grid: gridBody
        case .wide: wideBody
        }
    }

    /// 초상 오른쪽에 이름 — 남는 폭을 이름에 준다. 16자짜리 광추 이름도 한 줄에 들어간다.
    private var wideBody: some View {
        HStack(alignment: .center, spacing: 9) {
            avatarView
            Text(banner.name).font(.pretendard(size: 12, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
    }

    private var gridBody: some View {
        // 초상·이름 모두 **칸의 가운데**에 선다. 칸 폭이 균등하므로 이름 상자와 초상의
        // 중심축이 저절로 같아진다 — 따로 맞출 필요가 없다.
        VStack(alignment: .center, spacing: 5) {
            avatarView
            // 이름은 **끝까지** 보여준다. 자르면 "그림자 사냥꾼의…"처럼 무엇인지 특정할 수 없는
            // 조각만 남는다 — 얼굴 옆 이름은 확인용이라 잘리면 있으나 마나다.
            // 줄 수를 묶지 않는다(광추·W-엔진 이름은 캐릭터명보다 길다). 칸끼리는 위를 맞춘다.
            Text(banner.name).font(.pretendard(size: 11, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var avatarView: some View {
        let isWeapon = banner.type == "weapon"
        return Group {
            ZStack {
                Circle().fill(glPickupGold.opacity(0.14))
                // 초상을 못 받는 경우가 여럿이다 — 상류에 아직 이미지가 안 올라온 신규 캐릭터,
                // CDN 오류, 오프라인. 어느 쪽이든 **빈 원**을 남기면 자리만 차지하고 뜻이 없다.
                // 실루엣 아이콘을 세워 "여기 픽업이 하나 있다"까지는 읽히게 한다.
                if banner.iconUrl.isEmpty {
                    pickupFallback(isWeapon)
                } else {
                    AsyncImage(url: URL(string: banner.iconUrl)) { phase in
                        switch phase {
                        case .success(let img): img.resizable().aspectRatio(contentMode: .fill)
                        case .failure: pickupFallback(isWeapon)
                        default: Color.clear
                        }
                    }
                    .frame(width: avatar, height: avatar)
                    .clipShape(Circle())
                }
            }
            .frame(width: avatar, height: avatar)
        }
    }

    /// 초상을 못 받았을 때 세우는 실루엣 — 무기 픽업이면 사람 대신 별.
    @ViewBuilder
    private func pickupFallback(_ isWeapon: Bool) -> some View {
        Image(systemName: isWeapon ? "star.fill" : "person.fill")
            .font(.system(size: 17, weight: .semibold))
            .foregroundStyle(glPickupGold)
    }
}

/// 일정 한 줄 — 표식(▲▼) + 제목·부제 + D-day.
private struct ScheduleRow: View {
    let entry: ScheduleEntry
    @Environment(\.glgAccent) private var accent
    /// 보상 목록 펼침 — 일정마다 따로 기억한다(접힌 채가 기본). 값은 페이지가 들고 있다(`GameSchedulePage.openRewards`).
    @Binding var rewardsOpen: Bool
    /// 이벤트 · 콘텐츠 줄 전체를 누르면 상세 시트(12/01). 픽업 줄은 반응 없음.
    let onOpen: (ScheduleEntry) -> Void

    var body: some View {
        // 이벤트 · 콘텐츠 줄은 전체가 버튼 — 누르면 상세 시트(12/01). `.plain` 이라 누르는 동안 시스템 흐림 · VoiceOver 버튼 특성.
        // 「N개 더 보기」는 버튼 label **밖**에 둔다 — 안에 두면 VoiceOver 가 줄 버튼 하나로 합쳐 펼침 버튼에 닿지 못한다.
        // 픽업 줄은 버튼이 아니다(반응 없음).
        let hasMore = entry.rewardItems.count > Int(ScheduleLogicKt.REWARD_COLLAPSED_COUNT)
        VStack(alignment: .leading, spacing: 0) {
            if entry.kind != "패치" {
                Button { onOpen(entry) } label: {
                    rowContent.padding(.top, 12).padding(.bottom, hasMore ? 0 : 12).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            } else {
                rowContent.padding(.top, 12).padding(.bottom, hasMore ? 0 : 12)
            }
            if hasMore { RewardMoreButton(count: entry.rewardItems.count, expanded: $rewardsOpen).padding(.bottom, 12) }
        }
    }

    /// 줄 본문 — 배지 · 제목 · 남은 시간 + 보상 두 열 + 픽업 단. 카드 면을 걷고 헤어라인 목록의 한 줄로(10/1) — 좌우는 섹션 20 이 준다.
    private var rowContent: some View {
        let mark = ScheduleLogicKt.scheduleMarkOf(entry: entry)
        // 4성 박스 묶음 — 아이콘을 못 받은 옛 캐시면 비고, 그때는 아래 글자 부제를 그대로 쓴다.
        let lineupGroups = ScheduleLogicKt.pickupLineup(pickups: entry.pickups)
        return VStack(alignment: .leading, spacing: 0) {
        HStack(spacing: 0) {
            // 리딩 — 게임색 약칭 배지(지출 행과 같은 규격). 일정은 여섯 게임이 섞여 흐르므로
            // 어느 게임 건지가 **가장 먼저** 읽혀야 한다.
            GLGGameTag(game: entry.gameShort, size: .small)
            Spacer().frame(width: 10)
            VStack(alignment: .leading, spacing: 1) {
                // 글자 크기 10/1 — 제목 12.5 → 14 · 부제 10.5 → 12 · 종류 9 → 11 · 남은 시간 10.5 → 12 · 날짜 9.5 → 12.
                Text(entry.title).font(.pretendard(size: 14, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                // 게임명은 배지가 말한다 — 부제에서 중복하지 않는다.
                // 부제는 API 원본 그대로 — 이벤트·콘텐츠는 보상 전부, 픽업은 4성까지 대상 전부.
                // 초상 단(아래)은 5성만이라 픽업 줄도 글자로 함께 둔다. 길어서 최대 3줄.
                // 픽업 부제는 종류별 한 줄씩("4성 캐릭터  디오나 · 파루잔") — 머리는 회색 굵게,
                // 이름은 본문색으로 갈라 한눈에 읽히게 한다(10/1, Android 와 같다).
                // 보상 목록 · 4성 박스가 있으면 같은 내용의 글자 부제는 숨긴다(10/13 — 목록과 박스가 이름을 글자로 보여 준다).
                if !entry.sub.isEmpty && entry.rewardItems.isEmpty && lineupGroups.isEmpty {
                    VStack(alignment: .leading, spacing: 2) {
                        ForEach(Array(entry.sub.components(separatedBy: "\n").enumerated()), id: \.offset) { _, line in
                            if let cut = line.range(of: "  ") {
                                (Text(line[..<cut.lowerBound]).font(.pretendard(size: 12, weight: .bold)).foregroundColor(GLGColor.textSecondary)
                                 + Text(line[cut.lowerBound...]).font(.pretendard(size: 12)).foregroundColor(GLGColor.textPrimary))
                                    .lineLimit(2)
                            } else {
                                Text(line).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).lineLimit(3)
                            }
                        }
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 2)
                }
            }
            Spacer(minLength: 8)
            // 트레일링 = 남은 시간 + 그 시각의 날짜.
            //
            // D-N 만으로는 **마감 당일에 지금 해야 하는지 판단이 안 된다.** 24시간 안쪽(=D-1)부터는
            // 초까지 세고 사이렌처럼 명멸시킨다. 반대로 며칠 남은 일정에 초를 붙여 봐야 의미가 없어
            // 그때는 D-N 그대로 두고 갱신도 분 단위로 늦춘다(다시 그리는 횟수 60배 차이).
            //
            // 날짜를 아래 붙이는 이유 — "D-3"은 상대값이라 달력을 다시 떠올려야 한다. 픽업 마감일을
            // 실제 날짜로 알아야 저축·천장 계획이 선다.
            if entry.isEndUnknown {
                undatedTrailing
            } else {
            VStack(alignment: .trailing, spacing: 3) {
                HStack(spacing: 4) {
                    // 종류는 **남은 시간 바로 앞**에 붙인다. 앞서 게임 배지 옆에 따로 세워 봤는데,
                    // 정작 "무엇까지 얼마 남았나"는 한 덩어리로 읽히는 말이라 줄 양끝으로 갈라
                    // 놓으면 눈이 두 번 움직인다. (그 전엔 ▲▼◆ 였고, 방향만 있고 뜻이 없었다.)
                    Text(markLabel(mark)).font(.pretendard(size: 12, weight: .semibold))
                        .foregroundStyle(markColor(mark))
                    TimelineView(.periodic(from: .now, by: isImminent(targetMillis: entry.target, nowMillis: nowMS()) ? 1 : 60)) { ctx in
                        let now = Int64(ctx.date.timeIntervalSince1970 * 1000)
                        let imminent = isImminent(targetMillis: entry.target, nowMillis: now)
                        let d = Int(entry.dDay(nowMillis: now))
                        let hot = imminent || (d >= 0 && d <= 3)
                        Text(imminent ? hmsLabel(targetMillis: entry.target, nowMillis: now)
                                      : (d <= 0 ? "종료" : "D-\(d)"))
                            // Black → Bold(12/01) — Android `GlgBadgeText` 기본 Bold 와 같게.
                            .font(.pretendard(size: 12, weight: .bold))
                            // 임박 색은 **종류 색**을 따른다. 예전엔 무조건 빨강이라, 곧 시작하는 픽업이
                            // 마감 임박과 같은 경고색으로 떴다 — 시작은 다급한 일이 아니다. 앞의
                            // "시작까지" 라벨과도 색이 갈려 한 덩어리로 안 읽혔다.
                            .foregroundStyle(hot ? markColor(mark) : GLGColor.textSecondary)
                            .lineLimit(1)
                            .padding(.horizontal, 7)
                            // 높이는 **못 박는다.** 상하 패딩만 맞추면 줄 상자 높이가 Android 와 달라
                            // 알약 두께가 어긋난다. Android `DDayBadgeHeight` 와 **같이 고쳐야 한다.**
                            .frame(height: 20)
                            .background(hot ? markColor(mark).opacity(0.12) : Color(hex: 0xFFE0E0E0),
                                        in: RoundedRectangle(cornerRadius: 6))
                            .sirenPulse(active: imminent)
                    }
                }
                // 날짜만으로는 부족하다 — D-1 에서 초를 세기 시작하면 "그래서 몇 시에 끝나나"가
                // 바로 다음 질문이 된다. 접속 계획은 시각까지 있어야 세울 수 있다.
                Text(DateUtil.shared.shortDateTime(millis: entry.target))
                    .font(.pretendard(size: 12, weight: .semibold))
                    .foregroundStyle(GLGColor.textSecondary.opacity(0.75)).lineLimit(1)
            }
            }
        }
        if !entry.rewardItems.isEmpty { RewardList(items: entry.rewardItems, expanded: rewardsOpen) }
        // 픽업은 **한 단 아래**로 내린다(카드는 하나 그대로다 — 구분선으로만 가른다).
        // 제목 칸 안에 두면 초상 44 가 제목·D-day 와 같은 줄에 얹혀 카드가 세로로 눌린 것처럼
        // 보이고, 얼굴이 글자 사이에 끼여 잘 안 읽힌다.
        //
        // 아이콘 **유무로 거르지 않는다.** 예전엔 URL 이 빈 항목을 통째로 빼서, 하나라도
        // 비면 픽업 줄 전체가 글자로 되돌아갔다(아직 초상이 안 올라온 신규 캐릭터·상류
        // 누락이면 그렇게 된다). 못 받은 칸만 사람 아이콘으로 세운다.
        if !entry.pickups.isEmpty {
            // 구분선 — 일정 한 줄과 픽업은 다른 종류의 정보다. 여백만으로 나누면 초상이
            // 그 줄에 딸린 건지 다음 줄로 넘어간 건지 애매하다.
            pickupInnerHair(labelWidth: pickupLabelWidth(gameKey: entry.gameKey))
            // 캐릭터와 무기는 **다른 줄**로 가른다. 한 줄에 섞으면 어느 쪽이 캐릭터 픽업인지
            // 초상만 보고는 알 수 없다(무기도 같은 원형 초상으로 온다).
            let chars = entry.pickups.filter { $0.type != "weapon" }
            let weapons = entry.pickups.filter { $0.type == "weapon" }
            // 줄마다 **무엇을 세운 줄인지** 왼쪽에 적는다. 초상만 보면 캐릭터와 무기가
            // 구분되지 않고, 무기는 게임마다 부르는 이름도 다르다(광추·W-엔진).
            let pickupGame = entry.pickups[0].game
            let labelWidth = pickupLabelWidth(gameKey: entry.gameKey)
            // 젠존제는 W-엔진 픽업을 싣지 않는다(EnneadApi.fetchZzz) — 상류가 신규 엔진의
            // 이름을 빈 문자열로 주거나 원문 직역으로 보내서, 그대로 띄우면 없는 이름을
            // 앱이 주장하게 된다. **빠졌다는 사실 자체는 알려야** 해서 안내를 단다.
            if !chars.isEmpty {
                PickupRow(label: ScheduleLogicKt.pickupBadgeLabel(game: pickupGame, weapon: false, topGrade: true),
                          list: chars, labelWidth: labelWidth, lineup: lineupGroups.first { !$0.weapon },
                          showInfo: entry.gameKey == Game.zzz.key)
            }
            if !weapons.isEmpty {
                if !chars.isEmpty { pickupInnerHair(labelWidth: labelWidth) }
                PickupRow(label: ScheduleLogicKt.pickupBadgeLabel(game: pickupGame, weapon: true, topGrade: true),
                          list: weapons, labelWidth: labelWidth, lineup: lineupGroups.first { $0.weapon })
            }
        }
        }
    }

    /// 「기간 미정」 줄의 트레일링(12/01) — 「종료 미정」 배지(D-day 알약의 평소 상태 그대로) → 3 → 「MM/DD HH:mm 시작」.
    /// 시작이 0 이면 배지만. 「종료까지」 라벨 · 명멸 · 임박 색은 없다. Android `UndatedTrailing`.
    private var undatedTrailing: some View {
        VStack(alignment: .trailing, spacing: 3) {
            Text("종료 미정")
                .font(.pretendard(size: 12, weight: .bold))
                .foregroundStyle(GLGColor.textSecondary)
                .lineLimit(1)
                .padding(.horizontal, 7)
                .frame(height: 20)
                .background(Color(hex: 0xFFE0E0E0), in: RoundedRectangle(cornerRadius: 6))
            if entry.startMillis > 0 {
                Text("\(DateUtil.shared.shortDateTime(millis: entry.startMillis)) 시작")
                    .font(.pretendard(size: 12, weight: .semibold))
                    .foregroundStyle(GLGColor.textSecondary.opacity(0.75)).lineLimit(1)
            }
        }
    }

    private func markLabel(_ m: ScheduleMark) -> String {
        m == .start ? "시작까지" : "종료까지"
    }
    private func markColor(_ m: ScheduleMark) -> Color {
        m == .start ? accent.primary : GLGColor.urgent
    }
}

/// 이벤트·콘텐츠 보상 — 작은 박스 + 이름 + 수량을 **두 열 목록**으로(10/13). 가로로 늘어놓은 박스 줄은
/// 이름이 안 보여 낯선 아이콘이 무엇인지 알 수 없었다. `REWARD_COLLAPSED_COUNT` 개까지만 보이고
/// 넘치면 「N개 더 보기」로 편다. 시작선은 제목 글자(게임 배지 + 간격 10).
/// 수치는 Android `RewardList` 와 같다 — 박스 28 · 모서리 8 · 아이콘 22 · 이름 12 · 수량 12 Bold · 열 사이 12 · 줄 사이 6 · 위 8.
/// 「N개 더 보기」 버튼은 줄 버튼 label 밖에 서야 해서(12/01) `RewardMoreButton` 으로 따로 둔다 — 위치 · 값은 그대로.
private struct RewardList: View {
    let items: [RewardItem]
    let expanded: Bool

    var body: some View {
        let shown = expanded ? items : Array(items.prefix(Int(ScheduleLogicKt.REWARD_COLLAPSED_COUNT)))
        RewardColumns(items: shown)
            .padding(.leading, rewardLead)
            .padding(.top, 8)
    }
}

/// 보상 「N개 더 보기」 · 「접기」 — 보상이 `REWARD_COLLAPSED_COUNT` 개를 넘을 때만 줄이 세운다. 목록 아래 4.
private struct RewardMoreButton: View {
    let count: Int
    @Binding var expanded: Bool

    var body: some View {
        // 버튼 글자가 목록 시작선에 서도록 버튼 좌우 여백만큼 당긴다.
        GldsButton(title: expanded ? "접기" : "\(count - Int(ScheduleLogicKt.REWARD_COLLAPSED_COUNT))개 더 보기",
                   variant: .text, size: .xs, fullWidth: false) {
            // 접고 펼 때 높이를 이어 준다 — 뚝 끊기면 아래 줄들이 순간 이동해 어디가 늘었는지 놓친다.
            withAnimation(.easeInOut(duration: 0.22)) { expanded.toggle() }
        }
            .padding(.leading, rewardLead - GldsSize.xs.padH)
            .padding(.top, 4)
    }
}

/// 보상 목록 시작선 = 제목 시작선 = 배지 + 10. iOS 일정 줄 배지는 small(28)이라 38 — Android 는 30 배지라 40.
/// (12/01 — Android 도 small 28 배지로 바꿔 둘 다 38.)
private let rewardLead = GameTagSize.small.box + 10

/// 보상 두 열 — 열 사이 12 · 줄 사이 6. 일정 줄(`RewardList`)과 상세 시트(`ScheduleDetailSheet`)가 같이 쓴다(12/01). Android `RewardColumns`.
private struct RewardColumns: View {
    let items: [RewardItem]

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(stride(from: 0, to: items.count, by: 2)), id: \.self) { i in
                HStack(alignment: .center, spacing: 12) {
                    RewardCell(r: items[i])
                    if i + 1 < items.count { RewardCell(r: items[i + 1]) } else { Color.clear.frame(maxWidth: .infinity, maxHeight: 0) }
                }
            }
        }
    }
}

/// 보상 한 칸 — 박스(아이콘) + 이름 + 수량. 아이콘이 없는 보상(상류가 빈 icon 을 준 항목)은 선물 아이콘을 세운다.
/// (12/01 — `RewardList` 의 `cell` 을 상세 시트와 같이 쓰려고 뺐다. Android `RewardCell`.)
private struct RewardCell: View {
    let r: RewardItem

    var body: some View {
        HStack(spacing: 8) {
            ZStack {
                RoundedRectangle(cornerRadius: 8).fill(glRewardBox)
                if r.iconUrl.isEmpty {
                    // 14 → 16(12/01) — Android `RewardCell` 과 같게.
                    Image(systemName: "gift").font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(GLGColor.textSecondary)
                } else {
                    AsyncImage(url: URL(string: r.iconUrl)) { phase in
                        if case .success(let img) = phase { img.resizable().aspectRatio(contentMode: .fit) } else { Color.clear }
                    }
                    .frame(width: 22, height: 22)
                }
            }
            .frame(width: 28, height: 28)
            Text(r.name).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textPrimary)
                .lineLimit(1).truncationMode(.tail)
                .frame(maxWidth: .infinity, alignment: .leading)
            if r.amount > 0 {
                Text(r.amountLabel).font(.pretendard(size: 12, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary).lineLimit(1).fixedSize()
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(r.amount > 0 ? "\(r.name) \(r.amount)개" : r.name)
    }
}

/// 보상 박스 · 4성 박스의 면 — Android `RewardBoxBg`.
private let glRewardBox = Color(hex: 0xFFF7F8FA)

/// 열려 있는 상세 시트의 일정 — `.sheet(item:)` 용. 연 때의 값을 그대로 들어 새로고침돼도 시트 내용이 바뀌지 않는다(12/01).
private struct ScheduleSheetItem: Identifiable {
    let id = UUID()
    let entry: ScheduleEntry
}

/**
 이벤트 · 콘텐츠 상세 시트(12/01) — 이미지 → 16 → 제목 → 4 → 게임 · 기간 → 20 → 설명 → 「보상」 + 두 열 목록 → 아래 28.
 틀은 공용 `GldsSheetFrame`(내용 높이 · 반쯤 펼침 없음 · 넘치면 이미지까지 시트 전체 스크롤). 닫기는 손잡이 · 덮개 · 끌어내리기만.
 Android `ScheduleDetailSheet` 와 같은 값.
 */
private struct ScheduleDetailSheet: View {
    let entry: ScheduleEntry
    /// 이미지 높이 상한(폭 × 0.75)을 정하려고 본문 폭을 잰다.
    @State private var width: CGFloat = 0

    var body: some View {
        GldsSheetFrame {
            VStack(alignment: .leading, spacing: 0) {
                if !entry.imageUrl.isEmpty { image }
                Text(entry.title)
                    .font(.pretendard(size: 17, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    .lineSpacing(4)   // 행 24 ≈ Pretendard 17 줄 상자 + 4
                    .fixedSize(horizontal: false, vertical: true)
                Text(ScheduleLogicKt.scheduleSheetMeta(entry: entry))
                    .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                    .padding(.top, 4)
                descriptionText.padding(.top, 20)
                // 보상 0개면 라벨과 목록을 함께 숨긴다. 라벨은 필터 시트 축 라벨과 같은 값(13 SemiBold · 위 20 · 아래 10).
                if !entry.rewardItems.isEmpty {
                    Text("보상")
                        .font(.pretendard(size: 13, weight: .semibold)).foregroundStyle(GLGColor.textSecondary)
                        .padding(.top, 20).padding(.bottom, 10)
                    RewardColumns(items: entry.rewardItems)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
            // 위 12 — Android 틀(GldsBottomSheet)이 두는 본문 위 12 와 같다(필터 시트 · 점수 기준 시트와 같은 자리).
            .padding(.horizontal, 20).padding(.top, 12)
        }
    }

    @ViewBuilder
    private var descriptionText: some View {
        if entry.description_.isEmpty {
            Text("상세 설명이 없어요")
                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
        } else {
            Text(entry.description_)
                .font(.pretendard(size: 14)).foregroundStyle(GLGColor.textPrimary)
                .lineSpacing(3)   // 행 20 ≈ Pretendard 14 줄 상자 + 3
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    /// 폭 꽉 · 원본 비율, 세로가 폭 × 0.75 를 넘으면 가운데 기준으로 잘라 채운다 · 모서리 18 · 면 없음.
    /// 받는 동안은 아무것도 그리지 않고(자리 없음), 실패하면 아래 간격 16 까지 함께 숨긴다.
    /// 높이 = min(원본 비율 높이, 폭 × 0.75) — 숨긴 fit 이미지로 자리를 재고 그 위에 fill 이미지를 얹어 자른다.
    private var image: some View {
        AsyncImage(url: URL(string: entry.imageUrl)) { phase in
            if case .success(let img) = phase {
                img.resizable().aspectRatio(contentMode: .fit)
                    .frame(maxWidth: .infinity)
                    .frame(maxHeight: width > 0 ? width * 0.75 : .infinity)
                    .hidden()
                    .overlay { img.resizable().aspectRatio(contentMode: .fill) }
                    .clipShape(RoundedRectangle(cornerRadius: 18))
                    .padding(.bottom, 16)
                    // 장식 이미지 — VoiceOver 는 제목부터 읽는다(12/01).
                    .accessibilityHidden(true)
            }
        }
    }
}

/// 픽업 줄의 4성 — **5성과 같은 배열 규칙**으로 세운다(10/13): 하나면 초상 옆에 이름, 그 밖은 한 줄 `pickupLineSlots` 칸
/// 균등 분할(초상 위 · 이름 아래 · 가운데). 처음엔 이름을 옆에 둔 두 열 목록이었는데, 바로 위 5성 줄과 칸이 어긋나
/// 다른 종류의 정보처럼 읽혔다. 5성과 달리 **수를 자르지 않는다** — 4성은 다섯을 넘는 배너가 있고, 말없이 빠지면 안 된다.
/// 글자 부제로 두던 때는 제목 칸이 좁아 무기 이름이 두 줄 제한에 잘렸다. 이름은 자르지 않는다.
/// 수치는 Android `LineupBoxes` 와 같다 — 원 32 · 이름 12 · 초상 → 이름 5 · 칸 사이 8 · 줄 사이 10.
private struct LineupBoxes: View {
    let group: LineupGroup
    let labelWidth: CGFloat
    /// 5성 줄에 안내 버튼(젠존제)이 서 있으면 **같은 폭을 비워 둔다** — 안 그러면 4성 줄만 칸이 넓어져
    /// 위아래 초상의 세로축이 어긋난다(10/13 기기에서 확인).
    var reserveInfo: Bool = false

    var body: some View {
        HStack(alignment: .top, spacing: 6) {
            // 뱃지를 초상(32)의 세로 가운데에 — (32 − 20) / 2.
            GradeBadge(label: group.label, topGrade: false)
                .frame(width: labelWidth, alignment: .leading)
                .padding(.top, 6)
            if group.items.count == 1 {
                HStack(alignment: .center, spacing: 9) {
                    avatar(group.items[0])
                    name(group.items[0])
                    Spacer(minLength: 0)
                }
            } else {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(Array(stride(from: 0, to: group.items.count, by: pickupLineSlots)), id: \.self) { i in
                        line(Array(group.items[i..<min(i + pickupLineSlots, group.items.count)]))
                    }
                }
            }
            // 보이지 않는 같은 버튼을 세워 폭을 똑같이 비운다(수치를 따로 적으면 아이콘이 바뀔 때 어긋난다).
            if reserveInfo { WEngineInfoTip().hidden().accessibilityHidden(true) }
        }
    }

    /// 한 줄 — 언제나 `pickupLineSlots` 칸으로 나눈다(모자란 칸은 빈 자리). 5성 줄과 칸 폭이 같아야 위아래 초상이 맞는다.
    private func line(_ items: [LineupItem]) -> some View {
        HStack(alignment: .top, spacing: 8) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                VStack(alignment: .center, spacing: 5) {
                    avatar(item)
                    name(item).multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .accessibilityElement(children: .combine)
            }
            if items.count < pickupLineSlots {
                ForEach(items.count..<pickupLineSlots, id: \.self) { _ in
                    Color.clear.frame(maxWidth: .infinity, maxHeight: 0)
                }
            }
        }
    }

    private func name(_ item: LineupItem) -> some View {
        Text(item.name).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textPrimary)
            .fixedSize(horizontal: false, vertical: true)
    }

    /// 4성 **원형** 초상. 5성 초상(`PickupSlot`)과 같은 원으로 맞춘다(사각 박스였다가 10/13 에 바꿈) —
    /// 한 줄 위아래로 모양이 다르면 다른 종류의 정보처럼 읽힌다. 면은 등급색 없이 중립 회색(등급은 왼쪽 뱃지가 말한다).
    /// 아이콘을 못 받은 칸은 5성과 같은 실루엣(무기면 별)을 회색으로 세운다.
    private func avatar(_ item: LineupItem) -> some View {
        ZStack {
            Circle().fill(glRewardBox)
            if item.iconUrl.isEmpty {
                fallback
            } else {
                AsyncImage(url: URL(string: item.iconUrl)) { phase in
                    switch phase {
                    case .success(let img): img.resizable().aspectRatio(contentMode: .fill)
                    case .failure: fallback
                    default: Color.clear
                    }
                }
                .frame(width: 32, height: 32)
                .clipShape(Circle())
            }
        }
        .frame(width: 32, height: 32)
    }

    private var fallback: some View {
        Image(systemName: group.weapon ? "star.fill" : "person.fill")
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(GLGColor.textSecondary)
    }
}

/// 픽업 줄 왼쪽의 **등급 뱃지** — "5성 캐릭터" · "4성 무기" · "S급 에이전트"(10/13, 회색 글자 라벨 「캐릭터」 · 「4성」 에서 바꿈).
/// 모양은 같은 줄의 D-day 알약과 같다(높이 20 · 모서리 6 · 좌우 7 · 12 Bold). 색은 등급색 —
/// 5성 금(면 14% · 금색 글자는 흰 바탕에서 옅어 한 단 어두운 금), 4성 보라(면 14% · 글자 보라).
/// Android `GradeBadge` 와 같이 고쳐야 한다.
private struct GradeBadge: View {
    let label: String
    let topGrade: Bool

    var body: some View {
        let face = topGrade ? glPickupGold : glPickupPurple
        Text(label).font(.pretendard(size: 12, weight: .bold))
            .foregroundStyle(topGrade ? glPickupGoldInk : glPickupPurple)
            .lineLimit(1).fixedSize()
            .padding(.horizontal, 7)
            .frame(height: 20)
            .background(face.opacity(0.14), in: RoundedRectangle(cornerRadius: 6))
    }
}

/// 5성 뱃지 글자 — 금색 면 위 글자는 옅어서 한 단 어두운 금(로스터 장비 글자와 같은 값).
private let glPickupGoldInk = Color(hex: 0xFF9C6F12)

/// 4성 등급색 — '내 캐릭터' 로스터와 같은 값.
private let glPickupPurple = Color(hex: 0xFF9B6BD6)

/// 일정과 일정 **사이**의 선 — 안쪽 선(`glHair`)보다 한 단 진하다(10/13).
/// 픽업 일정이 뱃지 줄 넷으로 길어지자, 같은 옅은 선으로는 어디서 다른 게임의 일정이 시작하는지 안 읽혔다.
/// 게임색 바탕을 깔아 봤다가 걷고 선을 진하게 하는 쪽으로 정했다. Android `ScheduleEntryHair`.
private let glEntryHair = Color(hex: 0xFFD8D8DE)

/// 일정 한 줄 **안쪽**의 구분선 — 머리 ↔ 픽업, 5성 ↔ 4성, 캐릭터 ↔ 무기. 뱃지 칸을 건너 **초상 칸 아래에만** 긋는다(10/13).
/// 안쪽 선까지 화면 폭으로 그으니 일정과 일정 사이 선과 똑같아져, 어디서 다음 게임의 일정이 시작하는지 안 읽혔다.
/// 전체 폭 선은 일정 사이에만 남기고 그쪽은 한 단 진하게 긋는다(`glEntryHair`). Android `PickupInnerHair` 와 같이 고쳐야 한다.
private func pickupInnerHair(labelWidth: CGFloat) -> some View {
    Rectangle().fill(glHair).frame(height: 1).padding(.vertical, 9).padding(.leading, labelWidth + 6)
}

/// 픽업 줄 왼쪽 **뱃지 칸**의 폭 — Android `pickupLabelWidth` 와 같이 고쳐야 한다.
/// 글자 라벨(46)에서 등급 뱃지로 바꾸며 넓혔다(10/13). 가장 긴 뱃지가 한 줄에 들어오는 값 —
/// 「5성 캐릭터」 · 「4성 캐릭터」 기준 74, 젠레스는 「S급 에이전트」 가 더 길어 80.
private func pickupLabelWidth(gameKey: String) -> CGFloat { gameKey == Game.zzz.key ? 80 : 74 }

// 요약 3칸 — 이번 주 마감 / 진행 중 픽업 / 이벤트·콘텐츠.
private struct SummaryStrip: View {
    let s: ScheduleSummary
    var body: some View {
        HStack(spacing: 0) {
            cell(s.weekDeadlines, "이번 주 마감")
            Rectangle().fill(glHair).frame(width: 1)
            cell(s.activePickups, "진행 중 픽업")
            Rectangle().fill(glHair).frame(width: 1)
            cell(s.extras, "이벤트 · 콘텐츠")
        }
        // 카드 테두리는 걷고 칸 사이 세로 헤어라인만 남긴다(10/1).
        .fixedSize(horizontal: false, vertical: true)
    }

    private func cell(_ value: Int32, _ label: String) -> some View {
        VStack(spacing: 1) {
            Text("\(value)").font(.pretendard(size: 19, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                .monospacedDigit()
            Text(label).font(.pretendard(size: 12, weight: .semibold)).foregroundStyle(GLGColor.textSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 6)
    }
}

/// 진행 중인 콜라보 — 일정 맨 위의 광고형 배너. **접기/펼치기 두 모드.**
///
/// 종료 시각이 미공지라 주간 보드(시간 축)에 못 올린다. 예전엔 그래서 맨 아래 옅은 카드로 밀렸는데,
/// 한정 콜라보는 놓치면 되돌릴 수 없는 일정이라 가장 먼저 읽혀야 한다.
///
/// 기본은 **간략형 한 줄 띠**다. 큰 배너로 세우면 이 페이지의 본론인 주간 보드를 첫 화면에서
/// 밀어낸다 — 눈에 띄어야 하는 것과 자리를 많이 차지하는 것은 다르다. 대신 픽업 목록을 다 보고
/// 싶을 때가 있어 펼치기를 남긴다. 고른 모드는 기기에 남는다(`AppSettings.collabBannerExpanded`)
/// — 한 번 접은 배너가 페이지를 열 때마다 펼쳐져 있으면 접은 의미가 없다.
///
/// (지금 스타레일 × Fate 가 이 상태 — 상류 ennead 가 end_time 을 안 채운다.)
private struct CollabPromoBanner: View {
    let pickups: [GachaBanner]
    let expanded: Bool
    let onToggle: () -> Void

    /// 그라데이션 끝색 — 한 색 평면보다 배너가 앞으로 나와 보인다.
    private let gradientEnd = Color(hex: 0xFF9B5DE5)

    var body: some View {
        let title = pickups.compactMap { GameInfoKt.collabTitle(banner: $0) }.first ?? "종료 미정 픽업"
        let started = pickups.filter { $0.startMillis > 0 }.map { $0.startMillis }.min()
        let names = Array(NSOrderedSet(array: pickups.map { $0.name }.filter { !$0.isEmpty })) as? [String] ?? []
        Button(action: onToggle) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 9) {
                    // 채운 배너 위에서는 배지를 **뒤집는다** — 보라 알약에 흰 글자면 배경에 묻힌다.
                    Text("콜라보").font(.pretendard(size: 9, weight: .black)).foregroundStyle(glCollab)
                        .padding(.horizontal, 7).padding(.vertical, 3)
                        .background(Color.white, in: Capsule())
                    if expanded {
                        Text("진행 중").font(.pretendard(size: 10.5, weight: .bold))
                            .foregroundStyle(.white.opacity(0.85))
                        Spacer(minLength: 0)
                    } else {
                        // 접힌 상태에선 제목·픽업이 한 줄 띠 안으로 들어간다.
                        VStack(alignment: .leading, spacing: 2) {
                            Text(title).font(.pretendard(size: 13, weight: .black))
                                .foregroundStyle(.white).lineLimit(1)
                            // 이름이 길면 잘리되 **종료 미공지는 항상 남긴다** — 종료일을 아는 것처럼 비우면 안 된다.
                            Text((names + ["종료 미정"]).joined(separator: " · "))
                                .font(.pretendard(size: 10, weight: .semibold))
                                .foregroundStyle(.white.opacity(0.82)).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    // 접힘/펼침을 **글자로** 알린다. 화살표만 두면 이게 눌리는 것인지, 눌렀을 때
                    // 무엇이 열리는지가 전달되지 않는다.
                    Text(expanded ? "숨기기" : "보기")
                        .font(.pretendard(size: 9.5, weight: .black)).foregroundStyle(.white)
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(.white.opacity(0.2), in: Capsule())
                }
                if expanded {
                    Text(title).font(.pretendard(size: 19, weight: .black)).foregroundStyle(.white)
                        .lineLimit(2).padding(.top, 9)
                    if !names.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            ForEach(Array(stride(from: 0, to: names.count, by: 2)), id: \.self) { i in
                                HStack(spacing: 6) {
                                    ForEach(names[i..<min(i + 2, names.count)], id: \.self) { n in
                                        Text(n).font(.pretendard(size: 11, weight: .bold)).foregroundStyle(.white)
                                            .lineLimit(1)
                                            .padding(.horizontal, 9).padding(.vertical, 4)
                                            .background(.white.opacity(0.18), in: Capsule())
                                    }
                                }
                            }
                        }
                        .padding(.top, 10)
                    }
                    Text((started.map { "\(DateUtil.shared.shortDate(millis: $0)) 시작 · " } ?? "") + "종료 시각 미공지")
                        .font(.pretendard(size: 10.5, weight: .semibold))
                        .foregroundStyle(.white.opacity(0.8)).padding(.top, 11)
                }
            }
            .padding(.horizontal, expanded ? 16 : 12)
            .padding(.vertical, expanded ? 15 : 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                LinearGradient(colors: [glCollab, gradientEnd],
                               startPoint: expanded ? .topLeading : .leading,
                               endPoint: expanded ? .bottomTrailing : .trailing),
                in: RoundedRectangle(cornerRadius: expanded ? 20 : 14, style: .continuous)
            )
        }
        .buttonStyle(.plain)
    }
}

/// 게임 정보 섹션 사이 10 띠(Android GiBand 와 같다).
struct GiBand: View {
    var body: some View { GldsBand() }
}
