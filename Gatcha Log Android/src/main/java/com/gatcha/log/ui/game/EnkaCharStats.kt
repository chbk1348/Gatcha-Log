// 캐릭터 상세의 섹션 틀과 스탯 탭 — 섹션 머리(제목 + 보조)와 스탯 줄 목록.
// EnkaCharSection.kt 에서 그리는 코드만 옮겼다(27.52.0).
package com.gatcha.log.ui.game

import com.gatcha.log.ui.components.GldsSection
import com.gatcha.log.ui.components.GldsHairline
import com.gatcha.log.ui.components.GldsBadge
import com.gatcha.log.data.api.groupStats
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.data.api.ArtifactScoring
import com.gatcha.log.data.api.EnkaStatLine
import com.gatcha.log.data.api.StatTok
import com.gatcha.log.ui.theme.TextPrimary
import com.gatcha.log.ui.theme.TextSecondary

// ═══════════════════════════════════════════════════════════════════ 상세 B안 탭 본문(11/30)
//
// 섹션 머리는 제목 17 Bold + 오른쪽 보조 12 #6C727A. 번호 배지는 탭으로 나뉘며 걷었다.

/**
 * 캐릭터 상세 섹션 — 카드 없이 화면 폭, 좌우 20 · 위 22 · 아래 20(10/1). 탭 아래 첫 섹션은 [top] 20.
 * 게임정보 첫 화면 GiSection 과 같은 규격이다(그쪽은 파일 전용이라 여기 따로 둔다). 섹션 사이는 [GiBand].
 */
@Composable
internal fun EnkaPageSection(top: Dp = 22.dp, content: @Composable ColumnScope.() -> Unit) = GldsSection(top = top, content = content)

/** 섹션 머리 — 제목 17 Bold + 오른쪽 보조 12 #6C727A(한 줄 말줄임) · 아래 14. iOS `sectionHead` 와 같은 값. */
@Composable
internal fun SectionHead(title: String, sub: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.alignByBaseline())
        if (!sub.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                sub, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End, modifier = Modifier.weight(1f).alignByBaseline(),
            )
        }
    }
}

/**
 * 스탯 탭 — **한 줄에 하나**, [groupStats] 묶음(치명 → 기본 → 그 외).
 * 묶음 머리 13 Bold #6C727A(첫 묶음 위 0, 이후 위 16 · 아래 4) · 줄 라벨 14 · 값 15 Bold · 줄 위아래 12.
 * 유효옵션은 빨강 대신 값 앞 6 에 GLDS 뱃지 「유효」(11/30). 빈 [keySet](젠레스 · 판정 불가)이면 뱃지 · 범례 없음.
 */
@Composable
internal fun StatList(stats: List<EnkaStatLine>, keySet: Set<StatTok>) {
    if (stats.isEmpty()) {
        EmptyEquipNote("스탯 정보가 없어요")
        return
    }
    Column {
        groupStats(stats).forEachIndexed { gi, (group, lines) ->
            Text(
                group.label,
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary,
                modifier = Modifier.padding(top = if (gi > 0) 16.dp else 0.dp, bottom = 4.dp),
            )
            lines.forEachIndexed { li, line ->
                val key = ArtifactScoring.isEffective(keySet, line.label)
                if (li > 0) GldsHairline()
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(line.label, fontSize = 14.sp, color = TextPrimary, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    if (key) {
                        GldsBadge("유효")
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(line.value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
                }
            }
        }
        if (keySet.isNotEmpty()) {
            Text("유효 = 이 캐릭터에게 맞는 옵션", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
