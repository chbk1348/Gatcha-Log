import SwiftUI

#if DEBUG
/// **개발자 전용** — GLDS 버튼을 몇 가지 테마로 한 화면에 늘어놓는다.
/// 버튼은 대부분 하위 화면(모달 · 설정)에 있어 시뮬레이터로는 거기까지 갈 수 없다.
/// 여는 법: 실행 인자 `-uiPreview buttons`.
struct GLGButtonPreviewSheet: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("버튼 미리보기").font(.system(size: 15, weight: .bold))
                ForEach([5, 6, 0, 1, 8], id: \.self) { idx in
                    let a = GLGTheme.accent(idx)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(a.label).font(.system(size: 11)).foregroundStyle(.gray)
                        HStack(spacing: 10) {
                            GldsButton(title: "취소", variant: .secondary) {}
                            GldsButton(title: "저장하기") {}
                        }
                        GldsButton(title: "지출 추가", size: .l) {}
                        HStack(spacing: 8) {
                            GldsButton(title: "교환", variant: .secondary, size: .xs, fullWidth: false) {}
                            GldsButton(title: "재연동", size: .s, fullWidth: false) {}
                            GldsButton(title: "삭제", variant: .danger, size: .s, fullWidth: false) {}
                        }
                    }
                    .padding(12)
                    .background(a.tint, in: RoundedRectangle(cornerRadius: 16))
                    .environment(\.glgAccent, a)
                }
            }
            .padding(16)
        }
    }
}
#endif

// ════════════════════════════════════════════════════════════════════════════
// GLDS — 앱 공용 버튼 규격 (2026-09-30). Android `ui/components/Glds.kt` 와 값이 같다.
// 두 플랫폼을 픽셀까지 맞추려고 시스템 스타일 대신 직접 그린다(글자도 Pretendard).
// ════════════════════════════════════════════════════════════════════════════

enum GldsVariant { case primary, secondary, neutral, inverse, danger, onTint, text }

/// 높이 · 반경 · 글자 · 아이콘 · 간격 · 좌우 여백(내용 폭일 때).
enum GldsSize {
    case l, m, s, xs
    var height: CGFloat { switch self { case .l: 50; case .m: 44; case .s: 36; case .xs: 28 } }
    var radius: CGFloat { switch self { case .l, .m: 16; case .s: 12; case .xs: 9 } }
    var font: CGFloat { switch self { case .l, .m: 15; case .s: 13; case .xs: 12 } }
    var icon: CGFloat { switch self { case .l: 16; case .m: 15; case .s: 13; case .xs: 12 } }  // SF Symbol pt ≈ Android 18/17/15/14dp
    var gap: CGFloat { switch self { case .l: 8; case .m: 7; case .s: 6; case .xs: 4 } }
    var padH: CGFloat { switch self { case .l: 20; case .m: 18; case .s: 14; case .xs: 12 } }
}

/// GLDS 버튼. `fullWidth` 면 가로 전체, 아니면 내용 폭 + 좌우 여백. 누르면 0.97배 + 면이 한 단 진해진다.
struct GldsButton: View {
    let title: String
    var variant: GldsVariant = .primary
    var size: GldsSize = .m
    var systemImage: String? = nil
    var fullWidth: Bool = true
    var loading: Bool = false
    let action: () -> Void

    @Environment(\.isEnabled) private var enabled

