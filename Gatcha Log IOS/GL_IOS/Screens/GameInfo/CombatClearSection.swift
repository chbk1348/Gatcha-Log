import SwiftUI
import Shared

// ════════════════════════════════════════════════════════════════════════════
// 엔드콘텐츠(27.60.0 「클리어 편성」에서 이름을 바꿨다) — 엔드 콘텐츠를 어떤 캐릭터로 깼는지.
//
// 데이터는 나선 비경·혼돈의 기억 응답에 원래 들어 있던 층별 투입 캐릭터다(GL_Shared CombatClear).
// **한 번에 한 모드**(27.60.0 새 구조) — 게임은 헤더(iOS 26 툴바 메뉴 · iOS 18 드롭다운 알약), 모드는 히어로 아래 칩으로 고른다.
// 히어로(게임색 파스텔 — 지출 상세 히어로와 같은 규칙)에 모드 결과 큰 값 + 이 시즌 주력, 아래 「편성」 장부는
// 층마다 [층 · 결과 | 편성들]을 늘 펼쳐 둔다(층별 접기 · 펴기를 걷었다).
// 이번/지난 시즌은 「편성」 머리의 세그먼트로 바꿔 본다 — 히어로도 같은 시즌을 따라간다.
// (Android CombatClearSection 패리티)
// ════════════════════════════════════════════════════════════════════════════

/// 별 아이콘 금색 — GLDS 5성 금색(#D8A12E).
private let starGold = Color(hex: 0xFFD8A12E)
private let portraitFill = Color(hex: 0xFFF7F8FA)
/// 처음 보여 줄 장부 줄 수 — 나머지는 「N개 {단위} 더 보기」 뒤로.
private let visibleFloors = 4

/// 페이지 상태(미연동 · 첫 로딩 · 전부 실패 · 기록 없음) — 시안이 없어 예전 모양 그대로다.
/// 기록이 있으면 호출부(GameInfoView)가 [CombatClearHeroPage] 를 띄운다.
struct CombatClearSection: View {
    let store: SpendingStore

    var body: some View {
        if !store.hoyolabConfig.isLinked {
            emptyNote("HoYoLAB 을 연동하면 엔드콘텐츠 편성을 볼 수 있어요")
        } else if store.combatClearsLoading {
            // 불러오는 동안은 **스켈레톤**(9/30) — 다 불러오면 그 자리에 채워진다.
            CombatClearSkeleton()
        } else if store.combatClearsFailed {
            // 조회 실패는 '기록 없음'과 다르다 — 사유를 밝히고 재시도를 준다.
            VStack(spacing: 6) {
                Text("불러오지 못했어요").font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                GldsButton(title: "다시 시도", variant: .secondary, size: .s, fullWidth: false) { store.refreshCombatClears(force: true) }
            }
            .frame(maxWidth: .infinity)
            .padding(32)
        } else {
            // 로딩 중이 아닌데 비었다면 정말로 기록이 없는 것 — 둘을 구분해서 안내한다.
            emptyNote("아직 엔드콘텐츠 기록이 없어요")
        }
    }

    private func emptyNote(_ text: String) -> some View {
        Text(text)
            .font(.pretendard(size: 13))
            .foregroundStyle(GLGColor.textSecondary)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(32)
    }
}

/// 엔드콘텐츠 본 화면 — 히어로 + 모드 칩 + 「편성」 장부. 기록이 하나라도 있을 때만 그린다(없으면 [CombatClearSection]).
/// 히어로가 상태바 · 헤더 뒤까지 색을 올리므로 지출 상세(`SpendingDetailView`)와 같은 틀을 쓴다.
struct CombatClearHeroPage: View {
    let store: SpendingStore
    /// nil = 첫 게임(고른 게임이 목록에서 사라져도 첫 게임).
    @State private var selectedGame: String?
    /// nil = 그 게임의 첫 모드. 게임을 바꾸면 nil 로 돌아간다.
    @State private var selectedMode: String?
    /// 모드별(키 = 게임|모드) 지난 시즌 보기.
    @State private var showPrevious: Set<String> = []
    /// 모드 · 시즌별(키 = 게임|모드|이번 시즌 여부) 「더 보기」를 눌렀는가.
    @State private var showAll: Set<String> = []
    /// 맨 위를 벗어났는가(11/29 결정, 예전엔 히어로 끝). 헤더 아이콘 색·바 배경이 여기에 달려 있다.
    @State private var pastHero = false

