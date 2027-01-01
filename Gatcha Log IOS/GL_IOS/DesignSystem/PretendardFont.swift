import SwiftUI

// 전역 글꼴 — Pretendard. `.font(.pretendard(size:weight:design:))` 호출을 `.font(.pretendard(...))` 로
// 일괄 치환해 적용한다(시그니처 동일 — size/weight/design). design 은 커스텀 폰트라 무시.
// 가중치 4종 번들(Regular/Medium/SemiBold/Bold). heavy/black 은 Bold 로 매핑.
//
// `.custom(_:size:)` 로 생성해 본문체 기준으로 스케일한다 — 앱은 텍스트 크기를 `.medium` 으로 고정하므로([glgFixedTypography])
// 기기 설정과 무관하게 항상 `size` 의 94%(본문 17 → 16)로 그린다. Android `GLG_FONT_SCALE`(16f / 17f)와 같은 비율이다.
// `size` 는 텍스트 크기 기본값(.large)에서의 값이다 — 100% 로 그려야 하는 곳(호요랜드 배치도)은 국소 `.dynamicTypeSize(.large)`.
extension Font {
    static func pretendard(size: CGFloat, weight: Font.Weight = .regular, design: Font.Design = .default) -> Font {
        let name: String
        if weight == .medium {
            name = "Pretendard-Medium"
        } else if weight == .semibold {
            name = "Pretendard-SemiBold"
        } else if weight == .bold || weight == .heavy || weight == .black {
            name = "Pretendard-Bold"
        } else {
            name = "Pretendard-Regular"
        }
        return .custom(name, size: size)
    }
}

// MARK: - 기기 글자 설정 잠금

/**
 기기의 글자 설정(크기 · 굵은 텍스트)을 **앱 안으로 들이지 않고**, 기본 글꼴을 Pretendard 로 세운다(2026-10-07).
 글자 크기는 기기 글꼴 크기와 무관하게 항상 94%(텍스트 크기 `.medium`, 본문 17 → 16)로 고정한다 — Android 가
 `GLG_FONT_SCALE`(16f / 17f)를 앱 뿌리(MainActivity.attachBaseContext · GatchaLogTheme)에서 고정하는 것과 같은 일이다.

 막는 길:
  - SwiftUI 글자 — 환경값 `dynamicTypeSize` · `legibilityWeight`
  - 시스템이 띄우는 알림창 · 메뉴 · 날짜 고르기(UIKit) — 창의 trait 로 잠근다([GLGTypographyLock])

 잠그는 값:
  - 글자 크기  `dynamicTypeSize(.medium)` — UIKit 쪽도 창의 trait 로 `.medium`
  - 굵은 텍스트  `legibilityWeight(.regular)` — 설정의 「굵은 텍스트」를 켜도 굵어지지 않는다
  - 기본 글꼴  Pretendard 17 — 글꼴을 지정하지 않은 글자도 시스템체가 아니라 Pretendard 로 선다(17 = 본문체 기본 크기라
    글꼴 없는 SF Symbols 의 크기는 그대로다)
 */
extension View {
    func glgFixedTypography() -> some View {
        self
            .dynamicTypeSize(.medium)
            .environment(\.legibilityWeight, .regular)
            .environment(\.font, .pretendard(size: 17))
            .onAppear { GLGTypographyLock.apply() }
            .onReceive(NotificationCenter.default.publisher(for: UIScene.didActivateNotification)) { _ in GLGTypographyLock.apply() }
    }
}

/// SwiftUI 환경값이 닿지 않는 UIKit 쪽(알림창 · 메뉴 · 시트의 시스템 글자)의 굵은 텍스트와 글자 크기(.medium)를 **창 단위로** 잠근다.
enum GLGTypographyLock {
    @MainActor static func apply() {
        for scene in UIApplication.shared.connectedScenes {
            guard let windows = (scene as? UIWindowScene)?.windows else { continue }
            for window in windows { lock(window) }
        }
    }

    /// 창 하나를 잠근다 — 나중에 따로 만드는 창(토스트 창)도 만들 때 이것을 부른다.
    @MainActor static func lock(_ window: UIWindow) {
        window.traitOverrides.legibilityWeight = .regular
        // 크기 고정 — 기기 설정과 무관하게 항상 .medium(94%, Android GLG_FONT_SCALE 과 같다).
        window.traitOverrides.preferredContentSizeCategory = .medium
    }
}
