import SwiftUI
import UIKit

// ════════════════════════════════════════════════════════════════════════════
// Liquid Glass 토큰 — 시스템 글래스(.glassEffect). 머티리얼 폴백은 27.60.0 에 iOS 26 미만 지원 종료로 걷었다.
//
// 시스템 디자인 원칙(메모리 ios-system-design-principle): Compose 로 유리 질감을 흉내 내지 않고
// 시스템 머티리얼을 그대로 쓴다 → 다크모드·다이나믹 타입·접근성이 자동으로 따라온다.
// ════════════════════════════════════════════════════════════════════════════

extension View {
    /// 콘텐츠 뒤에 패널을 깐다(흰 면 + 헤어라인 — 아래 「D · Soft Modern 카드」).
    /// - Parameters:
    ///   - shape: 글래스 패널 모양 (기본: 둥근 사각형)
    ///   - interactive: iOS 26 인터랙티브 글래스(탭 시 반응) 여부
    // D · Soft Modern 카드 — 흰 배경 위 연회색 솔리드 면 + 약간의 아웃라인(헤어라인). Android GlassCard 와 파리티.
    @ViewBuilder
    func glgGlass<S: Shape>(in shape: S, interactive: Bool = false, border: Color? = nil) -> some View {
        self.background(Color.white, in: shape)
            .overlay(shape.stroke(border ?? Color.black.opacity(0.06), lineWidth: 1).allowsHitTesting(false))
    }

    /// 가독성이 더 필요한 패널(시트/다이얼로그 본문)용 — 흰 배경 + 아웃라인(전역 유리 제거).
    @ViewBuilder
    func glgGlassStrong<S: Shape>(in shape: S) -> some View {
        self.background(Color.white, in: shape)
            .overlay(shape.stroke(Color.black.opacity(0.10), lineWidth: 1).allowsHitTesting(false))
    }

}

/**
 떠 있는 하단 액션 바의 바탕 — Liquid Glass(`.glassEffect`).

 지출 선택 바 · 필터 바 · 호요랜드 떠 있는 바([GldsFloatingBar]) · 장바구니 바가 같이 쓴다(27.60.0 SpendingView 에서 옮김).
 `.safeAreaInset(edge: .bottom)` 과 짝이다 — overlay 로 얹으면 콘텐츠를 안 밀어 최하단 항목이 바에 가려진다.
 */
struct SystemGlassBar: ViewModifier {
    func body(content: Content) -> some View {
        let shape = Capsule(style: .continuous)
        content.glassEffect(.regular, in: shape)
    }
}

// ════════════════════════════════════════════════════════════════════════════
// 시스템 머티리얼을 직접 래핑한 블러 뷰 — iOS 18~25 폴백용이었다(27.60.0 기준 쓰는 곳 없음).
//
// SwiftUI 의 `.ultraThinMaterial` 은 앱이 백그라운드로 갔다(잠금화면·앱 스위처·제어센터)
// 돌아올 때, 시스템이 스냅샷을 찍느라 블러 이펙트를 제거했다가 재적용하면서
// 카드가 "사라졌다 나타나는" 깜빡임을 만든다. SwiftUI 머티리얼은 내부 UIVisualEffectView 에
// 접근할 수 없어 이 한 프레임 공백을 막을 수 없으므로, UIVisualEffectView 를 직접 들고
// willEnterForeground 에서 effect 를 곧바로 재설정해 깜빡임을 없앤다.
// ════════════════════════════════════════════════════════════════════════════
struct GLGVisualEffectBlur: UIViewRepresentable {
    let style: UIBlurEffect.Style

    func makeUIView(context: Context) -> UIVisualEffectView {
        let view = UIVisualEffectView(effect: UIBlurEffect(style: style))
        context.coordinator.observe(view: view, style: style)
        return view
    }

    func updateUIView(_ uiView: UIVisualEffectView, context: Context) {
        uiView.effect = UIBlurEffect(style: style)
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    final class Coordinator {
        private var token: NSObjectProtocol?

        func observe(view: UIVisualEffectView, style: UIBlurEffect.Style) {
            // 포그라운드 복귀 시, 시스템이 비워둔 블러 이펙트를 즉시 재설정 → 깜빡임 제거
            token = NotificationCenter.default.addObserver(
                forName: UIApplication.willEnterForegroundNotification,
                object: nil,
                queue: .main
            ) { [weak view] _ in
                // 위에서 queue: .main 으로 등록했으니 실제로 메인에서 온다 — 컴파일러에 그 사실을 알린다.
                MainActor.assumeIsolated { view?.effect = UIBlurEffect(style: style) }
            }
        }

        deinit {
            if let token { NotificationCenter.default.removeObserver(token) }
        }
    }
}

/// 앱 전역 배경 — **강조색을 아주 옅게 입힌 면**(`glgAccent.tint`, 흰 바탕 대비 1.06).
///
/// 27.50.0 에서 면 체계를 뒤집었다. 이전에는 `흰 배경 + 연회색 카드` 였는데, 그러면 테마를
/// 바꿔도 화면의 대부분(배경)이 그대로여서 **고른 색이 화면에서 느껴지지 않았다**.
/// 지금은 `옅은 강조색 배경 + 흰 카드` 다. Android `GlassBackground` 와 패리티.
///
/// 게임색·속성 연출 글로우는 이 축과 무관하다 — 그쪽은 건드리지 않는다.
struct GLGBackground<Content: View>: View {
    @ViewBuilder var content: Content
    @Environment(\.glgAccent) private var accent

    var body: some View {
        ZStack {
            accent.tint.ignoresSafeArea()
            content
        }
    }
}

/// 카드 안에 두는 **옅은 보조 칸** — 흰 카드 위에서 한 단 눌린 면.
///
/// 뒤집기 전에는 이 자리에 흰색을 썼다(연회색 카드 위에서 도드라지게). 카드가 흰색이 된 뒤로는
/// 흰색을 쓰면 카드에 묻히므로, 배경과 같은 `glgAccent.tint` 를 쓴다.
struct GLGInsetSurface: View {
    @Environment(\.glgAccent) private var accent
    var body: some View { accent.tint }
}

/**
 네비게이션 바 배경 숨김 — iOS 26 대응.

 `toolbarBackground(.hidden, for: .navigationBar)` 는 iOS 26 에서 바의 유리를 걷어내지 못한다.
 히어로처럼 색이 상태바까지 이어져야 하는 화면에서 그대로 두면, 바 영역에만 배경이 한 겹 더
 얹혀 **거기만 색이 달라 보인다**. 새 API 로 확실히 숨긴다.
 */
struct GLGHiddenToolbarBackground: ViewModifier {
    /// 숨길지 여부. **색이 깔린 히어로 위에 있을 때만** 숨긴다 — 스크롤해 흰 배경으로 넘어가면
    /// 바 배경을 되살려야 아이콘이 읽힌다.
    var hidden: Bool = true

    func body(content: Content) -> some View {
        content
            .toolbarBackgroundVisibility(hidden ? .hidden : .automatic, for: .navigationBar)
            // iOS 26 은 스크롤 콘텐츠가 바 아래를 지날 때 상단에 흐림 띠(scroll edge effect)를 깐다.
            // 히어로처럼 **색이 상단까지 차 있는** 구간에서는 그 띠가 스크림처럼 얹혀 색을 흐린다.
            // 히어로를 벗어나면 되살린다 — 그때는 흰 콘텐츠가 바 아래를 지나므로 띠가 제 몫을 한다.
            .scrollEdgeEffectHidden(hidden, for: .top)
    }
}