    private struct Pick {
        let games: [String]
        let game: String
        let modes: [CombatModeClears]
        let mode: CombatModeClears
        let clear: CombatClear
        let key: String
    }

    /// 지금 고른 게임 · 모드 · 시즌 — body 한 번에 한 번만 센다.
    private var pick: Pick? {
        let all = CombatClearLogic.shared.byMode(clears: store.combatClears)
        let games = CombatClearLogic.shared.games(modes: all)
        guard let game = selectedGame.flatMap({ games.contains($0) ? $0 : nil }) ?? games.first else { return nil }
        let modes = all.filter { $0.game == game }
        guard let mode = modes.first(where: { $0.mode == selectedMode }) ?? modes.first else { return nil }
        let key = "\(mode.game)|\(mode.mode)"
        // 이번 시즌 미도전이면 지난 시즌을 바로 보여 준다 — 빈 화면에 토글만 남으면 고장 난 것처럼 보인다.
        let usePrevious = mode.current == nil || (showPrevious.contains(key) && mode.previous != nil)
        guard let clear = usePrevious ? mode.previous : mode.current else { return nil }
        return Pick(games: games, game: game, modes: modes, mode: mode, clear: clear, key: key)
    }

    var body: some View {
        let p = pick
        // 안전 영역 높이를 **여기서** 읽는다 — 아래 ScrollView 는 상단까지 올라가 그 안에서는 inset 이 0 이다(지출 상세와 같다).
        GeometryReader { proxy in
            if let p { content(p, topInset: proxy.safeAreaInsets.top) }
        }
        .background(Color.white.ignoresSafeArea())
        .navigationTitle("엔드콘텐츠")
        .toolbar(removing: GLGFormFactor.current == .duo ? .title : nil)
        .navigationBarTitleDisplayMode(.inline)
        // 히어로 위에서는 바 배경을 걷어 히어로 색이 상태바까지 이어지게 한다(지출 상세와 같다).
        .modifier(GLGHiddenToolbarBackground(hidden: !pastHero))
        .animation(.easeInOut(duration: 0.18), value: pastHero)
        .toolbar { toolbarItems(p) }
        // iOS 18 아이폰 GLDS 헤더 — [‹ | 엔드콘텐츠] + 게임 알약 + 새로고침 원. 히어로 위에서는 면 흰 55% · 아이콘 히어로 글자색.
        .gldsPageHeader18("엔드콘텐츠", tint: heroTint18(p), fill: pastHero ? nil : GldsHeader18.heroFill,
                          scrim: pastHero, overlay: true) {
            trailing18(p)
        }
    }

    // ── 헤더 ──

    private func shortName(_ g: String) -> String { GameData.shared.byNameOrNull(name: g)?.shortName ?? g }

    private func gameBinding(_ p: Pick?) -> Binding<String> {
        Binding(get: { p?.game ?? "" }, set: { selectedGame = $0; selectedMode = nil })
    }

