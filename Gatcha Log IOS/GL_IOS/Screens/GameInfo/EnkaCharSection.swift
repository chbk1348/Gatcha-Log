import SwiftUI
import Shared

/// 속성색 원본값. 배지처럼 어둡게 깔아야 하는 자리가 있어 Color 가 아니라 hex 로 둔다.
func enkaElementHex(_ el: String) -> UInt32 {
    switch el {
    case "불", "화염": return 0xFFE0533D
    case "물": return 0xFF3A8DDE
    case "번개": return 0xFF9B5BD6
    case "얼음": return 0xFF4EA8C4
    case "바람": return 0xFF3FB6A0
    case "바위": return 0xFFC79A3B
    case "풀": return 0xFF5AA83C
    case "물리": return 0xFF8A9099
    // 양자 — 예전 #6C5CE7 은 번개(#9B5BD6)와 톤이 겹쳐 파스텔로 옅어지면 구분이 안 됐다.
    case "양자": return 0xFF3F46C9
    case "허수": return 0xFFE0A93B
    case "전기": return 0xFFE6C13A
    case "에테르": return 0xFFE05CAE
    // 공허 사냥꾼 셋의 특수 속성 — 기본 속성에서 한 칸 비켜 세운다.
    case "서리": return 0xFF6FC6DC   // 얼음(#4EA8C4)보다 맑게
    case "서슬": return 0xFF6E7A8C   // 물리(#8A9099)보다 짙고 푸르게
    case "루멘": return 0xFFF0D98C   // 빛 — 전기(#E6C13A)보다 채도를 낮춰 갈라둔다
    default: return 0xFF8A9099
    }
}
func enkaElementColor(_ el: String) -> Color { Color(hex: enkaElementHex(el)) }

/// 속성색을 [f] 만큼 검정 쪽으로 당긴 값. Compose 의 `lerp(base, Black, f)` 와 같은 계산이다.
func enkaElementInk(_ el: String, _ f: Double) -> Color {
    let hex = enkaElementHex(el)
    let k = 1 - f
    return Color(
        red: Double((hex >> 16) & 0xFF) / 255 * k,
        green: Double((hex >> 8) & 0xFF) / 255 * k,
        blue: Double(hex & 0xFF) / 255 * k,
    )
}

private let enkaGold = Color(hex: 0xFFD8A12E)

/// 돌파 단계 수 · 정련 눈금 칸 수 — 값은 공용 `CharDisplay.kt` 에 있다(Android 와 같은 상수).
let EnkaConstellationSteps = Int(CharDisplayKt.RANK_STEPS)
let EnkaRefineTicks = Int(CharDisplayKt.REFINE_TICKS)

/// 게임정보 탭 섹션 — Enka 쇼케이스 로스터(게임당 한 줄).
/// 원신·스타레일·젠레스를 게임별 블록으로 모두 표시. 캐릭터 탭 → [onOpen].
struct EnkaCharSection: View {
    var store: SpendingStore
    @Environment(\.glgAccent) private var accent
    let onOpen: (EnkaChar, String) -> Void
    /// 더보기 → 보유 캐릭터 전체 페이지(게임 전달)
    var onOpenAll: (String) -> Void = { _ in }
    /// 미연동 시 HoYoLAB 연동 페이지 열기
    var onOpenHoyolab: () -> Void = {}

    /// 표시 대상 — Enka 가 지원하는 3게임. (나머지 게임은 상류가 보유 캐릭터를 주지 않는다)
    private var games: [String] { ["genshin", "hsr", "zzz"] }

    var body: some View {
        // 미연동(=HoYoLAB 연동 프롬프트가 뜰 상황)이면 '내 캐릭터' 영역 전체를 숨긴다(헤더 포함).
        // 연동 유도는 데일리/프로필 섹션의 프롬프트가 담당하며, 연동되면 자동으로 로스터가 나타난다.
        if store.hoyolabConfig.isLinked {
            VStack(alignment: .leading, spacing: 4) {
                Text("내 캐릭터").font(.pretendard(size: 17, weight: .bold))
                    .frame(maxWidth: .infinity, alignment: .leading)
                // 게임들을 **카드 한 장**에 담는다(2026-09-28 지시). 게임마다 카드를 세우면 세로로 세 번
                // 끊겨 읽혔다. 대신 게임 사이 구분선은 카드 **가장자리까지** 긋는다 — 안쪽 여백만큼 들여
                // 그으면 한 목록의 줄 구분처럼 읽혀, 게임이 갈린다는 게 약했다. (Android 와 같은 값)
                // 카드는 걷었다(10/1) — 게임 사이는 헤어라인.
                Group {
                    VStack(spacing: 0) {
                        ForEach(Array(games.enumerated()), id: \.offset) { i, g in
                            if i > 0 { Rectangle().fill(Color(hex: 0xFFEEF0F2)).frame(height: 1) }
                            gameBlock(g, showLabel: true)
                        }
                    }
                }
            }
            // 로드 시작은 **화면 진입**에서 한다(GameInfoView). 여기(섹션)에서 걸면 LazyVStack 이
            // 이 항목을 만들 때까지 조회가 시작되지 않아, 데일리 히어로에 가려진 동안은 아무
            // 일도 안 일어난다 — '내 캐릭터가 늦게 뜬다'의 정체였다.
        }
    }

    /// '내 캐릭터' 단일 게임 블록 — (라벨) + 한 줄 로스터. 로딩 시 스켈레톤. 카드는 호출부가 한 장으로 감싼다.
    @ViewBuilder
    private func gameBlock(_ game: String, showLabel: Bool) -> some View {
        let result = store.enkaResults[game]
        let loading = store.enkaLoadingGames.contains(game)
        let chars = result?.profile?.chars ?? []
        VStack(alignment: .leading, spacing: 10) {
            if showLabel {
                HStack(spacing: 7) {
                    // 게임 태그 — 예전엔 닷이 앱 강조색이라 세 게임이 전부 같은 색이었다(구분 불가).
                    GLGGameTag(game: game, size: .small)
                    Text(CharDisplayKt.enkaGameLabel(gameKey: game)).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    if !chars.isEmpty {
                        Text("\(chars.count)").font(.pretendard(size: 12, weight: .bold)).foregroundStyle(GLGColor.textSecondary)
                    }
                }
            }
            if chars.isEmpty && (result == nil || loading) {
                // 로드 전(result nil)·로딩 중엔 스켈레톤, 로드 완료 후에만 빈/에러 표시
                rosterSkeleton
            } else if chars.isEmpty, let err = result?.error {
                // 조회 실패 — 사유 + 다시 시도(캐시 무시 재조회). '캐릭터 없음'과 구분한다.
                VStack(alignment: .leading, spacing: 6) {
                    Text(err).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                    GldsButton(title: "다시 시도", variant: .secondary, size: .s, fullWidth: false) { store.autoLoadEnka(game: game, force: true) }
                }
                .padding(.vertical, 12)
            } else if chars.isEmpty {
                // profile·error 가 둘 다 nil 이면 UID 가 비어 조회를 안 한 것이다.
                hint(result?.profile == nil ? "게임 UID 가 없어요 — HoYoLAB 연동 또는 UID 입력" : "표시할 캐릭터가 없어요 (인게임 쇼케이스 공개 확인)")
            } else {
                RosterRow(chars: chars, game: game, onOpen: onOpen, onOpenAll: onOpenAll)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, 16)
    }

    /// 로딩 스켈레톤 — 실제 로스터와 **같은 한 줄 배치**(원형 초상 + 이름 두 줄).
    /// 레이아웃이 다르면 로딩이 끝나는 순간 화면이 튀므로 칸 수·크기·간격을 실물과 맞춘다.
    private var rosterSkeleton: some View {
        HStack(alignment: .top, spacing: 6) {
            ForEach(0..<6, id: \.self) { _ in
                VStack(spacing: 5) {
                    Circle().fill(Color.black.opacity(0.06)).frame(width: 44, height: 44)
                    RoundedRectangle(cornerRadius: 4).fill(Color.black.opacity(0.06)).frame(height: 9)
                    // 이름은 최대 두 줄까지 흐르므로 둘째 줄은 짧게 — 실물의 들쭉날쭉함을 흉내낸다.
                    RoundedRectangle(cornerRadius: 4).fill(Color.black.opacity(0.06))
                        .frame(height: 9).padding(.horizontal, 8)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 4)
            }
        }
    }

    private func hint(_ t: String) -> some View {
        Text(t).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).padding(.vertical, 12)
    }

}

/// 로스터 한 줄 — 초상 + 이름만, 한 행에 최대 [slots] 칸. **가로 스크롤 없음.**
///
/// 예전엔 게임마다 2×2 큰 카드였다. 게임이 3개면 그것만으로 화면 세 개 분량이라
/// 아래 섹션(게임 일정·공지)이 한참 밀렸다. 한 줄로 눌러 스크롤을 3분의 1로 줄인다.
/// 인원이 칸보다 많으면 마지막 칸을 "+N"으로 바꿔 전체 페이지로 보낸다 —
/// 좌우로 밀어서 찾게 하지 않는다(밀 수 있다는 걸 알아채기 어렵고, 몇 명인지도 안 보인다).
private struct RosterRow: View {
    let chars: [EnkaChar]
    let game: String
    let onOpen: (EnkaChar, String) -> Void
    let onOpenAll: (String) -> Void
    @Environment(\.glgAccent) private var accent

    private let slots = 6

    var body: some View {
        let overflow = chars.count > slots
        // 넘치면 마지막 칸은 "+N" — 앞의 (칸-1)명만 보여준다.
        let shown = Array(chars.prefix(overflow ? slots - 1 : slots))
        HStack(alignment: .top, spacing: 6) {
            ForEach(Array(shown.enumerated()), id: \.offset) { _, c in
                Button { onOpen(c, game) } label: { RosterSlot(c: c) }
                    .buttonStyle(.plain).frame(maxWidth: .infinity)
            }
            if overflow {
                Button { onOpenAll(game) } label: { MoreSlot(rest: chars.count - shown.count) }
                    .buttonStyle(.plain).frame(maxWidth: .infinity)
            }
            // 인원이 칸보다 적어도 칸 폭은 고정 — 두 명뿐인 게임의 초상이 혼자 커지지 않게.
            ForEach(0..<max(0, slots - shown.count - (overflow ? 1 : 0)), id: \.self) { _ in
                Color.clear.frame(maxWidth: .infinity).frame(height: 1)
            }
        }
    }
}

/// 한 칸 — 원형 초상 + 이름(최대 2줄). 그 외 정보(레벨·돌파)는 상세에서 본다.
private struct RosterSlot: View {
    let c: EnkaChar
    var body: some View {
        let rc = c.rarity >= 5 ? enkaGold : Color(hex: 0xFF9B6BD6)
        VStack(spacing: 5) {
            ZStack {
                Circle().fill(rc.opacity(0.14))
                if let icon = c.iconUrl, let u = URL(string: icon) {
                    GLGRemoteImage(url: u, side: 44)
                        .clipShape(Circle())
                } else {
                    Text(String(c.name.prefix(1))).font(.pretendard(size: 17, weight: .bold)).foregroundStyle(rc)
                }
            }
            .frame(width: 44, height: 44)
            Text(c.name)
                .font(.pretendard(size: 9.5, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                .multilineTextAlignment(.center).lineLimit(2).fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, 4).contentShape(Rectangle())
    }
}

/// 남은 인원 칸 — 누르면 전체 로스터 페이지로.
private struct MoreSlot: View {
    let rest: Int
    @Environment(\.glgAccent) private var accent
    var body: some View {
        VStack(spacing: 5) {
            ZStack {
                Circle().fill(accent.primary.opacity(0.12))
                Text("+\(rest)").font(.pretendard(size: 13, weight: .bold)).foregroundStyle(accent.primary)
            }
            .frame(width: 44, height: 44)
            Text("전체").font(.pretendard(size: 9.5, weight: .bold)).foregroundStyle(accent.primary).lineLimit(1)
        }
        .padding(.vertical, 4).contentShape(Rectangle())
    }
}

/// 보유 캐릭터 페이지 상태 칸(GLDS 「하위 페이지 틀 ▸ 상태 칸」) — 가운데 · 좌우 20 · 위 40 · 아래 20.
/// 안내 → 버튼 간격(10)은 호출부 VStack 이 둔다. Android `RosterPageState` 와 같은 값.
private struct RosterStateCell: ViewModifier {
    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 20)
            .padding(.top, 40)
            .padding(.bottom, 20)
    }
}

