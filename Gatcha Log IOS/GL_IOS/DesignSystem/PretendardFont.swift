import SwiftUI

// 전역 글꼴 — Pretendard. `.font(.pretendard(size:weight:design:))` 호출을 `.font(.pretendard(...))` 로
// 일괄 치환해 적용한다(시그니처 동일 — size/weight/design). design 은 커스텀 폰트라 무시.
// 가중치 4종 번들(Regular/Medium/SemiBold/Bold). heavy/black 은 Bold 로 매핑.
//
// `.custom(_:size:)` 로 생성해 기기 글꼴 크기(Dynamic Type)에 따라 스케일한다 — Android 가
// 기기 fontScale 을 그대로 따르는 것과 같다. `size` 는 기본 크기(텍스트 크기 기본값 .large)에서의 값이다.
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
 기기의 **굵은 텍스트** 설정을 앱 안으로 들이지 않고, 기본 글꼴을 Pretendard 로 세운다(2026-10-07).
 글자 **크기**는 기기 설정(Dynamic Type)을 따르되, 손쉬운 사용 크기는 `accessibility1` 까지다(Android 최대 200% 에 맞춤).
 Android 가 기기 fontScale 을 그대로 따르고 Pretendard 를 앱 뿌리(GatchaLogTheme)에서 세우는 것과 같은 일이다.
 (이름의 「Fixed」는 이제 크기 고정이 아니라 굵기 · 글꼴 · 크기 상한을 뜻한다 — 호출부 호환을 위해 이름은 그대로 둔다.)

 굵은 텍스트를 막는 길:
  - SwiftUI 글자 — 환경값 `legibilityWeight`
  - 시스템이 띄우는 알림창 · 메뉴 · 날짜 고르기(UIKit) — 창의 trait 로 잠근다([GLGTypographyLock])

 잠그는 값:
  - 글자 크기 상한  `dynamicTypeSize(...accessibility1)` — UIKit 쪽은 창의 trait 로 `.accessibilityMedium`(= accessibility1)까지
  - 굵은 텍스트  `legibilityWeight(.regular)` — 설정의 「굵은 텍스트」를 켜도 굵어지지 않는다
  - 기본 글꼴  Pretendard 17 — 글꼴을 지정하지 않은 글자도 시스템체가 아니라 Pretendard 로 선다(17 = 본문체 기본 크기라
    글꼴 없는 SF Symbols 의 크기는 그대로다)
 */
extension View {
    func glgFixedTypography() -> some View {
        self
            .dynamicTypeSize(...DynamicTypeSize.accessibility1)
            .environment(\.legibilityWeight, .regular)
            .environment(\.font, .pretendard(size: 17))
            .onAppear { GLGTypographyLock.apply() }
            .onReceive(NotificationCenter.default.publisher(for: UIScene.didActivateNotification)) { _ in GLGTypographyLock.apply() }
    }
}

/// SwiftUI 환경값이 닿지 않는 UIKit 쪽(알림창 · 메뉴 · 시트의 시스템 글자)의 굵은 텍스트와 글자 크기 상한을 **창 단위로** 건다.
enum GLGTypographyLock {
    @MainActor static func apply() {
        for scene in UIApplication.shared.connectedScenes {
            guard let windows = (scene as? UIWindowScene)?.windows else { continue }
            for window in windows {
                window.traitOverrides.legibilityWeight = .regular
                // 크기 상한 — 시스템 값이 accessibility1(= .accessibilityMedium)보다 클 때만 덮고, 아니면 시스템 값을 그대로 둔다.
                // 설정을 바꾸고 돌아오면 장면 활성화(didActivate)에서 다시 불려 갱신된다.
                if UIApplication.shared.preferredContentSizeCategory > .accessibilityMedium {
                    window.traitOverrides.preferredContentSizeCategory = .accessibilityMedium
                } else if window.traitOverrides.contains(UITraitPreferredContentSizeCategory.self) {
                    window.traitOverrides.remove(UITraitPreferredContentSizeCategory.self)
                }
            }
        }
    }
}