    var body: some View {
        Button(action: action) {
            Group {
                if loading {
                    GldsSpinner(size: size.icon + 3, lineWidth: 2, inheritForeground: true)
                } else {
                    // 글자는 **자르지 않는다**(9/30) — 폭이 좁게 정해진 버튼(듀오의 호요랜드 히어로)에서 좌우 여백을
                    // 챙기느라 한 글자로 잘렸다. 아이콘까지 안 들어가면 아이콘을 빼고, 그래도 좁으면 여백 쪽으로 넘쳐
                    // 가운데를 지킨다(Android 와 같다).
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: size.gap) {
                            if let systemImage { Image(systemName: systemImage).font(.system(size: size.icon, weight: .semibold)) }
                            Text(title).font(.pretendard(size: size.font, weight: .bold)).lineLimit(1)
                        }
                        .fixedSize()
                        Text(title).font(.pretendard(size: size.font, weight: .bold)).lineLimit(1).fixedSize()
                    }
                }
            }
            .padding(.horizontal, size.padH)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(minHeight: size.height)   // 최소 높이 — 글자가 칸보다 커지면 칸도 커진다(글자는 앱 94% 고정)
        }
        .buttonStyle(GldsButtonStyle(variant: variant, size: size))
        .disabled(loading)
    }
}

struct GldsButtonStyle: ButtonStyle {
    let variant: GldsVariant
    let size: GldsSize
    @Environment(\.glgAccent) private var accent
    @Environment(\.isEnabled) private var enabled

    /// 누름 영역 — 높이가 44 미만(S 36 · XS 28)이면 세로로만 44 까지 넓힌다(12/1). 레이아웃 · 눌림 면은 원래 크기.
    /// Android 는 Compose 가 최소 터치 타깃(48)으로 넓혀 따로 두지 않는다.
    private var hitShape: AnyShape {
        size.height < 44
            ? AnyShape(Rectangle().scale(x: 1, y: 44 / size.height))
            : AnyShape(RoundedRectangle(cornerRadius: size.radius, style: .continuous))
    }

    func makeBody(configuration: Configuration) -> some View {
        let pressed = configuration.isPressed && enabled
        let (base, fg): (Color, Color) = switch variant {
        case .primary: (accent.primary, .white)
        case .secondary: (accent.primary.opacity(pressed ? 0.20 : 0.12), accent.deep)
        case .neutral: (Color(hex: 0xFFECEFF4), GLGColor.textPrimary)
        case .inverse: (GLGColor.textPrimary, .white)
        case .danger: (GLGColor.dangerBackground, GLGColor.dangerText)
        case .onTint: (.white, accent.deep)
        case .text: (pressed ? accent.primary.opacity(0.08) : .clear, accent.deep)
        }
        let dims = pressed && variant != .secondary && variant != .text
        let bg: Color = !enabled && variant != .text ? Color(hex: 0xFFD8D8DE) : base
        return configuration.label
            .foregroundStyle(enabled ? fg : GLGColor.textSecondary)
            .background(bg, in: RoundedRectangle(cornerRadius: size.radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: size.radius, style: .continuous).fill(.black.opacity(dims ? 0.08 : 0)))
            // 좁은 칸에서 넘친 글자는 면 모양으로 자른다(Android `clip(shape)` 과 같다). 누름 영역은 아래 contentShape 가 정한다.
            .clipShape(RoundedRectangle(cornerRadius: size.radius, style: .continuous))
            .contentShape(hitShape)
            .scaleEffect(pressed ? 0.97 : 1)
            .animation(.easeOut(duration: 0.12), value: pressed)
    }
}

// ════════════════════════════════════════════════════════════════════════════
// GLDS 칩 2.1(10/15 칩 시안 D 「옅은 강조 칩」) — 필터 · 선택용 알약. Android `GldsChip` 과 같은 값.
// 높이 40 · 좌우 16 · 14(선택 Bold, 아니면 SemiBold). 기본 흰 면 + 1 #E3E5EA, 선택은 테두리 대신 강조색 12% 면 + deep 글자
// (게임 칩은 게임색 12% + 게임색 글자). 2.0 은 36 · 14 · 선택 강조색 1.5 테두리였다. dropdown 은 ▾, removable 은 ✕.
// ════════════════════════════════════════════════════════════════════════════