/**
 보유 캐릭터 한 줄(시안 F, 11/30) — Android `RosterListRow` 와 같은 값.

 초상 48 · 이름(+특별 뱃지) · 「속성 · 등급」 · 오른쪽 「Lv.90」 + 돌파 눈금 6칸 · 숫자.
 높이는 고정하지 않는다 — 줄마다 따로 서니 이름이 두 줄인 줄만 길어져도 어긋날 격자가 없다.
 식이 길면 타입 검사가 시간을 넘기므로 조각을 프로퍼티로 나눈다.
 */
private struct EnkaRosterListRow: View {
    let c: EnkaChar
    let game: String
    /// 풀돌파 빛의 공유 시계 — nil 이면 빛 없음(속성 연출 꺼짐 · 동작 줄이기). 5성 · S급 풀돌파 줄만 쓴다(Android `shine` 과 같다).
    var shine: FullRankShineClock? = nil

    private var base: Color { enkaElementColor(c.element) }
    private var on: Int { Int(CharDisplayKt.rankTicks(rank: c.rank)) }
    /// 풀돌파(6) — 눈금 금 · 「풀돌」 뱃지 · 초상 금테(Shared `isFullRank`).
    private var full: Bool { CharDisplayKt.isFullRank(rank: c.rank) }
    private var shineClock: FullRankShineClock? {
        CharDisplayKt.hasFullRankShine(rarity: c.rarity, rank: c.rank) ? shine : nil
    }

    var body: some View {
        HStack(spacing: 12) {
            portrait
            VStack(alignment: .leading, spacing: 4) {
                nameLine
                metaLine
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            trailing
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
    }

    private var portrait: some View {
        ZStack {
            Circle().fill(base.opacity(0.16))
            if let icon = c.iconUrl, let u = URL(string: icon) {
                GLGRemoteImage(url: u, side: 48)
                    .frame(width: 48, height: 48)
                    .clipShape(Circle())
            } else {
                Text(String(c.name.prefix(1)))
                    .font(.pretendard(size: 48 * 0.38, weight: .bold))
                    .foregroundStyle(enkaElementInk(c.element, 0.62))
            }
        }
        .frame(width: 48, height: 48)
        .overlay {
            if let shineClock {
                FullRankListShine(clock: shineClock).clipShape(Circle())
            }
        }
        // 풀돌파 금테 — 48 바깥에 흰 2 + 금 2. background 라 줄 높이 · 간격이 그대로다(Android 와 같은 값).
        .background {
            if full {
                ZStack {
                    Circle().strokeBorder(enkaGold, lineWidth: 2).padding(-4)
                    Circle().strokeBorder(Color.white, lineWidth: 2).padding(-2)
                }
            }
        }
        // 초상은 읽지 않는다 — 옆 이름 글자가 읽는다(첫 글자 폴백이 겹쳐 들린다 · Android 와 같다).
        .accessibilityHidden(true)
    }

    /// 이름은 줄 제한 없이 다 보인다(자르지도 「…」도 없음). 뱃지는 이름 바로 옆 6, 자리가 없으면 뱃지째 다음 줄(줄 사이 6).
    /// 뱃지 순서 — 특별 뱃지 다음 「풀돌」(12/1).
    @ViewBuilder
    private var nameLine: some View {
        let badge = CharDisplayKt.specialBadge(gameKey: game, char: c)
        if badge != nil || full {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 6) {
                    nameText.fixedSize()
                    nameBadges(badge)
                }
                VStack(alignment: .leading, spacing: 6) {
                    nameText
                    nameBadges(badge)
                }
            }
        } else {
            nameText
        }
    }

    private func nameBadges(_ special: String?) -> some View {
        HStack(spacing: 6) {
            if let special { GldsBadge(label: special) }
            if full { GldsBadge(label: CharDisplayKt.FULL_RANK_BADGE, tone: .gold) }
        }
    }

    private var nameText: some View {
        // 행 20 — 15pt 기본 행(약 18) + 2.
        Text(c.name)
            .font(.pretendard(size: 15, weight: .bold))
            .foregroundStyle(GLGColor.textPrimary)
            .lineSpacing(2)
            .fixedSize(horizontal: false, vertical: true)
    }

    private var metaLine: some View {
        HStack(spacing: 4) {
            if !c.element.isEmpty {
                Circle().fill(base).frame(width: 8, height: 8)
            }
            Text(CharDisplayKt.rosterMeta(gameKey: game, char: c))
                .font(.pretendard(size: 12))
                .foregroundStyle(GLGColor.textSecondary)
                .lineLimit(1)
        }
    }

    private var trailing: some View {
        let level: String = "Lv.\(c.level)"
        let rank: String = "\(on)"
        return VStack(alignment: .trailing, spacing: 6) {
            Text(level)
                .font(.pretendard(size: 15, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
                .lineLimit(1)
            HStack(spacing: 6) {
                EnkaRankTicks(on: on)
                // 풀돌파면 #7A5810 Bold(12/1).
                Text(rank)
                    .font(.pretendard(size: 12, weight: full ? .bold : .regular))
                    .foregroundStyle(full ? enkaFullRankText : GLGColor.textSecondary)
                    .lineLimit(1)
            }
        }
        .frame(minWidth: 76, alignment: .trailing)
    }
}

/// 돌파 눈금 6칸 — 높이 4 · 칸 사이 2 · 반경 2. 켜짐 #1A1C1E · 꺼짐 #C8CBD3. 목록 줄은 폭 48, 상세 히어로는 96.
/// 풀돌파(6)면 여섯 칸 모두 등급 금 #D8A12E(12/1). Android `RankTickBar` 와 같은 값.
struct EnkaRankTicks: View {
    let on: Int
    var width: CGFloat = 48

    var body: some View {
        let full = CharDisplayKt.isFullRank(rank: Int32(on))
        HStack(spacing: 2) {
            ForEach(0..<EnkaConstellationSteps, id: \.self) { i in
                RoundedRectangle(cornerRadius: 2)
                    .fill(full ? enkaGold : (i < on ? Color(hex: 0xFF1A1C1E) : Color(hex: 0xFFC8CBD3)))
            }
        }
        .frame(width: width, height: 4)
    }
}

/// 풀돌파 글자(눈금 옆 숫자 · 히어로 돌파 줄) — 짙은 금(12/1). Android `FullRankText` 와 같은 값.
private let enkaFullRankText = Color(hex: 0xFF7A5810)

/**
 목록 풀돌파 빛의 **공유 시계**(12/1) — 화면 하나에 하나. 빛을 그리는 줄이 하나라도 화면에 있을 때만 돌고,
 띠가 지나가지 않는 대기 구간(주기의 80% 앞 · 92% 뒤)은 잠들어 기다린다. 빛 뷰만 [sweep] 을 읽어 그 뷰만 다시 그린다.
 Android `FullRankShineClock` 과 같은 계산(Shared `fullRankShineSweep`).
 */
@MainActor
@Observable
final class FullRankShineClock {
    private(set) var sweep: Float = 0
    @ObservationIgnored private var users = 0
    @ObservationIgnored private var task: Task<Void, Never>?

    func acquire() {
        users += 1
        if task == nil { start() }
    }

    func release() {
        users = max(0, users - 1)
        guard users == 0 else { return }
        task?.cancel()
        task = nil
        if sweep != 0 { sweep = 0 }
    }

    private func start() {
        task = Task { [weak self] in
            while !Task.isCancelled {
                // 시계가 사라졌으면 멈춘다(놓지 못한 채 화면이 내려간 경우).
                guard let self else { return }
                let now = Int64(Date().timeIntervalSince1970 * 1000)
                let wait = FullRankFxKt.fullRankShineWaitMs(ms: now)
                if wait > 0 {
                    if self.sweep != 0 { self.sweep = 0 }
                    try? await Task.sleep(for: .milliseconds(wait))
                } else {
                    self.sweep = FullRankFxKt.fullRankShineSweep(ms: now)
                    try? await Task.sleep(for: .milliseconds(16))
                }
            }
        }
    }
}

/// 목록 빛 — 초상 위를 띠(폭 40% · -60% → 130%)가 훑는다. 화면에 있고 앱이 앞에 있을 때만 시계를 붙든다.
private struct FullRankListShine: View {
    let clock: FullRankShineClock
    @Environment(\.scenePhase) private var scenePhase
    @State private var holding = false
    /// 화면에 붙어 있는가 — 가려진(onDisappear) 줄이 앱 복귀(scenePhase)로 시계를 다시 붙들지 않게.
    @State private var visible = false

    var body: some View {
        let p = clock.sweep
        Canvas { ctx, size in
            drawFullRankShine(ctx, size: size, p: p, from: -0.6, to: 1.3, width: 0.4, peak: 0.75)
        }
        .allowsHitTesting(false)
        .onAppear { visible = true; hold(scenePhase == .active) }
        .onDisappear { visible = false; hold(false) }
        .onChange(of: scenePhase) { _, phase in hold(visible && phase == .active) }
    }

    private func hold(_ on: Bool) {
        guard on != holding else { return }
        holding = on
        if on { clock.acquire() } else { clock.release() }
    }
}

/**
 빛 띠 하나 — 왼쪽 끝이 폭의 [from] → [to] 로 가고, 높이 140%(위 -20%) · 12° 기울기 · 가운데 rgba(255,244,214,[peak]).
 [p] 가 0 이하 · 1 이상이면 그리지 않는다. 자르기는 부르는 쪽 몫(초상 원). Android `drawShineBand` 와 같은 값.
 */
private func drawFullRankShine(_ ctx: GraphicsContext, size: CGSize, p: Float, from: CGFloat, to: CGFloat, width: CGFloat, peak: Double) {
    guard p > 0, p < 1 else { return }
    var ctx = ctx
    let bandW = size.width * width
    let h = size.height
    let ink = Color(red: 1, green: 244.0 / 255, blue: 214.0 / 255)
    ctx.translateBy(x: size.width * (from + (to - from) * CGFloat(p)) + bandW / 2, y: h / 2)
    ctx.rotate(by: .degrees(12))
    ctx.translateBy(x: -bandW / 2, y: -h / 2)
    ctx.fill(
        Path(CGRect(x: 0, y: -0.2 * h, width: bandW, height: 1.4 * h)),
        with: .linearGradient(
            Gradient(colors: [ink.opacity(0), ink.opacity(peak), ink.opacity(0)]),
            startPoint: .zero, endPoint: CGPoint(x: bandW, y: 0)
        )
    )
}

/**
 상세 풀돌파 빛(12/1) — 속성 연출이 끝난 뒤 이미지 110 원 안을 한 번 훑고(띠 폭 45% · -70% → 140%),
 금빛 입자 6개가 초상 중심 기준 자리에서 70 위로 떠오르며 사라진 뒤 멈춘다. 시간은 Shared `FullRankFx`. Android `CharHero` 와 같은 값.
 입자는 초상 위에 그린다 — 시안은 초상 뒤(반투명 면 너머로 비침)지만 앱 초상은 불투명이다.
 */
struct FullRankHeroFx: View {
    @State private var start = Date()
    @State private var done = false

    var body: some View {
        if !done {
            TimelineView(.animation) { tl in
                let ms = Int64(tl.date.timeIntervalSince(start) * 1000)
                ZStack {
                    Canvas { ctx, size in
                        drawFullRankShine(ctx, size: size, p: FullRankFxKt.fullRankHeroSweep(ms: ms),
                                          from: -0.7, to: 1.4, width: 0.45, peak: 0.8)
                    }
                    .frame(width: 110, height: 110)
                    .clipShape(Circle())
                    // 입자는 중심에서 최대 72 위까지 오른다 — 링 없는 120 틀(젠레스 · 미공개)에서도 잘리지 않게
                    // 캔버스만 사방 16 넓힌다(음수 여백이라 틀 크기 · 중심은 그대로, Android 는 자르지 않아 같다).
                    Canvas { ctx, size in
                        drawFullRankMotes(ctx, size: size, ms: ms)
                    }
                    .padding(-16)
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .task {
                start = Date()
                try? await Task.sleep(for: .milliseconds(Int64(FullRankFxKt.FULL_RANK_HERO_END_MS)))
                done = true
            }
        }
    }
}

/// 상세 금빛 입자 — 초상 중심 기준 자리에서 70 위로 · 지름 5 · 크기 0.6 → 1 · #D8A12E. Android `drawFullRankMotes` 와 같은 값.
private func drawFullRankMotes(_ ctx: GraphicsContext, size: CGSize, ms: Int64) {
    let cx = size.width / 2
    let cy = size.height / 2
    for i in 0..<FullRankFxKt.FULL_RANK_MOTES {
        let rise = FullRankFxKt.fullRankMoteRise(i: i, ms: ms)
        if rise < 0 { continue }
        let r = 2.5 * (0.6 + 0.4 * CGFloat(rise))
        let x = cx + CGFloat(FullRankFxKt.fullRankMoteX(i: i))
        let y = cy + CGFloat(FullRankFxKt.fullRankMoteY(i: i) - FullRankFxKt.FULL_RANK_MOTE_RISE * rise)
        let alpha = Double(FullRankFxKt.fullRankMoteAlpha(i: i, ms: ms))
        ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)),
                 with: .color(enkaGold.opacity(alpha)))
    }
}

/// 보유 캐릭터 전체 목록 페이지 — 탭 시 스탯 상세로 랜딩(뒤로 가면 이 목록으로 복귀).
struct EnkaRosterPage: View {
    var store: SpendingStore
    @Environment(\.glgAccent) private var accent
    let game: String
    @State private var statChar: EnkaChar? = nil
    @State private var showStat = false
    /// 지금 좌/우로 갈려 있는가 — GLGSplitDetail 이 돌려주는 값(폭 기준, iPadOS 26 자유 창 대응).
    @State private var isWide = false
    @State private var rarity = 0 // 0=전체, 5, 4
    @State private var element = "" // ""=전체
    @State private var path = "" // ""=전체 (HSR)
    /// 정렬 — 세 게임 공통으로 기기에 남는다(11/30, Shared `AppSettings.rosterSort`). 필터는 남기지 않는다.
    @State private var sort: RosterSort
    @State private var query = ""
    @State private var showFilter = false
    /// 풀돌파 빛의 공유 시계(12/1) — 화면에 하나, 줄이 나눠 쓴다.
    @State private var shineClock = FullRankShineClock()
    @Environment(\.glgReduceMotion) private var reduceMotion

