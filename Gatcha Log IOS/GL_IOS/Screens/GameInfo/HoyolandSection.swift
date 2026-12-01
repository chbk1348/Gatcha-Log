import SwiftUI
import Shared

// ── 호요랜드(호요버스 한국 오프라인 행사) ─────────────────────────────────────
// 일정·장소·참여 게임·프로그램이 모두 확정됐고 **예매만 미공개**다.
// 내용은 전부 shared 의 HoyolandEvent 에서 온다(원격 hoyoland_v2.json → 실패 시 번들 폴백) —
// 이 파일에는 표시 규격만 둔다. Android 대응 = HoyolandSection.kt.

/// 네이버 지도가 안 열릴 때 폴백 — 문자열이 URL 로 안 서면 이 값도 nil 이라 링크를 아예 안 만든다.
private func hoyoURL(_ raw: String) -> URL? { glgSafeURL(raw) }

/// 예매 앱을 바로 여는 주소 — 공유 코드가 **아는 스킴만** 남긴다(`SafeUrl.appScheme`). 그 밖의 값은 nil 이라 웹 주소로 간다.
private func hoyoAppURL(_ raw: String) -> URL? {
    let s = SafeUrl.shared.appScheme(raw: raw)
    return s.isEmpty ? nil : URL(string: s)
}

/// 원격에서 온 주소(운영 공지 · 호요랜드 · 뉴스)를 열 때 쓰는 문 — **https 만** 통과시킨다(27.51.1).
/// `tel:` · `itms-services:` · 남의 앱 딥링크가 설정 한 줄로 열리지 않게 한다. 판정은 Android 와 같은 공유 코드다.
func glgSafeURL(_ raw: String) -> URL? {
    let s = SafeUrl.shared.https(raw: raw)
    return s.isEmpty ? nil : URL(string: s)
}

/**
 화면이 쓸 행사 정보를 채우는 공통 뒤처리 — 첫 프레임은 캐시/번들값으로 즉시 그리고,
 원격 갱신이 끝나면 갈아 끼운다.

 스토어를 따로 두지 않는다. 중복 호출은 `HoyolandApi` 의 **프로세스 캐시**가 이미 막으므로
 (두 번째 화면부터는 네트워크를 안 탄다), Swift 쪽에 같은 캐시를 한 겹 더 쌓을 이유가 없다.
 로딩 스켈레톤도 두지 않는다 — 폴백이 **항상 유효한 확정 정보**라 빈 상태가 존재하지 않는다.
 */
extension View {
    /// (시간표 페이지도 진입할 때 같은 갱신을 하므로 파일 밖에서도 쓴다)
    /// `enabled` 가 false 면 아무것도 읽지 않는다 — 지난 회차(보관본)를 그리는 화면은 지금 회차로 덮이면 안 된다.
    func loadHoyoland(into event: Binding<HoyolandEvent>, enabled: Bool = true) -> some View {
        modifier(HoyolandAutoLoad(event: event, enabled: enabled))
    }

    /// 조건부 당겨서 새로고침 — 꺼져 있으면 스피너째 세우지 않는다(지난 회차 상세).
    @ViewBuilder func hoyolandRefreshable(_ enabled: Bool, _ action: @escaping @MainActor @Sendable () async -> Void) -> some View {
        if enabled { refreshable { await action() } } else { self }
    }
}

/**
 지난 회차 상세 — 보관본을 받아 [HoyolandDetailView] 를 읽기 전용으로 그린다. (Android `HoyolandArchivePage` 와 같다)

 보관본은 번들에 없다(회차 하나가 수십 KB) — 받는 동안과 못 받았을 때의 자리를 여기서 맡는다.
 한 번 받으면 `HoyolandApi` 가 들고 있어 다시 열 때는 바로 선다.
 */
struct HoyolandArchiveView: View {
    var store: SpendingStore
    /// 회차 키("2026").
    let key: String
    @State private var event: HoyolandEvent? = nil
    @State private var failed = false
    @State private var attempt = 0

    var body: some View {
        Group {
            if let event {
                HoyolandDetailView(store: store, archive: event)
            } else {
                // 받는 중 · 실패 — 클리어 편성의 실패 안내와 같은 모양(글 13 + 다시 시도).
                VStack(spacing: 10) {
                    Text(failed ? "불러오지 못했어요" : "불러오는 중이에요")
                        .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                    if failed {
                        GldsButton(title: "다시 시도", variant: .secondary, size: .s, fullWidth: false) { attempt += 1 }
                    }
                }
                .padding(32)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                .background(Color.white)
                .glgPageTitle("호요랜드 \(key)")
                .navigationBarTitleDisplayMode(.inline)
            }
        }
        .task(id: attempt) {
            failed = false
            if let loaded = try? await HoyolandApi.shared.loadArchive(key: key) { event = loaded } else { failed = true }
        }
    }
}

// ── 넓은 창(iPad) — 호요랜드 상세와 하위 페이지가 **같은 선**에서 두 열로 갈린다 ────────

/// 이 폭부터 두 열. 열마다 iPhone 한 장(370 남짓)은 나와야 가르는 의미가 있다.
let HoyolandWideMinWidth: CGFloat = 760
/// 두 열일 때 내용 최대폭 — 720 에 두 열을 세우면 열이 iPhone 보다 좁아진다.
/// 1120 은 iPad 13" 가로에서도 양옆에 여백이 남는 선이다.
let HoyolandWideMaxWidth: CGFloat = 1120

extension View {
    /**
     페이지 폭을 재서 두 열로 가를지 [wide] 에 돌려준다 — 페이지 **루트**(스크롤 바깥)에 붙인다.

     판정은 사이즈 클래스가 아니라 **실제 폭**이다(→ [glgIsSplit]). iPadOS 26 자유 창에서는
     창을 줄여도 `.regular` 로 남을 수 있어서, 그때는 한 열로 접혀야 한다.
     */
    func hoyolandWide(_ wide: Binding<Bool>) -> some View {
        modifier(HoyolandWideReader(wide: wide))
    }
}

private struct HoyolandWideReader: ViewModifier {
    @Binding var wide: Bool
    @Environment(\.horizontalSizeClass) private var hSize
    @State private var width: CGFloat = 0

    func body(content: Content) -> some View {
        content
            // 재는 것은 루트 폭이라 안쪽이 두 열로 바뀌어도 이 값은 그대로다 — 되먹임이 없다.
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
            .onChange(of: glgIsSplit(width: width, sizeClass: hSize, minSplitWidth: HoyolandWideMinWidth),
                      initial: true) { _, now in wide = now }
    }
}

/**
 진입할 때 + **앱으로 돌아올 때마다** 다시 묻는다.

 `task {}` 하나로 두면 최초 1회로 끝인데, 홈 배너는 앱을 켜 두는 내내 살아 있어 어드민에서
 값을 고쳐도 재실행 전까지 옛 값을 보여줬다(2026-09-13 확인 — 장소의 '(실내)' 표기).
 Android 는 같은 이유로 ON_RESUME 마다 다시 묻는다(`rememberHoyolandEvent`).

 매번 네트워크를 타지는 않는다 — `HoyolandApi.load` 가 15초 캐시로 막는다. 여기서 하는 일은
 값을 다시 **묻는 것**뿐이다.
 */
private struct HoyolandAutoLoad: ViewModifier {
    @Binding var event: HoyolandEvent
    var enabled: Bool = true
    @Environment(\.scenePhase) private var scenePhase

    func body(content: Content) -> some View {
        content
            .task { await reload() }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { Task { await reload() } }
            }
    }

    private func reload() async {
        guard enabled else { return }
        if let fresh = try? await HoyolandApi.shared.load(force: false) { event = fresh }
    }
}

/// 호요랜드 하위 페이지 — 게임정보 탭 바로가기가 상세를 거치지 않고 곧장 연다. (Android `HoyolandSub` 대응)
enum HoyolandSubPage: Hashable { case none, stage, goods, booth, food, map }

/**
 게임정보 탭 요약 섹션 — 「오늘 할 일」 바로 밑(12/1 개편, 시안 「호요랜드 섹션」 · Mia 규격).

 머리: 회차명(「호요랜드 2026」) + 「전체 보기」 → 상세. 히어로 덩이: 상세 히어로와 같은 부품([HoyolandHero])을
 섹션 크기(큰 숫자 40)로 — 누르지 않는다. 행동 덩이(헤어라인 아래): 개막 전은 예매 줄 + 바로가기 4칸, 진행 중은 바로가기 4칸.
 종료 · 일정 미정은 히어로 덩이로 끝난다. 입장권 면 · 절취선 · 게임 칩 · 비시즌 한 줄은 걷었다(12/1).
 Android `HoyolandSection` 과 같은 값.
 */
struct HoyolandSection: View {
    var onOpen: (HoyolandSubPage) -> Void = { _ in }
    /// 내 입장권 — 개막 전 「내 입장」 · 진행 중 「오늘 입장」 줄이 읽는다(상세와 같은 줄).
    var entry: Shared.HoyolandEntry = Shared.HoyolandEntry(groups: [:])
    @Environment(\.glgAccent) private var accent
    @Environment(\.openURL) private var openURL
    @State private var event: HoyolandEvent = HoyolandApi.shared.current
    /// 지금 시각 — 상세와 같은 분 경계 틱(남은 분 · 진행 막대 · 단계 전환).
    @State private var now: Int64 = nowMs()

    var body: some View {
        let e = event
        GldsSection(e.detailTitle) {
            HoyolandHero(e: e, entry: entry, now: now, scale: .section)
            actions(e)
        } trailing: {
            seeAll
        }
        .loadHoyoland(into: $event)
        .hoyolandNowTicker($now)
    }

    /// 섹션 머리 오른쪽 액션 — 공용 `SectionSeeAllButton`(12/1 — 게임 일정 섹션도 같은 부품).
    private var seeAll: some View {
        SectionSeeAllButton { onOpen(.none) }
    }

    /// 행동 덩이 — 히어로 덩이 → 18 → 헤어라인 → (개막 전) 예매 줄 → 8 / (진행 중) 18 → 바로가기 4칸.
    @ViewBuilder private func actions(_ e: HoyolandEvent) -> some View {
        let phase = e.phase(nowMillis: now)
        if !phase.isOffSeason {
            GldsHairline().padding(.top, 18)
            if phase.isBeforeEvent {
                // 예매 줄 — 「둘러보기」 줄 모양 그대로, 판매 중이어도 강조 없이. 문구 · 켜짐은 떠 있는 바와 같은 Shared 값.
                let bar = e.ticketBar(nowMillis: now)
                Button {
                    // 켜져 있으면 곧장 예매처로 — 상세 떠 있는 바의 「예매」와 같은 동작(앱 스킴 먼저). 아니면 상세로.
                    if bar.enabled { openTicket(e) } else { onOpen(.none) }
                } label: {
                    HoyolandBrowseRow(icon: "IconTicket", title: bar.title, sub: bar.kicker)
                }
                .buttonStyle(.plain)
                quickTiles(e).padding(.top, 8)
            } else {
                quickTiles(e).padding(.top, 18)
            }
        }
    }

    /// 예매처 열기 — 상세 `ticketSection` 의 「예매하기」와 같은 순서(앱 스킴 → 실패 시 웹). 주소가 없으면 상세로.
    private func openTicket(_ e: HoyolandEvent) {
        guard let url = hoyoURL(e.ticket.url) else { onOpen(.none); return }
        if let app = hoyoAppURL(e.ticket.appScheme) {
            openURL(app) { accepted in if !accepted { openURL(url) } }
        } else {
            openURL(url)
        }
    }

    /// 바로가기 4칸 — 상세를 한 번 거치지 않고 곧장. 넓은 창(iPad)도 같은 세로형(12/1, 가로형을 걷었다).
    private func quickTiles(_ e: HoyolandEvent) -> some View {
        let slots = e.days.reduce(0) { $0 + $1.slots.count }
        return HStack(spacing: 8) {
            quickTile("IconClock", "시간표", slots > 0 ? "\(slots)편" : "공개 전") { onOpen(.stage) }
            quickTile("IconBag", "굿즈", e.visibleGoods.isEmpty ? "공개 전" : "\(e.visibleGoods.count)종") { onOpen(.goods) }
            quickTile("IconStore", "부스", e.booths.isEmpty ? "공개 전" : "\(e.booths.count)곳") { onOpen(.booth) }
            quickTile("IconFork", "푸드", e.foodPrograms.isEmpty ? "공개 전" : "\(e.foodPrograms.count)곳") { onOpen(.food) }
        }
    }

    /// 바로가기 한 칸 — 최소 68 · 반경 16 · #F2F4F6 · 위아래 10, 라인 아이콘 20 짙은 강조색 → 4 → 이름 14 Bold → 4 → 규모 12 #4A5159(면 위 대비 4.5).
    private func quickTile(_ icon: String, _ title: String, _ sub: String,
                           _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                GLGLineIcon(icon, size: 20).foregroundStyle(accent.deep)
                Text(title).font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                Text(sub).font(.pretendard(size: 12)).foregroundStyle(hoyoInk2).lineLimit(1)
            }
            // 여백을 먼저 주고 높이를 잡는다 — 반대 순서면 여백이 68 바깥에 붙어 칸이 87 로 자란다.
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, minHeight: 68)
            .background(gldsBandColor, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

extension View {
    /// 지금 시각을 **분이 바뀔 때마다** 갱신한다 — 상세 · 게임정보 탭 섹션 · 홈이 같이 쓴다(Android `rememberStageNow`).
    func hoyolandNowTicker(_ now: Binding<Int64>) -> some View {
        modifier(HoyolandNowTicker(now: now))
    }
}

private struct HoyolandNowTicker: ViewModifier {
    @Binding var now: Int64
    @Environment(\.scenePhase) private var scenePhase

    func body(content: Content) -> some View {
        content
            // 60초씩 세지 않고 다음 분 경계에 맞춰 깬다 — 화면이 떠 있는 동안만(사라지면 `.task` 가 끊는다).
            .task {
                while !Task.isCancelled {
                    now = nowMs()
                    let wait = 60_000 - (now % 60_000)
                    try? await Task.sleep(nanoseconds: UInt64(wait) * 1_000_000)
                }
            }
            // 잠갔다 켜거나 다른 앱에 다녀오면 그 자리에서 맞춘다 — 잠든 동안엔 위 시계가 멈춰 있다.
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { now = nowMs() }
            }
    }
}