    /// iOS 26 · iPad 툴바 — 게임 메뉴(게임이 둘 이상일 때) + 새로고침.
    @ToolbarContentBuilder
    private func toolbarItems(_ p: Pick?) -> some ToolbarContent {
        if let p, p.games.count > 1 {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Picker("게임 선택", selection: gameBinding(p)) {
                        ForEach(p.games, id: \.self) { g in Text(shortName(g)).tag(g) }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(shortName(p.game)).font(.pretendard(size: 13, weight: .semibold))
                        Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold))
                    }
                    .foregroundStyle(GLGColor.textPrimary)
                }
                .accessibilityLabel("게임 선택 · \(shortName(p.game))")
            }
            // iOS 26 은 붙은 툴바 항목을 한 캡슐로 묶는다 — 스페이서로 갈라 메뉴 · 새로고침을 따로 세운다(지출 상세와 같다).
            if #available(iOS 26.0, *) {
                ToolbarSpacer(.fixed, placement: .topBarTrailing)
            }
        }
        ToolbarItem(placement: .topBarTrailing) {
            // 헤더 새로고침 — 진입할 때 한 번 받는 값이라(10분 안엔 캐시) 방금 깬 층을 보려면 직접 당겨야 한다.
            // 아이콘과 스피너를 **겹쳐 두고 보이기만** 바꾼다(9/30) — 내용을 갈아 끼우면 헤더 글래스 버튼이
            // 지웠다 다시 그려져 누를 때마다 사라졌다 나타났다.
            Button { store.refreshCombatClears(force: true) } label: {
                ZStack {
                    GLGLineIcon("IconRefresh", label: "새로고침").opacity(store.combatClearsLoading ? 0 : 1)
                    if store.combatClearsLoading { GldsSpinner(size: 17, lineWidth: 2) }
                }
            }
            .disabled(store.combatClearsLoading)
            .accessibilityLabel("새로고침")
        }
    }

    /// iOS 18 아이폰 헤더 아이콘 색 — 히어로 위에서만 히어로 글자색, 지나면 본문색(nil).
    private func heroTint18(_ p: Pick?) -> Color? {
        guard !pastHero, let p else { return nil }
        return ink(p.mode)
    }

    /// iOS 18 아이폰 헤더 오른쪽 — 게임 알약 + 새로고침 원(툴바와 같은 동작). iOS 18 헤더는 곧 걷을 예정이라 알약은 흰 면 그대로다.
    @ViewBuilder
    private func trailing18(_ p: Pick?) -> some View {
        if let p, p.games.count > 1 {
            Menu {
                Picker("게임 선택", selection: gameBinding(p)) {
                    ForEach(p.games, id: \.self) { g in Text(shortName(g)).tag(g) }
                }
            } label: {
                GldsHeaderDropdownPillLabel(label: shortName(p.game))
            }
            .menuStyle(.button)
            .buttonStyle(GldsHeaderButtonStyle())
        }
        GldsHeaderCircleButton(icon: "IconRefresh", label: "새로고침", loading: store.combatClearsLoading,
                               tint: heroTint18(p), fill: pastHero ? nil : GldsHeader18.heroFill) {
            store.refreshCombatClears(force: true)
        }
        .disabled(store.combatClearsLoading)
    }

    // ── 본문 ──

    /// 파스텔 위에 얹는 글자색 — 게임색을 검정 쪽으로 눌러 같은 계열을 유지한다(지출 상세 히어로와 같은 값).
    private func ink(_ m: CombatModeClears) -> Color { Color(argb64: m.gameColor).mix(with: .black, by: 0.62) }

    private func content(_ p: Pick, topInset: CGFloat) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                hero(p, topInset: topInset)
                // 히어로 바로 아래엔 띠를 두지 않는다 — 히어로의 둥근 아래 모서리가 회색 띠 위에 떠 보인다.
                modeChips(p)
                // 미도전 모드는 히어로의 안내 한 줄로 끝난다 — 편성 섹션 없음.
                if p.mode.emptyNote.isEmpty { lineupSection(p) }
            }
        }
        .scrollIndicators(.hidden)
        // 히어로 색이 상태바까지 이어지도록 스크롤 영역을 위로 올린다. 히어로가 `topInset` 만큼 스스로 내려간다.
        .ignoresSafeArea(.container, edges: .top)
        // 히어로 하단이 바 아래로 사라지는 순간을 경계로 삼는다(지출 상세와 같다).
        // 결정(11/29): 맨 위를 벗어나는 순간(scroll > 0)으로 앞당긴다 — 히어로 위로 본문이 올라오며 헤더 버튼과 겹쳐 보였다(Android 와 같다).
        .onScrollGeometryChange(for: Bool.self) { geo in
            geo.contentOffset.y + geo.contentInsets.top > 0
        } action: { _, newValue in
            pastHero = newValue
        }
    }

    /// 히어로 — 모드 · 시즌 → 큰 값(값 한 모양) → 보조 줄 → 이 시즌 가장 많이 쓴 캐릭터.
    private func hero(_ p: Pick, topInset: CGFloat) -> some View {
        let base = Color(argb64: p.mode.gameColor)
        let ink = self.ink(p.mode)
        let logic = CombatClearLogic.shared
        let roster = Array(p.clear.roster.prefix(6))
        return VStack(alignment: .leading, spacing: 0) {
            Text(logic.heroLabel(clear: p.clear))
                .font(.pretendard(size: 13, weight: .bold)).foregroundStyle(ink.opacity(0.72)).lineLimit(1)
            if !p.mode.emptyNote.isEmpty {
                // 미도전 — 큰 값 자리에 안내 한 줄(27.60.0 시안 밖 기본값). 주력 줄도 없다.
                Text(p.mode.emptyNote)
                    .font(.pretendard(size: 17, weight: .bold)).foregroundStyle(ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 6)
            } else {
                let value = logic.value(clear: p.clear)
                // 점수 모드인데 점수가 안 왔으면 큰 값 자리 없이 라벨 · 보조만(「★0」을 그리지 않는다, Android 와 같다).
                if !value.value.isEmpty {
                    ClearValueView(value: value, color: ink, big: true).padding(.top, 6)
                }
                Text(logic.heroSub(clear: p.clear))
                    .font(.pretendard(size: 13)).foregroundStyle(ink.opacity(0.72))
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, value.value.isEmpty ? 6 : 4)
                if !roster.isEmpty {
                    Text(logic.rosterTitle(clear: p.clear))
                        .font(.pretendard(size: 13, weight: .bold)).foregroundStyle(ink.opacity(0.72))
                        .padding(.top, 18)
                    // 6칸 고정 — 적게 쓴 시즌도 초상이 같은 자리에 선다(Android 와 같다).
                    HStack(alignment: .top, spacing: 0) {
                        ForEach(0..<6, id: \.self) { i in
                            Group {
                                if i < roster.count { HeroAvatar(avatar: roster[i], ink: ink) } else { Color.clear.frame(height: 1) }
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                    // 머리 → 링 8(원까지 10) — 시안 .mrow margin-top 10 은 원 기준이고 링 2 는 바깥이다(Android 와 같다).
                    .padding(.top, 8)
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.bottom, 22)
        // 상태바(topInset) 아래에서 시작한다 — 지출 상세 히어로와 같은 값. iOS 18 아이폰은 GLDS 헤더(64) 아래 12(Android 와 같다).
        .padding(.top, GldsHeader18.isActive ? topInset + GldsHeader18.pageHeight + 12 : topInset + 26)
        .frame(maxWidth: .infinity, alignment: .leading)
        // `padding(.top, -800)` — 아래로 당겼을 때(바운스) 히어로 위가 드러나 흰 배경이 비치지 않게.
        .background(
            UnevenRoundedRectangle(bottomLeadingRadius: 28, bottomTrailingRadius: 28, style: .continuous)
                .fill(LinearGradient(
                    colors: [base.mix(with: .white, by: 0.80), base.mix(with: .white, by: 0.66)],
                    startPoint: .topLeading, endPoint: .bottomTrailing))
                .padding(.top, -800)
                .ignoresSafeArea(edges: .horizontal)
        )
    }

    /// 모드 칩 — 가로 스크롤 한 줄. 고른 칩은 게임색 12% 면 + 히어로 글자색. 선택이 바뀌면 그 칩이 보이게 민다.
    private func modeChips(_ p: Pick) -> some View {
        let base = Color(argb64: p.mode.gameColor)
        let ink = self.ink(p.mode)
        return ScrollViewReader { proxy in
            ScrollView(.horizontal) {
                HStack(spacing: 6) {
                    ForEach(p.modes, id: \.mode) { m in
                        GldsChip(label: m.mode, selected: m.mode == p.mode.mode, color: base, selectedContentColor: ink) {
                            selectedMode = m.mode
                        }
                        .id(m.mode)
                    }
                }
                .padding(.horizontal, 20)
            }
            .scrollIndicators(.hidden)
            // anchor 없이 — 이미 보이면 움직이지 않고, 가려졌으면 보일 만큼만 민다.
            .onChange(of: p.mode.mode) { _, new in withAnimation(.easeInOut(duration: 0.2)) { proxy.scrollTo(new) } }
        }
        .padding(.top, 16)
    }

    /// 「편성」 섹션 — 머리(+ 두 시즌이 다 있으면 시즌 탭) → 장부 줄 → 더 보기 → 안내 한 줄.
    private func lineupSection(_ p: Pick) -> some View {
        let rooms = CombatClearLogic.shared.displayRooms(clear: p.clear)
        let allKey = "\(p.key)|\(p.clear.current)"
        let visible = showAll.contains(allKey) ? rooms : Array(rooms.prefix(visibleFloors))
        // 한 모드 안에 라벨 있는 줄(전반 · 후반)이 하나라도 있으면 모든 줄이 라벨 칸 28 을 비워 초상 세로축을 맞춘다.
        let labeled = rooms.contains { !$0.secondHalf.isEmpty }
        let hasTabs = p.mode.current != nil && p.mode.previous != nil
        return GldsSection("편성") {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(visible.enumerated()), id: \.offset) { _, room in
                    LedgerRow(room: room, season: p.clear.season, labeled: labeled)
                }
                if visible.count < rooms.count {
                    // 버튼 글자 시작선을 방 이름 시작선에 맞춘다 — 버튼 좌우 여백 12 만큼 왼쪽으로 당긴다.
                    GldsButton(title: CombatClearLogic.shared.moreLabel(mode: p.mode.mode, remaining: Int32(rooms.count - visible.count)),
                               variant: .text, size: .xs, fullWidth: false) {
                        withAnimation(.easeInOut(duration: 0.2)) { _ = showAll.insert(allKey) }
                    }
                    .padding(.top, 4)
                    .offset(x: -12)
                }
                // 편성 상세가 안 오는 층(시유 방어전 1~3층) 안내 — 목록에서 말없이 빠지면 누락처럼 보인다.
                if !p.clear.note.isEmpty {
                    GldsHairline()
                    Text(p.clear.note)
                        .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 12)
                }
            }
        } trailing: {
            if hasTabs {
                // GLDS 탭 — Android SeasonSegment 와 같은 168 폭.
                GldsTabs(labels: ["이번 시즌", "지난 시즌"], selection: Binding(
                    get: { showPrevious.contains(p.key) ? 1 : 0 },
                    set: { if $0 == 1 { showPrevious.insert(p.key) } else { showPrevious.remove(p.key) } }
                ))
                .frame(width: 168)
            }
        }
    }
}