    init(store: SpendingStore, game: String) {
        self.store = store
        self.game = game
        _sort = State(initialValue: store.rosterSort)
    }

    /// 걸린 축 수(등급 · 속성 · 운명의 길, 정렬은 세지 않는다) — 헤더 필터 배지. 본문 식에서 빼 타입 추론을 가볍게 둔다.
    private var rosterFilterCount: Int {
        (rarity != 0 ? 1 : 0) + (element.isEmpty ? 0 : 1) + (path.isEmpty ? 0 : 1)
    }

    /// iPad = 좌 목록 / 우 스탯시트. iPhone = 기존 push.
    ///
    /// 캐릭터 스탯은 **여러 캐릭터를 번갈아 견주는** 화면이다 — 무기·성유물·유효 롤을 비교하려고
    /// 들어갔다 나오기를 반복하게 된다. 좌측에 목록을 남겨두면 그 왕복이 사라진다.
    /// 좌측 폭은 기본값(392 — 한 줄 행 목록 규칙, AdaptiveLayout `GLGSplitDetail`)을 따른다.
    var body: some View {
        GLGSplitDetail(isSplit: $isWide) { listContent } detail: { detailPane }
            // 게임을 바꾸거나 새로고침으로 목록이 갈리면 우측이 사라진 캐릭터를 붙들고 있을 수 있다.
            .onChange(of: store.enkaResults[game]?.profile?.chars.count ?? 0) { _, _ in
                let alive = store.enkaResults[game]?.profile?.chars ?? []
                if let c = statChar, !alive.contains(where: { $0.id == c.id }) { statChar = nil }
            }
    }

    /// 우측 스탯시트 — 고른 게 없으면 안내만.
    ///
    /// `overrides/onSetOverride` 를 반드시 넘긴다 — 빠뜨리면 기본값(빈 맵 + 빈 클로저)이 들어가
    /// 이 경로로 들어온 캐릭터만 유효옵션 사용자 설정이 무시되고 '저장'도 아무 일도 하지 않는다.
    @ViewBuilder
    private var detailPane: some View {
        if let c = statChar {
            NavigationStack {
                EnkaStatPage(char: c, game: game,
                             // 순위는 **같은 게임** 로스터 안에서만 낸다 — 게임마다 점수 지표가 다르다.
                             roster: store.enkaResults[game]?.profile?.chars ?? [],
                             overrides: store.keyStatOverrides,
                             onSetOverride: { k, v in store.setKeyStatOverride(k, v) },
                             refinement: store.weaponRefinement[refinementKey(c)],
                             onNeedRefinement: { id, lv in
                                 store.loadWeaponRefinement(game: game, weaponId: id, level: lv)
                             },
                             camp: store.charCamp["\(game):\(c.id)"],
                             onNeedCamp: { id in store.loadCharCamp(game, id) },
                             elementFxEnabled: store.charElementFx)
            }
            // 캐릭터별로 다른 뷰 — 재사용되면 직전 캐릭터의 유효옵션이 한 프레임 남는다.
            .id(c.id)
        } else {
            GLGSplitPlaceholder(systemImage: "person.crop.square", text: "왼쪽에서 캐릭터를 선택하세요")
        }
    }

    /// 필터 시트(시안 B, 11/30) — 「N명 보기」에서 정렬 · 필터를 적용하고 닫는다. 본문 식에서 떼어 타입 검사를 가볍게 둔다.
    private func filterSheet(all: [EnkaChar], query: String, elements: [String], paths: [String]) -> some View {
        RosterFilterSheet(game: game, all: all, query: query, elements: elements, paths: paths,
                          sort: sort, rarity: rarity, element: element, path: path) { s, r, e, p in
            sort = s; rarity = r; element = e; path = p
            store.setRosterSort(s)
            showFilter = false
        }
    }

    /// 상태 칸 안내 — 13 #6C727A · 가운데(Android `RosterPageState` 와 같은 값).
    private func rosterStateText(_ text: String) -> some View {
        Text(text)
            .font(.pretendard(size: 13))
            .foregroundStyle(GLGColor.textSecondary)
            .multilineTextAlignment(.center)
    }

    /// 등급 섹션 하나 — Android EnkaRosterPage 의 섹션 item 들과 같은 값.
    /// 섹션 사이 띠 10(위 8 — 줄 아래 12 와 합쳐 20) · 머리 위 22(첫 섹션 12) · 아래 2(줄 위 12 와 합쳐 첫 줄 글자까지 14).
    /// 본문 식에서 떼어 타입 검사를 가볍게 둔다.
    @ViewBuilder
    private func rosterSection(_ g: RosterGroup, first: Bool) -> some View {
        let label: String = CharDisplayKt.rarityShort(gameKey: game, rarity: g.rarity)
        let count: String = "\(g.chars.count)명"
        if !first { GldsBand().padding(.top, 8) }
        // 섹션 없는 목록(돌파순 · 기본순)은 머리 · 띠 없이 첫 줄 위 12 만(첫 머리 위 12 와 같은 자리).
        if sort != .rarity {
            Color.clear.frame(height: 12)
        } else {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(label).font(.pretendard(size: 17, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                Spacer(minLength: 0)
                Text(count).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
            }
            .padding(.horizontal, 20)
            .padding(.top, first ? 12 : 22)
            .padding(.bottom, 2)
        }
        // id 는 캐릭터 id — 위치(offset)로 두면 검색 · 필터로 목록이 바뀔 때 다른 캐릭터의 줄을 재사용한다.
        ForEach(Array(g.chars.enumerated()), id: \.element.id) { i, c in
            // 줄 사이 헤어라인 — 글자 시작선(20 + 초상 48 + 12)부터 오른쪽 20 까지.
            if i > 0 { GldsHairline().padding(.leading, 80).padding(.trailing, 20) }
            // 갈린 상태에선 push 하지 않는다 — 우측 패널만 바꾼다.
            Button { statChar = c; if !isWide { showStat = true } } label: {
                // 풀돌파 빛은 속성 연출 설정이 켜지고 동작 줄이기가 꺼졌을 때만(12/1).
                EnkaRosterListRow(c: c, game: game, shine: store.charElementFx && !reduceMotion ? shineClock : nil)
            }
            .buttonStyle(.plain)
        }
    }

    // `@ViewBuilder` 가 필요하다 — `var body` 는 View 프로토콜이 암시로 붙여 주지만, 이렇게
    // 떼어낸 프로퍼티는 앞의 `let` 선언들 때문에 다중 문장이 되어 반환 타입을 못 뽑는다.
    @ViewBuilder
    private var listContent: some View {
        // **게임 키로** 읽는다. 단일 슬롯(enkaResult)은 어느 게임 것인지 알 수 없어서, 다른 게임 결과나
        // nil 이 들어 있으면 목록이 빈 채로 떴다(뒤로 갔다 다시 들어오면 캐시 적중으로 그제야 보임).
        let result = store.enkaResults[game]
        let loading = store.enkaLoadingGames.contains(game)
        let all = result?.profile?.chars ?? []
        let elements = distinct(all.map { $0.element })
        let paths = distinct(all.map { $0.path })
        let q = query.trimmingCharacters(in: .whitespaces)
        let chars = CharDisplayKt.rosterFilter(chars: all, rarity: Int32(rarity), element: element, path: path, query: q)
        // 등급순이면 등급 섹션(시안 F), 돌파순 · 기본순은 머리 없는 묶음 하나(필터 시트 B, 11/30 — Shared `rosterSections`).
        let sections = CharDisplayKt.rosterSections(chars: chars, sort: sort)
        ScrollView {
            if all.isEmpty && (loading || result == nil) {
                // 아직 받아오는 중 — 빈 목록을 '없음'으로 보여주면 안 된다.
                GLGRosterListSkeleton(showHead: sort == .rarity)
            } else if all.isEmpty, let err = result?.error {
                // 조회 실패 — 사유 + 다시 시도(캐시 무시 재조회). '캐릭터 없음'과 구분한다.
                VStack(spacing: 10) {
                    rosterStateText(err)
                    GldsButton(title: "다시 시도", variant: .secondary, size: .s, fullWidth: false) { store.autoLoadEnka(game: game, force: true) }
                }
                .modifier(RosterStateCell())
            } else if all.isEmpty {
                // profile·error 가 둘 다 nil 이면 UID 가 비어 조회를 안 한 것이다.
                rosterStateText(result?.profile == nil ? "게임 UID 가 없어요 — HoYoLAB 연동 또는 UID 입력" : "표시할 캐릭터가 없어요 (인게임 쇼케이스 공개 확인)")
                    .modifier(RosterStateCell())
            } else if chars.isEmpty {
                rosterStateText(q.isEmpty ? "조건에 맞는 캐릭터가 없어요" : "‘\(q)’ 검색 결과가 없어요")
                    .modifier(RosterStateCell())
            }
            // 시안 F(11/30) — 한 줄에 한 명. 등급순은 등급 섹션(5성 · 4성 / 젠레스 S급 · A급)으로 묶는다(걸러진 목록에 건다).
            // 격자(2열 · 3열)와 열 전환은 걷었다(저장된 roster_cols 는 더 읽지 않는다).
            LazyVStack(spacing: 0) {
                ForEach(Array(sections.enumerated()), id: \.element.rarity) { gi, g in
                    rosterSection(g, first: gi == 0)
                }
            }
            // 위는 첫 섹션 머리가 제 12 를 갖는다. 아래 8 — 마지막 줄 아래 12 와 합쳐 20(GLDS 2.0, 10/1 · Android 와 같다).
            // 좌우 20 은 줄 · 머리가 안에 둔다.
            .padding(.bottom, 8)
        }
        // 검색은 **부를 때만.** 늘 펼쳐 두면 목록보다 먼저 눈에 들어오는데, 정작 이름으로 찾는
        // 일은 드물다(대개 등급·속성으로 좁힌다). 안드로이드는 헤더 돋보기 버튼으로 열고,
        // iOS 는 시스템 검색 막대를 접어 둔다 — 당겨 내리면 나온다.
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .automatic), prompt: "캐릭터 이름 검색")
        // 카드형 페이지 규격 정리(10/1) — 바탕 흰색. 좌우 20 은 줄이 안에 둔다.
        .background(Color.white)
        // 전체 보기/탭 어떤 경로로 진입해도 해당 게임 결과 보장(캐시 적중 시 즉시 반영).
        .task { store.autoLoadEnka(game: game, force: false) }
        .glgPageTitle("보유 캐릭터 · " + (game == "genshin" ? "원신" : game == "zzz" ? "젠레스" : "스타레일"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            // 필터를 헤더(시스템 툴바)로 — 누르면 필터 시트(시안 B, 11/30). 정렬 · 등급 · 속성 · 운명의 길.
            ToolbarItem(placement: .topBarTrailing) {
                Button { showFilter = true } label: {
                    GLGLineIcon("IconFilter", label: "필터")
                }
                // 걸린 축 수 배지(0 이면 없음, 정렬은 세지 않는다) — Android badgeCount 와 같은 계산, 지출 필터와 같은 시스템 배지.
                // ToolbarItem 에는 badge 가 없어(iOS 27.1 SDK · Xcode 27.1) 안의 버튼에 건다.
                .badge(rosterFilterCount)
            }
        }
        .sheet(isPresented: $showFilter) { filterSheet(all: all, query: q, elements: elements, paths: paths) }
        // overrides/onSetOverride 를 반드시 넘긴다 — 빠뜨리면 기본값(빈 맵 + 빈 클로저)이 들어가
        // 이 경로로 들어온 캐릭터만 유효옵션 사용자 설정이 무시되고 '저장'도 아무 일도 하지 않는다.
        .navigationDestination(isPresented: $showStat) {
            if let c = statChar {
                EnkaStatPage(char: c, game: game,
                             // 순위는 **같은 게임** 로스터 안에서만 낸다 — 게임마다 점수 지표가 다르다.
                             roster: store.enkaResults[game]?.profile?.chars ?? [],
                             overrides: store.keyStatOverrides,
                             onSetOverride: { k, v in store.setKeyStatOverride(k, v) },
                             refinement: store.weaponRefinement[refinementKey(c)],
                             onNeedRefinement: { id, lv in
                                 store.loadWeaponRefinement(game: game, weaponId: id, level: lv)
                             },
                             camp: store.charCamp["\(game):\(c.id)"],
                             onNeedCamp: { id in store.loadCharCamp(game, id) },
                             elementFxEnabled: store.charElementFx)
                    // 캐릭터별로 다른 뷰 — 재사용되면 직전 캐릭터의 유효옵션이 한 프레임 남는다.
                    .id(c.id)
            }
        }
    }

