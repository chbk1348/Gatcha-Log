import SwiftUI

// ════════════════════════════════════════════════════════════════════════════
// GLDS 2.2 떠 있는 바(문맥 바, 11/30 · 27.60.0) — 탭 화면 바닥 위에 뜨는 두 줄 글 + 원 · 알약 바.
// Android `HoyolandBarShell` · `HoyolandBarPill` · `BarCircle`(ui/game/hoyoland/HoyolandHero.kt)과 같은 값이고 면만 Liquid Glass.
// 높이 56 · 캡슐 · 안 왼쪽 20 / 오른쪽 12 · 키커 12 Bold → 2 → 제목 15 Bold · 원 36(누름 42 × 48) · 바 주 알약 36(누름 48) · 진행선 3.
// 요소 사이 **보이는** 간격 6 은 나눠 든다 — 글 묶음 뒤 3 + 원 · 알약 누름 칸 바깥 3(누름 칸이 보이는 모양보다 커서).
// 자리는 호출부의 `.safeAreaInset(edge: .bottom)` — 좌우 16 · 위 12 · 바닥 위 12 는 이 부품이 둔다.
// ════════════════════════════════════════════════════════════════════════════

struct GldsFloatingBar<Actions: View>: View {
    let kicker: String
    let title: String
    let kickerDot: Color?
    let kickerColor: Color
    let kickerWeight: Font.Weight
    /// 제목이 금액처럼 굴러가는 숫자인가 — 고정폭 + 숫자 전환(장바구니 합계).
    let numericTitle: Bool
    /// 0...1 — 지금 무대일 때만. nil 이면 진행선이 없다.
    let progress: Double?
    let progressColor: Color
    let actions: Actions

    init(kicker: String, title: String, kickerDot: Color? = nil, kickerColor: Color = Color(hex: 0xFF4A5159),
         kickerWeight: Font.Weight = .bold, numericTitle: Bool = false,
         progress: Double? = nil, progressColor: Color = .clear,
         @ViewBuilder actions: () -> Actions) {
        self.kicker = kicker
        self.title = title
        self.kickerDot = kickerDot
        self.kickerColor = kickerColor
        self.kickerWeight = kickerWeight
        self.numericTitle = numericTitle
        self.progress = progress
        self.progressColor = progressColor
        self.actions = actions()
    }

    var body: some View {
        HStack(spacing: 0) {
            textBlock
            Color.clear.frame(width: 3, height: 1)
            actions
        }
        .padding(.leading, 20).padding(.trailing, 12)
        .frame(minHeight: 56)   // 최소 높이 — 글자가 바보다 커지면 바도 커진다(글자는 앱 94% 고정)
        .overlay { progressLine }
        .modifier(SystemGlassBar())
        // 토스트의 가리는 것 — 바 면 자체(바깥 여백은 빼고). 토스트는 이 바 위 12 에 선다.
        .gldsToastObstacle()
        .padding(.horizontal, 16)
        .padding(.top, 12)
        .padding(.bottom, 12)
    }

    private var textBlock: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                if let kickerDot { Circle().fill(kickerDot).frame(width: 8, height: 8) }
                Text(kicker).font(.pretendard(size: 12, weight: kickerWeight))
                    .foregroundStyle(kickerColor).lineLimit(1)
            }
            titleText
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        // 읽기 도구 — 「키커, 제목」 한 덩어리.
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var titleText: some View {
        let t = Text(title).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
        if numericTitle {
            t.monospacedDigit().lineLimit(1).contentTransition(.numericText())
        } else {
            t.lineLimit(1)
        }
    }

    /// 진행선 — 아래 가장자리 3 · 트랙 #EDEFF3 · 채움 게임색 원색, 바 캡슐 모양으로 잘린다.
    @ViewBuilder private var progressLine: some View {
        if let progress {
            let p = CGFloat(min(max(progress, 0), 1))
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Color(hex: 0xFFEDEFF3)
                    progressColor.frame(width: geo.size.width * p)
                }
            }
            .frame(height: 3)
            .frame(maxHeight: .infinity, alignment: .bottom)
            .clipShape(Capsule(style: .continuous))
            .allowsHitTesting(false)
        }
    }
}

/// 바 원 버튼 — 보이는 원 36 #ECEFF4(글래스 위에 글래스를 겹치지 않는다) · 아이콘 18 #1A1C1E · 누름 칸 42 × 48.
struct GldsFloatingBarIcon: View {
    /// 라인 아이콘 에셋 이름(`IconPin` 등).
    let icon: String
    /// 읽기 도구 이름 — 「지도」 · 「공식 사이트」.
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            GLGLineIcon(icon, size: 18)
                .foregroundStyle(GLGColor.textPrimary)
                .frame(width: 36, height: 36)
                .background(Color(hex: 0xFFECEFF4), in: Circle())
                .frame(width: 42, height: 48)
                .contentShape(Rectangle())
        }
        .buttonStyle(GldsFloatingBarPress())
        .accessibilityLabel(label)
    }
}

/// 바 주 알약 — 보이는 높이 36 · 반경 18 · 좌우 14 · 아이콘 16 → 4 → 13 Bold · 누름 높이 48.
/// on = 짙은 강조색 채움 흰 글자, off = #ECEFF4 면 #4A5159 글자(눌리지 않음). 왼쪽 3 은 바 요소 사이 간격 몫.
/// GLDS 버튼 S 와 따로 둔 정본이다(11/30 사용자 결정).
struct GldsFloatingBarPill: View {
    let text: String
    /// 라인 아이콘 에셋 이름 — nil 이면 글자만(장바구니).
    var icon: String? = nil
    var on: Bool = true
    let action: () -> Void
    @Environment(\.glgAccent) private var accent

    var body: some View {
        let fg = on ? Color.white : Color(hex: 0xFF4A5159)
        Button(action: action) {
            HStack(spacing: 4) {
                if let icon { GLGLineIcon(icon, size: 16) }
                Text(text).font(.pretendard(size: 13, weight: .bold)).lineLimit(1)
            }
            .foregroundStyle(fg)
            .padding(.horizontal, 14)
            .frame(minHeight: 36)
            .background(on ? accent.deep : Color(hex: 0xFFECEFF4), in: Capsule(style: .continuous))
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(GldsFloatingBarPress())
        .disabled(!on)
        .padding(.leading, 3)
    }
}

/// 떠 있는 바 원 · 알약 · 호요랜드 히어로 두 칸의 눌림 — 0.95 로 살짝 줄어든다. 꺼진 버튼은 줄지 않는다.
struct GldsFloatingBarPress: ButtonStyle {
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        let pressed = configuration.isPressed && enabled
        return configuration.label
            .scaleEffect(pressed ? 0.95 : 1)
            .animation(.easeOut(duration: 0.1), value: pressed)
    }
}
