//
//  HoyolandStageSection.swift
//  GL_IOS
//
// ── 호요랜드 일자별 시간표(무대 편성) 페이지 ─────────────────────────────────
//
// 상세 본문에 있던 것을 페이지로 뺐다. 무대는 하루 6편 안팎이고 날짜가 나흘이라, 본문에
// 펼치면 이 페이지의 본론(언제·어디서)이 스크롤 저 아래로 밀린다.
//
// 이 시간표는 **무대 행사 기준**이다 — 개장·체험존·부대 프로그램은 여기 오지 않는다.
// (Android `HoyolandTimetableSection` 와 파리티)

import SwiftUI
import Shared

/// NOW LIVE 배지 색 — 게임색 위에서도 읽히는 단 하나의 고정색(앱의 '임박' 주황과 같은 계열).
private let GLGStageLiveRed = Color(hex: 0xFFE8634A)

struct HoyolandStageView: View {
    /// 넘겨받은 값으로 시작하되 **자체 상태로 들고 있는다** — 당겨서 새로고침으로 여기서
    /// 다시 읽어야 하기 때문이다(`let` 이면 갱신값을 화면에 반영할 방법이 없다).
    @State private var event: HoyolandEvent
    /// 내 입장권 — 그날 조와 입장 시각을 알면 **내가 못 보는 편**을 흐리게 칠한다.
    /// 안 넘기면(빈 값) 시간표는 예전 그대로 선다.
    private let entry: Shared.HoyolandEntry
    /// 지난 회차(보관본) — **넘겨받은 회차를 그대로 그린다.** 진입 갱신 · 당겨서 새로고침을 하지 않는다.
    /// 둘 다 「지금 회차」를 다시 읽는 일이라, 켜 두면 열자마자 지난 회차가 지금 회차(편성 없음)로 덮였다(10/6).
    private let readOnly: Bool

    init(event: HoyolandEvent, entry: Shared.HoyolandEntry = Shared.HoyolandEntry(groups: [:]), readOnly: Bool = false) {
        _event = State(initialValue: event)
        // 날짜 칸의 처음 값도 **그리는 회차**에서 잡는다 — 지금 회차 기준이면 지난 회차에서 어긋난다.
        _selectedDay = State(initialValue: Int(event.defaultDayIndex(nowMillis: nowMs())))
        self.entry = entry
        self.readOnly = readOnly
    }