    private func distinct(_ xs: [String]) -> [String] {
        var seen = Set<String>()
        return xs.compactMap { $0.isEmpty ? nil : $0 }.filter { seen.insert($0).inserted }
    }

    /// 정련 캐시 키 — 공유 VM 이 쓰는 "게임키:무기id:정련단계" 그대로(GameInfoView.refinementKey 와 같은 규칙).
    ///
    /// 이 화면의 두 진입점(push · iPad 우측 패널)은 `refinement`/`onNeedRefinement` 를 안 넘겨서(27.52.0 수정),
    /// 「보유 캐릭터 전체」에서 연 스탯에만 무기 정련 효과(장비 특성)가 비어 있었다 — 기본값(nil + 빈 클로저)이
    /// 들어가 받아 오라는 요청조차 나가지 않았다.
    /// 문자열은 본문 밖에서 조립한다 — 뷰 빌더 안의 보간은 타입 추론을 터뜨린다(GameInfoView 주석 참고).
    private func refinementKey(_ c: EnkaChar) -> String {
        let id: Int32 = c.weapon?.id ?? 0
        let lv: Int32 = c.weapon?.refinement ?? 0
        return "\(game):\(id):\(lv)"
    }
}

/**
 보유 캐릭터 필터 시트(시안 B 「확인 후 적용」, 11/30) — Android `RosterFilterSheet` 와 같은 값.

 흰 시트 · 모서리 시스템 기본(11/30) · 손잡이는 시스템 드래그 인디케이터(자리를 차지하지 않아 위 16 으로 Android 손잡이 자리 8 + 4 + 4 를 맞춘다) ·
 제목 「필터」 17 Bold(좌우 20 · 위 12 · 줄 32) · 축 라벨 13 SemiBold #6C727A(위 20 · 아래 10) · GLDS 칩(사이 6 · 줄 사이 6, 속성은 앞 점 8) ·
 아래 [초기화 Neutral | N명 보기 Primary] 1 : 1.4 · L 50(위 24 · 좌우 20 · 사이 10 · 아래 안전영역 + 28).
 고른 값은 시트 안에서만 바뀐다 — 「N명 보기」에서 적용하고 닫는다. 끌어내리기 · 바깥 탭은 적용 없이 닫힌다.
 N 은 지금 검색어까지 건 결과 수(목록에 보일 줄 수). 0명이면 버튼을 막는다.
 */
private struct RosterFilterSheet: View {
    let game: String
    let all: [EnkaChar]
    let query: String
    let elements: [String]
    let paths: [String]
    let onApply: (RosterSort, Int, String, String) -> Void
    @State private var sort: RosterSort
    @State private var rarity: Int
    @State private var element: String
    @State private var path: String
    /// 버튼 줄 폭 — 1 : 1.4 나눔용. 높이는 버튼 최소 높이를 따른다(글자가 칸보다 커지면 커진다).
    @State private var buttonsWidth: CGFloat = 0

    init(game: String, all: [EnkaChar], query: String, elements: [String], paths: [String],
         sort: RosterSort, rarity: Int, element: String, path: String,
         onApply: @escaping (RosterSort, Int, String, String) -> Void) {
        self.game = game
        self.all = all
        self.query = query
        self.elements = elements
        self.paths = paths
        self.onApply = onApply
        _sort = State(initialValue: sort)
        _rarity = State(initialValue: rarity)
        _element = State(initialValue: element)
        _path = State(initialValue: path)
    }

    /// 칩 순서 — Shared `RosterSort` 선언 순서(등급순 · 돌파순 · 기본순)와 같다.
    private let sorts: [RosterSort] = [.rarity, .rank, .original]

    var body: some View {
        GldsSheetFrame {
            Text("필터")
                .font(.pretendard(size: 17, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
                .frame(height: 32)
                .padding(.horizontal, 20)
                .padding(.top, 12)
            sortAxis
            rarityAxis
            elementAxis
            if game == "hsr" && !paths.isEmpty { pathAxis }
            buttons
        }
    }

    private var sortAxis: some View {
        axis("정렬") {
            ForEach(sorts, id: \.self) { s in
                GldsChip(label: CharDisplayKt.rosterSortLabel(gameKey: game, sort: s), selected: sort == s) { sort = s }
            }
        }
    }

    /// 등급 표기는 게임이 쓰는 말을 따른다 — 젠레스는 S급/A급이다.
    private var rarityAxis: some View {
        axis("등급") {
            ForEach([0, 5, 4], id: \.self) { r in
                GldsChip(label: rarityLabel(r), selected: rarity == r) { rarity = r }
            }
        }
    }

    private var elementAxis: some View {
        axis("속성") {
            ForEach([""] + elements, id: \.self) { e in
                GldsChip(label: e.isEmpty ? "전체" : e, selected: element == e, dot: e.isEmpty ? nil : enkaElementColor(e)) { element = e }
            }
        }
    }

    private var pathAxis: some View {
        axis("운명의 길") {
            ForEach([""] + paths, id: \.self) { p in
                GldsChip(label: p.isEmpty ? "전체" : p, selected: path == p) { path = p }
            }
        }
    }

    /// [초기화 Neutral | N명 보기 Primary] 1 : 1.4 — 초기화는 시트 안 고른 필터만 되돌린다(정렬 유지 · 닫지 않는다).
    private var buttons: some View {
        let n: Int = Int(CharDisplayKt.rosterFilter(chars: all, rarity: Int32(rarity), element: element, path: path, query: query).count)
        let title: String = n == 0 ? "0명" : "\(n)명 보기"
        return HStack(spacing: 10) {
            // 초기화는 시트 안 고른 **필터만** 되돌린다 — 정렬은 그대로(11/30), 닫지 않는다.
            GldsButton(title: "초기화", variant: .neutral, size: .l) {
                rarity = 0; element = ""; path = ""
            }
            .frame(width: buttonsWidth > 0 ? (buttonsWidth - 10) / 2.4 : nil)
            GldsButton(title: title, size: .l) { onApply(sort, rarity, element, path) }
                .disabled(n == 0)
        }
        .frame(maxWidth: .infinity)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { buttonsWidth = $0 }
        .padding(.horizontal, 20)
        .padding(.top, 24)
    }

    private func rarityLabel(_ r: Int) -> String {
        r == 0 ? "전체" : CharDisplayKt.rarityShort(gameKey: game, rarity: Int32(r))
    }

    /// 축 하나 — 라벨 13 SemiBold #6C727A(위 20 · 아래 10) + 칩 줄(좌우 20 · 사이 6 · 줄 사이 6).
    private func axis<C: View>(_ title: String, @ViewBuilder chips: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title)
                .font(.pretendard(size: 13, weight: .semibold))
                .foregroundStyle(GLGColor.textSecondary)
                .padding(.top, 20)
                .padding(.bottom, 10)
            FlowLayout(spacing: 6, lineSpacing: 6) { chips() }
        }
        .padding(.horizontal, 20)
    }
}

// 앱 시트 틀(EnkaSheetFrame)은 공용으로 DesignSystem/HeaderButton.swift 의 `GldsSheetFrame` 으로 옮겼다(12/01, 게임 일정 상세 시트도 쓴다).

/// 풀 스탯 페이지 — navigationDestination push(상단 back 자동).
/**
 캐릭터 상세 진입점 — 지금은 [EnkaStatPageBody] 를 그대로 그린다.

 ## ⚠️ 좌우 스와이프에 `TabView(.page)` 를 쓰면 안 된다 (2026-09-07 실기기 실측)

 앱 최상위가 이미 `TabView` 다(`ContentView.swift`). 그 안에 페이지 스타일 `TabView` 를
 중첩했더니 **safe area 전파가 깨졌다** — 히어로가 상태바까지 못 올라가 위에 흰 띠가 남고,
 하단 인셋이 사라져 **탭바가 성유물 카드를 덮었다**. 빌드·시뮬레이터로는 안 드러나고
 실기기에서만 보인다.

 다시 붙일 때는 중첩 TabView 말고 `ScrollView(.horizontal)` + `.scrollTargetBehavior(.paging)`
 처럼 safe area 를 일반 스크롤 규칙대로 다루는 쪽으로 간다. Android 는
 `HorizontalPager` 로 이미 들어가 있다(그쪽은 최상위가 TabView 가 아니라 무관).
 */
struct EnkaStatPage: View {
    let char: EnkaChar
    let game: String
    /// **같은 게임** 로스터. 순위 산출에 쓴다.
    var roster: [EnkaChar] = []
    var overrides: [String: Set<String>] = [:]
    var onSetOverride: (String, Set<String>) -> Void = { _, _ in }
    var refinement: WeaponRefinement? = nil
    var onNeedRefinement: (Int32, Int32) -> Void = { _, _ in }
    /// 캐릭터 소속 — 원신은 국가, 스타레일은 진영. 젠레스는 응답이 직접 준다.
    var camp: String? = nil
    var onNeedCamp: (Int32) -> Void = { _ in }
    /// 속성 연출 재생 여부(설정). 끄면 움직임 없이 속성 테두리만 남는다.
    /// 기본값을 두지 않는다 — 게임정보 첫 화면 진입점이 빠뜨려 설정을 꺼도 재생됐다(10/1).
    var elementFxEnabled: Bool

    var body: some View {
        EnkaStatPageBody(
            char: char, game: game, roster: roster,
            overrides: overrides, onSetOverride: onSetOverride,
            refinement: refinement, onNeedRefinement: onNeedRefinement,
            camp: camp, onNeedCamp: onNeedCamp,
            elementFxEnabled: elementFxEnabled,
        )
    }
}

/**
 캐릭터 상세(상세 B안 「히어로 + 탭」, 11/30) — Android `EnkaStatPage` 와 같은 구성.
 히어로 아래 16 → GLDS 탭 [스탯 | 장비 | 돌파] → 고른 탭 본문. 탭은 본문과 함께 흐른다(sticky 아님).
 열 때마다 스탯 탭(12/1 — 고른 탭을 기억하지 않는다). 미공개(detailed=false)는 히어로 + 상태 칸만.
 효과 · 정련 · 소속 조회는 탭 안이 아니라 **이 페이지**에서 건다 — 탭을 오가도 다시 부르지 않는다.
 */
struct EnkaStatPageBody: View {
    let char: EnkaChar
    let game: String
    /// **같은 게임** 로스터 — 순위 산출용. 게임을 섞으면 지표가 뒤섞인다.
    var roster: [EnkaChar] = []
    /// 캐릭터별 유효옵션 사용자 설정(키=keyStatOverrideKey). 앱 룰보다 우선.
    var overrides: [String: Set<String>] = [:]
    var onSetOverride: (String, Set<String>) -> Void = { _, _ in }
    /// 장착 무기 정련 효과 — 없으면 「특성 보기」를 그리지 않는다.
    var refinement: WeaponRefinement? = nil
    /// 정련 효과가 필요할 때 (무기 id, 정련 단계)를 올려보낸다.
    var onNeedRefinement: (Int32, Int32) -> Void = { _, _ in }
    /// 캐릭터 소속 — 도감에서 오는 값이라 늦게 올 수 있다. 오면 뱃지가 붙는다.
    var camp: String? = nil
    var onNeedCamp: (Int32) -> Void = { _ in }

