package com.gatcha.log.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 시트 손잡이 — 칩 테두리와 같은 회색. */
private val GldsSheetGrab = Color(0xFFE3E5EA)

/**
 * GLDS 바텀시트 틀(11/30 통일, 보유 캐릭터 필터 시트 B 의 껍데기를 옮겼다) — 흰 면 · 위 반경 24 · 손잡이 36×4 #E3E5EA(위 8 · 아래 4).
 * 시트는 별도 창이라 토스트 층([GldsToastLayer])과 밝은 시스템 바([LightSystemBarsInWindow])를 함께 깐다. 내용은 호출부가 그린다.
 * 본문 위 12 는 틀이 둔다(11/30) — 제목이 있으면 호출부가 제목 줄 32 를 세운다(필터 시트와 같은 값).
 * 손잡이는 읽기 도구에서 「시트 닫기」로 읽히고 닫기 동작을 갖는다.
 * iOS 는 시스템 시트를 그대로 쓴다(Android 만의 틀).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GldsBottomSheet(
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                Modifier
                    .semantics {
                        contentDescription = "시트 닫기"
                        // TalkBack 두 번 탭(onClick)과 닫기 동작(dismiss) 모두 시트를 내린다.
                        onClick(label = "닫기") { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }; true }
                        dismiss { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }; true }
                    }
                    .padding(top = 8.dp, bottom = 4.dp).size(36.dp, 4.dp).background(GldsSheetGrab, RoundedCornerShape(2.dp)),
            )
        },
        contentWindowInsets = contentWindowInsets,
    ) {
        GldsToastLayer {
            LightSystemBarsInWindow()
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}
