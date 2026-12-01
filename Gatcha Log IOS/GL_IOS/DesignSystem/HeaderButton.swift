import SwiftUI

// ════════════════════════════════════════════════════════════════════════════
// 헤더 버튼 — 시스템 버튼 스타일(Liquid Glass)을 따른다.
// 시스템 디자인 원칙: 커스텀 배경/테두리 대신 .glass 시스템 버튼 스타일 사용.
// ════════════════════════════════════════════════════════════════════════════

extension View {
    /// 시스템 글래스 버튼 스타일. circle=true 면 원형(아이콘 전용), 아니면 캡슐(아이콘+라벨).
    ///
    /// [size] 는 시스템 컨트롤 크기 — 헤더·칩은 기본 `.small`, 콘텐츠 위에 떠 있는 단독 버튼
    /// (예: '맨 위로')은 손가락으로 눌러야 하므로 `.large` 를 쓴다.
    @ViewBuilder
    func glgGlassButton(circle: Bool = false, size: ControlSize = .small) -> some View {
        self.buttonStyle(.glass)
            .buttonBorderShape(circle ? .circle : .capsule)
            .controlSize(size)
    }
}

/**
 GLDS **라인 아이콘**(10/14) — 에셋 `Icon*`(24 칸 SVG 템플릿). Android `GlgLineIcons`(`ui/components/LineIcons.kt`)와
 **같은 경로**다 — 한쪽을 고치면 다른 쪽도 고친다. 규격: 선 두께 2 · 둥근 끝 · 둥근 꺾임 · 채우지 않음(점만 채움).

 헤더(툴바) 자리는 22pt — 예전 SF Symbol 이 툴바에서 보이던 크기와 맞췄다. 색은 버튼의 틴트를 그대로 받는다.
 [label] 이 없으면 꾸밈 그림으로 둔다(버튼에 `accessibilityLabel` 이 따로 있거나 옆에 글자가 있는 자리).
 */
struct GLGLineIcon: View {
    private let name: String
    private let size: CGFloat
    private let label: String?

    init(_ name: String, size: CGFloat = 22, label: String? = nil) {
        self.name = name; self.size = size; self.label = label
    }

    var body: some View {
        (label.map { Image(name, label: Text($0)) } ?? Image(decorative: name))
            .renderingMode(.template)
            .resizable()
            .frame(width: size, height: size)
    }
}

extension View {
    /// 콘텐츠 **위에 떠 있는** 원형 아이콘 버튼 — 지출 리스트의 '맨 위로'처럼 스크롤되는
    /// 배경 위에 얹히는 자리에 쓴다. (툴바 안에 앉는 헤더 버튼은 `glgGlassButton` 쪽)
    ///
    /// 시스템 글래스를 그대로 쓴다 — 굴절·명암·다크모드를 OS 가 잡아 준다.
    /// iOS 18 의 불투명 흰 원 갈래는 27.60.0 에 iOS 26 미만 지원 종료로 걷었다.
    @ViewBuilder
    func glgFloatingCircleButton(tint: Color, diameter: CGFloat = 48) -> some View {
        // 지름을 [diameter] 로 **고정**하고 유리를 입힌다(10/14 「IOS26 이상도 크기 동일하게」) — 시스템 글래스 버튼
        // (`.buttonStyle(.glass)` · `.large`)은 크기를 스스로 정해 48 보다 컸다.
        self.buttonStyle(.plain)
            .foregroundStyle(tint)
            .frame(width: diameter, height: diameter)
            .contentShape(Circle())
            .glassEffect(.regular.interactive(), in: Circle())
    }
}

/**
 시트 닫기 버튼 — **시스템 규격**.

 iOS 26 이 닫기를 버튼 역할로 정식화했다(`Button(role: .close)`). 원형 ✕ 와 유리 재질을
 OS 가 그리므로, 글자 「닫기」를 직접 놓던 때와 달리 다른 앱의 시트와 같은 모양·같은 자리가
 된다.

 **읽기 전용 시트만** 쓴다(내 입장권 · 예매 안내 · 점수 기준). 입력 폼 시트는 취소/저장 쌍을
 그대로 둔다 — 거기서 왼쪽 버튼이 하는 일은 닫기가 아니라 **입력을 버리는 취소**이고,
 시스템 규격도 그쪽은 `cancellationAction` 이다.
 */
struct GLGSheetCloseButton: View {
    private let action: () -> Void

    init(action: @escaping () -> Void) { self.action = action }

    var body: some View {
        // **시스템 닫기 역할에 맡긴다**(2026-09-21 지시 — 시트 버튼은 시스템 가이드라인을 따른다).
        //
        // 한때 ✕ 를 직접 그렸다. `Button(role: .close)` 가 툴바 밖에서는 「닫기」 글자로 떨어져
        // 같은 앱에 두 모양이 생긴다는 이유였는데(2026-09-17), 이 버튼은 **쓰는 자리가 전부
        // 툴바**다(시트 여섯 곳 모두 `ToolbarItem`). 그 조건에서는 시스템이 원형 ✕ 를 그려
        // 다른 앱 시트와 같은 모양·같은 자리가 된다.
        //
        // 면은 씌우지 않는다 — 툴바가 버튼 배경(유리 원)을 스스로 그린다.
        Button(role: .close, action: action)
    }
}