/// 값 한 모양 — [별 아이콘] V [/D]. 히어로(32 · 별 24 칸)와 장부(15 · 별 14 칸)가 같이 쓴다(Android ValueRow).
private struct ClearValueView: View {
    let value: ClearValue
    let color: Color
    let big: Bool

    var body: some View {
        HStack(alignment: .center, spacing: big ? 6 : 3) {
            if value.star {
                // Android Material Star 24/14 칸의 별 크기(약 20/12)에 맞춘다.
                Image(systemName: "star.fill")
                    .resizable().scaledToFit()
                    .frame(width: big ? 20 : 12, height: big ? 20 : 12)
                    .foregroundStyle(starGold)
            }
            HStack(alignment: .firstTextBaseline, spacing: big ? 4 : 0) {
                Text(value.value)
                    .font(.pretendard(size: big ? 32 : 15, weight: big ? .black : .bold))
                    .tracking(big ? -0.5 : 0)
                    .foregroundStyle(color)
                    .lineLimit(1)
                if !value.of.isEmpty {
                    Text(value.of)
                        .font(.pretendard(size: big ? 17 : 13, weight: big ? .bold : .medium))
                        .foregroundStyle(big ? color.opacity(0.55) : GLGColor.textSecondary)
                        .lineLimit(1)
                        .fixedSize()
                }
            }
        }
        // 아이콘엔 설명을 달지 않는다 — 숫자만 읽히면 무엇의 개수인지 알 수 없어 한 덩어리로 읽힌다.
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(value.star
            ? (value.of.isEmpty ? "별 \(value.value)" : "별 \(value.value) / \(value.of.dropFirst())")
            : value.value)
    }
}

