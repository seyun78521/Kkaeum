package com.kkaeum.alarm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 시트 전체 높이가 화면 높이에서 차지하는 비율 (0~1).
 * 메인 화면 머리글의 작은 글씨(날짜 / 두뇌 깨우기 / 나의 기상 리포트 / 나에게 맞는 깨움)까지 가리고
 * 위쪽에 얇게 메인 화면이 남는 정도다. 위가 더 보이게 하려면 줄이고, 더 높이려면 키운다.
 */
private const val SheetHeightFraction = 0.93f

/** 시트 맨 위의 손잡이(드래그 핸들)가 차지하는 높이. 시트 전체 높이 제한에서 뺀다. */
private val SheetHandleHeight = 48.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WakeSheet(
    eyebrow: String,
    title: String,
    onDismiss: () -> Unit,
    /** true 면 화면을 다 채우지 않고 화면 높이의 [SheetHeightFraction] 만큼 올라오는 고정 높이로 열린다 (넘치는 내용은 시트 안에서 스크롤) */
    limitHeight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val density = LocalDensity.current
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    val sheetHeight = with(density) { (windowHeightPx * SheetHeightFraction).toDp() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = WakeColors.Ivory
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                // 시트 자체가 아니라 안쪽 내용의 높이를 정한다 (시트는 계속 화면 아래에 붙어 있다).
                // 최대가 아니라 "고정" 높이라서, 내용이 늦게 채워져도 시트가 중간에 늘어나지 않는다.
                .then(
                    if (limitHeight) Modifier.height(sheetHeight - SheetHandleHeight)
                    else Modifier
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp)
        ) {
            WText(eyebrow, 11, color = WakeColors.Green, weight = FontWeight.Bold, letterSpacing = 1.2.sp)
            WText(
                title, 22, weight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp)
            )
            content()
        }
    }
}

@Composable
internal fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = WakeColors.Green
) {
    Box(
        modifier
            .bouncyClickable(shape = RoundedCornerShape(16.dp), enabled = enabled, onClick = onClick)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) color else Color(0xFFCFD8D3))
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        WText(text, 14, color = Color.White, weight = FontWeight.ExtraBold)
    }
}

@Composable
internal fun SmallButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .bouncyClickable(shape = RoundedCornerShape(12.dp), onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .background(WakeColors.Mint)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        WText(text, 12, color = WakeColors.GreenDark, weight = FontWeight.Bold)
    }
}