/// 모양만 — `Menu` 라벨처럼 버튼이 따로 있는 자리에서 쓴다.
struct GldsChipLabel: View {
    let label: String
    var selected: Bool = false
    var dropdown: Bool = false
    var removable: Bool = false
    /// 선택색 — 게임 칩처럼 칸 자체가 색을 갖는 자리. nil 이면 강조색(글자는 deep).
    var color: Color? = nil
    /// 선택 글자색만 따로 — 엔드콘텐츠 모드 칩(27.60.0)은 면은 게임색 12%, 글자는 히어로 글자색. nil 이면 [color] · deep(Android 와 같다).
    var selectedContentColor: Color? = nil
    /// 글자 앞 점(지름 8 · 글자까지 6) — 보유 캐릭터 필터 시트의 속성 칩(11/30). nil 이면 없음. Android `dot` 과 같다.
    var dot: Color? = nil
    @Environment(\.glgAccent) private var accent

    var body: some View {
        let tint = color ?? accent.primary
        let fg = selected ? (selectedContentColor ?? color ?? accent.deep) : GLGColor.textPrimary
        HStack(spacing: 4) {
            // 점 → 글자 6 = 간격 4 + 2.
            if let dot { Circle().fill(dot).frame(width: 8, height: 8).padding(.trailing, 2) }
            Text(label).font(.pretendard(size: 14, weight: selected ? .bold : .semibold)).lineLimit(1)
            if dropdown { Image(systemName: "chevron.down").font(.system(size: 11, weight: .bold)).foregroundStyle(selected ? fg : GLGColor.textSecondary) }
            if removable { Image(systemName: "xmark").font(.system(size: 11, weight: .bold)) }
        }
        .foregroundStyle(fg)
        .padding(.horizontal, 16)
        .frame(minHeight: 40)
        // 색끼리 섞지 않고 불투명도만 옮긴다(Android GldsChip 과 같다) — 반투명 12% ↔ 흰 면 · clear(투명 검정) ↔ 회색 테두리를
        // 색으로 보간하면 중간에 진한 면 · 검은 테두리가 비쳐 이전 칩에 잔상이 남는다.
        .background(Capsule().fill(tint.opacity(0.12)).opacity(selected ? 1 : 0))
        .background(Capsule().fill(Color.white).opacity(selected ? 0 : 1))
        .overlay(Capsule().strokeBorder(Color(hex: 0xFFE3E5EA), lineWidth: 1).opacity(selected ? 0 : 1))
        .contentShape(Capsule())
        .animation(.easeOut(duration: 0.15), value: selected)
    }
}

struct GldsChip: View {
    let label: String
    var selected: Bool = false
    var dropdown: Bool = false
    var removable: Bool = false
    var color: Color? = nil
    var selectedContentColor: Color? = nil
    var dot: Color? = nil
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            GldsChipLabel(label: label, selected: selected, dropdown: dropdown, removable: removable, color: color, selectedContentColor: selectedContentColor, dot: dot)
        }
        .buttonStyle(GldsChipPress())
    }
}

private struct GldsChipPress: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.scaleEffect(configuration.isPressed ? 0.95 : 1).animation(.easeOut(duration: 0.1), value: configuration.isPressed)
    }
}

// ════════════════════════════════════════════════════════════════════════════
// GLDS 뱃지(27.60.0 주년 탭 시안 D) — 누르지 않는 정보 꼬리표. Android `GldsBadge` 와 같은 값.
// 높이 20(최소) · 반경 6 · 좌우 7 · 12. neutral 은 #F2F4F6 면 + #4A5159 SemiBold, accent 는 강조색 12% 면 + deep Bold.
// 말줄임 없음 — 여러 개는 FlowLayout(spacing 6 · lineSpacing 6)으로 감싼다.
// ════════════════════════════════════════════════════════════════════════════

/// gold 는 풀돌파 「풀돌」(12/1) — 등급 금 #D8A12E 14% 면 + #7A5810 Bold.
enum GldsBadgeTone { case neutral, accent, gold }

