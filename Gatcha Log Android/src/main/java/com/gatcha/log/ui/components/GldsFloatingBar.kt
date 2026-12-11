package com.gatcha.log.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gatcha.log.ui.theme.LocalAccentDeep
import com.gatcha.log.ui.theme.TextPrimary

// GLDS 회색 — 원 버튼 · 꺼진 알약 면과 꺼진 글자(가이드 토큰 값).
private val BarOffFill = Color(0xFFECEFF4)
private val BarOffInk = Color(0xFF4A5159)

/**
 * GLDS 떠 있는 바 — 높이 56 · 반경 28 · 헤더 면(그림자 6%) · 안쪽 왼쪽 20 / 오른쪽 12(27.60.0).
 * 호요랜드 상세 바와 굿즈 장바구니 바가 같이 쓴다. [onClick] 을 주면 바 전체가 눌린다(장바구니 바).
 *
 * 요소 사이 **보이는** 간격 6 은 나눠 든다 — 글 묶음 뒤 3 + 원 · 알약 누름 칸의 바깥 3([GldsFloatingBarIcon] · [GldsFloatingBarPill]).
 * 누름 칸이 보이는 원 · 알약보다 커서(42 × 48 · 높이 48) 간격을 행 배치로 주면 보이는 간격이 벌어진다.
 */
@Composable
fun GldsFloatingBar(
    onClick: (() -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
    text: @Composable ColumnScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
            .navigationBarsPadding()
            .padding(bottom = 8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                // 토스트의 가리는 것 — 바 면 자체(위 12 · 아래 여백은 빼고). 토스트는 이 바 위 12 에 선다(10/15).
                .gldsToastObstacle()
                .heightIn(min = 56.dp)   // 최소 높이 — 글자가 바보다 커지면 바도 커진다(글자는 앱 94% 고정)
                .glgHeaderSurface()
                .clip(RoundedCornerShape(50))   // 56 에서 28 — 바가 커져도 캡슐
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), content = text)
                Spacer(Modifier.width(3.dp))
                actions()
            }
            overlay()
        }
    }
}

/** 떠 있는 바 원 버튼 — 보이는 원 36(#ECEFF4 · 아이콘 18) · 누름 칸 42 × 48(원 가운데). */
@Composable
fun GldsFloatingBarIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier.size(width = 42.dp, height = 48.dp).clickable(press, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(BarOffFill).indication(press, LocalIndication.current),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * 떠 있는 바 주 버튼 — 알약(보이는 높이 36 · 반경 18 · 누름 높이 48) · 짙은 강조색 채움 흰 글자 · 아이콘 16 + 4 · 13 Bold.
 * 누를 수 없으면 #ECEFF4 면 · #4A5159 글자. 아이콘이 없으면 글자만. 왼쪽 3 은 바 요소 사이 간격 몫([GldsFloatingBar]).
 */
@Composable
fun GldsFloatingBarPill(icon: ImageVector?, label: String, enabled: Boolean, onClick: () -> Unit) {
    val fg = if (enabled) Color.White else BarOffInk
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier.padding(start = 3.dp).heightIn(min = 48.dp)
            .clickable(press, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(50))
                .background(if (enabled) LocalAccentDeep.current else BarOffFill)
                .indication(press, LocalIndication.current)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
        }
    }
}