    /// 유효옵션 판정과 성유물 점수 — **뷰가 만들어질 때 한 번** 낸다.
    ///
    /// 예전엔 `@State` 에 담고 `.task` 에서 채웠는데, `.task` 는 첫 프레임 **뒤에** 돌아서
    /// 상세에 들어가면 유효옵션·점수 없이 한 번 그려졌다가 뒤늦게 채워졌다 — 값이 "스륵"
    /// 바뀌는 것처럼 보였다. 입력(char·game·overrides)이 전부 init 에 있으니 여기서 확정한다.
    ///
    /// 그렇다고 computed 로 되돌리면 안 된다 — `keySet` 을 스탯·성유물·부옵션이 줄마다 읽어서
    /// 한 화면에 70회 넘게 돌던 게 원래 문제였다. 뷰 생성당 1회가 그 사이의 답이다.
    /// 속성 연출 재생 여부(설정). 끄면 움직임 없이 속성 테두리만 남는다.
    let elementFxEnabled: Bool

    private let verdict: KeyStatVerdict
    /// 화면 강조에 쓰는 유효옵션 — 젠레스는 빈 집합이다(점수 미사용).
    private let effectiveKeys: Set<StatTok>
    private let artScore: CharArtifactScore
    /// 로스터 안에서의 위치. 모수를 못 채우면 `hasRank == false` 로 온다.
    private let standing: RosterStanding

    init(char: EnkaChar, game: String,
         roster: [EnkaChar] = [],
         overrides: [String: Set<String>] = [:],
         onSetOverride: @escaping (String, Set<String>) -> Void = { _, _ in },
         refinement: WeaponRefinement? = nil,
         onNeedRefinement: @escaping (Int32, Int32) -> Void = { _, _ in },
         camp: String? = nil,
         onNeedCamp: @escaping (Int32) -> Void = { _ in },
         elementFxEnabled: Bool = true) {
        self.char = char
        self.game = game
        self.roster = roster
        self.overrides = overrides
        self.onSetOverride = onSetOverride
        self.refinement = refinement
        self.onNeedRefinement = onNeedRefinement
        self.camp = camp
        self.onNeedCamp = onNeedCamp
        self.elementFxEnabled = elementFxEnabled
        _tab = State(initialValue: .stats)
        let v = KeyStatRulesKt.resolveKeyStats(gameKey: game, char: char, overrides: overrides)
        self.verdict = v
        // 점수를 안 쓰는 게임(젠레스)은 **유효옵션도 쓰지 않는다.** 점수가 없으면 "무엇이 유효한가"를
        // 말할 근거도 없다 — 빈 집합이면 강조·뱃지·범례가 자연히 사라진다.
        self.effectiveKeys = CharDisplayKt.usesArtifactScore(gameKey: game) ? v.stats : []
        self.artScore = ArtifactScoring.shared.scoreChar(artifacts: char.artifacts, keySet: v.stats, gameKey: game)
        // 순위도 같은 이유로 여기서 확정한다 — 첫 프레임부터 맞는 값이 보여야 한다.
        self.standing = RosterStandings.shared.of(target: char, roster: roster, gameKey: game, overrides: overrides)
    }

    @Environment(\.glgAccent) private var accent
    @Environment(\.glgReduceMotion) private var reduceMotion
    @State private var editingKeyStats = false
    @State private var picked: Set<String> = []

    private let g2 = [GridItem(.flexible()), GridItem(.flexible())]
    /// 부옵 2열 — 칸 사이 12(Android 와 같다).
    private let subCols = [GridItem(.flexible(), spacing: 12), GridItem(.flexible())]
    /// 탭 순서 — Shared `CharTab` 과 같다.
    private let allTabs: [CharTab] = [.stats, .equip, .rank]

    // 명좌/성혼/의식 단계별 효과 — 외부 메타 API 비동기 로드. 「다시 시도」는 [effectsRetry] 를 올린다.
    @State private var effects: [CharEffect] = []
    @State private var effectsLoading = true
    @State private var effectsRetry = 0

    /// 지금 탭 — 열 때마다 스탯(12/1).
    @State private var tab: CharTab
    /// 무기 「특성 보기」 제자리 펼침.
    @State private var traitOpen = false
    /// 초상 중심 y(히어로 기준) — 속성 연출 기준점. 계산하지 않고 잰다(Android 와 같다).
    @State private var portraitCenterY: CGFloat = 0

    /// 맨 위를 벗어났는가(11/29 결정, 예전엔 히어로 끝). 헤더 아이콘 색·바 배경이 여기에 달려 있다.
    @State private var pastHero = false
    /// 유효옵션 기준 시트 — 본문에 상주하던 편집 카드를 여기로 뺐다.
    @State private var basisOpen = false

    var body: some View {
        // 안전 영역 높이를 **여기서** 읽는다. 아래 ScrollView 는 `ignoresSafeArea` 로 상단까지
        // 올라가 있어 그 안에서는 inset 이 0 으로 보고된다(지출 상세와 같은 이유).
        GeometryReader { proxy in
            content(topInset: proxy.safeAreaInsets.top)
        }
        // 카드 없이 화면 폭 섹션 + 10 띠(10/1) — 바탕 흰색.
        .background(Color.white.ignoresSafeArea())
        // 제목은 **캐릭터 이름으로 두되 화면에는 안 보인다.**
        //
        // 히어로가 상태바까지 올라가므로 막대에 이름을 또 얹을 이유가 없다. 그렇다고 빈 문자열을
        // 주면 안 된다 — 뒤로가기 버튼을 길게 눌렀을 때 뜨는 이동 메뉴가 **공백 줄**이 된다
        // (2026-09-08 제보). 그 메뉴는 `navigationTitle` 을 그대로 읽는다.
        // 제목은 채우고, 가운데 자리를 빈 뷰로 덮어 표시만 막는다.
        .task(id: char.id) { onNeedCamp(char.id) }
        // 정련 효과도 페이지 수준에서 부른다(탭 안에 두지 않는다).
        .task(id: weaponTaskKey) {
            if let w = char.weapon, w.id > 0 { onNeedRefinement(w.id, w.refinement) }
        }
        .toolbar {
            // 점수 기준 — 이 화면의 점수 전체가 무엇을 세는지 여는 곳이라 헤더에 둔다.
            // 점수를 안 쓰는 게임(젠레스)과 미공개에는 없다.
            if showsBasisButton {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { openBasis() } label: {
                        GLGLineIcon("IconAdjust")
                    }
                    .accessibilityLabel("점수 기준")
                }
            }
        }
        .glgHiddenTitle(char.name)
        .navigationBarTitleDisplayMode(.inline)
        .modifier(GLGHiddenToolbarBackground(hidden: !pastHero))
        .animation(.easeInOut(duration: 0.18), value: pastHero)
        .sheet(isPresented: $basisOpen) { keyStatSheet }
    }

    private var showsBasisButton: Bool { CharDisplayKt.usesArtifactScore(gameKey: game) && char.detailed }
    private var weaponTaskKey: Int32 { char.weapon?.id ?? 0 }
    /// 효과 조회 키 — 캐릭터가 바뀌거나 「다시 시도」를 누르면 다시 부른다. 문자열은 본문 밖에서 조립한다.
    private var effectsTaskKey: String { "\(char.id):\(effectsRetry)" }

    private func content(topInset: CGFloat) -> some View {
        ScrollView {
            // 카드 없이 화면 폭 섹션 + 10 띠(10/1). 히어로 바로 아래엔 띠를 두지 않는다.
            VStack(alignment: .leading, spacing: 0) {
                hero(topInset: topInset)
                if char.detailed {
                    tabBar
                    tabBody
                } else {
                    privateNote
                }
            }
            // 아래 여분 없음 — 마지막 섹션이 아래 20 을 두고, 홈 인디케이터는 ScrollView 가 비킨다(GLDS 2.0, 10/1).
        }
        .scrollIndicators(.hidden)
        .ignoresSafeArea(.container, edges: .top)
        // 결정(11/29): 맨 위를 벗어나는 순간(scroll > 0) 헤더가 불투명해진다(Android 와 같다).
        .onScrollGeometryChange(for: Bool.self) { geo in
            geo.contentOffset.y + geo.contentInsets.top > 0
        } action: { _, newValue in
            pastHero = newValue
        }
        // 캐릭터가 바뀌거나 「다시 시도」면 효과 재조회(캐시 적중 시 즉시).
        // (유효옵션·성유물 점수·순위는 init 에서 확정 — 첫 프레임부터 맞는 값이 보여야 한다)
        .task(id: effectsTaskKey) {
            effectsLoading = true
            let r = (try? await CharEffectsApi.shared.fetch(gameKey: game, id: char.id)) ?? []
            // 뒤로 갔다 다른 캐릭터로 다시 들어오면 늦게 도착한 이전 응답이 새 캐릭터를 덮을 수 있다.
            guard !Task.isCancelled else { return }
            effects = r
            effectsLoading = false
        }
    }

    /// 히어로 위쪽 여백 — 상태바(topInset) 아래로 시스템 바 버튼과 겹치지 않을 만큼 38.
    private func heroTopPad(_ topInset: CGFloat) -> CGFloat {
        topInset + 38
    }

    /// 첫 글자 폴백 색 — 원소색을 검정 쪽으로 눌러 같은 계열을 유지한다(목록과 같은 규칙).
    private var heroInk: Color { enkaElementColor(char.element).mix(with: .black, by: 0.62) }
    /// 히어로 면 — 원소색을 흰색에 82% 섞은 단색 한 장(그라데이션 · 광채는 걷었다, 11/30).
    private var heroSurface: Color { enkaElementColor(char.element).mix(with: .white, by: 0.82) }
    /// 히어로 위 보조 글자(점수 라벨 · 메타 · 돌파 줄) — 색 면 위라 #6C727A 보다 한 단 짙게.
    private var heroSub: Color { Color(hex: 0xFF4A5159) }
    /// 풀돌파(6) — 눈금 금 · 「풀돌」 뱃지 · 초상 금테 · 빛(Shared `isFullRank`, 12/1).
    private var heroFull: Bool { CharDisplayKt.isFullRank(rank: char.rank) }
    /// 연출(속성 · 풀돌파 빛)은 설정이 켜지고 동작 줄이기가 꺼졌을 때만(12/1, Android 와 같다).
    private var heroFxOn: Bool { elementFxEnabled && !reduceMotion }
    /// 링 · 점수 라벨 — 젠레스(점수 미사용)와 미공개(잴 유물이 없음)는 없다.
    private var heroScored: Bool { CharDisplayKt.usesArtifactScore(gameKey: game) && char.detailed }
    private var heroProgress: CGFloat {
        CGFloat(ArtifactScoring.shared.excellenceProgress(average: artScore.average, metric: artScore.metric))
    }
    private var heroScoreText: String {
        ArtifactScoring.shared.heroScoreLabel(score: artScore, standing: standing, gameKey: game, keySet: effectiveKeys)
    }