struct GldsBadge: View {
    let label: String
    var tone: GldsBadgeTone = .neutral
    /// 색 면 위에 얹을 때만(캐릭터 상세 히어로 — 흰 면, 11/30 · gold 는 #FAF2E2, 12/1). nil 이면 톤의 면(Android `surface` 와 같다).
    var surface: Color? = nil
    @Environment(\.glgAccent) private var accent

    private var fill: Color {
        switch tone {
        case .accent: accent.primary.opacity(0.12)
        case .gold: Color(hex: 0xFFD8A12E).opacity(0.14)
        case .neutral: Color(hex: 0xFFF2F4F6)
        }
    }

    private var ink: Color {
        switch tone {
        case .accent: accent.deep
        case .gold: Color(hex: 0xFF7A5810)
        case .neutral: Color(hex: 0xFF4A5159)
        }
    }

    var body: some View {
        Text(label)
            .font(.pretendard(size: 12, weight: tone == .neutral ? .semibold : .bold))
            .foregroundStyle(ink)
            .lineLimit(1)
            .fixedSize()
            .padding(.horizontal, 7)
            .frame(minHeight: 20)
            .background(surface ?? fill, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
    }
}

// ════════════════════════════════════════════════════════════════════════════
// GLDS 로딩 스피너(9/30) — Android `CircularProgressIndicator`(Material 원형 무한 로딩)와 같은 모양.
// 강조색 호가 돌면서 늘었다 줄었다 한다. 시스템 ProgressView(톱니 모양)를 쓰지 않는다 — 두 플랫폼 로딩 모양을 하나로.
// ════════════════════════════════════════════════════════════════════════════

struct GldsSpinner: View {
    var size: CGFloat = 20
    var lineWidth: CGFloat = 2.5
    /// nil 이면 강조색. `inheritForeground` 면 둘러싼 글자색(버튼 안 등)을 따른다.
    var color: Color? = nil
    var inheritForeground: Bool = false
    @Environment(\.glgAccent) private var accent

    var body: some View {
        TimelineView(.animation) { ctx in
            let arc = Self.arc(ctx.date.timeIntervalSinceReferenceDate)
            let ring = Circle().trim(from: 0, to: arc.sweep / 360)
                .rotation(.degrees(arc.start - 90))
            let style = StrokeStyle(lineWidth: lineWidth, lineCap: .round)
            if inheritForeground { ring.stroke(style: style) }
            else { ring.stroke(color ?? accent.primary, style: style) }
        }
        .frame(width: size, height: size)
        .accessibilityLabel("불러오는 중")
    }

    /// Material 무한 원형의 근사 — 1.33초마다 호가 10°→260° 로 늘었다가 꼬리가 따라와 다시 줄고,
    /// 전체는 초당 180° 로 돈다. 주기마다 시작점이 250° 씩 앞으로 가 매번 다른 자리에서 늘어난다.
    static func arc(_ t: Double) -> (start: Double, sweep: Double) {
        let period = 1.333
        let cycles = t / period
        let c = cycles.rounded(.down), f = cycles - c
        func ease(_ x: Double) -> Double { x < 0.5 ? 4 * x * x * x : 1 - pow(-2 * x + 2, 3) / 2 }
        let grow = ease(min(1, f * 2)), shrink = ease(max(0, f * 2 - 1))
        let sweep = 10 + 250 * (grow - shrink)
        let start = (c * 250 + 250 * shrink + t * 180).truncatingRemainder(dividingBy: 360)
        return (start, sweep)
    }
}

// ════════════════════════════════════════════════════════════════════════════
// GLDS 다이얼로그(10/14) — Android `GlgDialog` 와 같은 값 · 같은 인자.
// 딤(검정 32%) + 가운데 흰 카드: 모서리 24 · 안쪽 22 · 1 테두리 · 바깥 여백 24. 제목 17 Bold + 아래 16(비면 줄째 생략),
// 본문, 버튼 위 20, 버튼은 GLDS 버튼 M 을 취소(Secondary) 1 : 확인(Primary) 1.4 — 취소 글자가 없으면 확인 하나를 전체 폭으로.
// 바깥을 누르면 닫힌다(`dismissable = false` 면 안 닫힌다).
//
// 띄우는 법: 화면에 `.glgDialogCover(isPresented:) { GlgDialog(…) { 본문 } }` 를 달고, 그 상태는 `glgDialogStill { … }` 안에서
// 바꾼다. 덮개(fullScreenCover)라 내비게이션 바 · 탭 바 · 시트 위까지 덮고, 덮개의 밀려 올라오는 움직임은 끈 채 모달이
// 제자리에서 나타나고 사라진다. 닫을 때 `onDismiss` · `onConfirm` 은 사라진 **뒤에** 불린다.
// ════════════════════════════════════════════════════════════════════════════

struct GlgDialog<Content: View>: View {
    let title: String
    var confirmText: String = "저장"
    var dismissText: String? = "취소"
    var dismissable: Bool = true
    /// 되돌리기 어려운 확인 — 취소 Neutral · 확인 Danger.
    var danger: Bool = false
    let onDismiss: () -> Void
    let onConfirm: () -> Void
    @ViewBuilder let content: () -> Content

