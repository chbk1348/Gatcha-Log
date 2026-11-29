package com.gatcha.log.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.data.AnniversaryDial
import com.gatcha.log.data.AnniversaryInfo
import com.gatcha.log.data.DateUtil
import com.gatcha.log.data.GameAnniversary
import com.gatcha.log.ui.components.GameTagSize
import com.gatcha.log.ui.components.GldsBadge
import com.gatcha.log.ui.components.GldsBadgeTone
import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.ui.components.GldsSection
import com.gatcha.log.ui.components.GlgGameTag
import com.gatcha.log.ui.theme.LocalAccent
import com.gatcha.log.ui.theme.LocalAccentDeep
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary
import com.gatcha.log.ui.theme.toColor
import com.gatcha.log.util.currentTimeMillis
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 게임 주년 — 지원 게임의 다가오는 주년을 임박 순으로 표시(회차 + D-day).
 * 게임 일정 상세 페이지의 '주년' 탭 본문(제목은 탭이 대신하므로 여기선 목록만).
 * 27.60.0 시안 D — 위에 연간 다이얼, 아래 「주년 목록」(뱃지 줄). iOS AnniversaryContent 와 같은 값.
 */
@Composable
fun AnniversaryContent() {
    val now = currentTimeMillis()
    // 오늘 날짜를 키로 — 키가 없으면 자정을 넘겨 다시 그려도 어제 D-day 가 남았다.
    val today = DateUtil.dayKey(now)
    val items = remember(today) { GameAnniversary.upcoming(now) }
    val dial = remember(today) { GameAnniversary.dial(items, now) }
    if (dial == null) {   // 목록이 비면 다이얼도 null 이다.
        // 뷰포트 좌우 16 을 걷었으니 가운데로(iOS 와 같다, 10/1).
        Text("예정된 주년이 없어요.", fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 40.dp))
        return
    }
    // 카드 없이 화면 폭 섹션(10/1) — 좌우 20 · 아래 20, 줄 사이는 헤어라인. 위 여백은 탭 아래 22 가 준다.
    // 27.60.0 시안 D — 다이얼 → 「주년 목록」(위 18). 아래 20 은 마지막 줄 아래 12 + 섹션 8.
    Column(Modifier.fillMaxWidth()) {
        AnniversaryDialView(dial)
        // 제목 → 첫 줄 간격은 줄의 위 12 가 준다.
        GldsSection(title = "주년 목록", top = 18.dp, bottom = 8.dp, titleGap = 0.dp) {
            items.forEachIndexed { i, a ->
                // 헤어라인은 게임명 시작선(태그 40 + 10)부터.
                if (i > 0) GldsHairline(Modifier.padding(start = 50.dp))
                AnniversaryRow(a)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnniversaryRow(a: AnniversaryInfo) {
    val deep = LocalAccentDeep.current
    val isToday = a.daysUntil == 0
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        GlgGameTag(a.game.displayName, size = GameTagSize.Medium)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            // 이름은 shortName 으로 — 다른 섹션은 전부 shortName 인데 여기만 displayName 이었다.
            Text(a.game.shortName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            // 회차만 있으면 어느 날짜 기준인지 알 수 없다 — 근거가 되는 출시일을 함께 둔다. (11 → 13, 10/1)
            // 27.60.0 — 회차 · 출시일 · 임박을 뱃지로. 당일은 회차 뱃지 대신 「오늘 N주년이에요」.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!isToday) GldsBadge("${a.ordinal}주년")
                GldsBadge("${a.launchLabel} 출시")
                if (isToday) GldsBadge("오늘 ${a.ordinal}주년이에요", tone = GldsBadgeTone.Accent)
                else if (a.isSoon) GldsBadge("주년이 얼마 남지 않았어요", tone = GldsBadgeTone.Accent)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (isToday) "오늘" else "D-${a.daysUntil}", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = if (a.isSoon) deep else TextPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(a.nextLabel, fontSize = 12.sp, color = TextSecondary)
        }
    }
}

/** 연간 다이얼 — 1월 1일 12시 방향, 시계 방향으로 해 안 일수 / 365. 높이 316 · 원 중심 위 158 · 반지름 112(iOS 와 같다). */
@Composable
private fun AnniversaryDialView(dial: AnniversaryDial) {
    val accent = LocalAccent.current
    val deep = LocalAccentDeep.current
    val measurer = rememberTextMeasurer()
    val monthStyle = LocalTextStyle.current.merge(TextStyle(fontSize = 12.sp, color = TextSecondary))
    val next = dial.next
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(316.dp)
            .clearAndSetSemantics { contentDescription = dial.a11yLabel },   // 가운데 글자까지 라벨에 담아 한 번만 읽는다(iOS .ignore 와 같다).
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val c = Offset(size.width / 2, 158.dp.toPx())
            val r = 112.dp.toPx()
            fun pt(pos: Float, radius: Float): Offset {
                val a = (pos / 365f * 2 * PI - PI / 2).toFloat()
                return Offset(c.x + radius * cos(a), c.y + radius * sin(a))
            }
            val ring = 18.dp.toPx()
            drawCircle(Color(0xFFF2F4F6), radius = r, center = c, style = Stroke(ring))
            if (dial.arcDays > 0) {
                drawArc(
                    accent.copy(alpha = 0.28f), startAngle = dial.todayPos / 365f * 360f - 90f, sweepAngle = dial.arcDays / 365f * 360f,
                    useCenter = false, topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r), style = Stroke(ring, cap = StrokeCap.Round),
                )
            }
            GameAnniversary.dialMonthStarts.forEachIndexed { i, d ->
                drawLine(Color.White, pt(d.toFloat(), r - 9.dp.toPx()), pt(d.toFloat(), r + 9.dp.toPx()), strokeWidth = 2.dp.toPx())
                val label = measurer.measure("${i + 1}월", monthStyle)
                val p = pt(d + 15f, r + 27.dp.toPx())
                drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y - label.size.height / 2f))
            }
            // 점 테두리(2.5 · 2)는 바깥 흰 원으로 — SVG stroke 처럼 반지름 경계에 반씩 걸친다.
            dial.markers.forEach { m ->
                val p = pt(m.pos.toFloat(), r)
                drawCircle(Color.White, radius = 8.25.dp.toPx(), center = p)
                drawCircle(m.game.color.toColor(), radius = 5.75.dp.toPx(), center = p)
            }
            val t = pt(dial.todayPos.toFloat(), r)
            drawCircle(Color.White, radius = 6.dp.toPx(), center = t)
            drawCircle(TextPrimary, radius = 4.dp.toPx(), center = t)
        }
        // 링 가운데 — 원 중심(위 158)이 영역(316)의 가운데라 Box 가운데 정렬과 같다.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("다음 주년", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            Text(if (next.daysUntil == 0) "오늘" else "D-${next.daysUntil}", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = deep)
            Spacer(Modifier.height(8.dp))
            Text("${next.game.shortName} ${next.ordinal}주년", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(next.nextFullLabel, fontSize = 12.sp, color = TextSecondary)
        }
    }
}