    @Environment(\.glgAccent) private var accent
    /// 선택된 날짜 칸. 행사 중이면 오늘부터 — 현장에서 첫날이 선택돼 있으면 매번 한 번 더 눌러야 한다.
    @State private var selectedDay: Int
    /// 무대 게임 필터 — 라이브 카드는 걸지 않는다(목록만 거른다). 날짜를 바꾸면 푼다.
    @State private var stageFilter: String? = nil
    /// NOW LIVE 점 깜빡임 — onAppear 에서 켠다(그래야 repeatForever 가 붙는다).
    @State private var livePulse = false
    /// 「지금」 — 화면이 떠 있는 동안 1분마다 갱신한다(27.52.0, body 의 `.task`).
    ///
    /// 예전엔 그릴 때마다 `nowMs()` 를 읽었는데, 다시 그리게 만드는 것이 없었다. 현장에서 시간표를 열어 둔 채
    /// 들고 있으면 무대가 끝나도 LIVE 카드가 그 무대에 멈춰 있고, 다음 무대로는 화면을 나갔다 와야 넘어갔다.
    @State private var now: Int64 = nowMs()
    /// 잠갔다 켜거나 다른 앱에 다녀오면 그 자리에서 시계를 맞춘다 — 잠든 동안엔 1분 타이머가 멈춰 있다.
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        // ── 날짜 탭은 **스크롤 바깥**이다(굿즈 목록의 게임 탭과 같은 짜임).
        //
        // 본문과 같이 밀려 올라가면 나흘짜리 편성을 훑는 동안 지금 어느 날을 보고 있는지도,
        // 다른 날로 옮기는 방법도 화면에서 사라진다. ScrollView 를 VStack 아래로 내리면
        // 레이아웃이 알아서 자리를 잡고 목록이 탭 뒤로 비치지도 않는다.
        VStack(alignment: .leading, spacing: 0) {
            let ymds = event.dayYmds
            if ymds.count > 1 {
                GldsTabs(
                    labels: ymds.map { event.dayTabDate(ymd: $0) },
                    subLabels: ymds.map { event.dayTabWeekday(ymd: $0) },
                    selection: $selectedDay
                )
                // 위 0 → 8(11/29) — 가이드 「헤더 밑 탭 · 칩 위 8」, Android 와 같다.
                .padding(.horizontal, 20).padding(.top, 8).padding(.bottom, 10)
                .glgReadableWidth(640)
                .onChange(of: selectedDay) { _, _ in stageFilter = nil }
            }
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    // 카드 없는 섹션(10/1) — 좌우 20 · 아래 20. 날짜 탭이 아래 10 을 이미 둔다 — 위 여백을 더 얹지 않는다
                    // (10/6, 12 → 0). 날짜 탭과 게임 탭 사이가 10 + 12 로 쌓여 두 탭이 따로 노는 것처럼 벌어져 있었다.
                    // VStack 으로 한 번 감싼다 — 여러 뷰를 내는 함수에 바로 걸면 여백이 줄마다 붙는다.
                    VStack(alignment: .leading, spacing: 0) { timetableSection(event) }
                        .hoyolandSection(top: ymds.count > 1 ? 0 : 22)
                    // 아래 여분 없음 — 마지막 섹션이 아래 20 을 둔다(GLDS 2.0, 10/1).
                }
                .glgReadableWidth(640)
            }
            .scrollIndicators(.hidden)
        }
        // 흰 바탕(10/1) — Android SectionPage(flat) 와 같다.
        .background(Color.white)
        .glgPageTitle("일자별 시간표")
        .navigationBarTitleDisplayMode(.inline)
        // 당겨서 새로고침 — 무대 편성은 **행사 당일 현장에서 바뀐다.** 운영 어드민에서 고친
        // 값을 기다리지 않고 지금 확인하는 통로다(`force` 라 라이브부터 다시 훑는다).
        .hoyolandRefreshable(!readOnly) {
            if let fresh = try? await HoyolandApi.shared.load(force: true) { event = fresh }
        }
        // 진입할 때도 한 번 — 상세에서 받은 값이 캐시 나이에 걸려 오래됐을 수 있다.
        .loadHoyoland(into: $event, enabled: !readOnly)
        // 「지금 무대」 시계 — 화면이 떠 있는 동안만 돈다(사라지면 `.task` 가 끊는다). 무대 시각이 분 단위라 1분이면 된다.
        // 다시 나타나면(탭 복귀 · 뒤로 돌아옴) 처음부터 다시 돌아 그 자리에서 한 번 맞춘다.
        .task {
            while !Task.isCancelled {
                now = nowMs()
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { now = nowMs() }
        }
    }

    // ── 일자별 시간표 — 현장에서 손에 들고 보는 자리.
    // **날짜 탭은 시간표 유무와 무관하게 선다.** 탭을 기간(개막~폐막)에서 만들기 때문인데,
    // 공식 시간표가 개막 2~3주 전에야 나오는 탓에 그 전까지는 채울 내용이 없다.
    // 그 구간에도 "며칠짜리 행사인지"는 알려 줘야 해서, 빈 채로 숨기지 않고 안내를 놓는다.
    @ViewBuilder private func timetableSection(_ e: HoyolandEvent) -> some View {
        let ymds = e.dayYmds
        if !ymds.isEmpty {
            let ymd = ymds[min(selectedDay, ymds.count - 1)]
            let stage = e.stageSlots(ymd: ymd, nowMillis: now)
            let games = e.stageGames(ymd: ymd)
            let live = stage.first { $0.state == .live }
            let next = stage.first { $0.state == .upcoming }
            let shown = stage.filter { stageFilter == nil || $0.slot.game == stageFilter }
            // 내 입장 시각(분) — 「내 입장권」에서 그날 조를 정했을 때만 0 보다 크다.
            let entryMin = e.entryMinutesOn(ymd: ymd, entry: entry)
            let entryNote = e.entryStageNote(ymd: ymd, entry: entry, nowMillis: now)

            // 제목 · 부제 · 날짜 탭은 여기 없다 — 제목은 네비게이션 바가, 탭은 스크롤 바깥이 맡는다.
            // ── 그날 내 입장 시각 — 고른 날에만 선다.
            //
            // 목록을 흐리게 칠하기만 하면 "왜 흐린가" 를 화면이 답하지 않는다. 이 줄이 그
            // 답이라 흐린 줄과 같은 화면에 있어야 한다(다른 날 탭으로 옮기면 같이 사라진다).
            if !entryNote.isEmpty {
                HStack(spacing: 6) {
                    Image(systemName: "ticket").font(.system(size: 12, weight: .semibold))
                    Text(entryNote).font(.pretendard(size: 12.5, weight: .bold))   // 11.5 → 12.5(10/1)
                }
                .foregroundStyle(accent.deep)
                .padding(.bottom, 10)
            }

            if stage.isEmpty {
                stageEmptyCard(e)
            } else {
                // ── 라이브 카드 — 지금 무대에서 하는 것과 바로 다음.
                //
                // **필터에 걸리지 않는다.** 지금 무대에서 벌어지는 일은 내가 고른 게임과 상관없이
                // 알아야 한다(그래서 필터 칩도 이 카드 **아래**에 둔다 — 거는 대상이 목록뿐임이
                // 눈에 보이게).
                if let live {
                    stageLiveCard(e, live, next).padding(.bottom, 12)
                }
                // ── 게임 필터 — 그날 무대에 오르는 게임만. 하나뿐이면 고를 것이 없어 줄을 안 그린다.
                //
                // 배타 선택은 앱 전체가 세그먼트 탭 규격이다(날짜 탭과 같은 것). 칩을 나란히 두면
                // 서로 독립된 버튼처럼 보여 "이 중 하나가 지금 보고 있는 것"이 약하게 읽힌다.
                if games.count > 1 {
                    // 고른 칸이 **그 게임 색**으로 찬다 — 목록의 배지와 같은 색이라 규칙이 안 어긋난다.
                    GldsTabs(
                        labels: ["전체"] + games.map { e.stageLabel(game: $0) },
                        // '전체'는 게임색이 없다 — 앱 강조색을 쓴다(먹색으로 두면 이 칸만 딴 물건이 된다).
                        selectedColors: [accent.primary] + games.map { stageColor(e, $0) },
                        selection: Binding(
                            get: { stageFilter.flatMap { games.firstIndex(of: $0).map { $0 + 1 } } ?? 0 },
                            set: { stageFilter = $0 == 0 ? nil : games[$0 - 1] }
                        )
                    )
                    .padding(.bottom, 10)
                }
                // 감싸던 카드를 걷고 헤어라인 목록으로(10/1).
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(shown.enumerated()), id: \.offset) { i, item in
                        if i > 0 { HoyolandHairline() }
                        stageRow(e, item, isLive: item.state == .live,
                                 beforeEntry: item.isBeforeEntry(entryMin: entryMin))
                    }
                }
            }
        }
    }

    /// 시간표가 아직 없는 날 — 빈 카드가 아니라 **언제 채워지는지**를 말한다.
    @ViewBuilder private func stageEmptyCard(_ e: HoyolandEvent) -> some View {
        // 빈 상태도 카드 없이 글만(10/1).
            VStack(alignment: .leading, spacing: 5) {
                Text(e.hasTimetable ? "이 날 무대 편성은 아직이에요" : "무대 편성은 아직 공개 전이에요")
                    .font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                Text("공개되면 게임별 무대 순서와 시각이 이 자리에 채워져요.\n지난 행사는 개막 2~3주 전에 나왔어요.")
                    .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
    }

    /// 무대 배지·띠 색 — 참가 게임 목록이 정본. 없으면 회색('전 IP').
    private func stageColor(_ e: HoyolandEvent, _ game: String) -> Color {
        let raw = e.stageColor(game: game)
        return raw == 0 ? Color(hex: 0xFF98A0AB) : Color(argb64: raw)
    }

    /**
     지금 무대에서 — 배경색이 **그 무대의 게임색**을 입는다(공통 무대면 먹색).
     현장 화면의 본론이라 화면 위쪽 한 장을 통째로 준다.
     */
    @ViewBuilder private func stageLiveCard(_ e: HoyolandEvent, _ live: StageSlot, _ next: StageSlot?) -> some View {
        let raw = e.stageColor(game: live.slot.game)
        let base = raw == 0 ? Color(hex: 0xFF39204E) : Color(argb64: raw)
        ZStack {
            LinearGradient(colors: [glgMix(base, .black, 0.22), glgMix(base, .white, 0.06)],
                           startPoint: .topLeading, endPoint: .bottomTrailing)
            GeometryReader { _ in
                Color.clear.overlay(alignment: .topTrailing) {
                    Circle()
                        .fill(RadialGradient(colors: [.white.opacity(0.22), .clear],
                                             center: .center, startRadius: 0, endRadius: 75))
                        .frame(width: 150, height: 150).offset(x: 40, y: -52)
                }
            }
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 7) {
                    // NOW LIVE — 카드에서 가장 먼저 읽혀야 하는 한 마디다. 배경이 게임색이라
                    // 흰 반투명 배지로는 묻힌다. **붉은 면**으로 채우고 점을 깜빡여 시선을 잡는다.
                    HStack(spacing: 6) {
                        Circle().fill(.white).frame(width: 7, height: 7)
                            .opacity(livePulse ? 0.25 : 1)
                            .animation(.easeInOut(duration: 0.76).repeatForever(autoreverses: true), value: livePulse)
                        Text("NOW LIVE").font(.pretendard(size: 12, weight: .black))
                            .foregroundStyle(.white).kerning(0.7)
                    }
                    .padding(.horizontal, 11).padding(.vertical, 6)
                    .background(GLGStageLiveRed, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .onAppear { livePulse = true }
                    // 게임 배지는 **칸 반대쪽 끝**으로 — 두 배지가 붙어 있으면 어느 쪽이 무엇인지
                    // 한 덩이로 뭉쳐 읽힌다. NOW LIVE 와 같은 크기로 양쪽 어깨를 맞춘다.
                    Spacer(minLength: 8)
                    if !live.slot.game.isEmpty {
                        // 카드는 한 장뿐이고 폭도 넉넉하다 — 여기서는 온이름을 쓴다.
                        Text(e.stageFullName(game: live.slot.game))
                            .font(.pretendard(size: 12, weight: .black)).foregroundStyle(base)
                            .padding(.horizontal, 11).padding(.vertical, 6)
                            .background(.white.opacity(0.92), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    }
                }
                // 무대명은 자르지 않는다 — 이 카드의 본론이고, 공연명은 길어야 두 줄이다.
                Text(live.slot.title)
                    .font(.pretendard(size: 17.5, weight: .black)).foregroundStyle(.white)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, 9)
                Text([live.rangeLabel.isEmpty ? nil : live.rangeLabel,
                      live.remainMin > 0 ? "\(live.remainMin)분 남음" : nil]
                        .compactMap { $0 }.joined(separator: " · "))
                    .font(.pretendard(size: 11.5)).foregroundStyle(.white.opacity(0.85)).padding(.top, 4)
                if !live.slot.cast.isEmpty {
                    Text("출연 · \(live.slot.cast)")
                        .font(.pretendard(size: 11.5, weight: .medium))
                        .foregroundStyle(.white.opacity(0.92)).padding(.top, 3)
                }
                // 진행 막대 — 공연은 길이가 있다. 시작 시각만으로는 놓친 건지 아직인지 모른다.
                GeometryReader { g in
                    ZStack(alignment: .leading) {
                        Capsule().fill(.white.opacity(0.24))
                        Capsule().fill(.white)
                            .frame(width: g.size.width * CGFloat(max(0, min(1, live.progress))))
                    }
                }
                .frame(height: 4).padding(.top, 11)
                if let next {
                    Rectangle().fill(.white.opacity(0.20)).frame(height: 1).padding(.top, 12)
                    HStack(spacing: 7) {
                        Text("다음").font(.pretendard(size: 10.5, weight: .bold))
                            .foregroundStyle(.white.opacity(0.72))
                        if !next.slot.game.isEmpty {
                            Text(e.stageLabel(game: next.slot.game))
                                .font(.pretendard(size: 9.5, weight: .black)).foregroundStyle(.white)
                                .padding(.horizontal, 6).padding(.vertical, 2)
                                .background(stageColor(e, next.slot.game),
                                            in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                        }
                        Text(next.slot.title).font(.pretendard(size: 12, weight: .bold))
                            .foregroundStyle(.white)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Spacer(minLength: 8)
                        Text(next.slot.time).font(.pretendard(size: 11.5, weight: .black))
                            .foregroundStyle(.white.opacity(0.85))
                    }
                    .padding(.top, 11)
                }
            }
            .padding(.horizontal, 16).padding(.vertical, 15)
        }
        .fixedSize(horizontal: false, vertical: true)
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }

    /// 무대 한 줄 — [시각 · 게임 배지] | 제목 · 설명 · 출연. 지난 편은 흐리게.
    /// - Parameter beforeEntry: 내가 들어가기 전에 끝나는 편 — 끝난 편과 같은 무게로 내린다.
    @ViewBuilder private func stageRow(_ e: HoyolandEvent, _ item: StageSlot, isLive: Bool,
                                       beforeEntry: Bool = false) -> some View {
        let c = stageColor(e, item.slot.game)
        // 길이(「60분」)는 왼쪽 열 시각 아래로 갔다(10/6) — 여기는 설명만 선다.
        let sub = item.slot.desc
        HStack(alignment: .center, spacing: 0) {
            // 좌측 열은 **자기 칸 정중앙**에 놓는다 — 시각·배지 폭이 게임마다 달라 왼쪽 정렬로
            // 두면 줄마다 들쭉날쭉해 보인다. 게임은 배지로 — 시각과 같은 무게의 맨글자로 두면
            // 둘이 한 덩이로 뭉쳐 "14:00 스타레일"이 한 줄처럼 읽힌다.
            VStack(spacing: 4) {
                VStack(spacing: 2) {
                    // 진행 중인 줄의 시각은 **먹색**으로 진하게 — 게임색으로 칠하면 바로 아래 배지와
                    // 같은 색이 되어 둘이 한 덩이로 뭉치고, 색이 곧 게임이라는 규칙도 흐려진다.
                    Text(item.slot.time)
                        .font(.pretendard(size: 12, weight: isLive ? .black : .bold)).monospacedDigit()
                        .foregroundStyle(isLive ? GLGColor.textPrimary : GLGColor.textSecondary)
                    // 길이는 **시각 바로 아래**에 둔다(10/6) — 언제 · 얼마나가 한 열에서 읽힌다. 설명 앞에 「60분 · 」으로
                    // 붙여 두던 것은, 설명이 목록으로 시작하면 길이 뒤의 가운뎃점과 목록 점이 겹쳐 보였다.
                    if item.slot.minutes > 0 {
                        Text("\(item.slot.minutes)분")
                            .font(.pretendard(size: 12)).monospacedDigit()
                            .foregroundStyle(GLGColor.textSecondary)
                    }
                }
                Text(e.stageLabel(game: item.slot.game))
                    .font(.pretendard(size: 9.5, weight: .black)).foregroundStyle(c).lineLimit(1)
                    .padding(.horizontal, 5).padding(.vertical, 2.5)
                    .background(c.opacity(0.14), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
            }
            .frame(width: 58)
            // 세로 구분선 — 시각·게임(언제·누구)과 공연 내용(무엇)을 가른다. 라이브 카드의
            // 큰 숫자 옆 구분선과 같은 규칙이다.
            Rectangle().fill(.black.opacity(0.06))
                .frame(width: 1, height: item.slot.cast.isEmpty ? 30 : 42)
                .padding(.horizontal, 12)
            VStack(alignment: .leading, spacing: 0) {
                Text(item.slot.title).font(.pretendard(size: 13, weight: .bold))
                    .foregroundStyle(GLGColor.textPrimary)
                    .fixedSize(horizontal: false, vertical: true)
                if !sub.isEmpty {
                    // 설명에 줄바꿈이 들어 있다(조별 입장 시각 · ※ 주의) — 줄간을 준다.
                    HoyolandListText(text: sub, size: 12.5, lineSpacing: 4)   // 11.5 → 12.5(10/1)
                        .foregroundStyle(GLGColor.textSecondary)
                        .padding(.top, 2)
                }
                // 출연자 — 무대를 고르는 기준이 공연명보다 출연자일 때가 많다(성우 무대가 특히).
                if !item.slot.cast.isEmpty {
                    Text("출연 · \(item.slot.cast)")
                        .font(.pretendard(size: 12, weight: .medium))   // 11 → 12(10/1)
                        .foregroundStyle(c).padding(.top, 3)
                }
            }
            Spacer(minLength: 0)
        }
        // 카드 안쪽 좌우 여백을 뺐다 — 섹션이 좌우 20 을 이미 둔다(10/1).
        .padding(.vertical, 12)
        // 지나간 편과 **같은 값으로** 내린다. 둘은 "지금 내가 볼 수 없다" 는 같은 말이고,
        // 단계를 나누면 흐린 줄이 두 종류가 되어 무엇이 더 흐린지 세게 된다.
        .opacity(item.state == .done || beforeEntry ? 0.40 : 1)
    }

}
