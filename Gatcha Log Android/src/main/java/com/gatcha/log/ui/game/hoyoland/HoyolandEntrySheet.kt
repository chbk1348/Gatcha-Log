package com.gatcha.log.ui.game.hoyoland

import com.gatcha.log.ui.components.GldsBottomSheet
import com.gatcha.log.ui.components.gldsToastObstacle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.data.HoyolandEntry
import com.gatcha.log.data.HoyolandEvent
import com.gatcha.log.ui.components.GldsButton
import com.gatcha.log.ui.components.GldsVariant
import com.gatcha.log.ui.theme.LocalAccent
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary

/**
 * 내 입장권 — **날짜마다 내 조를 정해 두는 시트.**
 *
 * 호요랜드는 표를 날짜별로 사고, 예매할 때 날짜 → 회차(조)를 고른다. 나흘 다 갈 수도 있고
 * 하루만 갈 수도 있으므로 **하루에 한 조**를 나흘 치 따로 들고 있는다([HoyolandEntry]).
 *
 * ## 왜 본문 섹션이 아니라 헤더 버튼 + 시트인가
 *
 * 고르는 일은 **표를 살 때 한 번**이고, 그 뒤로는 읽기만 한다(내 조 몇 시). 나흘 × 여섯 조가
 * 본문에 늘 펼쳐져 있으면 다 고른 사람에게는 스크롤을 먹는 격자일 뿐이다. 정해 둔 값은
 * 히어로의 「내 입장권」 한 줄이 답하고, 고치러 들어오는 자리만 헤더에 둔다.
 *
 * 조 편성([HoyolandEvent.entryGroups])이 비면 헤더 버튼부터 서지 않는다 — 조가 뭔지 모르는
 * 채로 고르게 할 수는 없다. 편성은 예매 안내와 함께 공개되므로 그 전에는 자리도 없는 게 맞다.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HoyolandEntrySheet(
    e: HoyolandEvent,
    entry: HoyolandEntry,
    onPick: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ymds = e.dayYmds
    GldsBottomSheet(
        onDismiss = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        // 시트는 별도 창 — 토스트도 이 창 위에 그린다(GLDS 2.1 토스트, 10/15).
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            // 본문만 스크롤한다 — 닫기는 **늘 아래에 보인다**([HoyolandGuideSheet] 와 같은 규칙).
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            ) {
                // 제목 줄 32 — 위 12 는 시트 틀(GldsBottomSheet)이 둔다(11/30, 필터 시트와 같은 값).
                Box(Modifier.height(32.dp), contentAlignment = Alignment.CenterStart) {
                    Text("내 입장권", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)   // 시트 제목 17 Bold · 좌우 20(11/30)
                }
                Spacer(Modifier.height(4.dp))
                // 안내 한 줄(시안 S3, 11/30) — 몇 날 골랐는지는 날짜 줄마다 칸 색이 말한다.
                Text("가는 날의 입장 조를 골라요 · 다시 누르면 해제", fontSize = 12.sp, color = TextSecondary)
                // 날짜 줄 사이 16 · 구분선 없음(시안 S3).
                ymds.forEachIndexed { i, ymd ->
                    Spacer(Modifier.height(16.dp))
                    HoyolandEntryDayRow(e, entry, ymd, dayOrdinal = i + 1) { group -> onPick(ymd, group) }
                }
                Spacer(Modifier.height(12.dp))
            }
            GldsButton(
                "닫기", onClick = onDismiss,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp).fillMaxWidth().gldsToastObstacle(),
                variant = GldsVariant.Secondary,
            )
        }
    }
}

/**
 * 하루 한 줄 — 날짜 줄 + 조 칸(시안 S3, 11/30). iOS `entryDayRow` 와 같은 값.
 *
 * 날짜 줄: 날짜 14 Bold + 「N일차」 12 #6C727A(안 고른 날은 「· 안 가요」가 붙는다).
 * 조 칸: 3열 · 사이 6 · 칸 48 · 반경 12. 안 고름 = 흰 면 + 안쪽 1 #E3E5EA, 고름 = 강조색 12% 면 + 짙은 강조색 글자(테두리 없음).
 * 조 이름 14 Bold · 시각 「10:00 입장」 12. **누른 칸을 다시 누르면 해제**된다(= 안 가는 날) —
 * "안 감" 칸을 따로 두지 않는다. 안 가는 날이 기본값이라 굳이 고를 이유가 없다.
 */
@Composable
private fun HoyolandEntryDayRow(
    e: HoyolandEvent,
    entry: HoyolandEntry,
    ymd: String,
    dayOrdinal: Int,
    onPick: (String) -> Unit,
) {
    val accent = LocalAccent.current
    // 고른 칸 글자 — 강조색 12% 면 대비 4.5 를 맞춘 짙은 강조색(11/30 결정, 공용 계산).
    val onText = com.gatcha.log.ui.game.hoyoReadable(accent, face = 0.12)
    val mine = entry.groupOn(ymd)
    val going = mine.isNotBlank()
    val cellShape = RoundedCornerShape(12.dp)

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(e.dayTabLabel(ymd), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.alignByBaseline())
            Spacer(Modifier.width(8.dp))
            Text(
                if (going) "${dayOrdinal}일차" else "${dayOrdinal}일차 · 안 가요",
                fontSize = 12.sp, color = TextSecondary, modifier = Modifier.alignByBaseline(),
            )
        }
        Spacer(Modifier.height(10.dp))
        e.entryGroups.chunked(3).forEachIndexed { r, row ->
            if (r > 0) Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { g ->
                    val on = g.name == mine
                    Column(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(cellShape)
                            .then(
                                if (on) Modifier.background(accent.copy(alpha = 0.12f))
                                else Modifier.background(Color.White).border(1.dp, EntryCellLine, cellShape)
                            )
                            // 선택 상태를 읽어 준다(접근성 selected, 11/30 QA) — 다시 누르면 해제.
                            .selectable(selected = on) { onPick(g.name) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        Text("${g.name}조", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) onText else TextPrimary, maxLines = 1)
                        // 고르기 **전에** 시각이 보여야 무엇을 고르는지 안다 — 조 이름만으로는 A 와 C 의 차이가 안 보인다.
                        if (g.time.isNotBlank()) {
                            Text("${g.time} 입장", fontSize = 12.sp, color = if (on) onText else TextSecondary, maxLines = 1)
                        }
                    }
                }
                // 마지막 줄이 3칸에 못 미치면 빈 자리로 채워 칸 폭을 맞춘다.
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 조 칸 안쪽 선 — 시안 S3 의 #E3E5EA(칩 테두리와 같은 값). */
private val EntryCellLine = Color(0xFFE3E5EA)
