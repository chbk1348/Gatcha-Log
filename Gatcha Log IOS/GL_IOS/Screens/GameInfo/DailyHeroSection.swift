import SwiftUI
import Shared

// 데일리 히어로 2.0 — 급한 하나가 지면을 지배하고, 나머지는 아래로.
// (Compose DailyHeroSection 대응) 판단 규칙은 전부 공유 DailyLogic 에 있다.
//
// 1.0 은 "지금 상태가 어떤가"에 답했다 — 게임 셋의 행동력·출석을 같은 무게로 늘어놓고,
// 무엇부터 할지는 사용자가 세 줄을 읽고 판단하게 했다. 2.0 은 판단을 앞으로 당긴다.

struct DailyHeroSection: View {
    var store: SpendingStore
    let onConfig: () -> Void
    /// 출석 상세로 — 기록·달력은 매일 볼 게 아니라 페이지로 뺐다.
    var onOpenAttendance: () -> Void = {}
    var onOpenGameContent: (() -> Void)? = nil
    var onOpenClears: (() -> Void)? = nil
    /// HoYoLAB 뽑기 기록으로 — 스타레일 · 젠레스 UID 가 있을 때만 넘어온다. nil 이면 칸이 없다.
    var onOpenHoyoGacha: (() -> Void)? = nil
    @Environment(\.glgAccent) private var accent

    private var tasks: [DailyTask] {
        DailyLogic.shared.tasks(notes: store.liveNotes, attendanceToday: Set(store.attendanceToday), nowMillis: nowMs(),
                                games: store.trackedAttendanceGames)
    }

    /// 출석 집계 — 숫자는 공유 로직이 만든다(두 플랫폼이 각자 세면 값이 갈린다).
    /// `todayKey`·`games` 는 기본 인자가 Swift 로 안 넘어와 직접 넘긴다.
    private var attendanceSummary: AttendanceSummary {
        AttendanceLogic.shared.summary(history: store.attendanceHistory,
                                       today: Set(store.attendanceToday),
                                       streak: Int32(store.attendanceStreak),
                                       todayKey: DateUtil.shared.hoyoDayKey(millis: nowMs()),
                                       games: store.trackedAttendanceGames)
    }

    var body: some View {
        if !store.hoyolabConfig.isLinked {
            linkPrompt
        } else {
            let list = tasks
            let headline = DailyLogic.shared.headline(tasks: list)
            // 행동력은 위 카드가 전담 — 목록에는 일일·주간·출석만, 그것도 게임당 한 줄로 묶는다.
            let grouped = DailyLogic.shared.byGame(tasks: list, stats: store.taskStats)
            // 행동력 카드는 3게임을 나란히 놓고 비교하는 게 쓸모다 — 게임을 골라 좁히지 않는다.
            let summaries = DailyLogic.shared
                .summaries(notes: store.liveNotes, attendanceToday: Set(store.attendanceToday), tasks: list,
                           games: GLGGames.attendance)

            VStack(alignment: .leading, spacing: 0) {
                headlineHero(headline)

                VStack(alignment: .leading, spacing: 0) {
                    // 행동력 · 오늘 할 일 · 바로가기를 **한 덩어리**에 담는다(2026-09-28 지시). 셋 다 "오늘 뭘 하나" 라
                    // 같은 덩어리인데, 카드 셋으로 갈라져 있어 세로로 세 번 끊겨 읽혔다. 사이는 구분선으로 가른다.
                    // 카드는 걷었다(10/1) — 화면 폭 섹션(좌우 20)으로 두고 아래 버전 줄과는 띠로 가른다.
                    Group {
                        VStack(alignment: .leading, spacing: 0) {
                            resinSection(summaries)
                            if !grouped.isEmpty {
                                Divider().padding(.top, 14).padding(.bottom, 12)
                                Text("오늘 할 일")
                                    .font(.pretendard(size: 16, weight: .bold))
                                    .foregroundStyle(GLGColor.textPrimary)
                                    .padding(.bottom, 4)
                                ForEach(Array(grouped.enumerated()), id: \.offset) { i, g in
                                    if i > 0 { Divider() }
                                    gameTaskRow(g)
                                }
                            }
                            // 출석 · 전투 진행도 · 엔드콘텐츠 · 뽑기 기록 — 들어가서 보는 기록이라 **퀵버튼**으로 둔다.
                            // 출석 실행은 위 게임별 줄과 상세에서.
                            DailyQuickButtons(summary: attendanceSummary,
                                              onOpenAttendance: onOpenAttendance,
                                              onOpenGameContent: onOpenGameContent,
                                              onOpenClears: onOpenClears,
                                              onOpenHoyoGacha: onOpenHoyoGacha)
                                .padding(.top, 12)
                        }
                        .padding(.horizontal, 20).padding(.top, 18).padding(.bottom, 20)
                    }
                    // 값이 오면 카드가 **없다가 생기는** 대신 스켈레톤이 내용으로 바뀐다.
                    // 예전엔 로딩이 끝나는 순간 카드 한 장이 통째로 끼어들어 아래가 밀려 내려갔다.
                    // 실패해서 끝내 비면 그때는 줄 자체를 안 그린다.
                    if !store.gameVersions.isEmpty {
                        GiBand()
                        versionStrip(store.gameVersions)
                    } else if store.gameVersionsLoading {
                        GiBand()
                        versionStripSkeleton
                    }
                }
            }
        }
    }

    // ── 히어로 — 색면을 쓰지 않는다 ──
    //
    // 지출 상세 히어로가 게임색 파스텔을 상태바까지 깔아 지면을 지배하는 형태인데,
    // 데일리까지 같은 판을 쓰면 두 화면이 구분되지 않는다. 여기는 글자와 여백만으로 세운다 —
    // 색면이 없으니 아래 흰 카드와 층이 겹치지 않아 화면도 가벼워진다.

