import SwiftUI
import Shared

// ════════════════════════════════════════════════════════════════════════════
// HoYoLAB 뽑기 기록(스타레일 도약 · 젠레스 변조) — 가챠 효율 리포트 맨 위 진입 행에서 들어온다.
// 현재 천장 → 띠 → 배너 종류 칩 · 통계 · 5성(S급) 기록 · 배너 회차 → (젠레스) 띠 → 보유 재화.
// 값 · 글자 · 갈래는 전부 Shared HoyoGachaLogic 이 만든다. Android `HoyoGachaPage.kt` 와 같은 값 · 같은 구성.
// (Kotlin 화면 값 타입 이름이 `HoyoGachaView` 라 이 뷰는 `HoyoGachaPage` 다.)
// ════════════════════════════════════════════════════════════════════════════

private let barTrack = Color(hex: 0xFFEDEFF3)
private let portraitFill = Color(hex: 0xFFF7F8FA)
/// 기록 · 배너 회차를 처음 보여 줄 줄 수 — 나머지는 「N개 더 보기」 뒤로.
private let visibleRows = 5

struct HoyoGachaPage: View {
    let store: SpendingStore
    /// nil = 첫 게임(고른 게임의 UID 가 사라져도 첫 게임).
    @State private var selectedGame: String?
    @State private var showLink = false