    /**
     히어로(상세 B안, 11/30) — Android `CharHero` 와 같은 값. **중앙 정렬.**
     링 148(선 6 · 트랙 흰색 70% · 진행 #1A1C1E, 12시부터) · 초상 120 · 점수 라벨 12 · 이름 24 Bold ·
     메타 줄 + 뱃지 · 돌파 눈금 96 · 돌파 줄. 휘장 · 알약 · 노드 체인 · 요약 줄 · 색 그림자는 걷었다.
     */
    private func hero(topInset: CGFloat) -> some View {
        VStack(spacing: 0) {
            heroPortrait
            if heroScored {
                Text(heroScoreText)
                    .font(.pretendard(size: 12))
                    .foregroundStyle(heroSub)
                    .multilineTextAlignment(.center)
                    .padding(.top, 8)
            }
            // 이름 — 줄 제한 없이 접는다. 그림자는 걷었다.
            Text(char.name)
                .font(.pretendard(size: 24, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 12)
            heroMetaLine.padding(.top, 6)
            EnkaRankTicks(on: Int(CharDisplayKt.rankTicks(rank: char.rank)), width: 96).padding(.top, 12)
            Text(CharDisplayKt.rankLine(gameKey: game, rank: char.rank))
                .font(.pretendard(size: 12, weight: heroFull ? .bold : .regular))
                .foregroundStyle(heroFull ? enkaFullRankText : heroSub)
                .padding(.top, 6)
        }
        .padding(.horizontal, 20)
        .padding(.bottom, 24)
        .padding(.top, heroTopPad(topInset))
        .frame(maxWidth: .infinity)
        // 초상 중심을 재는 기준 — 아래 배경(속성 연출)과 같은 틀이다.
        .coordinateSpace(.named("enkaHero"))
        .background(heroBackground)
    }

    private var heroBackground: some View {
        ZStack {
            // 바탕은 **위로 800 만큼 빼서 그린다.** 스크롤을 아래로 당기면(바운스) 히어로 위가
            // 드러나는데, 여기가 비어 있으면 흰 화면이 비쳤다. 지출 상세와 같은 방식이다.
            Rectangle().fill(heroSurface).padding(.top, -800)
            // 속성 연출은 **히어로 안에서만** — 화면을 가득 채우는 형상이 밖으로 새면 안 된다.
            // 초상 중심 y 는 잰 값이다(링 유무로 자리가 달라져 더한 식이 어긋났다).
            ElementFxOverlay(element: char.element, animated: heroFxOn, focusY: portraitCenterY)
                .clipped()
        }
        // 가로 안전영역도 무시한다 — 바가 **옆에 서는 기기**(펼친 iPhone Duo)에서는 히어로가
        // 그 바 앞에서 끊겨 오른쪽에 흰 띠가 남는다(2026-09-21 지적). 글자는 그대로 안전영역 안이다.
        .ignoresSafeArea(edges: .horizontal)
    }

    /// 링 + 초상 — 링이 없으면 초상 120 자리만.
    private var heroPortrait: some View {
        let rarityColor = char.rarity >= 5 ? Color(hex: 0xFFD8A12E) : Color(hex: 0xFF9B6BD6)
        let side: CGFloat = heroScored ? 148 : 120
        return ZStack {
            if heroScored {
                Circle().strokeBorder(Color.white.opacity(0.7), lineWidth: 6)
                Circle().inset(by: 3)
                    .trim(from: 0, to: max(0, min(1, heroProgress)))
                    .stroke(Color(hex: 0xFF1A1C1E), style: StrokeStyle(lineWidth: 6, lineCap: .round))
                    .rotationEffect(.degrees(-90))
            }
            heroAvatar
                .frame(width: 120, height: 120)
                .overlay {
                    // 풀돌파는 안쪽으로 금 3 + 흰 2 가 등급 테를 대신한다(4성도 금, 12/1 · Android border 와 같은 안쪽).
                    if heroFull {
                        Circle().strokeBorder(enkaGold, lineWidth: 3)
                        Circle().inset(by: 3).strokeBorder(Color.white, lineWidth: 2)
                    } else {
                        Circle().stroke(rarityColor, lineWidth: 2.5)
                    }
                }
            if heroFull && heroFxOn {
                FullRankHeroFx()
            }
        }
        .frame(width: side, height: side)
        .onGeometryChange(for: CGFloat.self) { proxy in
            proxy.frame(in: .named("enkaHero")).midY
        } action: { y in
            portraitCenterY = y
        }
    }

    private var heroAvatar: some View {
        ZStack {
            Circle().fill(Color.white.opacity(0.75))
            if let icon = char.iconUrl, let u = URL(string: icon) {
                GLGRemoteImage(url: u, side: 110)
                    .frame(width: 110, height: 110)
                    .clipShape(Circle())
            } else {
                Text(String(char.name.prefix(1)))
                    .font(.pretendard(size: 46, weight: .bold)).foregroundStyle(heroInk)
            }
        }
    }

    /// 메타 줄 — 원소 점 8 + 「물 · 5성 · Lv.90」, 오른쪽 6 에 흰 면 뱃지 하나 · 풀돌파면 그 다음 「풀돌」(불투명 #FAF2E2, 12/1).
    /// 자리가 없으면 뱃지째 다음 줄(줄 사이 6).
    @ViewBuilder
    private var heroMetaLine: some View {
        let badge = CharDisplayKt.heroBadge(gameKey: game, char: char, camp: camp)
        if badge != nil || heroFull {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 6) {
                    heroMetaText.fixedSize()
                    heroBadges(badge)
                }
                VStack(spacing: 6) {
                    heroMetaText
                    heroBadges(badge)
                }
            }
        } else {
            heroMetaText
        }
    }

    private func heroBadges(_ badge: String?) -> some View {
        HStack(spacing: 6) {
            if let badge { GldsBadge(label: badge, surface: .white) }
            if heroFull { GldsBadge(label: CharDisplayKt.FULL_RANK_BADGE, tone: .gold, surface: Color(hex: 0xFFFAF2E2)) }
        }
    }

    private var heroMetaText: some View {
        HStack(spacing: 6) {
            if !char.element.isEmpty {
                Circle().fill(enkaElementColor(char.element)).frame(width: 8, height: 8)
            }
            Text(CharDisplayKt.heroMeta(gameKey: game, char: char))
                .font(.pretendard(size: 12))
                .foregroundStyle(heroSub)
        }
    }

    /// 미공개 — 상태 칸(GLDS 「하위 페이지 틀 ▸ 상태 칸」, 목록과 같은 값).
    private var privateNote: some View {
        Text("상세가 비공개예요 — 인게임 쇼케이스 공개 확인")
            .font(.pretendard(size: 13))
            .foregroundStyle(GLGColor.textSecondary)
            .multilineTextAlignment(.center)
            .modifier(RosterStateCell())
    }

    // ═══════════════════════════════════════════════════════ 탭

    private var tabLabels: [String] { allTabs.map { CharDisplayKt.charTabLabel(gameKey: game, tab: $0) } }
    private var tabIndex: Binding<Int> {
        Binding(
            get: { allTabs.firstIndex(of: tab) ?? 1 },
            set: { i in
                tab = allTabs[i]
            }
        )
    }

    /// 히어로 아래 16 → GLDS 탭(좌우 20). TabView(.page) 는 쓰지 않는다(위 주석).
    private var tabBar: some View {
        GldsTabs(labels: tabLabels, selection: tabIndex)
            .padding(.horizontal, 20)
            .padding(.top, 16)
    }

    /// 선택된 탭 내용만 구성한다.
    @ViewBuilder
    private var tabBody: some View {
        if tab == .stats {
            statsTab
        } else if tab == .rank {
            rankTab
        } else {
            equipTab
        }
    }

    private var statsTab: some View {
        GldsSection(top: 20) {
            sectionHead("현재 스탯")
            statList
        }
    }

    @ViewBuilder
    private var equipTab: some View {
        GldsSection(top: 20) {
            sectionHead(CharDisplayKt.weaponTerm(gameKey: game))
            if let w = char.weapon {
                equipCard(w)
            } else {
                emptyEquipNote(CharDisplayKt.noWeaponText(gameKey: game))
            }
        }
        GiBand()
        // 세트별로 묶을 수 있으면 세트가 묶음 머리에 서니 섹션 머리 요약은 뺀다(12/1). 못 묶으면 예전 모양.
        let groups = ArtifactSetGroupsKt.artifactSetGroups(artifacts: char.artifacts, sets: char.sets)
        GldsSection {
            sectionHead(CharDisplayKt.relicTerm(gameKey: game), sub: groups == nil ? CharDisplayKt.setSummary(sets: char.sets) : nil)
            if char.artifacts.isEmpty {
                emptyEquipNote(CharDisplayKt.noRelicText(gameKey: game))
            } else if let groups {
                artifactGroupSection(groups)
            } else {
                artifactSection
            }
        }
    }

    private var rankTab: some View {
        GldsSection(top: 20) {
            sectionHead(effectsTitle, sub: CharDisplayKt.rankOpenLabel(rank: char.rank))
            breakthroughCard
        }
    }

    /// 유효옵션 기준 시트 — Android `KeyStatSheet` 와 같은 구성(11/30): 필터 시트 틀 · 제목 17 Bold(위 12 · 줄 32) ·
    /// 지표 12 · 편집 상태로 열리고 저장하면 닫힌다. 저장하면 overrides 가 바뀌어 링 · 라벨 · 강조가 곧바로 바뀐다.
    private var keyStatSheet: some View {
        GldsSheetFrame {
            VStack(alignment: .leading, spacing: 0) {
                Text("점수 기준")
                    .font(.pretendard(size: 17, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary)
                    .frame(height: 32)
                    .padding(.top, 12)
                Text(metricLine)
                    .font(.pretendard(size: 12))
                    .foregroundStyle(GLGColor.textSecondary)
                    .padding(.top, 4)
                keyStatEditor.padding(.top, 14)
            }
            .padding(.horizontal, 20)
        }
    }

    private var metricLine: String { "\(artScore.metric.label) · \(artScore.metric.hint)" }

    /// 시트를 연 것 자체가 '바꾸겠다'는 뜻이다 — 편집 상태로 연다(Android `startEditing`).
    private func openBasis() {
        picked = Set(verdict.stats.map { $0.name })
        editingKeyStats = true
        basisOpen = true
    }

    /// 섹션 머리 — 제목 17 Bold + 오른쪽 보조 12 #6C727A(한 줄 말줄임) · 아래 14. Android `SectionHead` 와 같은 값.
    private func sectionHead(_ title: String, sub: String? = nil) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(title).font(.pretendard(size: 17, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                .fixedSize()
            Spacer(minLength: 0)
            if let sub, !sub.isEmpty {
                Text(sub).font(.pretendard(size: 12))
                    .foregroundStyle(GLGColor.textSecondary).lineLimit(1)
            }
        }
        .padding(.bottom, 14)
    }

    /// 스탯 묶음 — 치명 → 기본 → 그 외.
    /// ⚠️ 공유 모듈의 `groupStats` 는 Kotlin Pair 를 돌려줘 Swift 에서 원소 타입이 Any 로 온다.
    /// 순서 정의만 공유하고 묶는 일은 여기서 한다 — `statGroupOf` 는 단일 값이라 브리지가 깔끔하다.
    private var statGroups: [(StatGroup, [EnkaStatLine])] {
        let order: [StatGroup] = [.crit, .base, .other]
        let all: [EnkaStatLine] = char.stats
        return order.compactMap { g in
            let lines: [EnkaStatLine] = all.filter { (l: EnkaStatLine) in
                StatGroupKt.statGroupOf(line: l) == g
            }
            return lines.isEmpty ? nil : (g, lines)
        }
    }

    /**
     스탯 탭 — **한 줄에 하나**, 묶음별로. Android `StatList` 와 같은 값.
     묶음 머리 13 Bold #6C727A(첫 묶음 위 0, 이후 위 16 · 아래 4) · 줄 라벨 14 · 값 15 Bold.
     유효옵션은 빨강 대신 값 앞 6 에 GLDS 뱃지 「유효」(11/30). 빈 유효옵션이면 뱃지 · 범례 없음.
     */
    @ViewBuilder
    private var statList: some View {
        if char.stats.isEmpty {
            emptyEquipNote("스탯 정보가 없어요")
        } else {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(statGroups.enumerated()), id: \.offset) { gi, pair in
                    Text(pair.0.label)
                        .font(.pretendard(size: 13, weight: .bold))
                        .foregroundStyle(GLGColor.textSecondary)
                        .padding(.top, gi > 0 ? 16 : 0).padding(.bottom, 4)
                    ForEach(Array(pair.1.enumerated()), id: \.offset) { li, line in
                        if li > 0 { GldsHairline() }
                        statRow(line)
                    }
                }
                if !effectiveKeys.isEmpty {
                    Text("유효 = 이 캐릭터에게 맞는 옵션")
                        .font(.pretendard(size: 12))
                        .foregroundStyle(GLGColor.textSecondary)
                        .padding(.top, 12)
                }
            }
        }
    }

    private func statRow(_ line: EnkaStatLine) -> some View {
        let key = ArtifactScoring.shared.isEffective(keySet: effectiveKeys, label: line.label)
        return HStack(spacing: 6) {
            Text(line.label)
                .font(.pretendard(size: 14))
                .foregroundStyle(GLGColor.textPrimary)
                .frame(maxWidth: .infinity, alignment: .leading)
            if key { GldsBadge(label: "유효") }
            Text(line.value)
                .font(.pretendard(size: 15, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
                .lineLimit(1)
        }
        .padding(.vertical, 12)
    }

    /// 장비 특성(이름, 문장) — 출처가 둘이다. 도감(NanokaApi)은 정련 단계별 문장을 주지만
    /// 원신·스타레일만 지원하고 실패할 수 있다. 응답이 직접 준 설명은 단계 구분이
    /// 없는 대신 **젠레스까지 있고 실패하지 않는다.** 도감 우선, 없으면 폴백.
    ///
    /// ⚠️ 응답 폴백은 **젠레스에서만**. 원신·스타레일의 `desc` 는 무기 소개문이라
    /// 특성이 아니다. 파싱에서 빼도 캐시에 남은 값이 계속 떴던 전례가 있어,
    /// 읽는 쪽에서도 게임으로 한 번 더 막는다.
    private func weaponTrait(_ w: EnkaWeapon) -> (name: String?, desc: String?) {
        let allowResponseTrait = game == "zzz"
        let name: String? = refinement?.name.isEmpty == false ? refinement?.name
            : (allowResponseTrait && !w.traitName.isEmpty ? w.traitName : nil)
        let desc: String? = refinement?.desc.isEmpty == false ? refinement?.desc
            : (allowResponseTrait && !w.traitDesc.isEmpty ? w.traitDesc : nil)
        return (name, desc)
    }

    /**
     장비 탭 ① 무기 — Android `EquipCard` 와 같은 값.
     아이콘 타일 48(반경 12 · #F2F4F6) · 이름 15 Bold · 메타 「Lv.90 · 재련 5」 12 · 아래 16 에 값/라벨 칸.
     정련 효과는 스탯 칸(없으면 이름 줄) 아래 「특성 보기」(GLDS 버튼 XS Text, 12/1 — 보상 「N개 더 보기」와 같은 위 4 · 시작선)로
     바로 아래에 편다. 문장이 없으면 버튼도 없다.
     */
    private func equipCard(_ w: EnkaWeapon) -> some View {
        let trait = weaponTrait(w)
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 12) {
                weaponTile(w)
                VStack(alignment: .leading, spacing: 4) {
                    Text(w.name).font(.pretendard(size: 15, weight: .bold))
                        .foregroundStyle(GLGColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(CharDisplayKt.weaponMeta(gameKey: game, weapon: w)).font(.pretendard(size: 12))
                        .foregroundStyle(GLGColor.textSecondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            weaponCells(w)
            if trait.desc != nil {
                // 버튼 글자 시작선을 콘텐츠 시작선에 맞춘다 — 버튼 좌우 여백만큼 왼쪽으로 당긴다.
                GldsButton(title: traitOpen ? "특성 접기" : "특성 보기", variant: .text, size: .xs, fullWidth: false) {
                    traitOpen.toggle()
                }
                .padding(.top, 4)
                .offset(x: -GldsSize.xs.padH)
            }
            if traitOpen, let desc = trait.desc {
                traitBlock(name: trait.name, desc: desc)
            }
        }
    }

    private func weaponTile(_ w: EnkaWeapon) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color(hex: 0xFFF2F4F6))
            if let icon = w.iconUrl, let u = URL(string: icon) {
                GLGRemoteImage(url: u, side: 48).frame(width: 40, height: 40)
            } else {
                Text(String(w.name.prefix(1)))
                    .font(.pretendard(size: 14, weight: .bold))
                    .foregroundStyle(GLGColor.textSecondary)
            }
        }
        .frame(width: 48, height: 48)
    }

    /// 메인/서브 스탯 — 값 15 Bold 위 · 라벨 12 아래. 시안의 3칸 격자 자리에 둘을 앞에서부터 둔다.
    @ViewBuilder
    private func weaponCells(_ w: EnkaWeapon) -> some View {
        let cells = weaponStatCells(w)
        if !cells.isEmpty {
            HStack(alignment: .top, spacing: 8) {
                ForEach(0..<3, id: \.self) { i in
                    if i < cells.count {
                        weaponCell(cells[i])
                    } else {
                        Color.clear.frame(maxWidth: .infinity, maxHeight: 0)
                    }
                }
            }
            .padding(.top, 16)
        }
    }

    private func weaponCell(_ st: EnkaStatLine) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(st.value).font(.pretendard(size: 15, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary).lineLimit(1)
            Text(st.label).font(.pretendard(size: 12))
                .foregroundStyle(GLGColor.textSecondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// 펼친 특성 — 이름 14 Bold · 문장 14 #4A5159(돌파 탭 설명과 같은 글자).
    private func traitBlock(name: String?, desc: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            if let name {
                Text(name).font(.pretendard(size: 14, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary)
            }
            Text(desc).font(.pretendard(size: 14))
                .foregroundStyle(heroSub)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.top, 4)
    }

    /**
     장비 탭 ② 성유물 — **인게임 장착 순서**로 한 줄에 한 장, 부옵까지 늘 편다. Android `ArtifactSection` 과 같은 값.
     부위별 순위 · 점수 · 막대 · 굴림 눈금 · 메인 적합 체크 · 점선은 걷었다(11/30). 세트 효과 문장은 섹션 맨 아래.
     */
    private var artifactSection: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(char.artifacts.enumerated()), id: \.offset) { i, a in
                if i > 0 { GldsHairline() }
                artifactRow(a)
            }
            // 빈 유효옵션(젠레스 · 판정 불가)이면 부옵이 모두 같은 진하기라 범례도 없다.
            if !effectiveKeys.isEmpty {
                Text("진한 부옵 = 점수에 들어가는 유효 옵션")
                    .font(.pretendard(size: 12))
                    .foregroundStyle(GLGColor.textSecondary)
                    .padding(.top, 12)
            }
            // 세트 효과 — 성유물의 일부다. 섹션 맨 아래.
            GldsHairline().padding(.top, effectiveKeys.isEmpty ? 0 : 12)
            setsBlock
        }
    }

    /**
     장비 탭 ② 성유물 — **세트별 묶음**(12/1). `artifactSetGroups` 가 정한 순서대로, 못 묶으면 `artifactSection`.
     묶음 = 세트 머리 → 8 → 효과 줄(줄 사이 8, 헤어라인 없음) → 12 → 헤어라인 → 그 세트 유물 줄(줄 사이 헤어라인).
     묶음 사이는 진한 선 1 #D8D8DE + 다음 머리 위 16. 범례는 마지막 묶음 아래 12. Android `ArtifactGroupSection` 과 같은 값.
     */
    private func artifactGroupSection(_ groups: [ArtifactSetGroup]) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(groups.enumerated()), id: \.offset) { gi, g in
                if gi > 0 { Rectangle().fill(Color(hex: 0xFFD8D8DE)).frame(height: 1).padding(.bottom, 16) }
                setGroupHead(g)
                if !g.effects.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(Array(g.effects.enumerated()), id: \.offset) { _, e in setEffectRow(e) }
                    }
                    .padding(.top, 8)
                }
                GldsHairline().padding(.top, 12)
                ForEach(Array(g.artifacts.enumerated()), id: \.offset) { i, a in
                    if i > 0 { GldsHairline() }
                    artifactRow(a)
                }
            }
            // 빈 유효옵션(젠레스 · 판정 불가)이면 부옵이 모두 같은 진하기라 범례도 없다.
            if !effectiveKeys.isEmpty {
                Text("진한 부옵 = 점수에 들어가는 유효 옵션")
                    .font(.pretendard(size: 12))
                    .foregroundStyle(GLGColor.textSecondary)
                    .padding(.top, 12)
            }
        }
    }

    /// 세트 머리 — 이름 15 Bold(줄 제한 없음) + 장신구 뱃지 6 · 오른쪽 「N개 장착」 12, 이름 첫 줄 기준선. Android `SetGroupHead`.
    private func setGroupHead(_ g: ArtifactSetGroup) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(g.name).font(.pretendard(size: 15, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary)
                    .fixedSize(horizontal: false, vertical: true)
                if let badge = g.badge { GldsBadge(label: badge) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Text(ArtifactSetGroupsKt.setCountLabel(g: g)).font(.pretendard(size: 12))
                .foregroundStyle(GLGColor.textSecondary)
                .lineLimit(1)
                .fixedSize()
        }
    }

    /// 효과 줄 — 왼쪽 40 에 「2세트」 14 Bold → 12 → 문장 14 #4A5159 행 20(유물 줄 글자 시작선 52). 미발동은 둘 다 #6C727A(12/1). 한 번에 읽힌다.
    private func setEffectRow(_ e: EnkaSetEffect) -> some View {
        let off = Color(hex: 0xFF6C727A)
        return HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(ArtifactSetGroupsKt.setEffectLabel(e: e)).font(.pretendard(size: 14, weight: .bold))
                .foregroundStyle(e.active ? GLGColor.textPrimary : off)
                .lineLimit(1)
                .fixedSize()
                .frame(width: 40, alignment: .leading)
            Text(ArtifactSetGroupsKt.setEffectText(e: e)).font(.pretendard(size: 14))
                .foregroundStyle(e.active ? heroSub : off)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(ArtifactSetGroupsKt.setEffectA11y(e: e))
    }

    /// 세트 효과 — 돌파 탭과 같은 단계 줄(11/30): 원 = 세트 조각 수, 이름 = 세트, 설명 = 효과. 줄 사이 헤어라인.
    /// 강조색 개수 알약 · 종류 알약 · 작은 글자(10/11/12.5)는 걷었다. Android `ArtifactSection` 과 같은 값.
    @ViewBuilder
    private var setsBlock: some View {
        if char.sets.isEmpty {
            Text("세트 효과 발동 없음").font(.pretendard(size: 13))
                .foregroundStyle(GLGColor.textSecondary)
                .padding(.top, 12)
        } else {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(setSteps.enumerated()), id: \.offset) { i, pair in
                    if i > 0 { GldsHairline() }
                    stepRow(num: String(setStepPieces(pair)), on: setStepOn(pair), title: pair.0.name, desc: pair.1?.text ?? "",
                            numLabel: setStepLabel(pair), badge: CharDisplayKt.setKindBadge(set: pair.0))
                }
            }
        }
    }

    /// 세트마다 조각 수별 효과를 한 줄씩 펼친 목록. 효과 문장을 못 받은 세트도 빠지지 않는다 —
    /// 원(장착 수) + 세트 이름 줄만 그리고 문장은 생략한다(Android 와 같다).
    private var setSteps: [(EnkaSet, EnkaSetEffect?)] {
        char.sets.flatMap { (st: EnkaSet) -> [(EnkaSet, EnkaSetEffect?)] in
            st.effects.isEmpty ? [(st, nil)] : st.effects.map { (st, $0) }
        }
    }

    private func setStepPieces(_ p: (EnkaSet, EnkaSetEffect?)) -> Int32 { p.1?.pieces ?? p.0.count }
    /// 효과가 없으면 발동 여부는 장착 수로 본다(2세트가 가장 작은 효과) — 11/30 확정.
    private func setStepOn(_ p: (EnkaSet, EnkaSetEffect?)) -> Bool { p.1?.active ?? (p.0.count >= 2) }

    private func setStepLabel(_ p: (EnkaSet, EnkaSetEffect?)) -> String {
        let n = setStepPieces(p)
        return setStepOn(p) ? "\(n)세트" : "\(n)세트 미발동"
    }

    /// 성유물 한 줄 — 타일 40(반경 10 · #F2F4F6) · 부위 12 · 메인 「HP 4,780」 15 Bold · 오른쪽 「+20」 12 · 부옵 2열 14.
    private func artifactRow(_ a: EnkaArtifact) -> some View {
        HStack(alignment: .top, spacing: 12) {
            artifactTile(a)
            VStack(alignment: .leading, spacing: 0) {
                Text(a.slot).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(artifactMain(a)).font(.pretendard(size: 15, weight: .bold))
                        .foregroundStyle(GLGColor.textPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text(artifactLevel(a)).font(.pretendard(size: 12))
                        .foregroundStyle(GLGColor.textSecondary)
                }
                .padding(.top, 2)
                if !a.subs.isEmpty {
                    LazyVGrid(columns: subCols, alignment: .leading, spacing: 4) {
                        ForEach(Array(a.subs.enumerated()), id: \.offset) { _, sub in
                            subStatCell(sub)
                        }
                    }
                    .padding(.top, 8)
                }
            }
        }
        .padding(.vertical, 12)
    }

    private func artifactTile(_ a: EnkaArtifact) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Color(hex: 0xFFF2F4F6))
            if let icon = a.iconUrl, let u = URL(string: icon) {
                GLGRemoteImage(url: u, side: 40).frame(width: 32, height: 32)
            } else {
                Text(String(a.slot.prefix(1)))
                    .font(.pretendard(size: 12, weight: .bold))
                    .foregroundStyle(GLGColor.textSecondary)
            }
        }
        .frame(width: 40, height: 40)
    }

    /// 문자열은 본문 밖에서 조립한다 — 뷰 빌더 안의 보간은 타입 추론을 무겁게 한다.
    private func artifactMain(_ a: EnkaArtifact) -> String { "\(a.main.label) \(a.main.value)" }
    private func artifactLevel(_ a: EnkaArtifact) -> String { "+\(a.level)" }

    /**
     부옵 한 칸 — 라벨 왼쪽 · 값 오른쪽, 14. 유효면 #1A1C1E SemiBold, 아니면 #A7B1AE.
     판정은 점수 산식과 **같은 함수**(isEffective) — 진한 부옵 = 점수에 들어간 부옵.
     빈 유효옵션이면 판정이 없어 전부 #1A1C1E Regular.
     */
    private func subStatCell(_ s: EnkaStatLine) -> some View {
        let judged = !effectiveKeys.isEmpty
        let key = judged && ArtifactScoring.shared.isEffective(keySet: effectiveKeys, label: s.label)
        let color: Color = (!judged || key) ? GLGColor.textPrimary : Color(hex: 0xFFA7B1AE)
        let weight: Font.Weight = key ? .semibold : .regular
        return HStack(spacing: 4) {
            Text(s.label).font(.pretendard(size: 14, weight: weight)).lineLimit(1)
            Spacer(minLength: 0)
            Text(s.value).font(.pretendard(size: 14, weight: weight)).lineLimit(1)
        }
        .foregroundStyle(color)
    }

    /**
     돌파 탭 — 원신 운명의 자리 · 스타레일 성혼 · 젠레스 형상 시네마, 6줄 늘 펼침. Android `CharEffectsSection` 과 같은 값.
     설명은 외부 메타라 못 받을 수 있다. 그때도 **번호 단계는 그린다** — 몇 단계를 열었는지는
     응답 없이도 아는 사실이다. 아래에 안내 + 「다시 시도」.
     */
    @ViewBuilder
    private var breakthroughCard: some View {
        if effectsLoading {
            // 로딩 카드도 걷었다(10/1) — 스피너만.
            HStack { Spacer(); GldsSpinner(); Spacer() }
                .padding(.vertical, 18)
        } else {
            let active = Int(CharDisplayKt.rankTicks(rank: char.rank))
            let nodes: [CharEffect] = effects.isEmpty
                ? (1...EnkaConstellationSteps).map { CharEffect(index: Int32($0), name: "", desc: "") }
                : effects
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(nodes.enumerated()), id: \.offset) { i, e in
                    if i > 0 { GldsHairline() }
                    effectRow(e, on: Int(e.index) <= active)
                }
                if effects.isEmpty { effectsFailNote }
            }
        }
    }

    /**
     단계 한 줄(11/30) — 번호 원 24(켜짐 #1A1C1E 바탕 흰 글자 / 꺼짐 #F2F4F6 바탕 #4A5159) · 이름 14 Bold · 설명 14 #4A5159(꺼짐 이름 · 설명 #6C727A, 12/1).
     돌파 탭과 세트 효과가 같이 쓴다. 원은 `numLabel` 로 한 번만 읽힌다. Android `StepRow` 와 같은 값.
     `badge` 가 있으면 이름 오른쪽 6 에 GLDS 뱃지 Neutral(스타레일 장신구 세트, 11/30).
     */
    private func stepRow(num: String, on: Bool, title: String, desc: String, numLabel: String, badge: String? = nil) -> some View {
        let off = Color(hex: 0xFF6C727A)
        return HStack(alignment: .top, spacing: 12) {
            Text(num)
                .font(.pretendard(size: 12, weight: .bold))
                // 꺼짐 원 글자는 #F2F4F6 면 위라 한 단 진하게(#6C727A 는 4.4).
                .foregroundStyle(on ? Color.white : heroSub)
                .frame(width: 24, height: 24)
                .background(on ? GLGColor.textPrimary : Color(hex: 0xFFF2F4F6), in: Circle())
                .offset(y: -2)
                .accessibilityLabel(numLabel)
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(title)
                        .font(.pretendard(size: 14, weight: .bold))
                        .foregroundStyle(on ? GLGColor.textPrimary : off)
                    if let badge { GldsBadge(label: badge) }
                }
                if !desc.isEmpty {
                    Text(desc).font(.pretendard(size: 14))
                        .foregroundStyle(on ? heroSub : off)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, 12)
    }

    /// 돌파 단계 한 줄 — 번호 원은 「3 미개방」처럼 한 번만 읽힌다(Android 와 같다).
    private func effectRow(_ e: CharEffect, on: Bool) -> some View {
        let num = String(e.index)
        let name: String = e.name.isEmpty ? effectFallbackName(e) : e.name
        let label: String = on ? num : num + " 미개방"
        return stepRow(num: num, on: on, title: name, desc: e.desc, numLabel: label)
    }

    private func effectFallbackName(_ e: CharEffect) -> String { "\(effectsTitle) \(e.index)단계" }

    /// 효과 실패 · 빈 응답 — 안내 12 + 「다시 시도」(S Secondary, 가운데, 간격 10).
    private var effectsFailNote: some View {
        VStack(spacing: 10) {
            Text("효과 설명을 불러오지 못했어요")
                .font(.pretendard(size: 12))
                .foregroundStyle(GLGColor.textSecondary)
            GldsButton(title: "다시 시도", variant: .secondary, size: .s, fullWidth: false) { effectsRetry += 1 }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 16)
        .padding(.bottom, 4)
    }

    /// 섹션 제목 — 원신 운명의 자리 · 스타레일 성혼 · 젠레스 형상 시네마.
    private var effectsTitle: String { CharDisplayKt.rankTitle(gameKey: game) }

    /// 광추/무기·유물 미장착 안내 — 카드 없이 한 줄(10/1).
    private func emptyEquipNote(_ text: String) -> some View {
        Text(text)
            .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.vertical, 4)
    }

    /// 유효옵션 편집 카드 — 앱 룰은 추정이라 오차가 유효 점수로 그대로 드러난다.
    /// 무엇을 기준으로 쟀는지 보여주고 사용자가 덮어쓸 수 있게 한다.
    private var keyStatEditor: some View {
        let v = verdict
        let selectable = KeyStatRules.shared.selectableStats(gameKey: game)
        // 제목("유효옵션")은 바깥 section 이 그린다 — 여기서 또 그리면 제목이 두 겹으로 보인다.
        return VStack(alignment: .leading, spacing: 0) {
                HStack {
                    Text(sourceTitle(v.source))
                        .font(.pretendard(size: 12, weight: .bold))
                        .foregroundStyle(v.source == .user ? accent.primary : GLGColor.textSecondary)
                    Spacer()
                    // 직접 그린 글자 버튼 대신 GLDS 버튼 S Text(11/30, Android 와 같다).
                    GldsButton(title: editingKeyStats ? "취소" : "바꾸기", variant: .text, size: .s, fullWidth: false) {
                        if editingKeyStats { editingKeyStats = false }
                        else { picked = Set(v.stats.map { $0.name }); editingKeyStats = true }
                    }
                }
                Text(sourceHint(v.source))
                    .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).padding(.top, 4)

                if editingKeyStats {
                    statCheckGrid(selectable)
                    // 액션 버튼은 GLDS 버튼(Primary · Secondary M) — Android 와 같은 규격(2026-09-30).
                    HStack(spacing: 8) {
                        GldsButton(title: "저장") {
                            onSetOverride(KeyStatRulesKt.keyStatOverrideKey(gameKey: game, charId: char.id), picked)
                            editingKeyStats = false
                            basisOpen = false
                        }
                        // 설정 해제 = 빈 집합 저장 → 앱 룰 추정으로 되돌아간다.
                        if v.source == .user {
                            GldsButton(title: "기본값으로", variant: .secondary) {
                                onSetOverride(KeyStatRulesKt.keyStatOverrideKey(gameKey: game, charId: char.id), [])
                                editingKeyStats = false
                                basisOpen = false
                            }
                        }
                    }
                    .padding(.top, 12)
                } else if !v.stats.isEmpty {
                    // Set 을 그대로 map 하면 순서가 없다 — 상세에 들어올 때마다 칩이 뒤죽박죽이었다.
                    // 순서는 공유 모듈이 정한다(Android 와 동일 배열, 편집 모드 후보 칩과도 같은 순서).
                    // 읽기 전용이라 누르는 칩이 아니라 GLDS 뱃지 Neutral 을 흘려 놓는다(사이 6 · 줄 사이 6, 11/30).
                    FlowLayout(spacing: 6, lineSpacing: 6) {
                        ForEach(KeyStatRulesKt.orderedKeyStats(gameKey: game, stats: v.stats), id: \.self) { tok in
                            GldsBadge(label: KeyStatRulesKt.statLabel(t: tok, gameKey: game))
                        }
                    }
                    .padding(.top, 10)
                }
            }
        // 감싸던 유리 카드(glgGlass · 안쪽 14)는 걷었다(상세 B안, 11/30) — 시트 자체가 면이다.
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// 유효옵션 선택 그리드 — **체크박스 2열.**
    ///
    /// 예전엔 읽기 전용 표시와 같은 칩이라 "지금 고르는 중"인지, 그냥 결과를 보고 있는지 구분이
    /// 안 됐다. 체크박스는 다중 선택이라는 것도 함께 드러낸다.
    /// 2열인 이유 — 옵션명이 인게임 표기('에너지 자동 회복'·'속성 피해 보너스')라 3열에선 잘린다.
    private func statCheckGrid(_ items: [StatTok]) -> some View {
        LazyVGrid(columns: g2, spacing: 8) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, tok in
                let on = picked.contains(tok.name)
                // 체크 상자 17 · 글자 12 SemiBold — Android 와 같은 값(11/30). 글자를 줄이지 않고 말줄임.
                HStack(spacing: 7) {
                    Image(systemName: on ? "checkmark.square.fill" : "square")
                        .resizable().scaledToFit()
                        .frame(width: 17, height: 17)
                        .foregroundStyle(on ? accent.primary : GLGColor.textSecondary)
                    Text(KeyStatRulesKt.statLabel(t: tok, gameKey: game))
                        .font(.pretendard(size: 12, weight: .semibold))
                        .foregroundStyle(on ? GLGColor.textPrimary : GLGColor.textSecondary)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 10).padding(.vertical, 9)
                .background(on ? accent.primary.opacity(0.10) : Color.white,
                            in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(on ? accent.primary.opacity(0.35) : Color.black.opacity(0.08), lineWidth: 1))
                .contentShape(Rectangle())
                .onTapGesture {
                    if on { picked.remove(tok.name) } else { picked.insert(tok.name) }
                }
            }
        }
        .padding(.top, 10)
    }

    private func sourceTitle(_ s: KeyStatSource) -> String {
        switch s {
        case .user: return "직접 설정함"
        case .rule: return "앱이 추정한 값"
        default: return "판정할 수 없어요"
        }
    }

    private func sourceHint(_ s: KeyStatSource) -> String {
        switch s {
        case .user: return "이 캐릭터는 아래 옵션만 점수에 넣어요."
        case .rule: return "역할을 추정한 값이에요. 다르면 바꿔 주세요."
        default: return "이 캐릭터의 역할 정보가 없어 점수를 낼 수 없어요. 직접 골라 주세요."
        }
    }

    /// 무기 메인/서브 스탯 — ViewBuilder 안에서는 명령문을 못 써서 여기서 모은다.
    private func weaponStatCells(_ w: EnkaWeapon) -> [EnkaStatLine] {
        var out: [EnkaStatLine] = []
        if let m = w.main { out.append(m) }
        if let sb = w.sub { out.append(sb) }
        return out
    }
}

/**
 속성 연출 — 캐릭터 상세에 들어설 때 **한 번** 재생한다.

 처음엔 빛 번짐·파문 같은 추상 패턴이었는데 "무슨 속성인지"가 안 읽혀서 **형상**으로 바꿨다.
 번개는 지그재그 볼트, 얼음은 서리 결정, 불은 불꽃 혀 — Android 와 **같은 알고리즘**이다.
 한쪽만 고치면 두 플랫폼이 갈린다.

 진행도는 `TimelineView` 로 실제 경과 시간에서 뽑는다. `withAnimation` 으로 바꾼 값을
 `Canvas` 안에서 읽으면 보간 전 최종값이 들어와 애니메이션이 안 보인다.

 꺼도 **정적 테두리**는 남긴다 — 옅은 파스텔끼리는 속성 구분이 잘 안 되기 때문이다.
 */
