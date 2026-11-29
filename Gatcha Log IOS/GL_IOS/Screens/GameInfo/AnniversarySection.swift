import SwiftUI
import Shared

/// 게임 주년 — 지원 게임의 다가오는 주년(임박 순, 회차 + D-day). Compose AnniversaryContent 대응.
/// 게임 일정 상세 페이지의 '주년' 탭 본문(제목은 탭이 대신하므로 여기선 목록만).
/// 27.60.0 시안 D — 위에 연간 다이얼, 아래 「주년 목록」(뱃지 줄). Android 와 같은 값.
struct AnniversaryContent: View {
    var body: some View {
        let now = nowMs()
        let list = GameAnniversary.shared.upcoming(nowMillis: now)
        // 목록이 비면 다이얼도 nil 이다.
        if let dial = GameAnniversary.shared.dial(items: list, nowMillis: now) {
            // 카드 없이 화면 폭 섹션(10/1) — 좌우 20 · 아래 20, 줄 사이는 헤어라인. 위 여백은 탭 아래 22 가 준다.
            // 27.60.0 시안 D — 다이얼 → 「주년 목록」(위 18). 아래 20 은 마지막 줄 아래 12 + 섹션 8.
            VStack(alignment: .leading, spacing: 0) {
                AnniversaryDialView(dial: dial)
                // 제목 → 첫 줄 간격은 줄의 위 12 가 준다.
                GldsSection("주년 목록", top: 18, bottom: 8, titleGap: 0) {
                    VStack(spacing: 0) {
                        ForEach(Array(list.enumerated()), id: \.offset) { i, a in
                            // 헤어라인은 게임명 시작선(태그 40 + 10)부터.
                            if i > 0 { GldsHairline().padding(.leading, 50) }
                            AnniversaryRow(a: a)
                        }
                    }
                }
            }
        } else {
            Text("예정된 주년이 없어요.")
                .font(.pretendard(size: 13)).foregroundStyle(GLGColor.textSecondary)
                .frame(maxWidth: .infinity, alignment: .center).padding(.top, 40)
        }
    }
}

private struct AnniversaryRow: View {
    let a: AnniversaryInfo
    @Environment(\.glgAccent) private var accent

    var body: some View {
        let isToday = a.daysUntil == 0
        HStack(alignment: .top, spacing: 0) {
            GLGGameTag(game: a.game.displayName, size: .medium)
            VStack(alignment: .leading, spacing: 6) {
                // 이름은 shortName 으로 — 다른 섹션은 전부 shortName 인데 여기만 displayName 이었다.
                Text(a.game.shortName).font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary).lineLimit(1)
                // 회차만 있으면 어느 날짜 기준인지 알 수 없다 — 근거가 되는 출시일을 함께 둔다. (11 → 13, 10/1)
                // 27.60.0 — 회차 · 출시일 · 임박을 뱃지로. 당일은 회차 뱃지 대신 「오늘 N주년이에요」.
                FlowLayout(spacing: 6, lineSpacing: 6) {
                    if !isToday { GldsBadge(label: "\(a.ordinal)주년") }
                    GldsBadge(label: "\(a.launchLabel) 출시")
                    if isToday {
                        GldsBadge(label: "오늘 \(a.ordinal)주년이에요", tone: .accent)
                    } else if a.isSoon {
                        GldsBadge(label: "주년이 얼마 남지 않았어요", tone: .accent)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 10)
            VStack(alignment: .trailing, spacing: 2) {
                Text(isToday ? "오늘" : "D-\(a.daysUntil)")
                    .font(.pretendard(size: 15, weight: .bold))
                    .foregroundStyle(a.isSoon ? accent.deep : GLGColor.textPrimary)
                Text(a.nextLabel).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary)
            }
            .fixedSize()
            .padding(.leading, 12)
        }
        .padding(.vertical, 12)
    }
}

/// 연간 다이얼 — 1월 1일 12시 방향, 시계 방향으로 해 안 일수 / 365. 높이 316 · 원 중심 위 158 · 반지름 112(Android 와 같다).
private struct AnniversaryDialView: View {
    let dial: AnniversaryDial
    @Environment(\.glgAccent) private var accent

    var body: some View {
        let next = dial.next
        ZStack {
            Canvas { ctx, size in
                let c = CGPoint(x: size.width / 2, y: 158)
                let r: CGFloat = 112
                func pt(_ pos: CGFloat, _ radius: CGFloat) -> CGPoint {
                    let a = pos / 365 * 2 * .pi - .pi / 2
                    return CGPoint(x: c.x + radius * cos(a), y: c.y + radius * sin(a))
                }
                func disc(_ p: CGPoint, _ radius: CGFloat) -> Path {
                    Path(ellipseIn: CGRect(x: p.x - radius, y: p.y - radius, width: radius * 2, height: radius * 2))
                }
                ctx.stroke(disc(c, r), with: .color(Color(hex: 0xFFF2F4F6)), lineWidth: 18)
                if dial.arcDays > 0 {
                    let start = Double(dial.todayPos) / 365 * 360 - 90
                    var arc = Path()
                    // SwiftUI 좌표(아래로 +y)에서는 clockwise: false 가 화면상 시계 방향이다.
                    arc.addArc(center: c, radius: r, startAngle: .degrees(start),
                               endAngle: .degrees(start + Double(dial.arcDays) / 365 * 360), clockwise: false)
                    ctx.stroke(arc, with: .color(accent.primary.opacity(0.28)), style: StrokeStyle(lineWidth: 18, lineCap: .round))
                }
                for (i, d) in GameAnniversary.shared.dialMonthStarts.enumerated() {
                    let day = CGFloat(d.intValue)
                    var tick = Path()
                    tick.move(to: pt(day, r - 9))
                    tick.addLine(to: pt(day, r + 9))
                    ctx.stroke(tick, with: .color(.white), lineWidth: 2)
                    ctx.draw(Text("\(i + 1)월").font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary),
                             at: pt(day + 15, r + 27), anchor: .center)
                }
                // 점 테두리(2.5 · 2)는 바깥 흰 원으로 — SVG stroke 처럼 반지름 경계에 반씩 걸친다.
                for m in dial.markers {
                    let p = pt(CGFloat(m.pos), r)
                    ctx.fill(disc(p, 8.25), with: .color(.white))
                    ctx.fill(disc(p, 5.75), with: .color(Color(argb64: m.game.color)))
                }
                let t = pt(CGFloat(dial.todayPos), r)
                ctx.fill(disc(t, 6), with: .color(.white))
                ctx.fill(disc(t, 4), with: .color(GLGColor.textPrimary))
            }
            // 링 가운데 — 원 중심(위 158)이 영역(316)의 가운데라 ZStack 가운데 정렬과 같다.
            VStack(spacing: 0) {
                Text("다음 주년").font(.pretendard(size: 13, weight: .bold)).foregroundStyle(GLGColor.textSecondary)
                Text(next.daysUntil == 0 ? "오늘" : "D-\(next.daysUntil)")
                    .font(.pretendard(size: 32, weight: .bold)).foregroundStyle(accent.deep).padding(.top, 6)
                Text("\(next.game.shortName) \(next.ordinal)주년")
                    .font(.pretendard(size: 14, weight: .bold)).foregroundStyle(GLGColor.textPrimary).padding(.top, 8)
                Text(next.nextFullLabel).font(.pretendard(size: 12)).foregroundStyle(GLGColor.textSecondary).padding(.top, 2)
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: 316)
        .padding(.horizontal, 20)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(dial.a11yLabel)
    }
}