    var body: some View {
        let games = HoyoGachaLogic.shared.games(config: store.hoyolabConfig)
        let game = selectedGame.flatMap { games.contains($0) ? $0 : nil } ?? games.first
        let state = game.flatMap { store.hoyoGachaStates[$0] }
        let screen = HoyoGachaLogic.shared.screen(config: store.hoyolabConfig, state: state)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) { content(screen, game: game, state: state) }
                .glgReadableWidth(640)
        }
        .scrollIndicators(.hidden)
        .background(Color.white)
        .glgPageTitle("뽑기 기록")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { toolbarItems(games: games, game: game, screen: screen, loading: state?.loading ?? false) }
        // 들어올 때 기기 캐시부터 채운다 — 첫 프레임에 스켈레톤이 비치지 않게(Android remember { seedHoyoGacha() } 와 같다).
        .onAppear { store.seedHoyoGacha() }
        // 지금 고른 게임만 받는다 — 게임 · UID · 이메일 쿠키가 바뀌면 다시(30분 안엔 캐시). Android LaunchedEffect 와 같은 키.
        .task(id: refreshKey(game)) { if let game { store.refreshHoyoGacha(game) } }
        .navigationDestination(isPresented: $showLink) { HoyolabLinkView(store: store) { showLink = false } }
    }

    private func refreshKey(_ game: String?) -> String {
        guard let game else { return "" }
        let uid = store.hoyolabConfig.uidByGame[game] ?? ""
        return "\(game)|\(uid)|\(store.hoyolabConfig.webCookie.isEmpty ? 0 : 1)"
    }

    private func shortName(_ g: String) -> String { GameData.shared.byNameOrNull(name: g)?.shortName ?? g }

    // ── 헤더 ──

    /// 게임 메뉴(UID 있는 게임이 둘일 때만) + 새로고침(미연동이면 숨김). 엔드콘텐츠 헤더와 같은 방식.
    @ToolbarContentBuilder
    private func toolbarItems(games: [String], game: String?, screen: HoyoGachaScreen, loading: Bool) -> some ToolbarContent {
        if let game, games.count > 1 {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Picker("게임 선택", selection: Binding(get: { game }, set: { selectedGame = $0 })) {
                        ForEach(games, id: \.self) { g in Text(shortName(g)).tag(g) }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(shortName(game)).font(.pretendard(size: 13, weight: .semibold))
                        Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold))
                    }
                    .foregroundStyle(GLGColor.textPrimary)
                }
                .accessibilityLabel("게임 선택 · \(shortName(game))")
            }
            // iOS 26 은 붙은 툴바 항목을 한 캡슐로 묶는다 — 스페이서로 갈라 메뉴 · 새로고침을 따로 세운다(엔드콘텐츠와 같다).
            ToolbarSpacer(.fixed, placement: .topBarTrailing)
        }
        // 미연동 · UID 없음이면 숨긴다 — 받을 게임이 없어 눌러도 할 일이 없다(Android 와 같다).
        if screen != .unlinked && screen != .noUid {
            ToolbarItem(placement: .topBarTrailing) {
                // 아이콘과 스피너를 겹쳐 두고 보이기만 바꾼다 — 내용을 갈아 끼우면 헤더 글래스 버튼이 깜빡였다(엔드콘텐츠와 같다).
                Button { if let game { store.refreshHoyoGacha(game, force: true) } } label: {
                    ZStack {
                        GLGLineIcon("IconRefresh", label: "새로고침").opacity(loading ? 0 : 1)
                        if loading { GldsSpinner(size: 17, lineWidth: 2) }
                    }
                }
                .disabled(game == nil || loading)
                .accessibilityLabel("새로고침")
            }
        }
    }

    // ── 본문 ──

    @ViewBuilder
    private func content(_ screen: HoyoGachaScreen, game: String?, state: HoyoGachaState?) -> some View {
        switch screen {
        case .unlinked:
            stateBlock("HoYoLAB을 연동하면 뽑기 기록을 볼 수 있어요", button: "HoYoLAB 연동", variant: .inverse) { showLink = true }
        case .noUid:
            stateBlock("연동한 계정에서 스타레일 · 젠레스 UID를 찾지 못했어요")
        case .relink:
            stateBlock(HoyoGachaLogic.shared.RELINK_MESSAGE, button: "다시 연동", variant: .inverse) { showLink = true }
        case .failed:
            stateBlock(HoyoGachaLogic.shared.FAILED_MESSAGE, button: "다시 시도", variant: .secondary) {
                if let game { store.refreshHoyoGacha(game, force: true) }
            }
        case .empty:
            stateBlock("아직 뽑기 기록이 없어요")
        case .loading:
            skeleton
        case .content:
            // 게임마다 새로 세운다 — 첫 종류 · 접힘 · 칩 줄 스크롤 처음(Android rememberSaveable(game) · key(game) 과 같다).
            if let game, let view = state?.view { HoyoGachaContent(game: game, view: view, fetchedAt: state?.fetchedAt).id(game) }
        }
    }

    /// 상태 화면 공통 틀 — 제목 없는 섹션(위 40 · 아래 20) · 가운데 · 안내 13 → 10 → S 버튼.
    private func stateBlock(_ message: String, button: String? = nil, variant: GldsVariant = .secondary, action: @escaping () -> Void = {}) -> some View {
        GldsSection(top: 40, bottom: 20) {
            VStack(spacing: 10) {
                Text(message)
                    .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                if let button {
                    GldsButton(title: button, variant: variant, size: .s, fullWidth: false, action: action)
                }
            }
            .frame(maxWidth: .infinity)
        }
    }

    /// 첫 로딩 — 「현재 천장」 자리에 줄 3개(이름 90×14 · 값 44×18 · 막대 전체×6 · 보조 160×12).
    private var skeleton: some View {
        GLGShimmerClock {
            GldsSection(bottom: 8) {
                VStack(alignment: .leading, spacing: 0) {
                    GLGSkeleton().frame(width: 90, height: 20).padding(.bottom, 14)
                    ForEach(0..<3, id: \.self) { i in
                        if i > 0 { GldsHairline() }
                        VStack(alignment: .leading, spacing: 0) {
                            HStack {
                                GLGSkeleton().frame(width: 90, height: 14)
                                Spacer()
                                GLGSkeleton().frame(width: 44, height: 18)
                            }
                            GLGSkeleton().frame(height: 6).padding(.top, 10)
                            GLGSkeleton().frame(width: 160, height: 12).padding(.top, 8)
                        }
                        .padding(.vertical, 12)
                    }
                }
            }
        }
    }
}