/// 히어로 주력 초상 — 44 · 흰 72% 면 · 흰 링 2 + 이름 12 ink.
private struct HeroAvatar: View {
    let avatar: CombatAvatar
    let ink: Color

    var body: some View {
        VStack(spacing: 4) {
            GLGRemoteImage(url: URL(string: avatar.iconUrl), side: 44) { Color.clear }
                .frame(width: 44, height: 44)
                .background(Circle().fill(Color.white.opacity(0.72)))
                .clipShape(Circle())
                // 링은 원 바깥 2 — 링까지 48 칸, 이름은 원에서 6 아래(링 2 + 4).
                .padding(2)
                .background(Circle().fill(Color.white.opacity(0.9)))
            if !avatar.name.isEmpty {
                Text(avatar.name)
                    // 최대 2줄 · 가운데(11/29, Android 와 같다) — 1줄 말줄임은 「은랑 LV....」처럼 이름을 잘랐다.
                    // 3줄 넘는 이름만 2줄에서 말줄임(안전장치). 줄 수가 달라도 HStack(.top) 이라 초상은 같은 자리.
                    .font(.pretendard(size: 12)).foregroundStyle(ink)
                    .lineLimit(2).multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 2)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// 장부 한 줄 — 타이틀 줄 [방 이름 6 보조(스타라이즈 · 시각/점수) … 값] → 10 → 편성들(전체 폭). 위에 헤어라인.
private struct LedgerRow: View {
    let room: CombatRoom
    let season: String
    let labeled: Bool

    var body: some View {
        let value = CombatClearLogic.shared.roomValue(room: room)
        let meta = CombatClearLogic.shared.roomMeta(room: room, season: season)
        let split = !room.secondHalf.isEmpty
        // 두 줄의 초상 칸 수를 맞춘다 — 화폐전쟁 앞줄 4 · 뒷줄 5 도 세로로 줄이 선다.
        let slots = max(room.firstHalf.filter { !$0.isBuddy }.count, room.secondHalf.filter { !$0.isBuddy }.count)
        VStack(spacing: 0) {
            GldsHairline()
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center, spacing: 12) {
                    // 값은 줄지 않는다(fixedSize) — 남은 폭은 이름이 먼저 갖고(layoutPriority 1) 보조가 먼저 줄어든다(Android 와 같다).
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        // 시즌명 접두 · 스타라이즈 꼬리만 뗀다 — 규칙은 Shared CombatClearLogic.roomLabel.
                        Text(CombatClearLogic.shared.roomLabel(name: room.name, season: season))
                            .font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                            .lineLimit(1)
                            .layoutPriority(1)
                        if !meta.isEmpty {
                            Text(meta)
                                .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    if !value.value.isEmpty {
                        ClearValueView(value: value, color: GLGColor.textPrimary, big: false).fixedSize()
                    }
                }
                // 편성은 늘 펼친다 — "누구로 깼는지"가 이 화면의 전부라 접어 두면 한 번 더 눌러야 보였다.
                VStack(spacing: 10) {
                    // 한 편성뿐인 모드(현실 속 환상극)는 라벨이 없다 — '전반' 이 붙으면 후반이 빠진 것처럼 읽힌다.
                    TeamRow(label: split ? room.firstLabel : nil, reserveLabel: labeled, team: room.firstHalf, slots: slots)
                    if split { TeamRow(label: room.secondLabel, reserveLabel: labeled, team: room.secondHalf, slots: slots) }
                }
                .frame(maxWidth: .infinity)
            }
            .padding(.vertical, 14)
        }
    }
}

/// 편성 한 줄 — [라벨 칸 28] + 초상 칸(균등 폭).
/// 젠레스 뱅부는 **세로 구분선 뒤**에 따로 둔다(9/30) — 요원과 같은 줄에 섞이면 네 번째 요원처럼 읽혔다.
/// 칸은 **모두 같은 폭**(요원 · 뱅부) — 구분선은 1pt 라 간격을 흐트러뜨리지 않는다(Android 와 같다).
private struct TeamRow: View {
    let label: String?
    let reserveLabel: Bool
    let team: [CombatAvatar]
    let slots: Int

    var body: some View {
        let agents = team.filter { !$0.isBuddy }
        if !team.isEmpty {
            HStack(alignment: .top, spacing: 0) {
                if reserveLabel {
                    Text(label ?? "")
                        .font(.pretendard(size: 12, weight: .bold)).foregroundStyle(GLGColor.textSecondary)
                        .lineLimit(1)
                        .frame(width: 28, height: 36, alignment: .leading)
                }
                ForEach(0..<slots, id: \.self) { i in
                    Group {
                        if i < agents.count { Portrait(avatar: agents[i]) } else { Color.clear.frame(height: 1) }
                    }
                    .frame(maxWidth: .infinity)
                }
                if let buddy = team.first(where: { $0.isBuddy }) {
                    // 세로선 1 × 20 — 초상 36 의 가운데(위 8).
                    Rectangle().fill(Color(hex: 0xFFE3E5EA)).frame(width: 1, height: 20).padding(.top, 8)
                    Portrait(avatar: buddy).frame(maxWidth: .infinity)
                }
            }
        }
    }
}

/// 초상 하나 — 원 36(#F7F8FA · 테두리 1 #EEF0F2) + 이름 12(위 4). 뱅부는 둥근 사각 36 · 반경 10.
/// 이름이 이 화면의 요점이라 보조색이 아니라 본문색으로. HoYoLAB 이 이름을 안 주면(캐시 미보유) 아이콘만 남는다.
private struct Portrait: View {
    let avatar: CombatAvatar

    var body: some View {
        VStack(spacing: 4) {
            if avatar.isBuddy {
                GLGRemoteImage(url: URL(string: avatar.iconUrl), side: 36) { Color.gray.opacity(0.15) }
                    .frame(width: 36, height: 36)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            } else {
                GLGRemoteImage(url: URL(string: avatar.iconUrl), side: 36) { Color.clear }
                    .frame(width: 36, height: 36)
                    .background(portraitFill)
                    .clipShape(Circle())
                    .overlay(Circle().strokeBorder(gldsHairColor, lineWidth: 1))
            }
            if !avatar.name.isEmpty {
                Text(avatar.name)
                    // 최대 2줄 · 가운데(11/29, Android 와 같다) — 1줄 말줄임은 「에이언즈…」처럼 이름을 잘랐다.
                    // 3줄 넘는 이름만 2줄에서 말줄임(안전장치). 줄 수가 달라도 TeamRow HStack(.top) 이라 초상은 같은 자리.
                    .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textPrimary)
                    .lineLimit(2).multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 2)
            }
        }
    }
}

