package com.kkaeum.alarm.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kkaeum.alarm.AlarmScheduler

@Composable
fun SettingsSheet(panel: SettingsPanel, state: AppState, onDismiss: () -> Unit) {
    when (panel) {
        SettingsPanel.Permissions -> WakeSheet("PERMISSIONS", "알람 권한 점검", onDismiss) {
            PermissionsPanel(state)
        }

        SettingsPanel.Groups -> WakeSheet("ALARM GROUP", "알람 그룹으로 묶기", onDismiss) {
            GroupsPanel(state, onDismiss)
        }

        SettingsPanel.Problems -> WakeSheet("SAVED PROBLEMS", "저장된 문제 모아보기", onDismiss, limitHeight = true) {
            SavedProblemsPanel(state)
        }

        SettingsPanel.Upload -> WakeSheet("SHARE", "공유할 문제 고르기", onDismiss, limitHeight = true) {
            UploadPanel(state, onDismiss)
        }

        SettingsPanel.Shared -> WakeSheet("SHARED PROBLEMS", "공유된 문제 모두 보기", onDismiss, limitHeight = true) {
            SharedProblemsPanel(state)
        }
    }
}

@Composable
private fun GroupsPanel(state: AppState, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<Int>() }

    WText(
        "함께 켜고 끌 알람을 골라 그룹을 만들어요. 예) 평일 출근, 주말 늦잠", 12,
        color = WakeColors.Subtle, lineHeight = 20.sp
    )

    OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(20) },
        modifier = Modifier
            .padding(top = 16.dp)
            .fillMaxWidth(),
        singleLine = true,
        placeholder = { WText("그룹 이름", 13, color = WakeColors.Muted) },
        shape = RoundedCornerShape(16.dp),
        colors = fieldColors()
    )

    Column(Modifier.padding(top = 12.dp)) {
        if (state.alarms.isEmpty()) {
            WText("먼저 알람을 추가해 주세요", 13, color = WakeColors.Subtle)
        }
        state.alarms.sortedWith(compareBy({ it.hour }, { it.minute })).forEach { alarm ->
            val checked = alarm.id in selected
            Row(
                Modifier
                    .bouncyClickable(shape = RoundedCornerShape(12.dp)) { if (checked) selected.remove(alarm.id) else selected.add(alarm.id) }
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { if (checked) selected.remove(alarm.id) else selected.add(alarm.id) },
                    colors = CheckboxDefaults.colors(checkedColor = WakeColors.Green)
                )
                WText(
                    "${AlarmScheduler.formatAmPm(alarm.hour, alarm.minute)} · ${alarm.label}", 13,
                    weight = FontWeight.SemiBold
                )
            }
        }
    }

    BigButton(
        text = "그룹 만들기",
        enabled = name.isNotBlank() && selected.isNotEmpty(),
        modifier = Modifier.padding(top = 16.dp),
        onClick = {
            state.addGroup(name.trim(), selected.toList())
            onDone()
        }
    )

    if (state.groups.isNotEmpty()) {
        WText(
            "만들어 둔 그룹", 12, color = WakeColors.Muted,
            weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
        )
        state.groups.forEach { group ->
            WText(
                "${group.name} · ${group.alarmIds.size}개 알람", 13,
                weight = FontWeight.ExtraBold, modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun SavedProblemsPanel(state: AppState) {
    val wrong = state.wrongProblems()

    if (state.questions.isEmpty() && wrong.isEmpty()) {
        WText(
            "아직 저장된 문제가 없어요. 카메라로 문제를 등록하거나, 연습 중 틀린 문제가 여기에 모여요.", 13,
            color = WakeColors.Subtle, lineHeight = 22.sp
        )
    }

    if (state.questions.isNotEmpty()) {
        WText(
            "내가 저장한 문제 ${state.questions.size}개", 12, color = WakeColors.Muted,
            weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp)
        )
        state.questions.forEach { question ->
            QuestionCard(
                question = question,
                onSetAnswer = { state.setQuestionAnswer(question.id, it) },
                onDelete = { state.deleteQuestion(question.id) },
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }
    }

    if (wrong.isNotEmpty()) {
        WText(
            "틀렸던 영어 문제", 12, color = WakeColors.Muted,
            weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 10.dp)
        )
        wrong.forEach { problem ->
            Column(
                Modifier
                    .padding(bottom = 10.dp)
                    .fillMaxWidth()
                    .wakeCard(radius = 18.dp, border = WakeColors.Border)
                    .padding(16.dp)
            ) {
                WText("틀렸던 문제", 10, color = WakeColors.RedDark, weight = FontWeight.Bold)
                WText(
                    problem, 15, weight = FontWeight.ExtraBold,
                    lineHeight = 24.sp, modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}