/// 받아 둔 값이 있을 때의 본문. 게임이 바뀌면 부모가 `.id(game)` 으로 새로 세워 선택 · 펼침이 처음으로 돌아간다.
private struct HoyoGachaContent: View {
    let game: String
    let view: HoyoGachaView
    /// 받은 시각(epoch ms) — 「현재 천장」 옆 「N분 전 기준」.
    let fetchedAt: KotlinLong?
    /// 분마다 다시 센다(Android `rememberStageNow`).
    @State private var now: Int64 = nowMs()
    /// 고른 배너 종류 이름 — nil 이거나 사라졌으면 첫 종류.
    @State private var selectedKind: String?
    /// 펼친 목록(키 = 게임|종류|records · banners). 종류가 바뀌면 비운다(Android rememberSaveable(game, kind) 와 같다).
    @State private var expanded: Set<String> = []

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            GldsSection("현재 천장", bottom: 8) {
                VStack(spacing: 0) {
                    ForEach(Array(view.pity.enumerated()), id: \.offset) { i, row in
                        if i > 0 { GldsHairline() }
                        PityRowView(row: row)
                    }
                }
            } trailing: {
                // 받은 시각 — 30분 캐시라 옛 값일 수 있어 단다. 비면 그리지 않는다.
                let fetched = HoyoGachaLogic.shared.fetchedLabel(fetchedAt: fetchedAt, now: now)
                if !fetched.isEmpty {
                    Text(fetched).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).monospacedDigit().lineLimit(1)
                }
            }
            if let kind = currentKind {
                GldsBand()
                kindGroup(kind)
            }
            if !view.wallet.isEmpty {
                GldsBand()
                GldsSection("보유 재화") {
                    let pairs = stride(from: 0, to: view.wallet.count, by: 2).map { Array(view.wallet[$0..<min($0 + 2, view.wallet.count)]) }
                    VStack(alignment: .leading, spacing: 16) {
                        ForEach(Array(pairs.enumerated()), id: \.offset) { _, pair in
                            HStack(alignment: .top, spacing: 12) {
                                ForEach(Array(pair.enumerated()), id: \.offset) { _, s in StatCell(stat: s) }
                                if pair.count == 1 { Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
                            }
                        }
                    }
                }
            }
        }
        .onChange(of: currentKind?.name) { expanded = [] }
        .hoyolandNowTicker($now)
    }

    private var currentKind: GachaKindBlock? {
        view.kinds.first { $0.name == selectedKind } ?? view.kinds.first
    }

    /// 배너 종류 묶음 — 칩(종류가 둘 이상일 때) → 통계 3열 → 안내 → 5성 · S급 기록 → 배너 회차.
    @ViewBuilder
    private func kindGroup(_ kind: GachaKindBlock) -> some View {
        let multi = view.kinds.count > 1
        if multi { kindChips(kind) }
        // 3칸 고정 — 통계가 둘(상시)이어도 열 위치가 같다.
        HStack(alignment: .top, spacing: 12) {
            ForEach(0..<3, id: \.self) { i in
                if i < kind.stats.count { StatCell(stat: kind.stats[i]) } else { Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, multi ? 16 : 22)
        if !kind.notice.isEmpty {
            Text(kind.notice)
                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                .padding(.horizontal, 20).padding(.top, 12)
        }
        let recordsKey = "\(game)|\(kind.name)|records"
        let bannersKey = "\(game)|\(kind.name)|banners"
        let records = expanded.contains(recordsKey) ? kind.records : Array(kind.records.prefix(visibleRows))
        let banners = expanded.contains(bannersKey) ? kind.banners : Array(kind.banners.prefix(visibleRows))
        if !kind.records.isEmpty {
            listHead(kind.recordTitle)
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(records.enumerated()), id: \.offset) { i, r in
                    if i > 0 { GldsHairline().padding(.leading, 48) }
                    PullRowView(row: r)
                }
                if records.count < kind.records.count { more(kind.records.count - records.count, nameStart: 48, key: recordsKey) }
            }
            .padding(.horizontal, 20)
        }
        if !kind.banners.isEmpty {
            listHead("배너 회차")
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(banners.enumerated()), id: \.offset) { i, b in
                    if i > 0 { GldsHairline() }
                    BannerRowView(row: b)
                }
                if banners.count < kind.banners.count { more(kind.banners.count - banners.count, nameStart: 0, key: bannersKey) }
            }
            .padding(.horizontal, 20)
        }
        // 묶음 아래 여백 — 줄로 끝나면 8, 「더 보기」 · 통계 · 안내로 끝나면 20(Android 와 같은 판정: 마지막으로 그린 것 기준).
        let endsWithRow = !kind.banners.isEmpty ? banners.count == kind.banners.count
            : !kind.records.isEmpty && records.count == kind.records.count
        Color.clear.frame(height: endsWithRow ? 8 : 20)
    }

    /// 배너 종류 칩 — 가로 스크롤 한 줄(위 22 · 시작/끝 20 · 사이 6). 고르면 그 칩이 보이게 민다.
    private func kindChips(_ kind: GachaKindBlock) -> some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal) {
                HStack(spacing: 6) {
                    ForEach(view.kinds, id: \.name) { k in
                        GldsChip(label: k.name, selected: k.name == kind.name) { selectedKind = k.name }
                            .id(k.name)
                    }
                }
                .padding(.horizontal, 20)
            }
            .scrollIndicators(.hidden)
            // anchor 없이 — 이미 보이면 움직이지 않고, 가려졌으면 보일 만큼만 민다(엔드콘텐츠 칩과 같다).
            .onChange(of: kind.name) { _, new in withAnimation(.easeInOut(duration: 0.2)) { proxy.scrollTo(new) } }
        }
        .padding(.top, 22)
    }

    /// 목록 머리 — 헤어라인(좌우 20 안, 위 20) → 제목 17 Bold(위 22 · 아래 12).
    private func listHead(_ title: String) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            GldsHairline(inset: 20).padding(.top, 20)
            Text(title)
                .font(.pretendard(size: 17, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                .padding(.horizontal, 20).padding(.top, 22).padding(.bottom, 12)
        }
    }

    /// 「N개 더 보기」(위 4) — 글자 시작선을 이름 시작선(nameStart)에 맞춘다(버튼 좌우 여백 12 만큼 당긴다).
    private func more(_ remaining: Int, nameStart: CGFloat, key: String) -> some View {
        GldsButton(title: "\(remaining)개 더 보기", variant: .text, size: .xs, fullWidth: false) {
            withAnimation(.easeInOut(duration: 0.2)) { _ = expanded.insert(key) }
        }
        .padding(.top, 4)
        .offset(x: nameStart - 12)
    }
}

