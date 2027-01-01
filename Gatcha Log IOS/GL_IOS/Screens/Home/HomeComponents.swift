import SwiftUI
import Shared

// 홈 서브컴포넌트 — (Compose HomeRedesign/HomeScreen 대응)

private let warnText = GLGColor.warningText   // GLDS 경고 글자 토큰(Android 홈과 같은 값)

// ── 오늘 할 일 ──
struct TodayTaskCard: View {
    let tasks: [TodayItem]; let inProgress: Bool
    @Environment(\.glgAccent) private var accent
    var body: some View {
        // 카드 없이 섹션 머리 + 헤어라인 목록(10/1, Android 와 같다).
        VStack(alignment: .leading, spacing: 2) {
            HomeSectionHeader(title: "오늘 할 일", count: tasks.isEmpty ? nil : tasks.count)
            content
        }
    }
    @ViewBuilder private var content: some View {
        if tasks.isEmpty {
            Text("오늘 챙길 건 다 끝냈어요 🎉 여유롭게 즐기세요").font(.pretendard(size: 15))
                .frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 12)
        } else {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(tasks.enumerated()), id: \.element.id) { i, t in
                    if i > 0 { homeHair.frame(height: 1) }
                    row(t)
                }
            }
        }
    }
    private func row(_ t: TodayItem) -> some View {
        let tint = t.urgent ? warnText : accent.primary
        let busy = t.busyable && inProgress
        return Button(action: t.action) {
            // 태그 자리 — 할 일은 게임이 없는 줄(전체 출석 · 예산)이 있어 종류 아이콘을 둔다.
            HStack(spacing: 12) {
                Image(systemName: t.icon).font(.pretendard(size: 18)).foregroundStyle(tint)
                Text(t.message).font(.pretendard(size: 15)).foregroundStyle(GLGColor.textPrimary).frame(maxWidth: .infinity, alignment: .leading).lineLimit(2)
                if busy { GldsSpinner(size: 13, lineWidth: 2, color: tint) }
                else {
                    Text(t.cta).font(.pretendard(size: 13, weight: .bold)).foregroundStyle(tint)
                        .padding(.horizontal, 12).padding(.vertical, 6)
                        .background(tint.opacity(0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
            }
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }.buttonStyle(.plain).disabled(busy)
    }
}

struct TodayTaskSkeleton: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HomeSectionHeader(title: "오늘 할 일")
            rows
        }
    }
    private var rows: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(0..<3, id: \.self) { i in
                if i > 0 { homeHair.frame(height: 1) }
                HStack(spacing: 12) {
                    Circle().fill(Color.black.opacity(0.06)).frame(width: 18, height: 18)
                    RoundedRectangle(cornerRadius: 4).fill(Color.black.opacity(0.06)).frame(height: 15).frame(maxWidth: .infinity)
                    RoundedRectangle(cornerRadius: 14).fill(Color.black.opacity(0.06)).frame(width: 64, height: 28)
                }
                .padding(.vertical, 12)
            }
        }
    }
}

/// 대시보드 리스트 카드 로딩 스켈레톤 — 헤더 + 행 N개. '이번 주 일정'·'게임 소식' 카드와 동일 형태. (Android DashCardSkeleton 패리티)
struct DashCardSkeleton: View {
    var rows: Int = 3
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            GLGSkeleton().frame(width: 90, height: 17)
            ForEach(0..<rows, id: \.self) { _ in
                HStack(spacing: 9) {
                    GLGSkeleton(cornerRadius: 9).frame(width: 28, height: 28)
                    GLGSkeleton().frame(maxWidth: .infinity).frame(height: 13)
                    GLGSkeleton().frame(width: 34, height: 12)
                }.padding(.top, 13)
            }
        }
        // 아래 12 — 목록 섹션 아래 8 과 합쳐 보이는 20(홈 3.0).
        .padding(.bottom, 12)
    }
}

