package com.kkaeum.alarm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kkaeum.alarm.AlarmItem
import com.kkaeum.alarm.AlarmScheduler
import com.kkaeum.alarm.Difficulty

@Composable
fun AddAlarmDialog(
    nextId: Int,
    onDismiss: () -> Unit,
    onSave: (AlarmItem) -> Unit
) {
    val context = LocalContext.current
    var hour by remember { mutableStateOf(7) }
    var minute by remember { mutableStateOf(0) }
    var label by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(AlarmScheduler.DAY_ORDER.toSet()) }
    var difficulty by remember { mutableStateOf(Difficulty.NORMAL) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier
                .padding(20.dp)
                .popIn()
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            WText("새 알람", 20, weight = FontWeight.ExtraBold)

            var pickingTime by remember { mutableStateOf(false) }
            if (pickingTime) {
                WakeTimePickerDialog(hour, minute, onDismiss = { pickingTime = false }) { h, m ->
                    hour = h; minute = m
                }
            }

            Box(
                Modifier
                    .padding(top = 20.dp)
                    .bouncyClickable(shape = RoundedCornerShape(16.dp)) { pickingTime = true }
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(WakeColors.Ivory)
                    .border(1.dp, Color(0xFFE2DDD3), RoundedCornerShape(16.dp))
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                WText(
                    AlarmScheduler.formatAmPm(hour, minute), 28,
                    color = WakeColors.Deep, weight = FontWeight.ExtraBold, letterSpacing = (-1.5).sp
                )
            }

            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(20) },
                modifier = Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth(),
                singleLine = true,
                placeholder = { WText("알람 이름 (예: 상쾌한 아침)", 13, color = WakeColors.Muted) },
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors()
            )

            Row(
                Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AlarmScheduler.DAY_ORDER.forEachIndexed { index, day ->
                    val on = day in days
                    Box(
                        Modifier
                            .bouncyClickable(shape = RoundedCornerShape(12.dp)) {
                                val updated = if (on) days - day else days + day
                                if (updated.isNotEmpty()) days = updated
                            }
                            .boing(on, peak = 1.1f)
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) WakeColors.Mint else WakeColors.Ivory)
                            .border(1.dp, if (on) WakeColors.Green else WakeColors.Border, RoundedCornerShape(12.dp))
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        WText(
                            AlarmScheduler.DAY_LABELS[index], 12, weight = FontWeight.ExtraBold,
                            color = if (on) Color(0xFF117C59) else WakeColors.Subtle
                        )
                    }
                }
            }

            Row(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Difficulty.entries.forEach { level ->
                    val on = difficulty == level
                    Box(
                        Modifier
                            .bouncyClickable(shape = RoundedCornerShape(12.dp)) { difficulty = level }
                            .boing(on, peak = 1.08f)
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) WakeColors.Mint else WakeColors.Ivory)
                            .border(1.dp, if (on) WakeColors.Green else WakeColors.Border, RoundedCornerShape(12.dp))
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        WText(
                            level.summary, 11, weight = FontWeight.ExtraBold,
                            color = if (on) Color(0xFF117C59) else WakeColors.Subtle
                        )
                    }
                }
            }

            Row(
                Modifier
                    .padding(top = 24.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .bouncyClickable(shape = RoundedCornerShape(16.dp), onClick = onDismiss)
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF1F0F4))
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center
                ) {
                    WText("취소", 14, color = Color(0xFF6F6A78), weight = FontWeight.ExtraBold)
                }
                BigButton(
                    text = "저장",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onSave(
                            AlarmItem(
                                id = nextId,
                                hour = hour,
                                minute = minute,
                                enabled = true,
                                days = days,
                                label = label.trim().ifBlank { "알람" },
                                difficulty = difficulty,
                                volume = 70
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
fun DeleteAlarmDialog(alarm: AlarmItem, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier
                .popIn()
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .padding(24.dp)
        ) {
            WText("알람을 삭제할까요?", 18, weight = FontWeight.ExtraBold)
            WText(
                "${AlarmScheduler.formatAmPm(alarm.hour, alarm.minute)} · ${AlarmScheduler.displayName(alarm.label)}이 사라져요.", 13,
                color = WakeColors.Subtle, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp)
            )
            Row(
                Modifier
                    .padding(top = 24.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .bouncyClickable(shape = RoundedCornerShape(14.dp), onClick = onCancel)
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF1F0F4))
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    WText("취소", 14, color = Color(0xFF6F6A78), weight = FontWeight.ExtraBold)
                }
                BigButton("삭제", onConfirm, Modifier.weight(1f), color = WakeColors.Red)
            }
        }
    }
}