    /**
     지금 돌고 있는 게임 버전 — 타일 아래의 조용한 참조 행. (Compose `GameVersionStrip` 대응)

     확인 대상은 **숫자**다. 게임명과 한 줄에 같은 크기로 놓으면 먼저 읽히지 않아, 게임명은
     작게 내리고 버전만 키워 위아래로 쌓았다. 세 칸을 같은 폭으로 갈라 게임끼리 훑어 비교되게 한다.

     예전엔 **면 없이 맨 행**으로 뒀다 — 위 타일이 매일 누르는 것이고 이건 참조용이라는 관계를
     여백만으로 표현하려던 것이었는데, 카드들 사이에 낀 맨 글자가 소속 없이 떠 보였다.
     이 섹션의 다른 덩어리(오늘 할 일·타일)와 같은 카드로 맞춘다.

     게임색은 **글자가 아니라 막대**가 진다. 게임색을 작은 글자에 입히면 젠레스(주황
     `F5A623`, 흰 배경 대비 2.1:1)·원신(3.0:1)이 읽히지 않는다. 막대는 글자가 아니라
     표식이라 옅어도 되고, 색면이 두 줄 높이로 서니 점보다 알아보기도 쉽다. 그러면서 칸을
     가르는 일까지 겸해 구분선을 따로 그을 필요가 없어진다.
     */
    /**
     현재 버전 스켈레톤 — `versionStrip` 과 **같은 카드 · 같은 높이**.

     "현재 버전" 라벨은 스켈레톤으로 덮지 않는다. 글자가 고정이라 가릴 이유가 없고, 카드가
     무엇인지 먼저 읽히면 채워지는 것이 무엇인지도 같이 읽힌다. (Android `GameVersionStripSkeleton` 파리티)
     */
    private var versionStripSkeleton: some View {
        Group {
            VStack(alignment: .leading, spacing: 10) {
                Text("현재 버전")
                    .font(.pretendard(size: 13, weight: .bold))
                    .foregroundStyle(GLGColor.textSecondary)
                HStack(spacing: 10) {
                    // 칸 수는 데이터 쪽이 안다(GameVersions.trackedCount) — 여기에 숫자를
                    // 박으면 게임이 늘 때 스켈레톤만 옛 칸 수로 남는다.
                    ForEach(0..<Int(GameVersions.shared.trackedCount), id: \.self) { _ in
                        // 게임명(10.5) · 버전(16) 두 줄과 같은 높이로. 다섯 칸이 한 줄에
                        // 서므로 폭은 칸에 맡기고 비율로 잡는다.
                        VStack(spacing: 5) {
                            GLGSkeleton().frame(height: 13).padding(.horizontal, 6)
                            GLGSkeleton().frame(height: 17).padding(.horizontal, 12)
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .padding(.horizontal, 20).padding(.vertical, 18)
        }
    }

    @ViewBuilder
    private func versionStrip(_ versions: [GameVersionLine]) -> some View {
        Group {
            VStack(alignment: .leading, spacing: 10) {
                Text("현재 버전")
                    .font(.pretendard(size: 13, weight: .bold))
                    .foregroundStyle(GLGColor.textSecondary)
                HStack(spacing: 10) {
                    ForEach(Array(versions.enumerated()), id: \.offset) { _, v in
                        HStack(spacing: 7) {
                            // 높이를 주지 않는다 — 오른쪽 두 줄이 정한 행 높이에 맞춰 늘어난다.
                            RoundedRectangle(cornerRadius: 1.5)
                                .fill(Color(argb64: v.colorArgb))
                                .frame(width: 3)
                            // 칸 안에서는 **가운데** — 칸 폭이 균등하므로 좌측정렬로 두면 글자 길이가
                            // 제각각인 만큼 칸마다 시작점만 같고 덩어리가 왼쪽으로 쏠려 보인다.
                            VStack(alignment: .center, spacing: 1) {
                                Text(v.gameShort)
                                    .font(.pretendard(size: 12, weight: .medium))
                                    .foregroundStyle(GLGColor.textSecondary)
                                    .lineLimit(1)
                                Text(v.version)
                                    .font(.pretendard(size: 16, weight: .bold))
                                    .foregroundStyle(GLGColor.textPrimary)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, alignment: .center)
                        }
                        .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
            .padding(.horizontal, 20).padding(.vertical, 18)
        }
    }

    /// 히어로 — 색면도 없고, **게임에도 치우치지 않는다.**
    ///
    /// 예전엔 가장 급한 한 건(주로 원신 레진)을 크게 올렸다. 데일리는 3게임을 함께 관리하는
    /// 화면이라 한 게임이 제목을 차지하면 편향돼 보인다 — 히어로는 "오늘 전체"만 말하고,
    /// 어느 게임의 무엇인지는 아래 목록이 맡는다.
    @ViewBuilder
    private func headlineHero(_ h: DailyHeadline) -> some View {
        let mark = h.urgent ? Color(hex: 0xFFD0021B) : accent.primary
        heroFrame {
            heroKicker("오늘의 데일리", mark)
            Text(h.title)
                .font(.pretendard(size: 27, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
                .tracking(-0.7)
                .padding(.top, 12)
            if !h.subtitle.isEmpty {
                Text(h.subtitle).font(.pretendard(size: 13))
                    .foregroundStyle(GLGColor.textSecondary).padding(.top, 8)
            }
        }
    }

    /// 히어로 공통 틀 — 배경 없음. 좌우는 섹션과 같은 16.
    @ViewBuilder
    private func heroFrame<C: View>(@ViewBuilder _ content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 0) { content() }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.top, 8).padding(.bottom, 22)
    }

    /// 히어로 첫 줄 — 짧은 색 막대 + 무엇에 대한 이야기인가 + 연속 기록.
    @ViewBuilder
    private func heroKicker(_ title: String, _ color: Color) -> some View {
        HStack(spacing: 8) {
            Capsule().fill(color).frame(width: 18, height: 3)
            Text(title).font(.pretendard(size: 12.5, weight: .bold)).foregroundStyle(color)
            Spacer(minLength: 8)
            if store.attendanceStreak > 0 {
                Text("연속 \(store.attendanceStreak)일")
                    .font(.pretendard(size: 11, weight: .bold))
                    .foregroundStyle(GLGColor.textSecondary)
            }
        }
    }

    /// 행동력 — 3게임을 **나란히**(데일리 카드의 첫 덩어리). 세로로 쌓으면 세 덩어리로 읽힌다.
    @ViewBuilder
    private func resinSection(_ items: [DailyGameSummary]) -> some View {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 5) {
                    // 카드 안 덩어리 제목 — 회색 12 로는 본문에 묻혀(2026-09-28 지적) 진한 14 로 세운다.
                    Text("행동력").font(.pretendard(size: 14, weight: .bold))
                        .foregroundStyle(GLGColor.textPrimary)
                    if DailyLogic.shared.allResinFull(summaries: items) {
                        AlarmBell().padding(.leading, 2)
                        Text("모두 가득").font(.pretendard(size: 11, weight: .bold))
                            .foregroundStyle(Color(hex: 0xFFD0021B))
                    }
                }
                HStack(alignment: .top, spacing: 10) {
                    ForEach(items, id: \.gameKey) { resinCell($0) }
                }
            }
    }

    @ViewBuilder
    private func resinCell(_ s: DailyGameSummary) -> some View {
        let color = Color(argb64: s.colorArgb)
        VStack(alignment: .leading, spacing: 0) {
            // 게임명 옆에 **그 게임의 인게임 명칭**을 붙인다. 셋 다 세는 것이 다른 재화인데
            // 숫자만 나란히 두면 같은 단위처럼 읽힌다 — 레진 160 과 배터리 240 은 다른 자원이다.
            HStack(spacing: 4) {
                Text(s.gameShort).font(.pretendard(size: 11, weight: .bold))
                    .foregroundStyle(color).lineLimit(1)
                Text(s.resinLabel).font(.pretendard(size: 9.5, weight: .medium))
                    .foregroundStyle(GLGColor.textSecondary).lineLimit(1)
            }
            Text(s.hasNote ? s.resinValue : "—")
                .font(.pretendard(size: 14, weight: .bold))
                .foregroundStyle(s.hasNote ? (s.resinFull ? Color(hex: 0xFFD0021B) : GLGColor.textPrimary)
                                           : GLGColor.textSecondary)
                .lineLimit(1).padding(.top, 5)
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(Color(hex: 0xFFE0E0E0))
                    if s.hasNote {
                        Capsule().fill(s.resinFull ? Color(hex: 0xFFD0021B) : color)
                            .frame(width: max(0, min(1, Double(s.resinRatio))) * geo.size.width)
                    }
                }
            }
            .frame(height: 4).padding(.top, 7)
            // 노트가 없으면 VM 이 남긴 실패 이유(있을 때만)를 "노트 없음" 대신 두 줄까지 보여준다.
            let noteError = s.hasNote ? nil : store.noteErrors[s.gameKey]
            Text(s.hasNote ? (s.resinFull ? "가득" : (s.resinRecovery.isEmpty ? "—" : s.resinRecovery)) : (noteError ?? "노트 없음"))
                .font(.pretendard(size: 10.5)).foregroundStyle(GLGColor.textSecondary)
                .lineLimit(noteError == nil ? 1 : 2).padding(.top, 6)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // ── 목록 ──

    /// 게임 하나의 남은 할 일 — 한 줄.
    ///
    /// 낱개로 늘어놓으면 3게임 × 최대 4종이라 목록이 금세 열 줄을 넘는다.
    /// 게임당 한 줄로 묶으면 세 줄로 끝난다.
    @ViewBuilder
    private func gameTaskRow(_ g: DailyGameTasks) -> some View {
        HStack(spacing: 10) {
            Capsule().fill(Color(argb64: g.colorArgb)).frame(width: 3, height: 16)
            Text(g.gameShort).font(.pretendard(size: 14, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary)
            Text(g.summary).font(.pretendard(size: 12.5))
                .foregroundStyle(GLGColor.textSecondary)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            // 완주율 — 기록이 없으면(-1) 아예 안 쓴다. 근거 없는 퍼센트를 띄우지 않는다.
            if g.rate >= 0 {
                Text("\(g.rate)%").font(.pretendard(size: 12, weight: .bold))
                    .foregroundStyle(GLGColor.textSecondary)
            }
            if g.canCheckIn {
                if store.checkingIn == g.gameKey {
                    GldsSpinner(size: 16, lineWidth: 2)
                } else {
                    GldsButton(title: "출석", variant: .secondary, size: .xs, fullWidth: false) { store.attemptCheckIn(g.gameKey) }
                    // 체크인은 한 번에 한 건 — 다른 게임이 도는 중이면 VM 이 무시하므로 버튼도 막는다.
                    .disabled(store.checkingIn != nil)
                }
            }
        }
        .padding(.vertical, 12)
    }

    // ── 미연동 안내 — 좌측 정렬(중앙정렬 4단 스택은 빈 상태의 기본 슬롭이다) ──
    private var linkPrompt: some View {
        heroFrame {
            heroKicker("오늘의 데일리", accent.primary)
            Text("HoYoLAB 을 연동해 주세요")
                .font(.pretendard(size: 25, weight: .bold))
                .foregroundStyle(GLGColor.textPrimary).padding(.top, 12)
            Text("연동하면 행동력·일일 숙제·출석을 한곳에서 볼 수 있어요.")
                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary).padding(.top, 8)
            GldsButton(title: "연동하기", fullWidth: false, action: onConfig)
                .padding(.top, 16)
        }
    }
}

/**
 출석 · 전투 진행도 · 엔드콘텐츠 · 뽑기 기록 — 한 줄 최대 4칸.

 넷 다 "들어가서 보는 기록"이라 성격이 같다. 예전엔 출석이 접히는 카드, 나머지 둘이
 두 줄짜리 카드로 갈라져 있어 같은 부류가 세로로 세 덩어리를 잡아먹었다.

 타일 안에 다시 버튼을 넣으므로 **탭 영역을 겹치지 않게** 나눈다 — 진입은 위쪽 본문,
 출석은 아래 버튼. `Button` 안에 `Button` 을 넣으면 SwiftUI 는 바깥 것만 먹인다.
 */
private struct DailyQuickButtons: View {
    let summary: AttendanceSummary
    let onOpenAttendance: () -> Void
    var onOpenGameContent: (() -> Void)? = nil
    var onOpenClears: (() -> Void)? = nil
    var onOpenHoyoGacha: (() -> Void)? = nil
    @Environment(\.glgAccent) private var accent

    // E안(9/30, 캔버스 「데일리 퀵버튼 시안」) — 칸(2~4)을 옅은 강조색 띠 하나로 묶는다. 할 일이 남은 출석만
    // 흰 칸으로 떠오르고 빨간 개수 배지. 늘 세로형(아이콘 위 · 글자 아래)이라 좁은 폰에서도 말줄임이 없다.
    // 호요랜드 바로가기(회색 칸 4개)와 모양이 갈려 어느 카드 소속인지 섞이지 않는다. Android 와 같은 값.
    var body: some View {
        let pending = !summary.allDone
        HStack(spacing: 0) {
            DailyQuickButton(icon: "IconAttendance", lineIcon: true, title: "출석 체크",
                             raised: pending, badge: pending ? Int(summary.pending) : 0, onTap: onOpenAttendance)
            if let onOpenGameContent {
                if !pending { divider }
                DailyQuickButton(icon: "IconProgress", lineIcon: true, title: "전투 진행도", onTap: onOpenGameContent)
            }
            if let onOpenClears {
                if onOpenGameContent != nil || !pending { divider }
                DailyQuickButton(icon: "IconParty", lineIcon: true, title: "엔드콘텐츠", onTap: onOpenClears)
            }
            if let onOpenHoyoGacha {
                if onOpenClears != nil || onOpenGameContent != nil || !pending { divider }
                DailyQuickButton(icon: "IconGachaHistory", lineIcon: true, title: "뽑기 기록", onTap: onOpenHoyoGacha)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(4)
        .background(accent.primary.opacity(0.08), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    /// 칸 사이 세로 선 — 흰 칸 옆에는 두지 않는다.
    private var divider: some View {
        Rectangle().fill(accent.primary.opacity(0.2)).frame(width: 1).padding(.vertical, 12)
    }
}

/// 띠 안 한 칸 — 아이콘 위 · 제목 아래. raised 면 흰 칸 + 위험색 아이콘(할 일 남음).
private struct DailyQuickButton: View {
    let icon: String
    /// [icon] 이 GLDS 라인 아이콘 에셋(`Icon*`)인가 — 아니면 SF Symbol 이름.
    var lineIcon: Bool = false
    let title: String
    var raised: Bool = false
    var badge: Int = 0
    let onTap: () -> Void
    @Environment(\.glgAccent) private var accent

    var body: some View {
        Button(action: onTap) {
            VStack(spacing: 4) {
                // 같은 **글꼴 크기 · 굵기**로 그린다(9/30) — 20×20 상자에 늘려 맞추면 옆으로 넓은 person.3 만 크게
                // 줄어 선이 혼자 얇아졌다. 세로형이라 폭이 달라도 줄이 어긋나지 않는다. 높이만 20 으로 맞춘다.
                Group {
                    if lineIcon { GLGLineIcon(icon, size: 20) }
                    else { Image(systemName: icon).font(.system(size: 17, weight: .semibold)) }
                }
                    .foregroundStyle(raised ? GLGColor.dangerText : accent.deep)
                    .frame(height: 20)
                // 4칸이라 좁으면 두 줄까지 접는다(11/30) — 줄이거나 말줄임하지 않는다(Android 와 같다).
                Text(title).font(.pretendard(size: 12, weight: .bold))
                    .foregroundStyle(raised ? GLGColor.textPrimary : accent.deep)
                    .lineLimit(2).multilineTextAlignment(.center)
            }
            .padding(.vertical, 10).padding(.horizontal, 2)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background {
                if raised {
                    RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.white)
                        .shadow(color: .black.opacity(0.08), radius: 1, y: 1)
                }
            }
            .overlay(alignment: .topTrailing) {
                if badge > 0 {
                    Text("\(badge)").font(.pretendard(size: 10.5, weight: .heavy)).foregroundStyle(.white)
                        .padding(.horizontal, 5).frame(minWidth: 18, minHeight: 18)
                        .background(GLGColor.dangerText, in: Capsule())
                        .padding(.top, 6).padding(.trailing, 6)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// ============================================================ 출석 상세 페이지
/**
 출석 체크 상세 — 오늘 상태 · 게임별 · 최근 7일 · 월 달력.

 예전엔 데일리의 접히는 카드 안에 7일 스트립과 달력만 있었다. 그 안에서 할 수 있는 건
 '전체 출석' 하나뿐이라, 한 게임만 빠졌을 때도 세 게임을 통째로 다시 돌려야 했다.
 페이지로 꺼내면서 **게임별 줄에 각자 버튼**을 달고, 이번 달 누계를 함께 보여준다.
 */
struct AttendanceDetailView: View {
    var store: SpendingStore
    @Environment(\.glgAccent) private var accent

    private func summary(todayKey: String) -> AttendanceSummary {
        AttendanceLogic.shared.summary(history: store.attendanceHistory,
                                       today: Set(store.attendanceToday),
                                       streak: Int32(store.attendanceStreak),
                                       todayKey: todayKey,
                                       games: store.trackedAttendanceGames)
    }

    var body: some View {
        // 오늘(출석 기준일) 키는 **한 번만** 구해 집계 · 7일 스트립 · 달력이 같이 쓴다(27.52.0).
        // 예전엔 셋이 각자 물었고, 스트립은 칸마다 다시 물었다(`HoyoAttendanceDates` 참고).
        let todayKey = DateUtil.shared.hoyoDayKey(millis: nowMs())
        let s = summary(todayKey: todayKey)
        // 카드 셋을 걷고 섹션 셋으로(10/1) — 오늘 · 게임별 · 최근 7일, 사이는 GiBand. 흰 바탕 · 좌우 20 은 섹션이 둔다.
        // 달력 판 · 통계 칸은 내용 묶음이라 둔다. Android AttendanceDetailContent 와 같다.
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                todayCard(s)
                GiBand()
                // 마지막 줄이 위아래 12 를 가져 섹션 아래는 8 — 띠까지 눈에 20(10/1).
                GiPageSection("게임별 출석", bottom: 8) {
                    ForEach(Array(s.games.enumerated()), id: \.offset) { i, g in
                        if i > 0 { GiHairline() }
                        gameRow(g, elapsed: Int(s.monthElapsedDays))
                    }
                }
                GiBand()
                GiPageSection("최근 7일") {
                    WeekAttendanceStrip(history: store.attendanceHistory, games: store.trackedAttendanceGames,
                                        todayKey: todayKey)
                    MonthAttendanceCalendar(history: store.attendanceHistory, games: store.trackedAttendanceGames,
                                            todayKey: todayKey)
                        .padding(.top, 16)
                }
            }
            // 아래 여분 없음 — 마지막 섹션이 아래 20 을 둔다(GLDS 2.0, 10/1).
            .glgReadableWidth(640)
        }
        .scrollIndicators(.hidden)
        .background(Color.white)
        .glgPageTitle("출석 체크 현황")
        .navigationBarTitleDisplayMode(.inline)
    }

    /// 오늘 요약 — 큰 숫자 + 연속·이번 달.
    @ViewBuilder
    private func todayCard(_ s: AttendanceSummary) -> some View {
        // 카드 면을 걷고 섹션으로(10/1). '오늘' 은 12 회색 라벨 → 17 섹션 제목.
        GiPageSection("오늘") {
            HStack(alignment: .bottom, spacing: 0) {
                Text("\(s.todayDone)").font(.pretendard(size: 34, weight: .bold))
                    .foregroundStyle(s.allDone ? accent.primary : GLGColor.dangerText)
                Text(" / \(s.todayTotal) 게임").font(.pretendard(size: 14, weight: .bold))
                    .foregroundStyle(GLGColor.textSecondary).padding(.bottom, 5)
                Spacer(minLength: 8)
                if !s.allDone {
                    GldsButton(title: "전체 출석", size: .s, fullWidth: false, loading: store.checkingIn != nil) { store.checkInAll() }
                }
            }
            HStack(spacing: 10) {
                statBox("연속 기록", s.streak > 0 ? "\(s.streak)일" : "—")
                statBox("이번 달 전체 출석", "\(s.monthFullDays)일 / \(s.monthElapsedDays)일")
            }
            .padding(.top, 14)
        }
    }

    @ViewBuilder
    private func statBox(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            // 라벨 10.5 → 12.5 · 값 13.5 → 15(10/1) — 가독성.
            Text(label).font(.pretendard(size: 12.5)).foregroundStyle(GLGColor.textSecondary).lineLimit(1)
            Text(value).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12).padding(.vertical, 10)
        .background(Color(hex: 0xFFF7F8FA), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    /// 게임 한 줄 — 오늘 상태 + 이번 달 누계, 안 했으면 그 자리에서 출석.
    @ViewBuilder
    private func gameRow(_ g: AttendanceGameStat, elapsed: Int) -> some View {
        HStack(spacing: 10) {
            RoundedRectangle(cornerRadius: 2).fill(Color(argb64: g.colorArgb)).frame(width: 3, height: 20)
            VStack(alignment: .leading, spacing: 2) {
                // 게임명 13 → 15 · 누계 11 → 13(10/1).
                Text(g.gameShort).font(.pretendard(size: 15, weight: .bold)).foregroundStyle(GLGColor.textPrimary)
                Text("이번 달 \(g.monthCount)일" + (elapsed > 0 ? " / \(elapsed)일" : ""))
                    .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
            }
            Spacer(minLength: 8)
            if store.checkingIn == g.gameKey {
                GldsSpinner(size: 15, lineWidth: 2)
            } else if g.checkedToday {
                HStack(spacing: 5) {
                    Image(systemName: "checkmark.circle.fill").font(.system(size: 15)).foregroundStyle(accent.primary)
                    Text("완료").font(.pretendard(size: 13, weight: .bold)).foregroundStyle(accent.primary)
                }
            } else {
                GldsButton(title: "출석", variant: .secondary, size: .xs, fullWidth: false) { store.attemptCheckIn(g.gameKey) }
                // 체크인은 한 번에 한 건 — 다른 게임이 도는 중이면 VM 이 무시하므로 버튼도 막는다.
                .disabled(store.checkingIn != nil)
            }
        }
        .padding(.vertical, 12)
    }
}

// 출석 완료도 — 판정은 공유 `AttendanceLogic.dayLevel` 하나를 쓴다(27.52.0). games 는 출석을 세는 게임(store.trackedAttendanceGames).
//
// 예전엔 여기서 "그날 출석한 게임 **수**가 세는 게임 수 이상인가"로 따로 판정했다. 같은 화면의 「이번 달 전체 출석」
// 누계와 마이페이지 30칸은 "세는 게임이 **전부** 들어 있는가"라, 세는 게임이 바뀐 사용자(젠레스를 「내 게임」에서 뺌)의
// 지난 날짜가 달력 · 스트립에서는 '전체', 누계에서는 '일부'로 갈렸다. 그리는 모양은 그대로다.

/**
 출석 달력이 쓰는 날짜 값 — **출석 기준일(베이징)이 바뀔 때만** Kotlin 에 다시 묻는다(27.52.0).

 `DateUtil.hoyo…Ago` · `hoyoMonth…` 는 부를 때마다 시계를 읽고 시간대 변환을 한다. 예전엔 최근 7일 스트립이
 칸마다 셋씩(7 × 3 = 21번), 월 달력이 넷을 그릴 때마다 다시 불렀다. 값은 전부 "오늘에서 n일 · n달 전"이라
 오늘 키가 같으면 결과도 같다 — 한 번 받아 두고 키가 바뀌면 버린다. 날짜 계산 자체는 그대로 공유 DateUtil 이 한다.

 `@State` + `.onChange` 로 채우지 않는 건 첫 프레임 때문이다 — 채워지기 전에 스트립이 빈 채로 한 번 그려질 수 있다.
 */
@MainActor
private enum HoyoAttendanceDates {
    /// 최근 7일 스트립의 한 칸 — 일자 · 요일 · 기록 키("yyyy-MM-dd").
    struct Day { let dayNum: Int32; let dow: String; let key: String }
    /// 달력 한 달 — 연 · 월(1~12) · 1일의 요일(일=0) · 일수.
    struct Month { let year: Int32; let number: Int32; let firstDow: Int; let days: Int }

    private static var weekKey = ""
    private static var week: [Day] = []
    private static var monthPrefix = ""
    private static var months: [Int32: Month] = [:]

    /// 최근 7일 — 오래된 날 → 오늘 순(마지막이 오늘).
    static func recentWeek(todayKey: String) -> [Day] {
        if weekKey != todayKey || week.isEmpty {
            let du = DateUtil.shared
            week = (0...6).reversed().map { offset in
                let off = Int32(offset)
                return Day(dayNum: du.hoyoDayOfMonthAgo(daysAgo: off), dow: du.hoyoWeekdayKoAgo(daysAgo: off),
                           key: du.hoyoDayKeyAgoKey(daysAgo: off))
            }
            weekKey = todayKey
        }
        return week
    }

    /// 이번 달에서 [offset] 달 옮긴 달(0 = 이번 달, 음수 = 과거). 달이 넘어가면 받아 둔 것을 전부 버린다.
    static func month(offset: Int32, todayKey: String) -> Month {
        let prefix = String(todayKey.prefix(7))   // "yyyy-MM"
        if monthPrefix != prefix { months = [:]; monthPrefix = prefix }
        if let cached = months[offset] { return cached }
        let du = DateUtil.shared
        let m = Month(year: du.hoyoMonthYear(monthOffset: offset), number: du.hoyoMonthNumber(monthOffset: offset),
                      firstDow: Int(du.hoyoMonthFirstDow(monthOffset: offset)), days: Int(du.hoyoMonthDays(monthOffset: offset)))
        months[offset] = m
        return m
    }
}

private struct WeekAttendanceStrip: View {
    let history: [String: Set<String>]
    let games: [Game]
    /// 오늘의 출석 기준일 키 — 부모가 집계에 쓰려고 이미 구한 값.
    let todayKey: String
    @Environment(\.glgAccent) private var accent
    var body: some View {
        let days = HoyoAttendanceDates.recentWeek(todayKey: todayKey)
        HStack {
            ForEach(Array(days.enumerated()), id: \.offset) { idx, d in
                let dayNum = d.dayNum
                let dow = d.dow
                let done = history[d.key] ?? []
                let isToday = idx == 6
                let level = AttendanceLogic.shared.dayLevel(done: done, games: games)
                VStack(spacing: 5) {
                    Text(dow).font(.pretendard(size: 12, weight: isToday ? .bold : .regular))
                        .foregroundStyle(isToday ? accent.primary : GLGColor.textSecondary)
                    // 날짜는 **항상** 보여준다 — 예전엔 전체 출석한 날을 체크 아이콘으로 덮어버려
                    // 정작 며칠인지 알 수 없었다. 완료 표시는 채움색 + 우상단 작은 체크로 한다.
                    ZStack(alignment: .topTrailing) {
                        ZStack {
                            Circle().fill(fillColor(level))
                                .overlay(isToday ? Circle().stroke(accent.primary, lineWidth: 2) : nil)
                            Text("\(dayNum)").font(.pretendard(size: 12, weight: .bold))
                                .foregroundStyle(dayNumColor(level))
                        }
                        .frame(width: 34, height: 34)
                        if level == .full {
                            ZStack {
                                Circle().fill(Color.white)
                                Image(systemName: "checkmark").font(.pretendard(size: 8, weight: .black))
                                    .foregroundStyle(accent.primary)
                            }
                            .frame(width: 13, height: 13)
                            .offset(x: 1, y: -1)
                        }
                    }
                    .frame(width: 34, height: 34)
                }
                .frame(maxWidth: .infinity)
            }
        }
    }
    /// 날짜 숫자 색 — 채움이 진한 '전체 출석'만 흰색.
    private func dayNumColor(_ l: AttendanceDayLevel) -> Color {
        switch l {
        case .full: return .white
        case .partial: return accent.primary
        default: return GLGColor.textSecondary
        }
    }

    private func fillColor(_ l: AttendanceDayLevel) -> Color {
        switch l {
        case .full: return accent.primary
        case .partial: return accent.primary.opacity(0.30)
        case .none: return Color(hex: 0xFFF0F0F4)
        }
    }
}

private struct MonthAttendanceCalendar: View {
    let history: [String: Set<String>]
    let games: [Game]
    /// 오늘의 출석 기준일 키 — 부모가 집계에 쓰려고 이미 구한 값.
    let todayKey: String
    @Environment(\.glgAccent) private var accent
    @State private var monthOffset: Int32 = 0
    var body: some View {
        let shown = HoyoAttendanceDates.month(offset: monthOffset, todayKey: todayKey)
        let year = shown.year
        let monthNum = shown.number
        let firstDow = shown.firstDow
        let days = shown.days
        let cells: [Int] = Array(repeating: 0, count: firstDow) + Array(1...days)
        let rows = stride(from: 0, to: cells.count, by: 7).map { Array(cells[$0..<min($0+7, cells.count)]) }
        return VStack(spacing: 0) {
            HStack {
                Button { monthOffset -= 1 } label: { Image(systemName: "chevron.left").foregroundStyle(GLGColor.textSecondary) }.buttonStyle(.plain)
                Spacer()
                Text(verbatim: "\(year)년 \(monthNum)월").font(.pretendard(size: 15, weight: .bold))
                Spacer()
                Button { if monthOffset < 0 { monthOffset += 1 } } label: {
                    Image(systemName: "chevron.right").foregroundStyle(monthOffset < 0 ? GLGColor.textSecondary : Color(.systemGray3))
                }.buttonStyle(.plain).disabled(monthOffset >= 0)
            }
            .padding(.bottom, 12)
            HStack { ForEach(["일","월","화","수","목","금","토"], id: \.self) { Text($0).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).frame(maxWidth: .infinity) } }
            .padding(.bottom, 6)
            ForEach(Array(rows.enumerated()), id: \.offset) { _, week in
                HStack {
                    ForEach(0..<7, id: \.self) { i in
                        if i < week.count, week[i] > 0 {
                            let day = week[i]
                            let key = String(format: "%04d-%02d-%02d", year, monthNum, day)
                            let level = AttendanceLogic.shared.dayLevel(done: history[key] ?? [], games: games)
                            let isToday = key == todayKey
                            Text("\(day)").font(.pretendard(size: 12, weight: level != .none || isToday ? .bold : .regular))
                                .foregroundStyle(dayColor(level, isToday))
                                .frame(width: 32, height: 32)
                                .background(bgColor(level), in: Circle())
                                .overlay(isToday ? Circle().stroke(accent.primary, lineWidth: 1.5) : nil)
                                .frame(maxWidth: .infinity)
                        } else {
                            Color.clear.frame(maxWidth: .infinity, minHeight: 32)
                        }
                    }
                }
                .padding(.vertical, 2)
            }
            HStack(spacing: 12) {
                legendDot(accent.primary, "전체 출석")
                legendDot(accent.primary.opacity(0.30), "일부")
                Spacer()
            }
            .padding(.top, 12)
        }
        .padding(14)
        .background(Color(hex: 0xFFF7F8FA), in: RoundedRectangle(cornerRadius: 16))
    }
    private func dayColor(_ l: AttendanceDayLevel, _ today: Bool) -> Color {
        if l == .full { return .white }
        if l == .partial || today { return accent.primary }
        return GLGColor.textSecondary
    }
    private func bgColor(_ l: AttendanceDayLevel) -> Color {
        switch l { case .full: return accent.primary; case .partial: return accent.primary.opacity(0.30); case .none: return .clear }
    }
    private func legendDot(_ c: Color, _ label: String) -> some View {
        HStack(spacing: 5) { Circle().fill(c).frame(width: 12, height: 12); Text(label).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary) }
    }
}

private struct DailyGameRow: View {
    let game: Game
    let note: LiveNote?
    let uid: String
    let checked: Bool
    let inProgress: Bool
    let onCheckIn: () -> Void
    @Environment(\.glgAccent) private var accent

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 12) {
                Text(game.abbr).font(.pretendard(size: 11, weight: .bold)).foregroundStyle(Color(argb64: game.color))
                    .frame(width: 40, height: 40)
                    .background(Color(argb64: game.color).opacity(0.15), in: RoundedRectangle(cornerRadius: 10))
                VStack(alignment: .leading, spacing: 2) {
                    Text(game.shortName).font(.pretendard(size: 14, weight: .bold))
                    if let n = note, n.maxResin > 0 {
                        HStack(spacing: 3) {
                            Image(systemName: "bolt.fill").font(.pretendard(size: 11)).foregroundStyle(accent.primary)
                            Text(verbatim: "\(n.resinLabel) \(n.currentResin)/\(n.maxResin)").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).lineLimit(1)
                            if !n.resinRecoveryTime.isEmpty {
                                Text("· \(n.resinRecoveryTime)").font(.pretendard(size: 11)).foregroundStyle(Color(.systemGray3)).lineLimit(1)
                            }
                        }
                    } else {
                        Text(uid.isEmpty ? "UID 미등록 — 설정에서 등록하세요" : "실시간 노트 동기화 중…")
                            .font(.pretendard(size: 11)).foregroundStyle(GLGColor.textSecondary)
                    }
                }
                Spacer(minLength: 8)
                checkInControl
            }
            if let n = note, n.maxResin > 0 {
                ProgressView(value: Double(n.resinRatio)).tint(accent.primary).padding(.top, 8)
            }
            // 부가 통계는 **행동력 최대치와 무관하다**(안드로이드도 따로 본다). 함께 묶어 두면
            // 최대치를 못 받은 계정에서 iOS 만 칩이 통째로 사라진다.
            if let n = note {
                if !n.extras.isEmpty {
                    // 칩이 한 줄에 안 들어가면 텍스트를 쪼개지 말고 칩 단위로 다음 줄로 흘린다.
                    FlowLayout(spacing: 6, lineSpacing: 6) {
                        ForEach(Array(n.extras.enumerated()), id: \.offset) { _, e in noteChip(e) }
                    }
                    .padding(.top, 8)
                }
            }
        }
        .padding(.vertical, 10)
    }

    @ViewBuilder private var checkInControl: some View {
        if inProgress {
            HStack(spacing: 6) { GldsSpinner(size: 14, lineWidth: 2); Text("처리 중").font(.pretendard(size: 11, weight: .bold)).foregroundStyle(GLGColor.textSecondary) }
        } else if checked {
            HStack(spacing: 4) { Image(systemName: "checkmark.circle.fill").font(.pretendard(size: 18)).foregroundStyle(accent.primary); Text("완료").font(.pretendard(size: 12, weight: .bold)).foregroundStyle(accent.primary) }
        } else {
            GldsButton(title: "출석", variant: .secondary, size: .xs, fullWidth: false, action: onCheckIn)
        }
    }

    private func noteChip(_ stat: NoteStat) -> some View {
        HStack(spacing: 4) {
            Text(stat.label).font(.pretendard(size: 10)).foregroundStyle(GLGColor.textSecondary)
            Text(stat.value).font(.pretendard(size: 11, weight: .bold)).foregroundStyle(stat.highlight ? accent.primary : GLGColor.textPrimary)
        }
        .lineLimit(1)
        .fixedSize()  // 칩 내부 텍스트는 줄바꿈 없이 고유 너비 유지 — 줄바꿈은 FlowLayout 이 칩 단위로 처리
        .padding(.horizontal, 8).padding(.vertical, 4)
        .background(stat.highlight ? accent.primary.opacity(0.14) : Color(hex: 0xFFF2F2F6), in: RoundedRectangle(cornerRadius: 8))
    }
}

// ════════════════════════════════════════════════════════════════════════════
// 칩/태그를 가로로 채우다 넘치면 다음 줄로 흘려보내는 플로우 레이아웃.
// (HStack 은 넘칠 때 자식 텍스트를 줄바꿈해 깨지므로, 칩 단위 래핑이 필요할 때 사용)
// ════════════════════════════════════════════════════════════════════════════
struct FlowLayout: Layout {
    var spacing: CGFloat = 6      // 같은 줄 칩 사이 가로 간격
    var lineSpacing: CGFloat = 6  // 줄 사이 세로 간격

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0, y: CGFloat = 0, rowHeight: CGFloat = 0, maxX: CGFloat = 0
        for sub in subviews {
            let size = sub.sizeThatFits(.unspecified)
            if x > 0, x + size.width > maxWidth {
                x = 0; y += rowHeight + lineSpacing; rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
            maxX = max(maxX, x - spacing)
        }
        return CGSize(width: maxWidth.isFinite ? maxWidth : maxX, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) {
        var x: CGFloat = bounds.minX, y: CGFloat = bounds.minY, rowHeight: CGFloat = 0
        for sub in subviews {
            let size = sub.sizeThatFits(.unspecified)
            if x > bounds.minX, x + size.width > bounds.maxX {
                x = bounds.minX; y += rowHeight + lineSpacing; rowHeight = 0
            }
            sub.place(at: CGPoint(x: x, y: y), anchor: .topLeading, proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

/// 3게임 모두 행동력이 가득일 때만 뜨는 비상벨 — 흔들고 쉬고를 반복한다.
///
/// 계속 떠는 대신 **울림 0.56초 + 정지 1.84초** 로 끊는 건, 상시 진동이 시선을 붙잡아
/// 정작 아래 숫자를 못 읽게 만들기 때문이다. Android `AlarmBell()` 과 **같은 키프레임**이다
/// (0 → -15 → 15 → -12 → 12 → -7 → 7 → 0, 70 · 150 · 230 · 310 · 390 · 470 · 560ms, 이후 2.4초까지 정지).
///
/// 예전엔 `PhaseAnimator` 로 「각도 + 그 각도까지 가는 시간」을 나열했는데, 정지 구간(1.84초)을
/// 마지막 각도 0 에 붙여 둔 탓에 **마지막 흔들림에서 가운데로 돌아오는 데 1.84초가 걸렸다** — 종이 천천히
/// 미끄러지듯 멈췄다(2026-10-07 지적). 키프레임으로 바꿔 0.09초에 돌아오고, 그 뒤에 따로 멈춰 있는다.
private struct AlarmBell: View {
    var body: some View {
        KeyframeAnimator(initialValue: 0.0, repeating: true) { angle in
            Image(systemName: "bell.badge.fill")
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(Color(hex: 0xFFD0021B))
                .rotationEffect(.degrees(angle), anchor: .top)
        } keyframes: { _ in
            KeyframeTrack {
                LinearKeyframe(-15.0, duration: 0.07)
                LinearKeyframe(15.0, duration: 0.08)
                LinearKeyframe(-12.0, duration: 0.08)
                LinearKeyframe(12.0, duration: 0.08)
                LinearKeyframe(-7.0, duration: 0.08)
                LinearKeyframe(7.0, duration: 0.08)
                LinearKeyframe(0.0, duration: 0.09)   // 가운데로 — Android 와 같이 바로 돌아온다
                LinearKeyframe(0.0, duration: 1.84)   // 나머지는 정지
            }
        }
        .accessibilityLabel("3게임 모두 행동력이 가득 찼어요")
    }
}