    @State private var shown = false

    var body: some View {
        ZStack {
            Color.black.opacity(0.32).ignoresSafeArea()
                .onTapGesture { if dismissable { close(onDismiss) } }
            VStack(alignment: .leading, spacing: 0) {
                if !title.isEmpty {
                    Text(title).font(.pretendard(size: 17, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.bottom, 16)
                }
                content().frame(maxWidth: .infinity, alignment: .leading)
                buttons.padding(.top, 20)
            }
            .padding(22)
            .background(Color.white, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(GLGColor.divider, lineWidth: 1))
            // 한 장으로 합친 뒤에 그림자를 준다 — 그냥 주면 카드 안의 버튼 · 글자마다 그림자가 따로 생긴다.
            .compositingGroup()
            .shadow(color: .black.opacity(0.18), radius: 24, y: 8)
            .padding(24)
            .frame(maxWidth: 480)
            .scaleEffect(shown ? 1 : 0.96)
        }
        .opacity(shown ? 1 : 0)
        .task { withAnimation(.easeOut(duration: 0.16)) { shown = true } }
    }

    @ViewBuilder private var buttons: some View {
        if let dismissText {
            GeometryReader { geo in
                let w = geo.size.width - 10
                HStack(spacing: 10) {
                    GldsButton(title: dismissText, variant: danger ? .neutral : .secondary) { close(onDismiss) }
                        .frame(width: w / 2.4)
                    GldsButton(title: confirmText, variant: danger ? .danger : .primary) { close(onConfirm) }
                        .frame(width: w * 1.4 / 2.4)
                }
            }
            .frame(height: 44)
        } else {
            GldsButton(title: confirmText) { close(onConfirm) }
        }
    }

    /// 흐려진 뒤에 닫는다 — 덮개는 움직임 없이 사라지므로 여기서 사라지는 모습을 그린다.
    private func close(_ then: @escaping () -> Void) {
        withAnimation(.easeIn(duration: 0.12)) { shown = false }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(130))
            then()
        }
    }
}

/// 모달 덮개를 띄우거나 닫는 상태 변경을 감싼다 — 덮개가 밀려 올라오는 움직임을 끈다(모달이 제자리에서 나타난다).
func glgDialogStill(_ change: () -> Void) {
    var still = Transaction()
    still.disablesAnimations = true
    withTransaction(still, change)
}

extension View {
    /// 가운데 모달을 **화면 전체 위에** 띄운다 — 내비게이션 바 · 탭 바 · 시트까지 덮는다. 상태는 [glgDialogStill] 안에서 바꾼다.
    func glgDialogCover<D: View>(isPresented: Binding<Bool>, @ViewBuilder dialog: @escaping () -> D) -> some View {
        fullScreenCover(isPresented: isPresented) { dialog().presentationBackground(.clear) }
    }
}