/// HoYoLAB 연동 만료 배너 — 홈 · 게임 정보 탭 맨 위. 글자는 공용 HoyoLinkAlert 가 정한다. (Android `HoyoLinkBanner`)
struct HoyoLinkBanner: View {
    let alert: HoyoLinkAlert
    let onReconnect: () -> Void
    var body: some View {
        HomeTopBanner(icon: "exclamationmark.triangle", fill: GLGColor.warningBackground, ink: GLGColor.warningText,
                      title: alert.title, message: alert.body,
                      cta: "다시 연동", action: onReconnect)
    }
}

/// 운영 공지 한 건 — 만료 배너와 **같은 모양**이고 색만 무게를 따른다(안내 = 강조색 · 주의 = 경고색 · 긴급 = 급한 경고색).
/// 주소가 있으면 버튼이 붙어 브라우저로 연다. Android `AppNoticeBanner` 와 같은 값.
struct AppNoticeBanner: View {
    let notice: AppNotice
    @Environment(\.glgAccent) private var accent
    @Environment(\.openURL) private var openURL
    private var fill: Color {
        switch notice.level {
        case .warn: return GLGColor.warningBackground
        case .urgent: return GLGColor.urgent.opacity(0.10)
        default: return accent.primary.opacity(0.10)
        }
    }
    private var ink: Color {
        switch notice.level {
        case .warn: return GLGColor.warningText
        case .urgent: return GLGColor.urgent
        default: return accent.deep
        }
    }
    var body: some View {
        HomeTopBanner(icon: notice.level == .info ? "info.circle" : "exclamationmark.triangle", fill: fill, ink: ink,
                      title: notice.title, message: notice.body,
                      cta: notice.url.isEmpty ? nil : notice.cta,
                      action: { if let url = glgSafeURL(notice.url) { openURL(url) } })
    }
}

/// 홈 · 게임 정보 맨 위 배너 타일(12/29 시안 B, Android `HomeTopBanner` 와 같다) — 좌우 20 안쪽 · 반경 16 · 안 14 · 16.
/// 아이콘 20 → 8 → 제목 15 Bold · 글자 버튼 13 Bold, 본문 12 는 제목 시작선(28)에 맞춰 아래 줄 전체 폭을 쓴다.
/// 버튼이 있으면 타일 전체가 눌린다. 아래 12 는 다음 배너 · 묶음 머리와의 간격이다.
struct HomeTopBanner: View {
    let icon: String
    let fill: Color
    let ink: Color
    let title: String
    let message: String
    let cta: String?
    let action: () -> Void

    var body: some View {
        Group {
            if cta != nil {
                Button(action: action) { tile }.buttonStyle(.plain)
            } else {
                tile
            }
        }
        .padding(.horizontal, 20).padding(.bottom, 12)
    }

    private var tile: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                Image(systemName: icon).font(.system(size: 17, weight: .semibold)).foregroundStyle(ink).frame(width: 20, height: 20)
                    .accessibilityHidden(true)
                Text(title).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                if let cta {
                    HStack(spacing: 4) {
                        Text(cta).font(.pretendard(size: 13, weight: .bold))
                        Image(systemName: "chevron.right").font(.system(size: 11, weight: .bold))
                    }
                    .foregroundStyle(ink).fixedSize()
                }
            }
            if !message.isEmpty {
                Text(message).font(.pretendard(size: 12)).foregroundStyle(Color(hex: 0xFF4A5159))
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.leading, 28)
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.horizontal, 16).padding(.vertical, 14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(fill, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}

/**
 지금 띄울 운영 공지를 받아 온다 — 진입할 때 + **앱으로 돌아올 때마다** 다시 묻는다.

 호요랜드 배너(`HoyolandAutoLoad`)와 같은 이유다. 홈은 앱을 켜 두는 내내 살아 있어 한 번만 물으면
 어드민에서 공지를 올려도 재실행 전까지 안 뜬다. 매번 네트워크를 타지는 않는다 — `AppNoticeApi.load` 가
 15초 캐시로 막는다. Android 는 ON_RESUME 마다 다시 묻는다(`rememberAppNotices`).
 */
struct AppNoticeAutoLoad: ViewModifier {
    @Binding var notices: [AppNotice]
    @Environment(\.scenePhase) private var scenePhase

    func body(content: Content) -> some View {
        content
            .task { await reload() }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { Task { await reload() } }
            }
    }

    private func reload() async {
        if let fresh = try? await AppNoticeApi.shared.load(force: false) { notices = fresh }
        // 라이브 문서가 늦어 정본으로 섰으면 잠시 뒤 한 번 더 읽는다 — 라이브에만 올린 긴급 공지를 놓치지 않게(Android 와 같다).
        if let later = try? await AppNoticeApi.shared.reloadIfLiveWasLate() { notices = later }
    }
}