/// 「현재 천장」 한 줄 — 이름(+ 다음 픽업 확정) · N / 최대 → 막대 → 보조.
private struct PityRowView: View {
    let row: GachaPityRow
    @Environment(\.glgAccent) private var accent

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 0) {
                Text(row.name).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                if row.guaranteed {
                    GldsBadge(label: "다음 픽업 확정", tone: .accent).padding(.leading, 6)
                }
                Spacer(minLength: 8)
                (Text(row.current).font(.pretendard(size: 15, weight: .bold)).foregroundColor(GLGColor.textPrimary)
                 + Text(" / \(row.max)").font(.pretendard(size: 13, weight: .medium)).foregroundColor(GLGColor.textSecondary))
                    .monospacedDigit()
            }
            // 채움은 강조색 하나 — 천장이 차도 색을 바꾸지 않는다.
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(barTrack)
                    Capsule().fill(accent.primary).frame(width: geo.size.width * CGFloat(row.progress))
                }
            }
            .frame(height: 6)
            .padding(.top, 10)
            if !row.note.isEmpty {
                Text(row.note)
                    .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).monospacedDigit()
                    .padding(.top, 8)
            }
        }
        .padding(.vertical, 12)
    }
}

/// 값 15 Bold / 2 / 라벨 12 — 통계 3열 · 보유 재화 칸. 면 없음 · 왼쪽 정렬.
private struct StatCell: View {
    let stat: GachaStat

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(stat.value).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary).monospacedDigit()
            Text(stat.label).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// 5성 · S급 기록 한 줄 — 초상 38 → 10 → 이름 14 Bold(+ 배지) · 오른쪽 N회 / 날짜.
private struct PullRowView: View {
    let row: GachaPullRow

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            // 아이콘을 받기 전 · 없거나 못 받으면 실루엣 17(무기는 별) — Android 와 같다.
            GLGRemoteImage(url: URL(string: row.iconUrl), side: 38) {
                Image(systemName: row.weapon ? "star.fill" : "person.fill")
                    .font(.system(size: 17)).foregroundStyle(GLGColor.textSecondary)
            }
            .frame(width: 38, height: 38)
            .background(portraitFill)
            .clipShape(Circle())
            VStack(alignment: .leading, spacing: 6) {
                Text(row.name).font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    .frame(minHeight: 20, alignment: .leading)
                if !row.badge.isEmpty { GldsBadge(label: row.badge) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 10)
            VStack(alignment: .trailing, spacing: 2) {
                Text(row.count).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary).monospacedDigit()
                    .frame(minHeight: 22)
                if !row.date.isEmpty {
                    Text(row.date).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).monospacedDigit()
                }
            }
            .padding(.leading, 12)
        }
        .padding(.vertical, 12)
        .accessibilityElement(children: .combine)
    }
}

/// 배너 회차 한 줄 — 이름 14 Bold / 2 / 부제 12 · 오른쪽 15 Bold / 2 / 12. 아이콘 없음.
private struct BannerRowView: View {
    let row: GachaBannerRow

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(row.title).font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    .frame(minHeight: 20, alignment: .leading)
                if !row.subtitle.isEmpty {
                    Text(row.subtitle).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).monospacedDigit()
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .trailing, spacing: 2) {
                Text(row.value).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary).monospacedDigit()
                    .frame(minHeight: 22)
                if !row.caption.isEmpty {
                    Text(row.caption).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).monospacedDigit()
                }
            }
        }
        .padding(.vertical, 12)
        .accessibilityElement(children: .combine)
    }
}