/**
 「둘러보기」 한 줄 — 원 40(아이콘 20) → 14 → 이름 15 Bold / 요약 12 + 꺾쇠 · 위아래 12 · 최소 68.
 [live] 면 지금 무대가 도는 시간표 줄 — 원은 강조색 12% 면 · 아이콘 짙은 강조색, 요약은 점 6 + 짙은 강조색 Bold.
 상세 둘러보기와 게임정보 탭 섹션의 예매 줄이 같이 쓴다. Android `HoyolandOnsiteRow` 와 같은 값.
 */
struct HoyolandBrowseRow: View {
    let icon: String
    let title: String
    let sub: String
    var live: Bool = false
    @Environment(\.glgAccent) private var accent

    var body: some View {
        HStack(spacing: 0) {
            GLGLineIcon(icon, size: 20)
                .foregroundStyle(live ? accent.deep : hoyoInk2)
                .frame(width: 40, height: 40)
                .background(live ? accent.primary.opacity(0.12) : gldsBandColor, in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                subLine
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 14)
            HoyoRowChevron()
        }
        .padding(.vertical, 12)
        .frame(minHeight: 68)
        .contentShape(Rectangle())
    }

    private var subLine: some View {
        HStack(spacing: 6) {
            if live { Circle().fill(accent.deep).frame(width: 6, height: 6) }
            Text(sub)
                .font(.pretendard(size: 12, weight: live ? .bold : .regular))
                .foregroundStyle(live ? accent.deep : GLGColor.textSecondary)
                .lineLimit(1)
        }
    }
}

/// 줄 끝 꺾쇠 — 18 칸 · #A7B1AE(둘러보기 · 참여 게임 · 예매 줄 공통). 읽기 도구에서는 숨긴다(줄 글자가 다 말한다).
struct HoyoRowChevron: View {
    var body: some View {
        Image(systemName: "chevron.right")
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(hoyoChevron)
            .frame(width: 18, height: 18)
            .accessibilityHidden(true)
    }
}

/**
 호요랜드 상세 페이지.

 구성 순서는 **지금 알아야 하는 것부터**다: 언제·어디서(히어로) → 어떻게 가나(예매) →
 뭘 보나(참여 게임·프로그램) → 참고(지난 행사).
 예전에는 장소 카드가 맨 위였고 일정이 그 아래 따로 있어서, 가장 먼저 궁금한 날짜가 두 번째였다.
 */
struct HoyolandDetailView: View {
    /// 굿즈 장바구니가 저장을 쓰므로 상세도 스토어를 받는다(하위 페이지로 넘긴다).
    var store: SpendingStore
    /// 게임정보 탭 바로가기에서 곧장 열 하위 페이지. `.none` 이면 상세만. 거기서 뒤로 가면 상세로 온다.
    var initialSub: HoyolandSubPage = .none
    /// 지난 회차 보관본 — 주면 **그 회차를 읽기 전용으로** 그린다(「지난 행사 ▸ 상세 보기」, 10/6).
    /// 같은 페이지 · 같은 하위 페이지를 그대로 쓰되 원격 갱신 · 당겨서 새로고침 · 내 입장권 · 굿즈 담기가 없고,
    /// 제목은 그 회차 이름이다. (Android `HoyolandDetailPage(archive:)` 와 같다)
    var archive: HoyolandEvent? = nil
    private var readOnly: Bool { archive != nil }
    /// 장바구니 · 내 입장권은 **지금 회차**의 것이다 — 지난 회차 화면에 비치지 않게 빈 값으로 둔다.
    private var liveEntry: Shared.HoyolandEntry { readOnly ? Shared.HoyolandEntry(groups: [:]) : store.hoyolandEntry }
    private var liveCart: Shared.HoyolandCart { readOnly ? Shared.HoyolandCart(items: [:]) : store.hoyolandCart }
    /// 보관된 회차 목록을 원격에서 다시 읽으면 올린다 — 「지난 행사」 줄의 「상세 보기」를 다시 그리게 한다.
    @State private var archiveTick = 0
    @State private var openSub: HoyolandSubPage? = nil
    @State private var didOpenInitial = false
    @Environment(\.glgAccent) private var accent
    @Environment(\.openURL) private var openURL
    @State private var event: HoyolandEvent = HoyolandApi.shared.current
    /// 지금 시각 — **분이 바뀔 때마다** 갱신한다(히어로 남은 분 · 진행 막대 · 바 키커 · 단계 전환, 27.60.0).
    /// Android `rememberStageNow` 와 같다 — 60초씩 세지 않고 다음 분 경계에 맞춰 깬다(아래 `hoyolandNowTicker`).
    @State private var now: Int64 = nowMs()
    /// 내 입장권 시트 — 헤더 버튼으로만 열린다.
    @State private var entrySheetOpen = false
    /// 예매 안내 전문 — 열 줄이 넘어 카드에 펼치지 않고 시트로 연다.
    @State private var ticketNoteOpen = false
    /// 내 입장권 시트 높이 — 내용 + 네비 바(→ [glgSheetContentHeight]). 나흘·엿조라 medium 에선 잘리고
    /// large 에선 아래가 비었다. 내용만큼만 올라오게 직접 잰다.
    @State private var entryContentHeight: CGFloat = 420
    @State private var entryChromeHeight: CGFloat = 0
    /// 예매 안내 시트 높이 — 내 입장권과 같은 방식으로 내용만큼만 올린다.
    @State private var noteContentHeight: CGFloat = 420
    @State private var noteChromeHeight: CGFloat = 0
    /// 넓은 창(iPad) 두 열 — [hoyolandWide] 가 채운다.
    @State private var wide = false
    /// 펼친 iPhone Duo 의 경첩 — 두 열 사이 빈틈을 이 자리에 맞춘다([glgHinge]).
    @State private var hinge: GLGHinge? = nil
    /// '추가' FAB 를 감추는 키 — **화면(인스턴스)마다 고유하다.** 지금 회차 상세 ▸ 지난 행사 상세 · 홈 탭과 게임정보 탭의
    /// 두 상세가 같은 키를 쓰면, 늦게 온 쪽의 onDisappear 가 다른 화면이 넣은 키를 빼 FAB 가 바 아래 되살아난다.
    @State private var fabKey = "hoyolandDetail-\(UUID().uuidString)"
    /// 이 화면이 지금 보이는가 — onAppear/onDisappear 가 세운다. 하위 페이지 밑에 깔린 동안 키를 넣지 않게 막는다.
    @State private var isVisible = false