// ── 알림 상세 (push) ──
/// 알림 아이콘 원 안 그림 색 — 「둘러보기」 줄과 같은 #4A5159. Android `NotiIconInk`.
private let notiIconInk = Color(hex: 0xFF4A5159)
/// 예산 막대 트랙 — 홈 예산 막대와 같은 #EDEFF3. Android `NotiBarTrack`.
private let notiBarTrack = Color(hex: 0xFFEDEFF3)

/**
 알림 상세 페이지(12/1 개편) — 흰 바탕 하나에 묶음(지금 할 일 · 예산 · 일정)마다 섹션, 묶음 사이 10 띠.
 묶음 · 순서 · 문구는 Shared `HomeLogic.buildAlerts` · `groupAlerts` 가 정한다. 넓은 화면은 가운데 640.
 툴바 「모두 지우기」는 확인 창을 거친다. Android `NotificationDetailScreen` 과 같은 값.
 */
struct NotificationDetailView: View {
    var store: SpendingStore
    let alerts: [HomeAlert]; let onGameInfo: () -> Void
    let onDismiss: (HomeAlert) -> Void; let onDismissAll: () -> Void
    /// 예산 관리는 **알림의 하위 페이지**로 쌓는다(9/30) — 뒤로 가면 알림으로 돌아온다(시스템 push · pop 애니메이션).
    @State private var showBudget = false
    @State private var confirmClear = false
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        Group {
            if alerts.isEmpty {
                // 상태 칸 — 제목 없이 위 40 · 아래 20, 가운데 13 보조색 한 줄.
                Text("새 알림이 없어요").font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 40).padding(.bottom, 20)
                    .frame(maxHeight: .infinity, alignment: .top)
            } else {
                ScrollView {
                    VStack(spacing: 0) {
                        ForEach(Array(sections.enumerated()), id: \.element.group.title) { si, section in
                            if si > 0 { GldsBand() }
                            // 위 — 첫 묶음은 내비 바 바로 아래라 12, 띠 다음 묶음은 섹션 규격 22. Android 와 같다.
                            GldsSection(section.group.title, top: si == 0 ? 12 : 22, bottom: 0, titleGap: 4) { EmptyView() }
                            // 오른쪽 6 — X 칸(44)의 그림(16) 오른쪽 끝이 화면 끝에서 20 에 오도록 칸을 섹션 밖으로 14 뺀다.
                            // 아래 8 — 마지막 줄이 위아래 12 를 가진다.
                            VStack(spacing: 0) {
                                ForEach(Array(section.alerts.enumerated()), id: \.element.id) { i, a in
                                    // 헤어라인은 아이콘 뒤부터(40 + 14 = 54), 오른쪽은 섹션 끝(20)까지.
                                    if i > 0 { GldsHairline().padding(.leading, 54).padding(.trailing, 14) }
                                    row(a)
                                }
                            }
                            .padding(.leading, 20).padding(.trailing, 6).padding(.bottom, 8)
                        }
                    }
                    // 넓은 창(iPad)에서는 가운데 640 폭으로 모은다 — 설정 · 마이페이지와 같은 규칙.
                    .glgReadableWidth(640)
                }
            }
        }
        .background(Color.white)
        .glgPageTitle("알림")
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(isPresented: $showBudget) { BudgetSettingsView(store: store) }
        .toolbar {
            // 모두 지우기 — 확인 창을 거쳐 한 번에 전체 dismiss
            if !alerts.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("모두 지우기") { glgDialogStill { confirmClear = true } }
                        .font(.pretendard(size: 13, weight: .semibold))
                        .tint(GLGColor.textSecondary)
                }
            }
        }
        // 가운데 모달 — Android GlgDialog 와 같은 글. 확인 뒤 토스트는 없다.
        .glgDialogCover(isPresented: $confirmClear) {
            GlgDialog(
                title: "알림 \(alerts.count)개를 모두 지울까요?", confirmText: "모두 지우기",
                onDismiss: { glgDialogStill { confirmClear = false } },
                onConfirm: {
                    glgDialogStill { confirmClear = false }
                    onDismissAll()
                }
            ) {
                Text("지운 알림은 같은 기간 동안 다시 뜨지 않아요. 기간이 바뀌면 새로 떠요.")
                    .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private var sections: [HomeAlertSection] { HomeLogic.shared.groupAlerts(alerts: alerts) }

    /// 줄 본문을 누르면 — 예산은 예산 화면(알림 위에 쌓음), 픽업 · 전투 · 재화는 게임 정보의 그 섹션, 출석은 게임 정보.
    private func open(_ a: HomeAlert) {
        switch a.kind {
        case .budgetOver, .budgetNear, .budgetGameOver: showBudget = true
        case .banner: openGameInfo(.schedule)
        case .combat: openGameInfo(.combat)
        case .resin: openGameInfo(.notes)
        case .attendance: openGameInfo(nil)
        }
    }

    /// 게임 정보로 갈 때는 **알림 push 를 먼저 닫고** 탭을 바꾼다 — 홈에 돌아오면 알림이 아니라 홈이 보이게.
    /// Android `showNotifications.value = false; onNavigateToGameInfo()` 와 같다.
    private func openGameInfo(_ anchor: GameInfoAnchor?) {
        if let anchor { store.requestGameInfoAnchor(anchor) }
        dismiss()
        onGameInfo()
    }

    private func icon(_ kind: HomeAlertKind) -> String {
        switch kind {
        case .budgetOver, .budgetNear, .budgetGameOver: return "TabSpending"
        case .banner: return "IconClock"
        case .attendance: return "IconAttendance"
        case .combat: return "IconProgress"
        case .resin: return "IconBattery"
        }
    }

    private func valueColor(_ tone: HomeAlertTone) -> Color {
        switch tone {
        case .over: return hoyoReadable(GLGColor.urgent, face: 0.12)
        case .warn: return GLGColor.warningText
        case .normal: return GLGColor.textPrimary
        }
    }

    /// 값 15 Bold(톤 색) + 「 / 240」 13 Medium 보조색.
    private func valueText(_ a: HomeAlert) -> Text {
        let value = Text(a.value).font(.pretendard(size: 15, weight: .bold)).foregroundColor(valueColor(a.tone))
        if a.valueMax.isEmpty { return value }
        return value + Text(" " + a.valueMax).font(.pretendard(size: 13, weight: .medium)).foregroundColor(GLGColor.textSecondary)
    }

    /// 예산 막대 — 높이 6 · 반경 3 · 트랙 #EDEFF3 · 채움 거의 = 경고 글자색 / 넘음 = 급함(넘으면 100%).
    private func bar(_ ratio: CGFloat, over: Bool) -> some View {
        notiBarTrack.frame(height: 6)
            .overlay(alignment: .leading) {
                GeometryReader { g in
                    RoundedRectangle(cornerRadius: 3)
                        .fill(over ? GLGColor.urgent : GLGColor.warningText)
                        .frame(width: g.size.width * min(max(ratio, 0), 1))
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 3))
    }

    /// 알림 한 줄 — 아이콘 원 40(그림 20) → 14 → 제목 15 Bold(+ 값 · D-day 알약) / 예산 막대 / 사실 12 → [출석 버튼] → 4 → X.
    /// 아이콘 · 버튼 · X 는 제목 줄 기준 위 정렬(원 가운데에 맞춘다). X 는 확인 없이 바로 지운다. Android `NotificationRow`.
    private func row(_ a: HomeAlert) -> some View {
        let ratio = a.barRatio.map { CGFloat($0.floatValue) }
        return HStack(alignment: .top, spacing: 0) {
            Button { open(a) } label: {
                HStack(alignment: .top, spacing: 14) {
                    GLGLineIcon(icon(a.kind), size: 20)
                        .foregroundStyle(notiIconInk)
                        .frame(width: 40, height: 40)
                        .background(gldsBandColor, in: Circle())
                    VStack(alignment: .leading, spacing: 0) {
                        HStack(spacing: 8) {
                            Text(a.title).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                                .lineLimit(1)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            if !a.value.isEmpty {
                                valueText(a).lineLimit(1).fixedSize()
                            }
                            if let label = a.dDayLabel {
                                DDayPill(label: label, hot: a.dDayHot ? GLGColor.urgent : nil)
                            }
                        }
                        .frame(minHeight: 20)
                        if let ratio {
                            bar(ratio, over: a.tone == .over).padding(.top, 10)
                        }
                        if !a.sub.isEmpty {
                            Text(a.sub).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                                .lineLimit(1)
                                .padding(.top, ratio != nil ? 8 : 4)
                        }
                    }
                }
                .padding(.vertical, 12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if a.kind == .attendance {
                // 위 18 — 원(위 12 · 40)의 가운데에 XS 28 을 맞춘다. 성공하면 출석 알림이 저절로 빠지고, 실패는 기존 토스트.
                GldsButton(title: "한 번에 출석", variant: .secondary, size: .xs, fullWidth: false,
                           loading: store.checkingIn != nil) { store.checkInAll() }
                    .padding(.leading, 8).padding(.top, 18)
            }
            // X 칸 44 — 원 가운데에 맞춰 위 10. 그림 16 보조색.
            Button { onDismiss(a) } label: {
                GLGLineIcon("IconClose", size: 16)
                    .foregroundStyle(GLGColor.textSecondary)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("알림 지우기")
            .padding(.leading, 4).padding(.top, 10)
        }
    }
}

// HomeCardEditSheet 은 27.43.0 에서 제거했다 — 27.32.0 홈 대시보드 개편 때 양 플랫폼 렌더 루프가
// 사라져, 열 방법도 없고 열려도 홈이 설정을 안 읽는 상태였다. 상세는 GL_MD/Debt_27_43_0.md P0-1.

// ════════════════════════════════════════════════════════════════════════════
// 홈 대시보드 개편(27.32.0) — 깔끔한 KPI 중심 레이아웃
// ════════════════════════════════════════════════════════════════════════════

/// 이번 주 게임 일정 — 이벤트·정기콘텐츠 마감 임박(픽업과 별개).
struct DashboardScheduleCard: View {
    let events: [GameEvent]; let challenges: [GameChallenge]; let onTap: () -> Void
    var body: some View {
        // 고르기 · 순서 · 강조 기준은 공용 로직이 정한다(Android `DashScheduleCard` 와 같은 함수).
        let items = HomeLogic.shared.weekSchedule(events: events, challenges: challenges, nowMillis: nowMs(), max: 3)
        // 일정이 없어도 **카드는 남긴다.** 예전엔 통째로 숨겨서 "이번 주가 한가하다"와
        // "아직 못 불러왔다"가 화면에서 똑같아 보였다(스켈레톤도 같은 자리에 뜬다).
        // (Android `DashScheduleCard` 와 같이 고쳐야 한다)
        return VStack(alignment: .leading, spacing: 2) {
            HomeSectionHeader(title: "이번 주 일정", actionTitle: "전체 ›", action: onTap)
            rows(items)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle()).onTapGesture { onTap() }
        }
    }
    @ViewBuilder private func rows(_ items: [HomeScheduleRow]) -> some View {
        if items.isEmpty {
            Text("이번 주 마감 일정이 없어요")
                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                .padding(.vertical, 12)
        } else {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(items.enumerated()), id: \.offset) { i, it in
                    if i > 0 { homeHair.frame(height: 1) }
                    // 마감 임박(D-0~3)만 강조 — 게임 정보 일정과 같은 기준 · 같은 색.
                    HStack(spacing: 12) {
                        HomeGameTag(game: it.game)
                        Text(it.name).font(.pretendard(size: 15)).foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                        Spacer(minLength: 0)
                        Text(it.dDayLabel).font(.pretendard(size: 13, weight: .bold))
                            .foregroundStyle(it.urgent ? GLGColor.urgent : GLGColor.textPrimary)
                    }
                    .padding(.vertical, 12)
                }
            }
        }
    }
}

/// 게임 소식 — 다가오는 주년 + 최신 공지.
struct DashboardNewsCard: View {
    let news: [NewsItem]; let anniversaries: [AnniversaryInfo]; let onTap: () -> Void
    var body: some View {
        let anni = anniversaries.first { $0.isSoon }
        // 홈은 2건뿐이라 최신순으로 자르면 한 게임이 둘 다 먹기 쉽다 — 게임을 번갈아 뽑는다(공용 로직).
        let topNews = NewsLogic.shared.previewTop(news: news, max: 2)
        return Group {
            if anni != nil || !topNews.isEmpty {
                VStack(alignment: .leading, spacing: 2) {
                    HomeSectionHeader(title: "게임 소식", actionTitle: "전체 ›", action: onTap)
                    newsBody(anni: anni, topNews: topNews)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(Rectangle()).onTapGesture { onTap() }
                }
            }
        }
    }
    @ViewBuilder private func newsBody(anni: AnniversaryInfo?, topNews: [NewsItem]) -> some View {
        let amber = Color(hex: 0xFFF59E0B)
        VStack(alignment: .leading, spacing: 0) {
            if let a = anni {
                HStack(spacing: 8) {
                    Image(systemName: "party.popper.fill").font(.system(size: 13)).foregroundStyle(amber)
                    Text("\(a.game.shortName) \(a.ordinal)주년").font(.pretendard(size: 13, weight: .semibold)).foregroundStyle(GLGColor.textPrimary)
                    Spacer(minLength: 6)
                    Text(a.daysUntil == 0 ? "오늘" : "D-\(a.daysUntil)").font(.pretendard(size: 11, weight: .bold)).foregroundStyle(amber)
                }
                .padding(11).frame(maxWidth: .infinity)
                .background(amber.opacity(0.10), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.vertical, 12)
            }
            ForEach(Array(topNews.enumerated()), id: \.offset) { i, n in
                if i > 0 || anni != nil { homeHair.frame(height: 1) }
                HStack(spacing: 12) {
                    HomeGameTag(game: n.game)
                    VStack(alignment: .leading, spacing: 0) {
                        Text(n.title).font(.pretendard(size: 15)).foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                        // 「10.01」 — 게시일(공용 dayKey "2026-10-01" 의 월 · 일).
                        if n.createdAtMillis > 0 {
                            Text(String(DateUtil.shared.dayKey(millis: n.createdAtMillis).suffix(5)).replacingOccurrences(of: "-", with: "."))
                                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .padding(.vertical, 12)
            }
        }
    }
}