/// 엔드콘텐츠 첫 로딩 스켈레톤 — 예전 모드 카드(게임 칩 · 모드명 · 점수 · 주력 6명 · 층 줄 2개)와 같은 뼈대 2장.
/// 새 구조(히어로 · 칩 · 장부)의 로딩 시안이 없어 예전 모양 그대로 둔다(27.60.0). Android `CombatClearSkeleton` 과 같다.
private struct CombatClearSkeleton: View {
    var body: some View {
        GLGShimmerClock {
            // 카드 없이 섹션 둘 + GiBand(10/1) — 실물 모드 섹션과 같은 여백.
            VStack(spacing: 0) {
                ForEach(0..<2, id: \.self) { i in
                    if i > 0 { GiBand() }
                    GiPageSection {
                        VStack(alignment: .leading, spacing: 0) {
                            HStack(spacing: 8) {
                                GLGSkeleton().frame(width: 40, height: 18)
                                GLGSkeleton().frame(width: 110, height: 16)
                            }
                            GLGSkeleton().frame(width: 180, height: 22).padding(.top, 12)
                            GLGSkeleton().frame(width: 64, height: 10).padding(.top, 14)
                            HStack(spacing: 6) {
                                ForEach(0..<6, id: \.self) { _ in
                                    VStack(spacing: 5) {
                                        GLGSkeleton(cornerRadius: 22).frame(width: 44, height: 44)
                                        GLGSkeleton().frame(height: 9)
                                    }
                                    .frame(maxWidth: .infinity)
                                }
                            }
                            .padding(.top, 8)
                            ForEach(0..<2, id: \.self) { _ in
                                HStack {
                                    GLGSkeleton().frame(width: 90, height: 14)
                                    Spacer()
                                    GLGSkeleton().frame(width: 44, height: 18)
                                }
                                .padding(.top, 14)
                            }
                        }
                    }
                }
            }
        }
    }
}
