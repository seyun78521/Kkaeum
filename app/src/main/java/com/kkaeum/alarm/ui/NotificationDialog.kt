package com.kkaeum.alarm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kkaeum.alarm.AlarmScheduler

@Composable
fun NotificationDialog(state: AppState, onDismiss: () -> Unit) {
    val upcoming = state.alarms
        .filter { it.enabled }
        .mapNotNull { alarm ->
            AlarmScheduler.nextTrigger(alarm, state.now)?.let { alarm to it.timeInMillis }
        }
        .filter { it.second - state.now <= 24L * 60 * 60 * 1000 }
        .sortedBy { it.second }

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
                .padding(20.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WText("알림", 18, weight = FontWeight.ExtraBold)
                Box(Modifier.bouncyClickable(onClick = onDismiss)) {
                    WIcon(IconName.Close, 20.dp, Color(0xFF7E7987))
                }
            }

            WText(
                "24시간 안에 울릴 알람", 12, color = WakeColors.Muted,
                weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp)
            )
            if (upcoming.isEmpty()) {
                WText("24시간 안에 울릴 알람이 없어요", 13, color = WakeColors.Subtle)
            }
            upcoming.forEach { (alarm, millis) ->
                val minutes = ((millis - state.now) / 60000).toInt().coerceAtLeast(1)
                val remain = if (minutes >= 60) "${minutes / 60}시간 ${minutes % 60}분 후" else "${minutes}분 후"
                Row(
                    Modifier
                        .padding(bottom = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(WakeColors.MintSoft)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(IconName.Alarm, WakeColors.Mint, WakeColors.Green, size = 40.dp, iconSize = 19.dp, radius = 12.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(start = 12.dp)
                    ) {
                        WText(
                            "${AlarmScheduler.formatAmPm(alarm.hour, alarm.minute)} · ${alarm.label}", 13,
                            weight = FontWeight.ExtraBold
                        )
                        WText(remain, 11, color = WakeColors.Subtle, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            WText(
                "공유된 문제", 12, color = WakeColors.Muted,
                weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp)
            )
            if (state.sharedProblems.isEmpty()) {
                WText("아직 공유된 문제가 없어요", 13, color = WakeColors.Subtle)
            }
            state.sharedProblems.forEach { shared ->
                Column(
                    Modifier
                        .padding(bottom = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(WakeColors.IvoryMuted)
                        .padding(14.dp)
                ) {
                    WText(
                        "${shared.authorName} · ${shared.category} · ${shared.difficulty}", 10,
                        color = WakeColors.Green, weight = FontWeight.Bold
                    )
                    WText(
                        shared.problem, 14, weight = FontWeight.ExtraBold,
                        lineHeight = 22.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                    if (shared.sharedAt.isNotEmpty()) {
                        WText(shared.sharedAt, 10, color = WakeColors.Muted, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}