    var body: some View {
        let e = archive ?? event
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                heroCard(e)
                if wide {
                    // 히어로가 흰 면이라 바로 아래 띠를 둔다(27.60.0) — 본문 좌우 24 를 되물려 가장자리까지.
                    GiBand().padding(.horizontal, -24)
                    wideColumns(e)
                } else {
                    // ── 섹션 순서는 **개막일에 통째로 뒤집힌다**([sectionOrder]). 섹션마다 위에 띠(히어로 아래 포함),
                    // 빈 섹션은 목록에 들지 않아 띠만 남지 않는다. 아래 여백은 [sectionBottom]. (Android 와 같다)
                    let order = sectionOrder(e)
                    ForEach(Array(order.enumerated()), id: \.offset) { i, s in
                        GiBand()
                        sectionView(s, e)
                            .hoyolandSection(horizontal: s == .lineup ? 0 : 20,
                                             bottom: sectionBottom(s, last: i == order.count - 1))
                    }
                }

                // 아래 여분 없음 — 마지막 섹션이 아래 20 을 둔다(GLDS 2.0, 10/1). 떠 있는 바는 safeAreaInset 이라 스스로 비킨다.
            }
            // 한 열은 좌우 여백 없이 화면 폭(섹션이 스스로 20) — 두 열(iPad)만 24 를 둔다(10/1).
            .padding(.horizontal, wide ? 24 : 0)
            .glgReadableWidth(wide ? HoyolandWideMaxWidth : 640)
        }
        .hoyolandWide($wide)
        .glgHinge($hinge)
        .scrollIndicators(.hidden)
        // 흰 바탕(10/1) — Android SectionPage(flat) 와 같다.
        .background(Color.white)
        // 떠 있는 바(GLDS 2.2, 27.60.0) — 개막 전 · 진행 중의 지금 회차에만. 종료 · 일정 미정 · 지난 회차는 없다.
        // 넓은 창(iPad)에서는 읽기 폭 640 에 가둔다 — 처음엔 오른쪽 아래 '추가' FAB 와 알약이 겹치지 않게 하려던 폭이다.
        // 지금은 바가 떠 있는 동안 FAB 를 감춘다(아래 onAppear · onChange → SpendingStore.setHidesAddButton, 27.60.0).
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if showsFloatingBar(e) {
                floatingBar(e).glgReadableWidth(640)
            }
        }
        // 지금 시각 — 화면이 떠 있는 동안 다음 분 경계마다 깬다(사라지면 `.task` 가 끊는다).
        // 잠갔다 켜거나 다른 앱에 다녀오면 그 자리에서 맞춘다. 게임정보 탭 섹션 · 홈과 같은 부품(12/1).
        .hoyolandNowTicker($now)
        .glgPageTitle(archive?.edition ?? e.detailTitle)
        .navigationBarTitleDisplayMode(.inline)
        // 바의 바탕을 지운다 — 히어로가 흰 면(27.60.0)이라 맨 위에서는 바와 히어로가 한 면으로 이어진다.
        // (예전 강조색 머리판이 바 뒤로 이어지던 때 생긴 규칙이다.)
        //
        // 예전엔 iOS 26 미만에서 숨기지 않았다 — 흐림 띠(scroll edge effect)가 없어 본문이 뒤로가기 · 제목과
        // 겹쳐 읽혔다(2026-09-28 iOS 18 지적). 27.60.0 에 iOS 26 미만 지원 종료로 늘 숨긴다.
        // 시스템 기본값은 맨 위에선 투명(머리판이 바 뒤로 이어진다), 스크롤하면 바탕을 깐다.
        .toolbarBackground(.hidden, for: .navigationBar)
        // 당겨서 새로고침 — 운영 어드민에서 고친 값을 **기다리지 않고 지금** 확인하는 통로.
        // `force` 라 캐시 나이와 무관하게 라이브부터 다시 훑는다(개발자 목업도 여기서 걷힌다).
        // 지난 회차는 당겨도 받을 것이 없다 — 스피너째 세우지 않는다.
        .hoyolandRefreshable(!readOnly) {
            if let fresh = try? await HoyolandApi.shared.load(force: true) { event = fresh }
        }
        .toolbar {
            // ── 내 입장권 — 고르는 일은 **표를 살 때 한 번**이고 그 뒤로는 읽기만 한다.
            // 나흘 × 여섯 조를 본문에 늘 펼쳐 두면 다 고른 사람에게는 스크롤을 먹는 격자일
            // 뿐이라, 정해 둔 값은 히어로 「내 입장」 · 「오늘 입장」 줄이 답하고 고치는 자리만 여기 둔다.
            // 조 편성이 공개되기 전에는 버튼부터 서지 않는다. (Android 와 파리티)
            // 넓은 화면도 여기 — 히어로 액션 줄(예전 대신 맡던 자리)을 27.60.0 개편에서 걷었다.
            // 종료 · 일정 미정이면 고를 날이 없다 — 버튼째 걷는다. 개수는 기간 안 날짜만 센다.
            if e.hasEntryGroups && !e.phase(nowMillis: now).isOffSeason {
                let days = Int(e.entryDayCount(entry: store.hoyolandEntry))
                ToolbarItem(placement: .topBarTrailing) {
                    Button { entrySheetOpen = true } label: {
                        // 글자 13 Bold · 아이콘 뒤 6(11/30). 면은 시스템 툴바(Liquid Glass) 그대로 — 가이드 「iOS 는 시스템 툴바」.
                        HStack(spacing: 6) {
                            GLGLineIcon("IconTicket", size: 16)
                            Text(days == 0 ? "내 입장권" : "\(days)일")
                                .font(.pretendard(size: 13, weight: .bold))
                        }
                        .foregroundStyle(days == 0 ? GLGColor.textPrimary : accent.deep)
                    }
                    .tint(days == 0 ? GLGColor.textPrimary : accent.deep)
                }
            }
        }
        .sheet(isPresented: $entrySheetOpen) {
            entrySheet(e)
                // 내용만큼만 올라온다(→ [glgSheetContentHeight]). 조를 고르면 줄 높이가 바뀌는데,
                // 잰 값이 그때 같이 따라가므로 시트도 그만큼만 자란다. 화면을 넘기면 시스템이
                // 화면 높이에서 멈추고 그 안에서 본문이 스크롤된다.
                .presentationDetents([.height(entryContentHeight + entryChromeHeight)])
                .presentationDragIndicator(.visible)
                // 흰 바탕 — Android `ModalBottomSheet(containerColor = White)` 와 같은 값이다.
                // 기본값(시스템 그룹 배경)은 이 앱의 회색 페이지 배경과 겹쳐 시트가 떠 보이지 않는다.
                .presentationBackground(.white)
        }
        .sheet(isPresented: $ticketNoteOpen) {
            ticketNoteSheet(e)
                // 내용만큼만 올라온다 — 고정 medium/large 에선 안내가 짧으면 아래가 비었다
                // (2026-09-21 지시). 화면을 넘기면 시스템이 멈추고 본문이 스크롤된다.
                .presentationDetents([.height(noteContentHeight + noteChromeHeight)])
                .presentationDragIndicator(.visible)
                .presentationBackground(.white)
        }
        .navigationDestination(item: $openSub) { sub in
            switch sub {
            case .stage: HoyolandStageView(event: e, entry: liveEntry, readOnly: readOnly)
            case .goods: HoyolandGoodsView(event: e, store: store, readOnly: readOnly)
            case .booth: HoyolandBoothView(event: e)
            case .food: HoyolandFoodView(event: e)
            case .map: HoyolandMapView(event: e, store: store, readOnly: readOnly)
            case .none: EmptyView()
            }
        }
        // 떠 있는 바가 있는 동안 '추가' FAB 를 감춘다 — 굿즈 목록과 같은 규칙, 키는 화면마다 따로(SpendingStore.setHidesAddButton).
        // 하위 페이지 밑에 깔려 있을 때는 바가 바뀌어도 넣지 않는다 — 다시 나타날 때 onAppear 가 맞춘다.
        .onDisappear {
            isVisible = false
            store.setHidesAddButton(false, by: fabKey)
        }
        .onChange(of: showsFloatingBar(e)) { _, shown in
            if isVisible { store.setHidesAddButton(shown, by: fabKey) }
        }
        .onAppear {
            isVisible = true
            store.setHidesAddButton(showsFloatingBar(e), by: fabKey)
            // 한 번만 — 하위 페이지에서 돌아와 상세가 다시 나타날 때 또 열리면 안 된다.
            guard !didOpenInitial else { return }
            didOpenInitial = true
            if initialSub != .none { openSub = initialSub }
        }
        .loadHoyoland(into: $event)
        // 보관본이 있는 지난 회차만 「상세 보기」가 선다 — 목록은 원격에서 다시 읽는다(받기 전엔 내장값).
        .task {
            guard !readOnly else { return }
            _ = try? await HoyolandApi.shared.loadArchiveIndex()
            archiveTick += 1
        }
    }

    // ── 섹션 목록(한 열) — Android `HoyolandDetailContent` 의 `sections` 와 같은 규칙(27.60.0).
    private enum DetailSection { case onsite, lineup, ticket, perk, past }

    /**
     섹션 순서 — **개막일에 통째로 뒤집힌다.**

     개막 전에는 "어느 게임이 오나(참여 게임) → 뭘 볼 수 있나(둘러보기) → 표는 어떻게 사나(예매)" 순으로 읽는다.
     개막하면 첫 질문이 사라진다 — 표는 이미 있고, 손에 들고 다니며 여는 건 둘러보기라 히어로 바로 아래로 올라온다.
     예매 섹션은 개막하면 내린다. 종료 · 일정 미정이면 예매를 빼고, 일정 미정(TBA)은 채울 게 없으면 둘러보기도 뺀다.
     지난 회차(보관본)는 자료가 없으면 둘러보기를, 「지난 행사」는 늘 뺀다. 지난 행사가 비면 섹션째 뺀다.
     */
    private func sectionOrder(_ e: HoyolandEvent) -> [DetailSection] {
        let phase = e.phase(nowMillis: now)
        var list: [DetailSection] = []
        if phase.isEventLive {
            list.append(.onsite)
            if !e.lineup.isEmpty { list.append(.lineup) }
        } else {
            if !e.lineup.isEmpty { list.append(.lineup) }
            if (phase != .tba && !readOnly) || e.hasOnsiteContent { list.append(.onsite) }
            if !phase.isOffSeason { list.append(.ticket) }
        }
        if hasPrograms(e) { list.append(.perk) }
        if !readOnly && !e.past.isEmpty { list.append(.past) }
        return list
    }

    @ViewBuilder private func sectionView(_ s: DetailSection, _ e: HoyolandEvent) -> some View {
        switch s {
        case .onsite: onsiteSection(e)
        case .lineup: lineupSection(e)
        case .ticket: ticketSection(e)
        case .perk: programList(e, title: "입장 특전", list: e.perkPrograms)
        case .past: pastSection(e)
        }
    }

    /// 섹션 아래 — 마지막 줄이 스스로 아래 여백을 가진 섹션은 8 만 더한다(시안 NP — 참여 게임 · 둘러보기 줄 12 + 8,
    /// 입장 특전 줄 14 + 6 — 띠까지 눈에 20). 맨 아래 섹션은 20.
    private func sectionBottom(_ s: DetailSection, last: Bool) -> CGFloat {
        if last { return 20 }
        switch s {
        case .lineup, .onsite: return 8
        case .perk: return 6
        case .ticket, .past: return 20
        }
    }

    /**
     넓은 창(iPad) — 히어로 아래를 **두 열**로 가른다. (Android 에는 없는 iOS 분기)

     - **왼쪽 = 이 행사에서 볼 것.** 개막 전에는 참여 게임 → 둘러보기, 개막하면 둘러보기가 맨 위로
       올라온다 — 한 열일 때와 **같은 순서 규칙**이다.
     - **오른쪽 = 곁들여 읽는 것.** 예매(개막하면 내린다) · 입장 특전 · 지난 행사.

     개막하면 예매가 빠져 오른쪽이 짧아지므로 입장 특전을 왼쪽으로 옮기고 참여 게임을 오른쪽 머리로
     보낸다. 두 열의 첫 섹션은 모두 **제목에 윗여백을 품지 않은** 것이라 머리 줄이 같은 높이에서 선다.
     섹션 아래 여백은 한 열과 같다 — 뒤에 띠가 오면 줄 목록 섹션은 8, 열 끝이면 20.
     */
    @ViewBuilder private func wideColumns(_ e: HoyolandEvent) -> some View {
        let phase = e.phase(nowMillis: now)
        let live = phase.isEventLive
        // 종료 · 일정 미정이면 예매를 빼고, 일정 미정(TBA)은 채울 게 없으면 둘러보기도 뺀다(한 열과 같은 규칙).
        let showOnsite = readOnly ? e.hasOnsiteContent : (phase != .tba || e.hasOnsiteContent)
        let showTicket = !phase.isOffSeason
        let showPast = !readOnly && !e.past.isEmpty
        // 경첩이 있으면 **왼쪽 열을 경첩 앞까지**로 잡고 빈틈을 경첩 폭만큼 준다 — 카드가 접힌
        // 선 위에 걸치지 않는다. 경첩이 없으면(iPad · 접은 듀오) 반반으로 나눈다.
        let gap: CGFloat = hinge.map { max($0.width, 20) } ?? 20
        // 왼쪽 열에 세울 것이 하나도 없는가 — 일정 미정(TBA)처럼 참여 게임도 둘러보기도 없는 때다.
        // 그대로 두면 왼쪽 절반이 통째로 비고 목록이 **오른쪽에만** 선다(10/6, 펼친 iPhone Duo 에서 확인).
        let leftEmpty = !live && e.lineup.isEmpty && !showOnsite
        if leftEmpty {
            // 남은 것(예매 · 입장 특전 · 지난 행사)을 **두 열에 나눠** 세운다. 앞의 둘이 있으면 왼쪽에, 지난 행사는 오른쪽에.
            // 지난 행사뿐이면 그 목록을 앞 절반 · 뒤 절반으로 갈라 두 열에 세운다 — 제목은 왼쪽에만 보인다.
            let hasLead = showTicket || hasPrograms(e)
            let half = (e.past.count + 1) / 2
            HStack(alignment: .top, spacing: gap) {
                VStack(alignment: .leading, spacing: 0) {
                    if hasLead {
                        if showTicket { ticketSection(e).hoyolandSection() }
                        if hasPrograms(e) {
                            if showTicket { GiBand() }
                            programBlocks(e, bottom: 20)
                        }
                    } else if showPast {
                        pastSection(e, slice: 0..<half).hoyolandSection()
                    }
                }
                .modifier(GLGHingeColumnWidth(hinge: hinge, contentInset: 24))
                VStack(alignment: .leading, spacing: 0) {
                    if showPast {
                        if hasLead { pastSection(e).hoyolandSection() }
                        else if e.past.count > half { pastSection(e, slice: half..<e.past.count, hideTitle: true).hoyolandSection() }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .topLeading)
            }
        } else {
            HStack(alignment: .top, spacing: gap) {
                wideLeftColumn(e, live: live, showOnsite: showOnsite)
                    .modifier(GLGHingeColumnWidth(hinge: hinge, contentInset: 24))
                wideRightColumn(e, live: live, showTicket: showTicket, showPast: showPast)
                    .frame(maxWidth: .infinity, alignment: .topLeading)
            }
        }
    }

    @ViewBuilder private func wideLeftColumn(_ e: HoyolandEvent, live: Bool, showOnsite: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if live {
                onsiteSection(e).hoyolandSection(bottom: hasPrograms(e) ? 8 : 20)
                if hasPrograms(e) {
                    GiBand()
                    programBlocks(e, bottom: 20)
                }
            } else {
                if !e.lineup.isEmpty {
                    lineupSection(e).hoyolandSection(horizontal: 0, bottom: showOnsite ? 8 : 20)
                }
                if showOnsite {
                    if !e.lineup.isEmpty { GiBand() }
                    onsiteSection(e).hoyolandSection()
                }
            }
        }
    }

    @ViewBuilder private func wideRightColumn(_ e: HoyolandEvent, live: Bool, showTicket: Bool, showPast: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if live {
                if !e.lineup.isEmpty {
                    lineupSection(e).hoyolandSection(horizontal: 0, bottom: showPast ? 8 : 20)
                    if showPast { GiBand() }
                }
            } else {
                if showTicket { ticketSection(e).hoyolandSection() }
                if hasPrograms(e) {
                    if showTicket { GiBand() }
                    programBlocks(e, bottom: showPast ? 6 : 20)
                }
                if showPast && (showTicket || hasPrograms(e)) { GiBand() }
            }
            if showPast { pastSection(e).hoyolandSection() }
        }
    }

    // ── 히어로 — 구현은 [HoyolandHero](상세 · 섹션 · 홈 공용, 12/1). 흰 바탕 · 좌우 20 · 위 16 · 아래 20.
    private func heroCard(_ e: HoyolandEvent) -> some View {
        HoyolandHero(e: e, entry: liveEntry, now: now, scale: .detail)
            .padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 20)
    }

    /// 무대 원색과 흰 바탕 글자색 — 떠 있는 바가 쓴다([hoyoStageInk]).
    private func stageInk(_ e: HoyolandEvent, _ game: String) -> (fill: Color, text: Color) {
        hoyoStageInk(e, game, accent)
    }

    // ── 떠 있는 바(GLDS 2.2) — 메인 페이지에만(27.60.0, 시안 NP1~NP3). Android `HoyolandFloatingBar` 와 같은 분기.
    // 개막 전은 예매(문구 · 켜짐은 Shared `ticketBar`), 진행 중은 지금 · 다음 무대와 시간표. 종료 · 일정 미정 · 지난 회차는 없다.

    private func showsFloatingBar(_ e: HoyolandEvent) -> Bool {
        let phase = e.phase(nowMillis: now)
        return !readOnly && (phase.isBeforeEvent || phase.isEventLive)
    }

    @ViewBuilder private func floatingBar(_ e: HoyolandEvent) -> some View {
        if e.phase(nowMillis: now).isBeforeEvent {
            ticketFloatingBar(e)
        } else {
            stageFloatingBar(e)
        }
    }

    /// 개막 전 — [「예매 · N일 뒤」 / 「9.14(화) 19:00 오픈」 | 지도 원 | 공식 사이트 원 | 예매 알약].
    private func ticketFloatingBar(_ e: HoyolandEvent) -> some View {
        let bar = e.ticketBar(nowMillis: now)
        let mapURL = hoyoURL(e.mapUrl)
        let officialURL = hoyoURL(e.officialUrl)
        return GldsFloatingBar(kicker: bar.kicker, title: bar.title) {
            if let mapURL {
                GldsFloatingBarIcon(icon: "IconPin", label: "지도") { openURL(mapURL) }
            }
            if let officialURL {
                GldsFloatingBarIcon(icon: "IconGlobe", label: "공식 사이트") { openURL(officialURL) }
            }
            GldsFloatingBarPill(text: "예매", icon: "IconTicket", on: bar.enabled) { openTicketVendor(e) }
        }
    }

    /// 진행 중 — [점 + 「지금 무대 · N분 남음」 / 무대명 | 시간표 알약] + 진행선, 무대 사이 [「다음 무대 · N분 뒤」 / 무대명 | 시간표].
    private func stageFloatingBar(_ e: HoyolandEvent) -> some View {
        let s = stageBarText(e)
        return GldsFloatingBar(kicker: s.kicker, title: s.title, kickerDot: s.dot, kickerColor: s.color,
                               progress: s.progress, progressColor: s.dot ?? .clear) {
            GldsFloatingBarPill(text: "시간표", icon: "IconCalendar", on: true) { openSub = .stage }
        }
    }

    private func stageBarText(_ e: HoyolandEvent) -> (kicker: String, title: String, color: Color, dot: Color?, progress: Double?) {
        if let live = e.liveStageSlot(nowMillis: now) {
            let ink = stageInk(e, live.slot.game)
            let p = Double(min(max(live.progress, 0), 1))
            return ("지금 무대 · \(Int(live.remainMin))분 남음", live.slot.title, ink.text, ink.fill, p)
        }
        if let next = e.nextStageWait(nowMillis: now) {
            return (next.kicker, next.slot.slot.title, accent.deep, nil, nil)
        }
        return ("\(Int(e.dayOrdinal(nowMillis: now)))일차", "오늘 시간표", hoyoInk2, nil, nil)
    }

    /**
     참여 게임 — 히어로에 딸려 있던 것을 **독립 섹션**으로 뺐다. (Android `HoyolandLineupSection` 과 같은 값)

     줄마다 왼쪽 색 막대가 게임을 가른다. **행사 중에는 지금 무대를 하는 게임 줄만 그 게임색 6% 면이 깔리고
     나머지는 회색 글자로 흐려져** 목록이 곧 현재 상태가 된다(부제도 테마에서 무대 상태로 바뀐다).
     섹션 머리는 GLDS 부품 — 「참여 게임」 + 오른쪽 「N개 게임」, 제목 → 첫 줄 14(시안 NP).
     카드를 걷었다(10/1) — 좌우 20 은 여기서 직접 둔다(줄 면이 화면 끝까지 닿도록).
     */
    @ViewBuilder private func lineupSection(_ e: HoyolandEvent) -> some View {
        if !e.lineup.isEmpty {
            let liveGame = e.liveStageGame(nowMillis: now)
            VStack(alignment: .leading, spacing: 0) {
                GldsSection("참여 게임", top: 0, bottom: 0) {
                    EmptyView()
                } trailing: {
                    Text("\(e.lineup.count)개 게임").font(.pretendard(size: 12))
                        .foregroundStyle(GLGColor.textSecondary)
                }
                VStack(spacing: 0) {
                    ForEach(Array(e.lineup.enumerated()), id: \.offset) { i, item in
                        if i > 0 { HoyolandHairline().padding(.horizontal, 20) }
                        // 공지 주소가 있는 게임만 눌린다 — 없는 줄까지 눌리는 척하면 눌러 보고 아무 일도 안 일어난다.
                        if let url = hoyoURL(item.url) {
                            Button { openURL(url) } label: { lineupRow(item, e, liveGame, linked: true) }
                                .buttonStyle(.plain)
                        } else {
                            lineupRow(item, e, liveGame, linked: false)
                        }
                    }
                }
            }
        }
    }

    /**
     참여 게임 한 줄 — 색 막대 3 × 28 → 12 → 게임명 15 SemiBold / 부제 12(위 2) · 좌우 20 · 위아래 12.

     부제는 단계에 따라 갈린다. 행사 전에는 **테마**, 행사 중에는 **오늘 그 게임의 무대 상태**.
     흐린 줄(지금 무대가 아닌 게임)은 이름도 #6C727A. 공지 주소가 있으면 줄 끝 꺾쇠 18 #A7B1AE.
     「진행 중」 뱃지는 걷었다 — 지금 무대 줄은 게임색 6% 면이 말한다(27.60.0).
     */
    @ViewBuilder private func lineupRow(_ item: HoyolandLineup, _ e: HoyolandEvent,
                                        _ liveGame: String, linked: Bool) -> some View {
        let c = lineupColor(item)
        let isLive = !liveGame.isEmpty && item.game == liveGame
        let dim = !liveGame.isEmpty && !isLive
        let status = e.lineupStatusOf(game: item.game, nowMillis: now)
        // 행사 중이면 무대 상태가 테마를 밀어낸다 — 현장에서 테마는 이미 아는 값이다.
        let caption = status.isEmpty ? item.theme : status
        HStack(spacing: 0) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(c)
                .frame(width: 3, height: 28)
            VStack(alignment: .leading, spacing: 2) {
                Text(item.game)
                    .font(.pretendard(size: 15, weight: .semibold))
                    .foregroundStyle(dim ? GLGColor.textSecondary : GLGColor.textPrimary)
                    .lineLimit(1)
                if !caption.isEmpty {
                    Text(caption).font(.pretendard(size: 12))
                        .foregroundStyle(GLGColor.textSecondary)
                        .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 12)
            if linked { hoyoRowChevron.padding(.leading, 8) }
        }
        .padding(.horizontal, 20).padding(.vertical, 12)   // 섹션 좌우 20 과 맞춘다(10/1)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(isLive ? c.opacity(0.06) : Color.clear)
        .contentShape(Rectangle())
    }

    /// 줄 끝 꺾쇠 — 18 칸 · #A7B1AE(둘러보기 · 참여 게임 줄 공통).
    private var hoyoRowChevron: some View { HoyoRowChevron() }

    /// 게임 색 — config 가 주면 그 값, 없으면 `GameData` 기본값.
    private func lineupColor(_ item: HoyolandLineup) -> Color { Color(argb64: lineupArgb(item)) }

    private func lineupArgb(_ item: HoyolandLineup) -> Int64 {
        item.colorArgb != 0 ? item.colorArgb : GameData.shared.colorFor(name: item.game)
    }

    /**
     내 입장권 — **날짜마다 내 조를 정해 두는 시트.**

     호요랜드는 표를 날짜별로 사고, 예매할 때 날짜 → 회차(조)를 고른다. 나흘 다 갈 수도 있고
     하루만 갈 수도 있으므로 **하루에 한 조**를 나흘 치 따로 들고 있는다(`HoyolandEntry`).

     본문 섹션이 아니라 헤더 버튼 + 시트인 이유: 고르는 일은 **표를 살 때 한 번**이고 그 뒤로는
     읽기만 한다. 정해 둔 값은 히어로 「내 입장권」 줄이 답한다. (Android `HoyolandEntrySheet` 와 파리티)
     */
    @ViewBuilder private func entrySheet(_ e: HoyolandEvent) -> some View {
        let ymds = e.dayYmds
        let entry = store.hoyolandEntry
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    // 안내 한 줄(시안 S3, 11/30) — 몇 날 골랐는지는 날짜 줄마다 칸 색이 말한다.
                    Text("가는 날의 입장 조를 골라요 · 다시 누르면 해제")
                        .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                    // 날짜 줄 사이 16 · 구분선 없음(시안 S3).
                    ForEach(Array(ymds.enumerated()), id: \.offset) { i, ymd in
                        entryDayRow(e, entry, ymd, dayOrdinal: i + 1).padding(.top, 16)
                    }
                }
                .padding(.horizontal, 20).padding(.top, 8).padding(.bottom, 24)
                .frame(maxWidth: .infinity, alignment: .leading)
                // 재는 자리는 스크롤 **안쪽** — 바깥 `ScrollView` 는 시트가 준 높이를 그대로
                // 돌려주므로, 그걸로 시트 높이를 정하면 열 때마다 시트가 커진다.
                .glgSheetContentHeight($entryContentHeight)
            }
            .scrollIndicators(.hidden)
            .scrollContentBackground(.hidden)
            .background(Color.white)
            .navigationTitle("내 입장권")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    GLGSheetCloseButton { entrySheetOpen = false }
                }
            }
            .glgSheetChromeHeight($entryChromeHeight)
        }
    }

    /**
     예매 안내 전문 — 고르는 순서 · 조별 시각은 열 줄이 넘어 카드에 펼치지 않고 여기서 연다.
     */
    @ViewBuilder private func ticketNoteSheet(_ e: HoyolandEvent) -> some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    let sub = [e.ticket.vendor, e.ticket.openLabel].filter { !$0.isEmpty }.joined(separator: " · ")
                    if !sub.isEmpty {
                        Text(sub).font(.pretendard(size: 12))
                            .foregroundStyle(GLGColor.textSecondary)
                            .padding(.bottom, 14)
                    }
                    HoyolandRichText(text: e.ticket.note, valueColor: accent.deep)
                }
                .padding(.horizontal, 20).padding(.top, 8).padding(.bottom, 24)
                .frame(maxWidth: .infinity, alignment: .leading)
                // 스크롤 **안쪽**에서 잰다(→ [entrySheet] 와 같은 이유).
                .glgSheetContentHeight($noteContentHeight)
            }
            .scrollIndicators(.hidden)
            .scrollContentBackground(.hidden)
            .background(Color.white)
            .navigationTitle("예매 안내")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    GLGSheetCloseButton { ticketNoteOpen = false }
                }
            }
            .glgSheetChromeHeight($noteChromeHeight)
        }
    }

    /**
     하루 한 줄 — 날짜 줄 + 조 칸(시안 S3, 11/30). Android `HoyolandEntryDayRow` 와 같은 값.

     날짜 줄: 날짜 14 Bold + 「N일차」 12 #6C727A(안 고른 날은 「· 안 가요」가 붙는다).
     조 칸: 3열 · 사이 6 · 칸 48 · 반경 12. 안 고름 = 흰 면 + 안쪽 1 #E3E5EA, 고름 = 강조색 12% 면 + 짙은 강조색 글자(테두리 없음).
     조 이름 14 Bold · 시각 「10:00 입장」 12. **누른 칸을 다시 누르면 해제**된다(= 안 가는 날).
     */
    @ViewBuilder private func entryDayRow(_ e: HoyolandEvent, _ entry: HoyolandEntry,
                                          _ ymd: String, dayOrdinal: Int) -> some View {
        let mine = entry.groupOn(ymd: ymd)
        let going = !mine.isEmpty
        // 고른 칸 글자 — 강조색 12% 면 대비 4.5 를 맞춘 짙은 강조색(11/30 결정, 공용 계산).
        let onText = hoyoReadable(accent.primary, face: 0.12)
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(e.dayTabLabel(ymd: ymd))
                    .font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                Text(going ? "\(dayOrdinal)일차" : "\(dayOrdinal)일차 · 안 가요")
                    .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
                ForEach(Array(e.entryGroups.enumerated()), id: \.offset) { _, g in
                    let on = g.name == mine
                    Button {
                        store.setEntryGroup(ymd, g.name)
                    } label: {
                        VStack(spacing: 2) {
                            Text("\(g.name)조").font(.pretendard(size: 14, weight: .bold))
                                .foregroundStyle(on ? onText : GLGColor.textPrimary).lineLimit(1)
                            // 고르기 **전에** 시각이 보여야 무엇을 고르는지 안다 — 조 이름만으로는 A 와 C 의 차이가 안 보인다.
                            if !g.time.isEmpty {
                                Text("\(g.time) 입장").font(.pretendard(size: 12))
                                    .foregroundStyle(on ? onText : GLGColor.textSecondary).lineLimit(1)
                            }
                        }
                        .frame(maxWidth: .infinity).frame(height: 48)
                        .background(on ? accent.primary.opacity(0.12) : Color.white,
                                    in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay {
                            if !on {
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .strokeBorder(Color(hex: 0xFFE3E5EA), lineWidth: 1)
                            }
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    // 선택 상태를 읽어 준다(접근성, 11/30 QA) — 다시 누르면 해제.
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
        }
    }

    /// 예매처 열기 — 떠 있는 바 「예매」 알약(27.60.0). 게임정보 카드 `openTicket` 과 **같은 순서**(앱 스킴 → 실패 시 웹).
    /// 예매는 분 단위 경쟁이라 앱이 있으면 그리로 먼저 보낸다. 스킴이 비어 있으면 그냥 웹이다.
    private func openTicketVendor(_ e: HoyolandEvent) {
        guard let url = hoyoURL(e.ticket.url) else { return }
        if let app = hoyoAppURL(e.ticket.appScheme) {
            openURL(app) { accepted in if !accepted { openURL(url) } }
        } else {
            openURL(url)
        }
    }

    // ── 예매 — **이 페이지에서 유일하게 안 정해진 항목**이라 단독 카드로 세운다.
    // 다른 정보와 같은 목록에 섞어 두면 "미정" 한 줄이 확정 정보들 사이에 묻힌다.
    @ViewBuilder private func ticketSection(_ e: HoyolandEvent) -> some View {
        // 미정일 때 강조색을 쓰면 정해진 것처럼 보인다 — 뱃지를 Neutral 로 낮춘다(아래 GldsBadge).
        // config 값은 "29,000원 · 수수료 1,000원 (결제 30,000원)" 한 줄이다. 괄호 안이 실제로 내는
        // 돈이라 그쪽을 머리로 올리고 내역은 작게 내린다(괄호가 없어도 줄 전체가 머리로 간다).
        let paid = e.ticket.priceLabel.components(separatedBy: "(").count > 1
            ? e.ticket.priceLabel.components(separatedBy: "(")[1]
                .components(separatedBy: ")")[0].trimmingCharacters(in: .whitespaces)
            : ""
        let breakdown = (e.ticket.priceLabel.components(separatedBy: "(").first ?? "")
            .trimmingCharacters(in: .whitespaces)
        // 안내문 첫 줄이 늘 "언제까지 파는가" 라 그 한 줄만 꺼낸다. 나머지(고르는 순서 · 조별
        // 시각)는 「전체 보기」 시트와 헤더 「내 입장권」이 맡는다.
        let firstNoteLine = e.ticket.note
            .split(separator: "\n", omittingEmptySubsequences: false)
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .first(where: { !$0.isEmpty }) ?? ""

        // 섹션 전체를 하나의 VStack 으로 낸다 — 개막일에 「현장에서」와 자리를 맞바꾸느라
        // 이 함수의 결과에 통째로 여백을 거는데, 여러 뷰를 흩어 내면 그게 걸리지 않는다.
        // 감싸던 카드를 걷었다(10/1) — 섹션 자체가 화면 폭 흰 면이다. 머리는 GLDS 섹션 부품(제목 → 내용 14, 11/30).
        GldsSection("예매", top: 0, bottom: 0, horizontal: 0) {
                VStack(alignment: .leading, spacing: 0) {
                    // ── 머리 한 줄 — **상태 · 예매처 · 결제 금액.**
                    //
                    // 셋을 한 줄에 세우는 이유: 예매 버튼이 떠 있는 바로 간 뒤 이 카드가 답할 것은
                    // "얼마를 내는가" 하나로 좁아졌다. 아이콘 박스와 큰 오픈 일시가 그 답보다 컸다.
                    // 배지는 **단계가 먼저**다. 폐막한 행사에 "판매 중" 이 남아 있으면 그게 곧
                    // 오보인데, config 의 예매 상태는 어드민이 손으로 바꿔야 해서 늘 늦는다.
                    let phaseNow = e.phase(nowMillis: nowMs())
                    let ticketLabel = phaseNow == .ended ? "종료"
                        : (e.isEventLive(nowMillis: nowMs()) ? "진행 중" : e.ticket.statusLabel)
                    let ticketMuted = phaseNow == .ended || e.isEventLive(nowMillis: nowMs())
                    HStack(spacing: 6) {
                        GldsBadge(label: ticketLabel, tone: ticketMuted || e.ticket.isUndecided ? .neutral : .accent)
                        if !e.ticket.vendor.isEmpty {
                            GldsBadge(label: e.ticket.vendor)
                        }
                        Spacer(minLength: 8)
                        if !e.ticket.priceLabel.isEmpty {
                            Text(paid.isEmpty ? breakdown : paid)
                                .font(.pretendard(size: 19, weight: .bold)).monospacedDigit()
                                // 더 이상 살 수 없는 값은 먹색을 내린다 — 읽는 값이지 누를 값이 아니다.
                                .foregroundStyle(ticketMuted ? GLGColor.textSecondary : GLGColor.textPrimary)
                        }
                    }
                    if !paid.isEmpty && !breakdown.isEmpty {
                        Text(breakdown).font(.pretendard(size: 12))   // 11 → 12(10/1)
                            .foregroundStyle(GLGColor.textSecondary)
                            .frame(maxWidth: .infinity, alignment: .trailing)
                            .padding(.top, 4)
                    }
                    if !firstNoteLine.isEmpty || !e.ticket.openLabel.isEmpty {
                        HoyolandHairline().padding(.vertical, 14)
                        Text(firstNoteLine.isEmpty ? "\(e.ticket.openLabel) 오픈" : firstNoteLine)
                            .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    // ── 전체 보기 — 고르는 순서 · 조별 시각은 열 줄이 넘어 카드에 펼치면 이 카드가
                    // 페이지에서 제일 큰 덩이가 된다. 읽을 사람만 시트로 연다.
                    if !e.ticket.note.isEmpty {
                        Button { ticketNoteOpen = true } label: {
                            HStack(spacing: 1) {
                                Text("예매 안내 전체 보기")
                                    .font(.pretendard(size: 12, weight: .bold))
                                Image(systemName: "chevron.right").font(.system(size: 11, weight: .bold))
                            }
                            .foregroundStyle(accent.deep)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 12)
                    }
                    // 예매 버튼은 떠 있는 바 하나로 모았다(27.60.0) — 여기와 바에 같은 버튼이 두 번 서면
                    // 화면 한 장 안에서 같은 걸 두 번 권하는 셈이라 중복으로 읽힌다.
                }
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    /**
     둘러보기 — 시간표 · 굿즈 · 부스 · 푸드존 · 맵스를 **줄 목록**으로(27.60.0, 타일을 걷었다). (Android 와 같다)

     「현장에서」 였던 자리 — 개막 전에도 보이는 섹션이라 다섯의 공통점인 "이 행사에서 볼 수 있는 것" 으로 부른다.
     푸드존은 프로그램 목록에서 빼내 여기로 옮겼다(현장에서 골라 사는 것). 맵스는 배치도가 공개돼야 선다.
     목록 섹션이라 제목 → 첫 줄은 줄 위 여백(12)이 맡는다 — 시안 제목 아래 4. 줄 사이 헤어라인은 글자 시작선(54)부터.
     */
    @ViewBuilder private func onsiteSection(_ e: HoyolandEvent) -> some View {
        let kinds = onsiteKinds(e)
        VStack(alignment: .leading, spacing: 0) {
            GldsSection("둘러보기", top: 0, bottom: 0, horizontal: 0, titleGap: 4) { EmptyView() }
            ForEach(Array(kinds.enumerated()), id: \.offset) { i, kind in
                if i > 0 { GldsHairline().padding(.leading, 54) }
                onsiteLink(kind, e)
            }
        }
    }

    /// 둘러보기의 줄 종류.
    private enum OnsiteKind { case stage, goods, booth, food, map }

    /// **지난 회차(보관본)는 자료가 있는 줄만 세운다**(10/6) — 끝난 행사에 「공개 전」 줄이 서면 틀린 말이다.
    /// 지금 회차는 예전 그대로다(시간표 · 굿즈 · 부스는 비어도 「공개 전」으로 선다). (Android 와 같다)
    private func onsiteKinds(_ e: HoyolandEvent) -> [OnsiteKind] {
        var kinds: [OnsiteKind] = []
        if !readOnly || e.hasTimetable { kinds.append(.stage) }
        if !readOnly || !e.visibleGoods.isEmpty { kinds.append(.goods) }
        if !readOnly || !e.booths.isEmpty { kinds.append(.booth) }
        if !e.foodPrograms.isEmpty { kinds.append(.food) }
        if e.hasMap { kinds.append(.map) }
        return kinds
    }

    /// 둘러보기 한 줄 — 누르면 그 하위 페이지로 간다.
    @ViewBuilder private func onsiteLink(_ kind: OnsiteKind, _ e: HoyolandEvent) -> some View {
        switch kind {
        case .stage:
            NavigationLink { HoyolandStageView(event: e, entry: liveEntry, readOnly: readOnly) } label: {
                // 지금 무대가 돌고 있으면 이 줄만 강조색 — **지금 열어야 하는 줄**이다(11/30 빨강을 걷었다).
                onsiteRow("IconClock", "시간표", e.onsiteStageLine(nowMillis: now), live: e.isStageLiveNow(nowMillis: now))
            }
            .buttonStyle(.plain)
        case .goods:
            NavigationLink { HoyolandGoodsView(event: e, store: store, readOnly: readOnly) } label: {
                onsiteRow("IconBag", "굿즈", e.onsiteGoodsLine(cart: liveCart))
            }
            .buttonStyle(.plain)
        case .booth:
            NavigationLink { HoyolandBoothView(event: e) } label: {
                onsiteRow("IconStore", "부스", e.onsiteBoothLine())
            }
            .buttonStyle(.plain)
        case .food:
            NavigationLink { HoyolandFoodView(event: e) } label: {
                onsiteRow("IconFork", "푸드존", e.onsiteFoodLine())
            }
            .buttonStyle(.plain)
        case .map:
            NavigationLink { HoyolandMapView(event: e, store: store, readOnly: readOnly) } label: {
                onsiteRow("IconMap", "맵스", e.onsiteMapLine())
            }
            .buttonStyle(.plain)
        }
    }

    /**
     「둘러보기」 한 줄 — 원 40(아이콘 20) → 14 → 이름 15 Bold / 요약 12 + 꺾쇠 · 위아래 12 · 최소 68.
     [live] 면 지금 무대가 도는 시간표 줄 — 원은 강조색 12% 면 · 아이콘 짙은 강조색, 요약은 점 6 + 짙은 강조색 Bold.
     */
    private func onsiteRow(_ icon: String, _ title: String, _ sub: String, live: Bool = false) -> some View {
        HoyolandBrowseRow(icon: icon, title: title, sub: sub, live: live)
    }

    private func programColor(_ e: HoyolandEvent, _ game: String) -> Color {
        let raw = e.stageColor(game: game)
        return raw == 0 ? GLGColor.textSecondary : Color(argb64: raw)
    }

    /** 「입장 특전」 섹션이 서는가 — 호출부가 띠 · 자리를 가른다. */
    private func hasPrograms(_ e: HoyolandEvent) -> Bool { !e.perkPrograms.isEmpty }

    /**
     「입장 특전」(웰컴 키트) — 넓은 창 두 열이 섹션 여백까지 걸어 쓴다(한 열은 [sectionView]).
     뒤에 띠가 오면 아래 6(줄 아래 14 + 6 — 띠까지 눈에 20), 열 끝이면 20.
     */
    @ViewBuilder private func programBlocks(_ e: HoyolandEvent, bottom: CGFloat = 6) -> some View {
        if !e.perkPrograms.isEmpty {
            programList(e, title: "입장 특전", list: e.perkPrograms).hoyolandSection(bottom: bottom)
        }
    }

    /**
     입장 특전 — 웰컴 키트(10/6, 「응모 · 특전」 섹션에서 갈라 섰다). 표에 딸린 것이라 예매 바로 아래다. (Android `programList` 와 같다)

     27.60.0 시안 NP — 공통 키트는 「모두 받아요」 한 덩이, 게임별 키트는 [게임색 막대 3][이름 · 구성품 · 리딤코드 보상 · 기한].
     설명 글은 Shared `HoyolandProgram.perkDetail` 이 가른다. null 인 줄만 옛 모양(보관본 화면은 섹션 전체)
     (게임 배지 + 제목 · 설명 글 통째 · 마감 배지)으로 그려 글을 잃지 않는다.
     **헤어라인 목록**(10/1) — 줄 위아래 14 로 덩이를 띄운다. 제목 → 첫 줄도 줄 위 여백 14 가 맡는다. 섹션 여백 · 띠는 호출부가 건다.
     */
    @ViewBuilder private func programList(_ e: HoyolandEvent, title: String, list: [HoyolandProgram]) -> some View {
        if !list.isEmpty {
            let games = list.map { e.programGame(title: $0.title) }
            VStack(alignment: .leading, spacing: 0) {
                GldsSection(title, top: 0, bottom: 0, horizontal: 0, titleGap: 0) {
                    EmptyView()
                } trailing: {
                    if games.contains(where: { !$0.isEmpty }) {
                        Text("예매 때 고른 게임 1종").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                    }
                }
                ForEach(Array(list.enumerated()), id: \.offset) { i, p in
                    if i > 0 { HoyolandHairline() }
                    programRow(e, p, game: games[i])
                }
            }
        }
    }

    /// 입장 특전 한 건 — 가를 수 있으면 새 모양([perkRow]), `perkDetail` 이 null 인 항목만 옛 모양([legacyProgramRow]).
    @ViewBuilder private func programRow(_ e: HoyolandEvent, _ p: HoyolandProgram, game: String) -> some View {
        // 지난 회차(보관본)는 꼴이 회차마다 달라 섹션 전체를 옛 모양 그대로 그린다(27.60.0 QA).
        if !readOnly, let perk = p.perkDetail() {
            perkRow(e, perk, game: game)
        } else {
            legacyProgramRow(e, p)
        }
    }

    /// 옛 모양 — 게임 배지 + 제목 14 Bold · 설명 글 13 통째 · 마감 배지(지난 마감은 회색).
    private func legacyProgramRow(_ e: HoyolandEvent, _ p: HoyolandProgram) -> some View {
        // 지난 회차 화면은 줄 제목에 게임 이름이 이미 있어 배지를 세우지 않는다(HoyolandEvent.programGameTags).
        let pg = e.programGameTags ? e.programGame(title: p.title) : ""
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                if !pg.isEmpty {
                    hoyoGameBadge(e.stageLabel(game: pg), programColor(e, pg))
                }
                Text(p.title).font(.pretendard(size: 14, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary)
                Spacer(minLength: 0)
            }
            if !p.desc.isEmpty {
                // 웰컴 키트처럼 구성품을 줄바꿈으로 늘어놓는 값이 있어 줄간을 넉넉히 준다.
                HoyolandListText(text: p.desc, size: 13, lineSpacing: 5)
                    .foregroundStyle(GLGColor.textSecondary)
                    .padding(.top, 10)
            }
            if !p.deadline.isEmpty {
                // 이미 지난 마감은 회색 — 강조색이면 아직 응모할 수 있는 것처럼 읽힌다.
                let past = e.isDeadlinePast(deadline: p.deadline, nowMillis: now)
                GldsBadge(label: p.deadline, tone: past ? .neutral : .accent).padding(.top, 10)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, 14)
    }

    /**
     입장 특전 새 모양(시안 NP) — [game] 이 비면 공통 키트, 있으면 게임별 키트. 위아래 14.
     - 공통: 「모두 받아요」 15 Bold → 4 → 구성품 「 · 」 한 줄 14 → 8 → 안내 문단 12(머리말을 맨 앞에 합친다).
     - 게임별: [게임색 막대 3 · 내용 높이] → 12 → [이름 15 Bold → 4 → 구성품 14 → 8 → 「리딤코드」 12 + 8 + 보상 13 Medium
       → 8 → 안내 12 → 8 → 시계 14 + 6 + 기한 12]. 지난 기한도 같은 회색이라 지났는지로 가르지 않는다.
     */
    @ViewBuilder private func perkRow(_ e: HoyolandEvent, _ perk: HoyolandPerkDetail, game: String) -> some View {
        if game.isEmpty {
            VStack(alignment: .leading, spacing: 0) {
                Text("모두 받아요").font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                perkItems(perk).padding(.top, 4)
                if hasPerkNotes(perk) { perkNotes(perk).padding(.top, 8) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.vertical, 14)
        } else {
            HStack(alignment: .top, spacing: 12) {
                RoundedRectangle(cornerRadius: 2, style: .continuous)
                    .fill(programColor(e, game))
                    .frame(width: 3)
                perkGameBody(perk, game: game)
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.vertical, 14)
        }
    }

    private func perkGameBody(_ perk: HoyolandPerkDetail, game: String) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(perk.name.isEmpty ? game : perk.name)
                .font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
            perkItems(perk).padding(.top, 4)
            if !perk.rewards.isEmpty {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text("리딤코드").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                    Text(perk.rewards.joined(separator: " · "))
                        .font(.pretendard(size: 13, weight: .medium)).foregroundStyle(hoyoInk2)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.top, 8)
            }
            if hasPerkNotes(perk) { perkNotes(perk).padding(.top, 8) }
            if !perk.deadline.isEmpty {
                HStack(spacing: 6) {
                    GLGLineIcon("IconClock", size: 14).foregroundStyle(GLGColor.textSecondary)
                    Text(perk.deadline).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                }
                .padding(.top, 8)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// 구성품 「 · 」 한 줄 14(줄 1.45).
    private func perkItems(_ perk: HoyolandPerkDetail) -> some View {
        Text(perk.items.joined(separator: " · "))
            .font(.pretendard(size: 14)).foregroundStyle(GLGColor.textPrimary)
            .lineSpacing(4)
            .fixedSize(horizontal: false, vertical: true)
    }

    /// 안내 문단이 있는가 — 머리말 + 안내.
    private func hasPerkNotes(_ perk: HoyolandPerkDetail) -> Bool { !perk.lead.isEmpty || !perk.notes.isEmpty }

    /// 안내 문단 12 #6C727A(줄 1.5). 머리말(첫 구성품 앞 문장)은 버리지 않고 맨 앞에 같이 싣는다(27.60.0 QA — 글 손실 없음).
    private func perkNotes(_ perk: HoyolandPerkDetail) -> some View {
        Text((perk.lead + perk.notes).joined(separator: "\n"))
            .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
            .lineSpacing(4)
            .fixedSize(horizontal: false, vertical: true)
    }

    // ── 지난 행사 — 실제 개최 이력(최신순), **연도 타임라인 · 늘 펼침**(27.60.0, 접기를 걷었다). (Android 와 같다)
    // 사실 파싱(연도 · 기간 · 관람객 · 티켓 · 참여 IP)은 Shared `HoyolandPastEvent.summary`.
    // 공지 한 줄은 여기 끝에 붙이지 않는다 — 상단(히어로)에만 선다(10/6, `topNotice`). 섹션 여백 · 띠는 호출부가 건다.
    //
    // [slice] · [hideTitle] 은 넓은 창이 이 목록을 **두 열에 나눠 세울 때**만 쓴다([wideColumns]) — 오른쪽 열은 뒤쪽 절반만
    // 그리고, 제목은 자리만 차지하게 숨겨 두 열의 첫 줄이 같은 높이에 선다.
    @ViewBuilder private func pastSection(_ e: HoyolandEvent, slice: Range<Int>? = nil,
                                          hideTitle: Bool = false) -> some View {
        if hideTitle {
            VStack(alignment: .leading, spacing: 14) {
                Text("지난 행사").font(.pretendard(size: 17, weight: .bold)).hidden()
                pastTimeline(e, slice: slice)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } else {
            GldsSection("지난 행사", top: 0, bottom: 0, horizontal: 0) {
                pastTimeline(e, slice: slice)
            } trailing: {
                Text("\(e.past.count)회").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
            }
        }
    }

    private func pastTimeline(_ e: HoyolandEvent, slice: Range<Int>?) -> some View {
        let _ = archiveTick
        let rows = Array(e.past.enumerated()).filter { slice?.contains($0.offset) ?? true }
        let lastOffset = rows.last?.offset ?? -1
        return VStack(alignment: .leading, spacing: 0) {
            ForEach(rows, id: \.offset) { i, p in
                // 지난 회차 안에서 또 지난 회차로 들어가지는 않는다 — 한 단계만.
                let key = readOnly ? "" : HoyolandApi.shared.archiveKeyOf(past: p)
                pastTimelineItem(p.summary(), latest: i == 0, last: i == lastOffset, key: key)
            }
        }
    }

    /**
     지난 행사 한 회차 — [연도 56] 12 [레일 14] 12 [내용], 회차 사이 24(시안 NP).
     레일 점은 맨 위(최신)만 짙은 강조색, 점 사이 세로선(2 · #EDEFF3)은 마지막 회차 아래로는 없다.
     사실이 없는 칸은 그 요소만 뺀다. [key] 가 있으면(보관본이 있는 회차) 「상세 보기」가 선다.
     */
    private func pastTimelineItem(_ s: HoyolandPastSummary, latest: Bool, last: Bool, key: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            pastYearColumn(s)
            pastRailDot(latest).frame(width: 14).padding(.top, 6)
            pastBody(s, key: key)
        }
        .padding(.bottom, last ? 0 : 24)
        // 레일 선 — 이 회차 점 아래(14)부터 다음 회차 점 위(아래 24 + 6)까지. 다음 점이 위에 덮인다.
        .background(alignment: .topLeading) {
            if !last {
                hoyoTrack
                    .frame(width: 2)
                    .padding(.top, 14).padding(.bottom, -6)
                    .padding(.leading, 56 + 12 + 6)
            }
        }
    }

    private func pastYearColumn(_ s: HoyolandPastSummary) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(s.year)
                .font(.pretendard(size: 20, weight: .bold)).monospacedDigit()
                .foregroundStyle(GLGColor.textPrimary)
            if !s.tag.isEmpty { GldsBadge(label: s.tag) }
        }
        .frame(width: 56, alignment: .leading)
    }

    /// 레일 점 12 — 최신은 짙은 강조색 + 바깥 3 옅은 테, 나머지는 흰 속 + #A7B1AE 테 2.
    @ViewBuilder private func pastRailDot(_ latest: Bool) -> some View {
        if latest {
            Circle().fill(accent.deep)
                .frame(width: 12, height: 12)
                .background(Circle().fill(accent.primary.opacity(0.12)).padding(-3))
        } else {
            Circle().fill(Color.white)
                .overlay(Circle().strokeBorder(hoyoChevron, lineWidth: 2))
                .frame(width: 12, height: 12)
        }
    }

    /// 기간 15 Bold → 2 → 장소 13 → 12 → [관람객 | 티켓] → 12 → 참여 IP 뱃지 → 10 → 구성 13 → 10 → 상세 보기.
    private func pastBody(_ s: HoyolandPastSummary, key: String) -> some View {
        let cells: [(String, String)] = [("관람객", s.visitors), ("티켓", s.ticket)].filter { !$0.1.isEmpty }
        return VStack(alignment: .leading, spacing: 0) {
            if !s.period.isEmpty {
                Text(s.period).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
            }
            if !s.venue.isEmpty {
                Text(s.venue).font(.pretendard(size: 13)).foregroundStyle(hoyoInk2).padding(.top, 2)
            }
            if !cells.isEmpty {
                hoyoStatCells(cells, cellGap: 12, vertical: 10, labelGap: 2, valueSize: 15).padding(.top, 12)
            }
            if !s.ips.isEmpty { pastIPs(s.ips).padding(.top, 12) }
            if !s.composition.isEmpty {
                Text(s.composition).font(.pretendard(size: 13)).foregroundStyle(hoyoInk2)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 10)
            }
            if !key.isEmpty { pastOpenLink(key).padding(.top, 10) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// 참여 IP — GLDS 뱃지(중립) · 뱃지 사이 6 · 줄 사이 6.
    private func pastIPs(_ ips: [String]) -> some View {
        FlowLayout(spacing: 6, lineSpacing: 6) {
            ForEach(Array(ips.enumerated()), id: \.offset) { _, ip in GldsBadge(label: ip) }
        }
    }

    /// 「상세 보기」 13 SemiBold 짙은 강조색 + 꺾쇠 — 그 회차 보관본으로.
    private func pastOpenLink(_ key: String) -> some View {
        NavigationLink { HoyolandArchiveView(store: store, key: key) } label: {
            HStack(spacing: 2) {
                Text("상세 보기").font(.pretendard(size: 13, weight: .semibold))
                Image(systemName: "chevron.right").font(.system(size: 11, weight: .semibold))
            }
            .foregroundStyle(accent.deep)
            .padding(.vertical, 2)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

}

/**
 히어로 크기 단계 — 상세 · 게임정보 탭 섹션 · 홈이 같은 히어로를 크기만 바꿔 쓴다(12/1 Mia, 시안 「호요랜드 섹션」).
 Android `HoyolandHeroScale` 과 같은 값.
 */
struct HoyolandHeroScale {
    /// 큰 숫자 · 단위 글자 크기, 숫자 → 단위 사이, 상태 줄 → 숫자 간격, 숫자 줄 높이 · 자간.
    let number: CGFloat, unit: CGFloat, numberGap: CGFloat, numberTop: CGFloat, numberLine: CGFloat, numberTracking: CGFloat
    /// 숫자 → 장소(개막 전) · 숫자 → 무대 제목 · 메타 → 진행 막대.
    let placeTop: CGFloat, stageTop: CGFloat, progressTop: CGFloat
    /// 입장 줄 · 지도 · 공식 두 칸 · 공지까지 그리는가 — 홈은 숫자 아래 한 줄로 끝난다.
    var full = true
    /// 종료 「행사가 끝났어요」 · 요약 3칸 — 상세만.
    var endSummary = false
    static let detail = HoyolandHeroScale(number: 64, unit: 16, numberGap: 8, numberTop: 20, numberLine: 64, numberTracking: -1,
                                          placeTop: 12, stageTop: 12, progressTop: 16, endSummary: true)
    static let section = HoyolandHeroScale(number: 40, unit: 16, numberGap: 4, numberTop: 16, numberLine: 40, numberTracking: -0.5,
                                           placeTop: 8, stageTop: 12, progressTop: 16)
    static let home = HoyolandHeroScale(number: 26, unit: 15, numberGap: 4, numberTop: 14, numberLine: 30, numberTracking: 0,
                                        placeTop: 6, stageTop: 8, progressTop: 12, full: false)
}

/// 무대 원색(점 · 막대 · 진행선)과 흰 바탕 글자색(대비 4.5). 공통 무대면 강조색 · 짙은 강조색.
/// 히어로와 상세 떠 있는 바가 같이 쓴다.
func hoyoStageInk(_ e: HoyolandEvent, _ game: String, _ accent: GLGAccent) -> (fill: Color, text: Color) {
    let raw = e.stageColor(game: game)
    if raw == 0 { return (accent.primary, accent.deep) }
    let c = Color(argb64: raw)
    return (c, hoyoReadable(c))
}

// ── 히어로 — 흰 바탕 · 좌우 20 · 위 16 · 아래 20(27.60.0 개편, 시안 NP1~NP4). Android `HoyolandHero` 와 같은 값.
//
// 상태 줄(점 · 단계 · 보조 · 행사 날 막대) → 큰 숫자 → 그 아래 단계별 한 덩이.
// 예매 · 시간표 버튼은 히어로에 두지 않는다 — 떠 있는 바([floatingBar])가 맡는다.
// 진행 중에만 지도 · 공식 사이트 두 칸이 히어로 맨 아래에 선다. 어드민 공지가 있으면 단계와 상관없이 맨 아래 한 줄.
// 걷은 것 — 입장권(강조색 틴트) 면 · 단계 뱃지 · 14칸 게이지 · HUD · 히어로 액션 줄(예매 주 버튼).
//
// 상세 · 게임정보 탭 섹션 · 홈이 같이 쓴다(12/1) — 바깥 틀(여백 · 바탕)은 부르는 쪽이 주고, 크기는 [scale].
// Android `HoyolandHeroBody` 와 같다.
struct HoyolandHero: View {
    let e: HoyolandEvent
    /// 내 입장권 — 개막 전 「내 입장」 · 진행 중 「오늘 입장」 줄이 읽는다. 비면 그 줄이 없다.
    var entry: Shared.HoyolandEntry = Shared.HoyolandEntry(groups: [:])
    /// 지금 시각 — 부르는 쪽이 1분마다 갱신해 넘긴다(남은 분 · 진행 막대 · 단계 전환).
    let now: Int64
    let scale: HoyolandHeroScale
    @Environment(\.glgAccent) private var accent
    @Environment(\.openURL) private var openURL

    private var phase: HoyolandPhase { e.phase(nowMillis: now) }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            heroStatusRow(e, phase)
            phaseBlock
            // 종료 · 일정 미정은 heroOff 가 자기 자리(요약 3칸 아래)에 이미 건다.
            if scale.full && !phase.isOffSeason { heroNotice(e.topNotice(nowMillis: now)) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder private var phaseBlock: some View {
        if phase.isBeforeEvent {
            heroBefore(e)
        } else if phase.isEventLive {
            heroLive(e)
        } else {
            heroOff(e, phase)
        }
    }

    /// 상태 줄 단계 — 넷만: 개막 전 · 진행 중 · 종료 · 일정 미정(Android `HeroStatusRow` 와 같은 말).
    private func heroPhaseLabel(_ phase: HoyolandPhase) -> String {
        switch phase {
        // 내일 개막도 「개막 전」 — 며칠 남았는지는 큰 숫자가 말한다. 개막 당일은 「진행 중」(27.60.0).
        case .today, .ongoing: return "진행 중"
        case .ended: return "종료"
        case .tba: return "일정 미정"
        default: return "개막 전"
        }
    }

    /// 상태 줄 — 점 8 → 6 → 단계 14 Bold → 8 → 보조 14 #4A5159 · 오른쪽 끝 행사 날 막대.
    @ViewBuilder private func heroStatusRow(_ e: HoyolandEvent, _ phase: HoyolandPhase) -> some View {
        // 일정 미정 · 6일을 넘는 행사는 0 — 막대를 숨긴다(12/1 Mia, Shared).
        let cells = Int(e.heroDayCells(nowMillis: now))
        let filled = Int(e.heroDaysFilled(nowMillis: now))
        let tickOn = phase.isEventLive ? accent.deep : GLGColor.textSecondary
        HStack(spacing: 0) {
            heroStatusDot(phase)
            Text(heroPhaseLabel(phase))
                .font(.pretendard(size: 14, weight: .bold))
                .foregroundStyle(phase.isOffSeason ? hoyoInk2 : accent.deep)
                .padding(.leading, 6)
            Text(e.heroStatusDetail(nowMillis: now))
                .font(.pretendard(size: 14)).foregroundStyle(hoyoInk2)
                .lineLimit(1)
                .padding(.leading, 8)
            Spacer(minLength: 0)
            if cells > 0 {
                heroDayTicks(cells, filled: filled, on: tickOn).padding(.leading, 8)
            }
        }
    }

    /// 상태 점 8 — 개막 전 흰 속 + 짙은 강조색 테 2 · 진행 중 짙은 강조색 + 바깥 3 옅은 테(멈춤) · 종료 · 미정 #6C727A.
    @ViewBuilder private func heroStatusDot(_ phase: HoyolandPhase) -> some View {
        if phase.isBeforeEvent {
            Circle().fill(Color.white)
                .overlay(Circle().strokeBorder(accent.deep, lineWidth: 2))
                .frame(width: 8, height: 8)
        } else if phase.isEventLive {
            // 옅은 테 3 은 자리를 먹지 않는다(시안 box-shadow) — 점 뒤에 그린다.
            Circle().fill(accent.deep)
                .frame(width: 8, height: 8)
                .background(Circle().fill(accent.primary.opacity(0.12)).padding(-3))
        } else {
            Circle().fill(GLGColor.textSecondary).frame(width: 8, height: 8)
        }
    }

    /// 행사 날 막대 — 하루 하나 · 14 × 4 · 반경 2 · 사이 3 · 빈 칸 #E3E5EA.
    private func heroDayTicks(_ cells: Int, filled: Int, on: Color) -> some View {
        HStack(spacing: 3) {
            ForEach(0..<cells, id: \.self) { i in
                RoundedRectangle(cornerRadius: 2, style: .continuous)
                    .fill(i < filled ? on : Color(hex: 0xFFE3E5EA))
                    .frame(width: 14, height: 4)
            }
        }
    }

    /// 큰 숫자 줄 — 상태 줄 → 숫자 Bold(고정폭) → 단위 SemiBold #4A5159, 기준선 맞춤. 크기 · 사이는 [scale](상세 64 · 섹션 40 · 홈 26).
    private func heroBigNumber(_ number: String, _ unit: String, _ color: Color) -> some View {
        HStack(alignment: .lastTextBaseline, spacing: scale.numberGap) {
            Text(number)
                .font(.pretendard(size: scale.number, weight: .bold)).kerning(scale.numberTracking)
                .monospacedDigit()
                .foregroundStyle(color)
                .lineLimit(1)
                // 줄 높이 = [scale.numberLine] — 글꼴 줄 상자(약 1.19배)를 가운데로 깎는다(Android lineHeight · Alignment.Center 와 같다).
                // frame 은 기준선 정렬 값을 그대로 넘겨 단위와 기준선 맞춤이 유지된다.
                .frame(height: scale.numberLine)
            Text(unit)
                .font(.pretendard(size: scale.unit, weight: .semibold))
                .foregroundStyle(hoyoInk2)
        }
        .padding(.top, scale.numberTop)
    }

    /// 개막 전 — 남은 날 · 장소 · 내 입장. 날짜는 상태 줄이 말하므로 아래 줄은 장소만(12/1). 빠진 줄은 위 간격째 빠진다.
    @ViewBuilder private func heroBefore(_ e: HoyolandEvent) -> some View {
        let first = e.nextEntryYmd(entry: entry, nowMillis: now)
        heroBigNumber("\(Int(e.daysUntilStart(nowMillis: now)))", "일 뒤 개막", accent.deep)
        if !e.venueRowLabel.isEmpty {
            Text(e.venueRowLabel)
                .font(.pretendard(size: 14)).foregroundStyle(hoyoInk2)
                .lineLimit(1)
                .padding(.top, scale.placeTop)
        }
        if scale.full && !first.isEmpty {
            let others = Int(e.entryDayCount(entry: entry)) - 1
            let value = "\(e.dayTabLabel(ymd: first)) \(e.entryGroupTime(entry: entry, ymd: first))"
            heroEntryLine("내 입장", value, others > 0 ? "외 \(others)일" : "").padding(.top, 12)
        }
    }

    /// 진행 중 — 지금 무대 · 다음 무대 · 무대 없음 셋 중 하나 + 오늘 입장 + 지도 · 공식 두 칸(홈은 숫자 덩이까지).
    @ViewBuilder private func heroLive(_ e: HoyolandEvent) -> some View {
        let live = e.liveStageSlot(nowMillis: now)
        // 다음 무대 — 60분 미만은 남은 분, 그 이상(무대 사이 · 아침 첫 무대 전)은 시각 「09:00 다음 무대」(Shared).
        let next = live == nil ? e.nextStageWait(nowMillis: now) : nil
        if let live {
            heroLiveStage(e, live)
        } else if let next {
            heroBigNumber(next.number, next.unit, GLGColor.textPrimary)
            heroStageText(next.slot.slot.title, [next.slot.rangeLabel, next.slot.slot.game, afterNextLabel(e)])
        } else {
            heroBigNumber("\(Int(e.dayOrdinal(nowMillis: now)))", "일차", accent.deep)
        }
        if scale.full {
            if live != nil || next != nil { heroTodayEntry(e) }
            heroLinks(e)
        }
    }

    /// 지금 무대 — 남은 분(짙은 게임색) · 무대명 · 「시각 · 게임 · 다음 HH:mm」 · 진행 막대(게임색 원색).
    @ViewBuilder private func heroLiveStage(_ e: HoyolandEvent, _ live: StageSlot) -> some View {
        let ink = hoyoStageInk(e, live.slot.game, accent)
        let nextLabel = e.nextStageSlot(nowMillis: now).map { "다음 \($0.slot.time)" } ?? ""
        heroBigNumber("\(Int(live.remainMin))", "분 남음", ink.text)
        heroStageText(live.slot.title, [live.rangeLabel, live.slot.game, nextLabel])
        heroProgress(Double(live.progress), ink.fill).padding(.top, scale.progressTop)
    }

    /// 다음 무대 **그다음** 편 — 「이후 18:00」. 없으면 빈 문자열.
    private func afterNextLabel(_ e: HoyolandEvent) -> String {
        e.stageSlotAfterNext(nowMillis: now).map { "이후 \($0.slot.time)" } ?? ""
    }

    /// 무대 제목 15 SemiBold → 4 → 「시각 · 게임 · 다음」 13 #4A5159. 줄 수 제한 없이 줄바꿈, 홈만 제목 한 줄 말줄임.
    @ViewBuilder private func heroStageText(_ title: String, _ meta: [String]) -> some View {
        let line = meta.filter { !$0.isEmpty }.joined(separator: " · ")
        Text(title)
            .font(.pretendard(size: 15, weight: .semibold)).foregroundStyle(GLGColor.textPrimary)
            .lineLimit(scale.full ? nil : 1)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, scale.stageTop)
        Text(line)
            .font(.pretendard(size: 13)).monospacedDigit().foregroundStyle(hoyoInk2)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, 4)
    }

    /// 진행 막대 — 높이 6 · 반경 3 · 트랙 #EDEFF3 · 채움 게임색 원색.
    private func heroProgress(_ progress: Double, _ fill: Color) -> some View {
        let p = CGFloat(min(max(progress, 0), 1))
        return GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(hoyoTrack)
                Capsule().fill(fill).frame(width: geo.size.width * p)
            }
        }
        .frame(height: 6)
    }

    /// 「내 입장 10.2(토) B조 10:30 외 1일」 — 표 아이콘 16 · 값만 짙은 강조색 Bold, 사이 6.
    private func heroEntryLine(_ label: String, _ value: String, _ tail: String) -> some View {
        HStack(spacing: 6) {
            GLGLineIcon("IconTicket", size: 16).foregroundStyle(hoyoInk2)
            Text(label).font(.pretendard(size: 14)).foregroundStyle(hoyoInk2)
            Text(value).font(.pretendard(size: 14, weight: .bold)).foregroundStyle(accent.deep)
            if !tail.isEmpty {
                Text(tail).font(.pretendard(size: 14)).foregroundStyle(hoyoInk2)
            }
        }
    }

    /// 진행 중 「오늘 입장」 — 오늘 가는 날로 정해 둔 사람만.
    @ViewBuilder private func heroTodayEntry(_ e: HoyolandEvent) -> some View {
        let mine = e.entryGroupTime(entry: entry, ymd: e.todayEventYmd(nowMillis: now))
        if !mine.isEmpty {
            heroEntryLine("오늘 입장", mine, "").padding(.top, 14)
        }
    }

    /// 지도 · 공식 사이트 두 칸 — 진행 중에만(개막 전은 떠 있는 바 원 버튼이 맡는다). 주소가 있는 칸만 선다(하나면 전폭).
    @ViewBuilder private func heroLinks(_ e: HoyolandEvent) -> some View {
        let mapURL = hoyoURL(e.mapUrl)
        let officialURL = hoyoURL(e.officialUrl)
        if mapURL != nil || officialURL != nil {
            HStack(spacing: 8) {
                if let mapURL {
                    heroLink("IconPin", "지도", e.venueTicketLabel) { openURL(mapURL) }
                }
                if let officialURL {
                    heroLink("IconGlobe", "공식 사이트", "공지 · 입장 안내") { openURL(officialURL) }
                }
            }
            .padding(.top, 18)
        }
    }

    /// 두 칸 버튼 한 칸 — 높이 56 · 반경 16 · #F2F4F6 · 안 좌우 12 · 흰 원 32(아이콘 18 짙은 강조색) → 10 → 이름 14 Bold → 1 → 설명 12 #4A5159(면 위 대비 4.5).
    private func heroLink(_ icon: String, _ name: String, _ desc: String, _ action: @escaping () -> Void) -> some View {
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        return Button(action: action) {
            HStack(spacing: 10) {
                GLGLineIcon(icon, size: 18)
                    .foregroundStyle(accent.deep)
                    .frame(width: 32, height: 32)
                    .background(Color.white, in: Circle())
                VStack(alignment: .leading, spacing: 1) {
                    Text(name).font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                    Text(desc).font(.pretendard(size: 12)).foregroundStyle(hoyoInk2).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12)
            .frame(maxWidth: .infinity)
            .frame(height: 56)
            .background(gldsBandColor, in: shape)
            .contentShape(shape)
        }
        .buttonStyle(GldsFloatingBarPress())
    }

    /// 종료 — 「행사가 끝났어요」 28 Bold · 요약 3칸(상세만) · 공지. 일정 미정은 공지만.
    @ViewBuilder private func heroOff(_ e: HoyolandEvent, _ phase: HoyolandPhase) -> some View {
        if phase == .ended && scale.endSummary {
            let stats = heroEndStats(e)
            Text("행사가 끝났어요")
                .font(.pretendard(size: 28, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                .padding(.top, 18)
            if !stats.isEmpty {
                hoyoStatCells(stats, cellGap: 16, vertical: 14, labelGap: 4, valueSize: 17).padding(.top, 18)
            }
        }
        if scale.full { heroNotice(e.topNotice(nowMillis: now)) }
    }

    /// 종료 요약 [기간 | 무대 | 참여 게임] — 값이 없는 칸은 뺀다.
    private func heroEndStats(_ e: HoyolandEvent) -> [(String, String)] {
        let stages = e.days.reduce(0) { $0 + $1.slots.count }
        let days = Int(e.dayCount)
        let all: [(String, String)] = [
            ("기간", days > 0 ? "\(days)일" : ""),
            ("무대", stages > 0 ? "\(stages)편" : ""),
            ("참여 게임", e.lineup.isEmpty ? "" : "\(e.lineup.count)개"),
        ]
        return all.filter { !$0.1.isEmpty }
    }

    /// 히어로 공지 줄 — 원 36 #F2F4F6 + 종 18 #4A5159 → 12 → 문구 14 #1A1C1E(줄 1.45), 위 18. 공지가 비면 없다.
    @ViewBuilder private func heroNotice(_ notice: String) -> some View {
        if !notice.isEmpty {
            HStack(spacing: 12) {
                GLGLineIcon("IconBell", size: 18)
                    .foregroundStyle(hoyoInk2)
                    .frame(width: 36, height: 36)
                    .background(gldsBandColor, in: Circle())
                HoyolandListText(text: notice, size: 14, lineSpacing: 4)
                    .foregroundStyle(GLGColor.textPrimary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.top, 18)
        }
    }
}

// MARK: - 홈·일정 탭 진입점


/**
 호요랜드 홈 섹션 — 개막이 가까울 때(D-60 이내)만 뜬다.

 상시 섹션으로 두지 않는 이유: 1년에 나흘 하는 행사라, 평소엔 홈에서 한 칸을 차지한 채
 아무것도 알려주지 않는다.

 12/1 개편(시안 「호요랜드 섹션」 H1 · H2) — 입장권 면 · 바깥 여백 12 · 강조색 틴트를 걷고 일반 홈 섹션
 (위 18 · 좌우 20 · 아래 20)으로. 머리(회차명 + 「전체 ›」) → 14 → 상세 히어로와 같은 부품([HoyolandHero])을
 홈 크기(큰 숫자 26)로. 공지 · 입장 · 두 칸 · 예매 · 바로가기는 없다. 머리 「전체 ›」 · 본문 누름 → 상세.
 Android `DashHoyolandCard` 와 같은 규격.
 */
struct HoyolandHomeCard: View {
    var onTap: () -> Void = {}
    @State private var event: HoyolandEvent = HoyolandApi.shared.current
    /// 지금 시각 — 상세와 같은 분 경계 틱(남은 분 · 진행 막대 · 단계 전환).
    @State private var now: Int64 = nowMs()

    var body: some View {
        // 노출 판정을 호출부에 맡기지 않는다 — 홈과 일정 탭이 각자 조건을 쓰면 한쪽만 D-60 이
        // 되는 식으로 갈라진다. 띄울 때가 아니면 이 뷰가 스스로 아무것도 그리지 않는다.
        //
        // 로더는 **늘 있는 크기 0 뷰**에 건다. `Group { if … }` 에 걸면 숨은 동안엔 붙을 뷰가 없어
        // `.task`/`.onChange` 가 안 돌고, 그러면 D-60 이 되어도 앱을 새로 켜기 전엔 안 뜬다.
        // 섹션 여백과 아래 헤어라인(좌우 20 들임)도 이 뷰가 갖는다 — 홈에서 걸면 숨은 날에도 빈 여백 · 선이 남는다.
        VStack(spacing: 0) {
            Color.clear.frame(height: 0).loadHoyoland(into: $event)
            if event.isFeatured(nowMillis: now) {
                section
                GldsHairline(inset: 20).background(Color.white)
            }
        }
        .hoyolandNowTicker($now)
    }

    private var section: some View {
        VStack(alignment: .leading, spacing: 0) {
            HomeSectionHeader(title: event.detailTitle, actionTitle: "전체 ›", action: onTap)
            // 본문은 버튼(VoiceOver 버튼 특성) — 머리 「전체 ›」 버튼은 label 밖에 둬 겹치지 않는다(홈 「이번 주 일정」 · 「게임 소식」과 같은 틀).
            Button(action: onTap) {
                HoyolandHero(e: event, now: now, scale: .home).padding(.top, 14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 20).padding(.top, 18).padding(.bottom, 20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.white)
    }
}

/**
 일정 페이지 맨 위의 호요랜드 줄 — 주간 표에 못 올라가는 오프라인 행사를 알리는 자리.

 카드를 크게 만들지 않는다. 이 페이지의 본론은 픽업·이벤트 마감이고, 행사는 "그날 비워 둬라"
 한 마디면 충분하다 — 자세한 건 탭해서 호요랜드 페이지에서 본다.
 */
struct HoyolandScheduleBanner: View {
    var onOpen: () -> Void = {}
    @Environment(\.glgAccent) private var accent
    @State private var event: HoyolandEvent = HoyolandApi.shared.current
    /// 노출 판정 시각 — 홈 섹션과 같은 분 경계 틱(켜 둔 채 D-60 · 종료를 넘으면 그 분에 들고 난다, Android `rememberFeaturedHoyoland`).
    @State private var now: Int64 = nowMs()

    var body: some View {
        // 로더는 **늘 있는 크기 0 뷰**에 건다 — 숨은 동안에도 재로딩이 돌아야 D-60 에 스스로 나타난다
        // (`Group { if … }` 에 걸면 붙을 뷰가 없다). 바깥 간격이 없는 자리라 0 높이는 흔적을 남기지 않는다.
        VStack(spacing: 0) {
            Color.clear.frame(height: 0).loadHoyoland(into: $event)
            // 아래 여백을 **배너 안에서** 준다. 이 뷰는 D-60 밖이면 스스로 사라지는데,
            // 간격을 바깥(일정 페이지)에 두면 배너가 없는 날에도 빈 16pt 가 남는다.
            // 반대로 간격을 아예 빼 두면 다음 줄("시작 · 종료")과 맞붙는다
            // (일정 페이지의 LazyVStack 은 spacing 이 0 이라 사이를 벌려 주지 않는다).
            // 카드 없이 한 줄 + 아래 헤어라인(10/6) — 줄이 아래 14 를 갖고, 헤어라인 뒤 16 은 예전 카드 아래 간격(Android 와 같다).
            if event.isFeatured(nowMillis: now) {
                VStack(spacing: 0) { banner; GiHairline() }.padding(.bottom, 16)
            }
        }
        .hoyolandNowTicker($now)
    }

    private var banner: some View {
        // 카드 면 없이 섹션 안의 한 줄 — 아이콘 칸 + 제목 · 기간 + 상태. 위는 탭 아래 22 가 대신한다.
        Button(action: onOpen) {
            HStack(spacing: 0) {
                ZStack {
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(accent.primary.opacity(0.12)).frame(width: 34, height: 34)
                    Image(systemName: "party.popper.fill").font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(accent.primary)
                }
                .padding(.trailing, 12)
                VStack(alignment: .leading, spacing: 2) {
                    Text(event.edition).font(.pretendard(size: 15, weight: .bold))
                        .foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                    Text(event.periodLongLabel).font(.pretendard(size: 13))
                        .foregroundStyle(GLGColor.textSecondary).lineLimit(1).minimumScaleFactor(0.85)
                }
                Spacer(minLength: 8)
                Text(event.statusLabel(nowMillis: now))
                    .font(.pretendard(size: 13, weight: .bold)).foregroundStyle(accent.primary)
            }
            .padding(.bottom, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 공용 서브뷰

// GLDS 회색 단계 — 가이드 토큰 값(Android `HoyoInk2` · `HoyoChevron` · `HoyoTrack` 과 같다).
/// 보조 진한 글자.
private let hoyoInk2 = Color(hex: 0xFF4A5159)
/// 꺾쇠 · 레일 빈 점 테.
private let hoyoChevron = Color(hex: 0xFFA7B1AE)
/// 진행 막대 트랙 · 레일 선.
private let hoyoTrack = Color(hex: 0xFFEDEFF3)

/**
 라벨 / 값 칸 줄 — 위아래 헤어라인, 칸 사이 세로 헤어라인 1, 첫 칸 왼쪽 여백 0, 칸은 같은 폭.
 히어로 종료 요약 3칸과 「지난 행사」 관람객 · 티켓 2칸이 같이 쓴다. Android `HoyolandStatCells` 와 같은 값.
 */
@MainActor
private func hoyoStatCells(_ cells: [(String, String)], cellGap: CGFloat, vertical: CGFloat,
                           labelGap: CGFloat, valueSize: CGFloat) -> some View {
    VStack(spacing: 0) {
        GldsHairline()
        HStack(spacing: 0) {
            ForEach(Array(cells.enumerated()), id: \.offset) { i, cell in
                if i > 0 { gldsHairColor.frame(width: 1) }
                hoyoStatCell(cell.0, cell.1, labelGap: labelGap, valueSize: valueSize)
                    .padding(.leading, i == 0 ? 0 : cellGap)
                    .padding(.vertical, vertical)
            }
        }
        // 세로 헤어라인이 칸 높이만큼만 서게 — Android `IntrinsicSize.Min` 과 같은 수.
        .fixedSize(horizontal: false, vertical: true)
        GldsHairline()
    }
}

@MainActor
private func hoyoStatCell(_ label: String, _ value: String, labelGap: CGFloat, valueSize: CGFloat) -> some View {
    VStack(alignment: .leading, spacing: labelGap) {
        Text(label).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
        Text(value).font(.pretendard(size: valueSize, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
    }
    .frame(maxWidth: .infinity, alignment: .leading)
}

/// 줄 사이 헤어라인 — 카드를 걷은 호요랜드 페이지(10/1)의 공용 구분선. Android `HoyolandHairline` 과 같은 값.
struct HoyolandHairline: View {
    var body: some View { GldsHairline() }
}

extension View {
    /// 카드 없는 섹션(10/1) — 화면 폭 · 좌우 20 · 위 22 · 아래 20. 섹션 사이는 `GiBand`.
    /// Android `HoyolandSectionBox` 와 같은 값. 붙박이 탭 바로 아래는 탭이 아래 10 을 두므로 `top` 을 줄인다.
    /// bottom — 마지막 내용 끝 → 띠가 눈에 20 이 되게, 20 − (마지막 줄이 스스로 가진 아래 여백)(10/1). 맨 아래 섹션은 20.
    func hoyolandSection(top: CGFloat = 22, horizontal: CGFloat = 20, bottom: CGFloat = 20) -> some View {
        self.frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, horizontal).padding(.top, top).padding(.bottom, bottom)
    }
}

/// 게임 라벨 · 상태 뱃지 — GLDS 「같은 틀의 다른 뱃지」(등급 뱃지와 같은 틀, 11/30): 높이 20 · 반경 6 · 좌우 7 · 12 Bold.
/// 기본은 `color` 14% 면 + 같은 색 글자, `filled` 면 `color` 로 채우고 흰 글자(색 면 위 상태 뱃지 · 진행 중).
/// 정보 뱃지(예매 상태 · 마감 · 메뉴 수)는 `GldsBadge` 를 쓴다. Android `HoyolandGameBadge` 와 같은 값.
@MainActor
func hoyoGameBadge(_ label: String, _ color: Color, filled: Bool = false) -> some View {
    // 14% 면 위 글자는 면 대비 4.5 를 맞춘 짙은 게임색(11/30 Mia). 면은 원색 14%.
    let text = filled ? Color.white : hoyoReadable(color, face: 0.14)
    return Text(label).font(.pretendard(size: 12, weight: .bold)).foregroundStyle(text)
        .lineLimit(1).fixedSize()
        .padding(.horizontal, 7).frame(height: 20)
        .background(filled ? color : color.opacity(0.14), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
}

/// 라벨(고정폭) + 값 — 요약 카드용(한 줄에 들어가는 자리라 라벨 칸이 더 좁다).
@MainActor
@ViewBuilder private func infoRow(_ label: String, _ value: String) -> some View {
    HStack(spacing: 0) {
        Text(label).font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary).frame(width: 48, alignment: .leading)
        Text(value).font(.pretendard(size: 13, weight: .medium)).foregroundStyle(GLGColor.textPrimary)
        Spacer(minLength: 0)
    }
}

/// 글자용 짙은 색 — `color` 를 검정 쪽으로 섞어 글자가 얹히는 면 대비 4.5 를 맞춘다(11/30 QA, 공용 계산 `readableTextArgb`).
/// `face` 는 그 색을 흰 바탕에 깐 비율(0 = 흰 바탕, 0.14 = 뱃지 면). 점 · 막대 · 면은 원색을 그대로 쓴다. Android `hoyoReadable` 과 같다.
func hoyoReadable(_ color: Color, face: Double = 0) -> Color {
    let argb = glgArgb64(color)
    return Color(argb64: GameTextColorKt.readableTextArgb(argb: argb, background: GameTextColorKt.mixArgb(a: argb, b: 0xFFFFFFFF, t: 1 - face)))
}

/// SwiftUI Color → 0xAARRGGBB(불투명) — 공용 색 계산(Kotlin `readableTextArgb` 등)에 넘길 때 쓴다.
func glgArgb64(_ c: Color) -> Int64 {
    var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
    UIColor(c).getRed(&r, green: &g, blue: &b, alpha: &a)
    func ch(_ v: CGFloat) -> Int64 { Int64((min(max(v, 0), 1) * 255).rounded()) }
    return (Int64(0xFF) << 24) | (ch(r) << 16) | (ch(g) << 8) | ch(b)
}

/// Compose `lerp(a, b, t)` 대응 — 배너 그라디언트 두 끝을 accent 하나에서 만든다.
/// (`Color.mix(with:by:)` 는 배포 대상 하한보다 높은 OS 를 요구해 직접 섞는다.)
/// 시간표 페이지의 라이브 카드도 같은 방식으로 게임색을 섞는다 — 그래서 파일 밖에서도 쓴다.
func glgMix(_ a: Color, _ b: Color, _ t: Double) -> Color {
    var r1: CGFloat = 0, g1: CGFloat = 0, b1: CGFloat = 0, a1: CGFloat = 0
    var r2: CGFloat = 0, g2: CGFloat = 0, b2: CGFloat = 0, a2: CGFloat = 0
    UIColor(a).getRed(&r1, green: &g1, blue: &b1, alpha: &a1)
    UIColor(b).getRed(&r2, green: &g2, blue: &b2, alpha: &a2)
    let f = CGFloat(t)
    return Color(.sRGB,
                 red: r1 + (r2 - r1) * f, green: g1 + (g2 - g1) * f,
                 blue: b1 + (b2 - b1) * f, opacity: a1 + (a2 - a1) * f)
}

/// 섹션 머리 오른쪽 액션 — 13 SemiBold 짙은 강조색. 누름 영역 44 — 머리 줄 높이는 그대로 두고 위아래로만 넓힌다
/// (시안 padding 13 · margin −13). 좌우 6 도 글자를 안쪽으로 밀지 않게 바깥으로 뺀다.
/// 12/1 — `HoyolandSection.seeAll` 에서 뺐다(값 그대로). 게임 일정 섹션 머리도 쓴다. Android `SectionSeeAll`.
struct SectionSeeAllButton: View {
    let action: () -> Void
    @Environment(\.glgAccent) private var accent

    var body: some View {
        Button(action: action) {
            Text("전체 보기").font(.pretendard(size: 13, weight: .semibold)).foregroundStyle(accent.deep)
                .padding(.horizontal, 6)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(.vertical, -12).padding(.trailing, -6)
    }
}
