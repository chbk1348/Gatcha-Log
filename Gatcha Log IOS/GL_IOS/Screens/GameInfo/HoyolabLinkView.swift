import SwiftUI
import WebKit
import Shared

// HoYoLAB 계정 연동 — 상태 · 할 일 → 게임별 현황 → 직접 입력(접힘) → 안내 → 연결 해제(12/29 시안 A + C). Compose HoyolabLinkScreen 과 같은 구성.
// ⚠️ P0 쿠키 로직(4도메인 병합·cookie_token_v2 재시도·SPA 1.5s 폴링)을 CookieWebView.ios.kt 에서 충실히 포팅.
struct HoyolabLinkView: View {
    var store: SpendingStore
    let onClose: () -> Void
    @Environment(\.glgAccent) private var accent

    @State private var ltuid = ""
    @State private var ltoken = ""
    @State private var cookieToken = ""
    @State private var webCookie = ""
    @State private var gi = ""
    @State private var hsr = ""
    @State private var zzz = ""
    @State private var showLogin = false
    @State private var showEmailGuide = false
    @State private var showDirect = false
    @State private var confirmDisconnect = false
    @State private var didInit = false

    var body: some View {
        ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    statusSection
                    GldsBand()
                    gamesSection
                    GldsBand()
                    directSection
                    GldsBand()
                    GldsSection("알아 두세요", titleGap: 10) {
                        VStack(alignment: .leading, spacing: 8) {
                            ForEach(HoyoLinkPage.shared.notes, id: \.self) { line in
                                Text(line).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                    if store.hoyoLinkStatus.state != .notLinked {
                        GldsButton(title: "연결 해제", variant: .neutral, size: .l) { glgDialogStill { confirmDisconnect = true } }
                            .padding(.horizontal, 20).padding(.top, 12).padding(.bottom, 24)
                    }
                }
                // 넓은 창(iPad)에서는 가운데 640 폭으로 모은다 — 설정 · 마이페이지와 같은 규칙.
                .glgReadableWidth(640)
            }
            .background(Color.white)
            .glgPageTitle("HoYoLAB 계정 연동")
            .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            guard !didInit else { return }; didInit = true
            let c = store.hoyolabConfig
            ltuid = c.ltuid; ltoken = c.ltoken; cookieToken = c.cookieToken; webCookie = c.webCookie
            gi = c.genshinUid; hsr = c.hsrUid; zzz = c.zzzUid
        }
        .alert("이메일 로그인 필수", isPresented: $showEmailGuide) {
            Button("취소", role: .cancel) {}.glgAlertTint()
            Button("이메일로 로그인") { showLogin = true }.glgAlertTint()
        } message: {
            Text("토큰을 정상적으로 가져오려면 다음 화면에서 반드시 '이메일(비밀번호) 로그인'을 사용하세요.\n\n구글·애플 등 소셜 로그인은 cookie_token 등 일부 정보를 가져오지 못해 리딤코드 교환이 안 될 수 있어요.")
        }
        .sheet(isPresented: $showLogin) { loginSheet }
        .glgDialogCover(isPresented: $confirmDisconnect) {
            GlgDialog(title: HoyoLinkPage.shared.DISCONNECT_TITLE, confirmText: "연결 해제", danger: true,
                      onDismiss: { glgDialogStill { confirmDisconnect = false } },
                      onConfirm: { glgDialogStill { confirmDisconnect = false }; disconnect() }) {
                Text(HoyoLinkPage.shared.DISCONNECT_BODY).font(.pretendard(size: 14)).foregroundStyle(GLGColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    /// 맨 위 상태 — 아이콘 원 48 · 제목 20 · 설명 14 · 할 일 버튼 하나.
    private var statusSection: some View {
        let status = store.hoyoLinkStatus
        let (icon, circle, tint): (String, Color, Color) = switch status.state {
        case .linked: ("checkmark", accent.primary.opacity(0.12), accent.deep)
        case .notLinked: ("link", Color(hex: 0xFFF2F4F6), Color(hex: 0xFF4A5159))
        default: ("exclamationmark.triangle", GLGColor.warningBackground, GLGColor.warningText)
        }
        return GldsSection(top: 18) {
            HStack(spacing: 14) {
                Image(systemName: icon).font(.system(size: 20, weight: .semibold)).foregroundStyle(tint)
                    .frame(width: 48, height: 48).background(circle, in: Circle())
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(status.title).font(.pretendard(size: 20, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    Text(status.body).font(.pretendard(size: 14)).foregroundStyle(GLGColor.textSecondary)
                }
                .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.bottom, 18)
            if status.state == .linked {
                GldsButton(title: "다시 연동", variant: .secondary) { showEmailGuide = true }
            } else {
                GldsButton(title: "HoYoLAB 로그인", variant: .inverse, size: .l) { showEmailGuide = true }
            }
        }
    }

    private var gamesSection: some View {
        GldsSection("게임", bottom: 6, titleGap: 0) {
            ForEach(Array(GameData.shared.attendanceGames.enumerated()), id: \.element.key) { i, game in
                if i > 0 { GldsHairline() }
                gameRow(game.displayName, uid: store.hoyolabConfig.uidByGame[game.key] ?? "")
            }
        } trailing: {
            if let count = store.hoyoLinkStatus.gameCount {
                Text(count).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
            }
        }
    }

    /// 게임 한 줄 — UID 와 되는 일. 전체 만료면 뱃지를 회색으로 식힌다.
    private func gameRow(_ name: String, uid: String) -> some View {
        let state = store.hoyoLinkStatus.state
        let found = state != .notLinked && !uid.isEmpty
        return HStack(alignment: .top, spacing: 12) {
            GLGGameTag(game: name)
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    Text(name).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    Spacer(minLength: 0)
                    if found {
                        Text(uid).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    } else {
                        Text(state == .notLinked ? "연동 전" : "계정에서 찾지 못했어요")
                            .font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                    }
                }
                .frame(minHeight: 40)
                if found {
                    HStack(spacing: 6) {
                        ForEach(HoyoLinkPage.shared.features, id: \.self) { GldsBadge(label: $0, tone: state == .expired ? .neutral : .accent) }
                    }
                }
            }
        }
        .padding(.vertical, 14)
    }

    private var directSection: some View {
        GldsSection(top: 4, bottom: showDirect ? 20 : 4) {
            Button { showDirect.toggle() } label: {
                HStack(spacing: 8) {
                    Text("직접 입력").font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                    Spacer(minLength: 0)
                    Text("토큰 · 게임 UID").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
                    Image(systemName: showDirect ? "chevron.up" : "chevron.down")
                        .font(.system(size: 13, weight: .semibold)).foregroundStyle(GLGColor.textSecondary)
                }
                .padding(.vertical, 12).frame(minHeight: 48)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue(showDirect ? "펼침" : "접힘")
            if showDirect {
                VStack(spacing: 10) {
                    field("ltuid", $ltuid)
                    field("ltoken", $ltoken, secure: true)
                    field("cookie_token (리딤코드 교환용 · 선택)", $cookieToken, secure: true)
                    field("원신 UID", $gi)
                    field("스타레일 UID", $hsr)
                    field("젠레스 UID", $zzz)
                }
                .padding(.top, 6)
                GldsButton(title: "저장") { save() }.padding(.top, 16)
            }
        }
    }

    private var loginSheet: some View {
        NavigationStack {
            HoyolabLoginWebView { u, t, c, raw in
                ltuid = u; ltoken = t
                if !c.isEmpty { cookieToken = c }
                webCookie = raw
                showLogin = false
                // 가져온 즉시 저장한다(27.52.0) — 「저장」 버튼과 같은 길. 예전엔 칸에 채우고 「자동 입력 완료」만
                // 알려서, 저장을 누르지 않고 나가면 방금 로그인해 받은 토큰이 그대로 버려졌다.
                // 게임 UID 조회와 결과 안내는 저장을 받은 VM(updateHoyolabConfig)이 한다 — 여기서 따로 조회하거나
                // 알리면 같은 일을 두 번 한다. 저장에 실패하면 화면이 남고, 칸의 값(방금 채운 토큰)도 그대로다.
                save()
            }
            .ignoresSafeArea(edges: .bottom)
            .navigationTitle("HoYoLAB 로그인")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { GLGSheetCloseButton { showLogin = false } } }
        }
    }

    private func save() {
        let config = HoyolabConfig(
            ltuid: ltuid.trimmingCharacters(in: .whitespacesAndNewlines),
            ltoken: ltoken.trimmingCharacters(in: .whitespacesAndNewlines),
            genshinUid: gi.trimmingCharacters(in: .whitespacesAndNewlines),
            hsrUid: hsr.trimmingCharacters(in: .whitespacesAndNewlines),
            zzzUid: zzz.trimmingCharacters(in: .whitespacesAndNewlines),
            cookieToken: cookieToken.trimmingCharacters(in: .whitespacesAndNewlines),
            webCookie: webCookie
        )
        // 검증·저장에 실패하면 폼을 그대로 둔다 — 안내 토스트는 VM 이 띄운다.
        guard store.updateHoyolabConfig(config) else { return }
        store.refreshGameInfo(force: true)
        onClose()
    }

    /// 빈 설정을 저장하면 VM 이 토큰 · 캐시를 지우고 안내한다.
    private func disconnect() {
        guard store.updateHoyolabConfig(HoyolabConfig(ltuid: "", ltoken: "", genshinUid: "", hsrUid: "", zzzUid: "", cookieToken: "", webCookie: "")) else { return }
        store.refreshGameInfo(force: true)
        onClose()
    }

    /// [secure] — 토큰은 점으로 가린다(27.51.1). 저장된 값이 칸에 채워지는 화면이라, 스크린샷 한 장으로 세션이 넘어가지 않게 한다.
    private func field(_ label: String, _ text: Binding<String>, secure: Bool = false) -> some View {
        GldsTextField(label: label, placeholder: "", text: text, secure: secure)
            .autocapitalization(.none).disableAutocorrection(true)
    }
}

/// 예전 버전이 디스크에 남긴 HoYoLAB 로그인 흔적을 **한 번** 지운다(27.51.1 보안 점검).
///
/// 27.51.0 까지 로그인 창은 기본(디스크) 웹 저장소를 썼고, 네트워크 세션은 공유 URLCache 에 요청을 적을 수 있었다.
/// 지금은 둘 다 막았지만(비저장 세션 · 캐시 끔) 이미 남은 파일은 그대로라, 업데이트한 기기에서 한 번 비운다.
/// 이 앱의 웹뷰는 로그인 창 하나뿐이라 통째로 지워도 다른 것이 딸려 나가지 않는다. 이미지 캐시는 다시 채워진다.
enum HoyolabWebSession {
    private static let flag = "glg_web_session_purged_275110"

    @MainActor
    static func purgeLegacyOnce() {
        let defaults = UserDefaults.standard
        guard !defaults.bool(forKey: flag) else { return }
        defaults.set(true, forKey: flag)
        WKWebsiteDataStore.default().removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(),
                                                modifiedSince: .distantPast) {}
        URLCache.shared.removeAllCachedResponses()
    }
}

// WKWebView 쿠키 수집 — CookieWebView.ios.kt + HoyolabLoginDialog 파싱 로직의 Swift 포팅.
struct HoyolabLoginWebView: UIViewRepresentable {
    let onCollected: (String, String, String, String) -> Void
    private let hosts = ["www.hoyolab.com", "account.hoyolab.com", "act.hoyolab.com", "api-account-os.hoyolab.com"]

    func makeCoordinator() -> Coordinator { Coordinator(onCollected: onCollected, hosts: hosts) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        // **디스크에 남기지 않는 세션**을 쓴다(27.51.1). 기본 저장소는 로그인 쿠키를 앱 컨테이너에 평문으로 남겨,
        // 토큰을 Keychain 으로 옮긴 뒤에도 — 연동을 해제한 뒤에도 — HoYoLAB 세션이 그대로 살아 있었다.
        // 창을 닫으면 세션이 사라지므로 "항상 새로 로그인"도 따로 지울 것 없이 성립한다.
        config.websiteDataStore = .nonPersistent()
        let web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = context.coordinator
        context.coordinator.cookieStore = config.websiteDataStore.httpCookieStore
        if let url = URL(string: "https://www.hoyolab.com/home") { web.load(URLRequest(url: url)) }
        context.coordinator.startPolling()
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}
    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) { coordinator.stopPolling() }

    final class Coordinator: NSObject, WKNavigationDelegate {
        let onCollected: (String, String, String, String) -> Void
        let hosts: [String]
        var cookieStore: WKHTTPCookieStore?
        private var lastEmitted: [String: String]? = nil
        private var collected = false
        private var ctRetries = 0
        private var timer: Timer?

        init(onCollected: @escaping (String, String, String, String) -> Void, hosts: [String]) {
            self.onCollected = onCollected; self.hosts = hosts
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { collect(onlyIfChanged: false) }

        /// 본 프레임 이동은 **호요버스 도메인만** 허용한다(27.51.1). 이 창은 주소 표시줄이 없어, 밖으로 나가면
        /// 사용자가 알 길이 없다 — 닮은 로그인 페이지에 비밀번호를 넣게 된다. 캡차 같은 하위 프레임은 막지 않는다.
        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping @MainActor (WKNavigationActionPolicy) -> Void) {
            guard navigationAction.targetFrame?.isMainFrame ?? true else { decisionHandler(.allow); return }
            let host = SafeUrl.shared.host(raw: navigationAction.request.url?.absoluteString)
            let ok = ["hoyolab.com", "hoyoverse.com", "mihoyo.com"].contains { SafeUrl.shared.hostIn(host: host, domain: $0) }
            decisionHandler(ok ? .allow : .cancel)
        }

        func startPolling() {
            timer = Timer.scheduledTimer(withTimeInterval: 1.5, repeats: true) { [weak self] _ in
                // scheduledTimer 는 현재(메인) 런루프에 등록된다 — 컴파일러에 그 사실을 알린다.
                MainActor.assumeIsolated { self?.collect(onlyIfChanged: true) }
            }
        }
        func stopPolling() { timer?.invalidate(); timer = nil }

        private func hostAfterDot(_ h: String) -> String {
            if let i = h.firstIndex(of: ".") { return String(h[h.index(after: i)...]) }
            return h
        }

        private func collect(onlyIfChanged: Bool) {
            cookieStore?.getAllCookies { [weak self] cookies in
                guard let self else { return }
                var merged: [String: String] = [:]
                var order: [String] = []
                for c in cookies {
                    let dom = c.domain.hasPrefix(".") ? String(c.domain.dropFirst()) : c.domain
                    // 점 경계로 견준다 — 예전 접미사 비교는 `evilhoyolab.com` 도 통과시켰다(27.51.1).
                    let matches = SafeUrl.shared.hostIn(host: dom, domain: "hoyolab.com")
                    if matches && !c.value.isEmpty && merged[c.name] == nil {
                        merged[c.name] = c.value; order.append(c.name)
                    }
                }
                if !onlyIfChanged || merged != self.lastEmitted {
                    self.lastEmitted = merged
                    self.handle(merged, order: order)
                }
            }
        }

        private func handle(_ merged: [String: String], order: [String]) {
            if collected { return }
            let ltoken = merged["ltoken_v2"] ?? ""
            let ltuid = merged["ltuid_v2"] ?? merged["account_id_v2"] ?? merged["account_id"] ?? ""
            let cookieToken = merged["cookie_token_v2"] ?? merged["cookie_token"] ?? ""
            guard !ltoken.isEmpty && !ltuid.isEmpty else { return }
            // cookie_token_v2 가 아직이면 다음 로드까지 대기(최대 4회)
            if cookieToken.isEmpty && ctRetries < 4 { ctRetries += 1; return }
            collected = true
            let raw = order.map { "\($0)=\(merged[$0] ?? "")" }.joined(separator: "; ")
            onCollected(ltuid, ltoken, cookieToken, raw)
        }
    }
}