extension View {
    /**
     시트·폼의 **주 액션** 버튼 — 시스템 강조 버튼 스타일(Liquid Glass prominent).
     담기처럼 그 화면에서 할 일이 하나뿐인 자리에 쓴다.

     커스텀으로 그리던 것을 시스템에 맡긴다 — 눌림·비활성·다크모드·손가락 크기를 OS 가 잡는다.
     전체 폭이 필요하면 라벨에 `.frame(maxWidth: .infinity)` 를 준다(버튼 자체에 주면 탭
     영역만 늘고 면은 글자 크기에 머문다).
     */
    @ViewBuilder
    func glgProminentButton() -> some View {
        self.buttonStyle(.glassProminent).buttonBorderShape(.capsule).controlSize(.large)
    }
}

// ── 내용에 맞춘 시트 높이 ──────────────────────────────────────────────────────

/**
 내용에 맞춘 시트 높이 — **재서 정하되, 되먹임은 끊는다.**

 `presentationDetents([.height(h)])` 의 `h` 를 시트 **안에서** 재면 「잰다 → 시트 높이가
 바뀐다 → 다시 잰다」가 돌 수 있다. 실제로 잰 값에 안전영역이 섞여 패스마다 시트가 커졌고,
 화면이 그대로 멈췄다(2026-09-17 바텀시트 프리징). 그래서 재는 값을 둘로 나눈다.

 - [glgSheetContentHeight] — **내용의 고유 높이.** 시트가 준 높이에 좌우되지 않는 뷰에만
   붙인다(자연 높이 `VStack`). `ScrollView` 처럼 준 높이를 그대로 받는 뷰에 붙이면 그것이
   바로 되먹임이다 — 그때는 스크롤 **안쪽** 내용에 붙인다.
 - [glgSheetChromeHeight] — **네비 바 + 아래 여백.** 시트가 어디까지 올라왔느냐에 따라
   달라지므로 **작아지는 쪽으로만** 따라간다. 늘지 않으니 되먹임이 돌지 않는다.

 시트 높이 = 둘의 합. 상수로 박지 않으니 큰 글씨에서도 맞고, 되풀이해 재지 않으니 돌지 않는다.
 */
extension View {
    /// 시트 **내용의 고유 높이**를 잰다 — 자연 높이 뷰에만 붙인다.
    func glgSheetContentHeight(_ height: Binding<CGFloat>) -> some View {
        onGeometryChange(for: CGFloat.self) { $0.size.height } action: { measured in
            #if DEBUG
            print("[GLG시트] content=\(measured)")
            #endif
            // 1pt 미만 차이는 흘린다 — 반올림 오차만으로 높이를 다시 잡지 않는다.
            if abs(measured - height.wrappedValue) >= 1 { height.wrappedValue = measured }
        }
    }

    /**
     시트 **테두리 높이**(네비 바 + 아래 여백)를 잰다.

     시트가 **올라오는 동안**에는 위쪽 안전영역에 상태바까지 섞여 들어온다. 그 첫 값을 붙들면
     자리 잡은 뒤에도 시트가 그만큼 큰 채로 남아 위아래가 빈다(2026-09-17 실측 124pt). 그래서
     **작아지는 쪽으로만** 따라간다 — 자리 잡은 뒤의 값이 곧 최솟값이고, 네비 바 높이는 시트
     크기와 무관하므로 거기서 멈춘다. 단조 감소라 「잰다 → 커진다 → 다시 잰다」가 성립하지 않는다.
     */
    func glgSheetChromeHeight(_ height: Binding<CGFloat>) -> some View {
        onGeometryChange(for: CGSize.self) {
            CGSize(width: $0.safeAreaInsets.top, height: $0.safeAreaInsets.bottom)
        } action: { insets in
            let total = insets.width + insets.height
            guard total > 0 else { return }
            #if DEBUG
            print("[GLG시트] chrome top=\(insets.width) bottom=\(insets.height)")
            #endif
            if height.wrappedValue == 0 || total < height.wrappedValue - 0.5 {
                height.wrappedValue = total
            }
        }
    }
}

/**
 앱 시트 틀(필터 시트에서 옮겼다, 11/30) — 흰 면 · 시스템 손잡이 · 모서리 시스템 기본 · 내용 높이에 맞춘 높이.
 손잡이가 자리를 차지하지 않아 위 16 으로 Android 손잡이 자리(8 + 4 + 4)를 맞춘다. 아래 28.
 큰 글씨 · 낮은 화면에서 넘치면 시트 안에서 스크롤한다(버튼까지 함께). 보유 캐릭터 필터 · 점수 기준 시트가 같이 쓴다.
 12/01 — EnkaCharSection 의 private `EnkaSheetFrame` 을 이름만 바꿔 공용으로 옮겼다(모양 그대로). 게임 일정 상세 시트도 쓴다. Android `GldsBottomSheet`.
 */
struct GldsSheetFrame<Content: View>: View {
    let content: Content
    @State private var contentHeight: CGFloat = 0
    @State private var chromeHeight: CGFloat = 0

    init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                content
            }
            .padding(.top, 16)
            .padding(.bottom, 28)
            // 스크롤 **안쪽** 고유 높이를 잰다 — 바깥(스크롤)에서 재면 시트가 준 높이가 되먹인다(HeaderButton 주석).
            .glgSheetContentHeight($contentHeight)
        }
        .scrollBounceBehavior(.basedOnSize)
        .glgSheetChromeHeight($chromeHeight)
        .presentationDetents([.height(contentHeight + chromeHeight)])
        .presentationDragIndicator(.visible)
        .presentationBackground(.white)
    }
}
