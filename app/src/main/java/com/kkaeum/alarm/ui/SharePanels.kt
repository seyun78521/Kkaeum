package com.kkaeum.alarm.ui

import androidx.compose.ui.draw.alpha
import com.kkaeum.alarm.data.Question
import com.kkaeum.alarm.uploadBlockReason
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 서버(공유 문제)의 문제를 전부 보여 주는 화면. 여기서도 "내 문제로 저장"할 수 있다. */
@Composable
internal fun SharedProblemsPanel(state: AppState) {
    if (state.sharedProblems.isEmpty()) {
        WText(
            if (state.sharedLoadFailed) "공유 문제를 불러오지 못했어요. 인터넷 연결을 확인해 주세요."
            else "아직 공유된 문제가 없어요.",
            13, color = WakeColors.Subtle, lineHeight = 22.sp
        )
        return
    }
    WText(
        "최신순 · 전체 ${state.sharedProblems.size}개", 12, color = WakeColors.Muted,
        weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp)
    )
    state.sharedProblems.forEach { shared ->
        SharedProblemCard(
            shared = shared,
            isAlreadySaved = state.questions.any { it.questionText == shared.problem },
            onImport = { state.importSharedProblem(shared) },
            modifier = Modifier.padding(bottom = 12.dp)
        )
    }
}

/**
 * 내가 저장한 문제를 골라 서버(공유 문제)에 한꺼번에 올리는 화면.
 * 정상 등록된 문제(문제 + 보기 + 정답 + 해설)만 고를 수 있고, 이미 서버에 있는 문제는 표시해 준다.
 */
@Composable
internal fun UploadPanel(state: AppState, onDismiss: () -> Unit) {
    // 고를 수 있는 문제: 올릴 수 없는 이유가 없는 것
    val ready = state.questions.filter { it.uploadBlockReason() == null }
    val notReady = state.questions.filter { it.uploadBlockReason() != null }
    // 처음에는 아직 서버에 없는 문제만 골라 둔다
    var selected by remember { mutableStateOf(ready.filter { !state.isOnServer(it) }.map { it.id }.toSet()) }
    var uploading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    if (state.questions.isEmpty()) {
        WText("아직 저장된 문제가 없어요. 카메라로 문제를 먼저 등록해 주세요.", 13, color = WakeColors.Subtle, lineHeight = 22.sp)
        return
    }

    WText(
        "정답과 해설까지 등록된 문제만 공유할 수 있어요.\n이미 공유한 문제를 다시 올리면 최신 내용으로 바뀌어요.",
        12, color = WakeColors.Subtle, lineHeight = 19.sp
    )

    result?.let {
        WText(
            it, 13, color = if (it.contains("실패")) WakeColors.RedDark else WakeColors.GreenDark,
            weight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)
        )
    }

    BigButton(
        text = when {
            uploading -> "올리는 중..."
            selected.isEmpty() -> "올릴 문제를 골라 주세요"
            else -> "${selected.size}개 공유하기"
        },
        onClick = {
            uploading = true
            result = null
            val targets = ready.filter { it.id in selected }
            state.uploadQuestions(targets) { ok, failed ->
                uploading = false
                result = if (failed == 0) "${ok}개를 공유했어요!"
                else "${ok}개 성공, ${failed}개 실패했어요. 인터넷 연결을 확인하고 다시 시도해 주세요."
                if (failed == 0) selected = emptySet()
            }
        },
        enabled = !uploading && selected.isNotEmpty(),
        modifier = Modifier.padding(top = 16.dp)
    )

    if (ready.isNotEmpty()) {
        Row(
            Modifier
                .padding(top = 16.dp, bottom = 10.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WText("올릴 수 있는 문제 ${ready.size}개", 12, color = WakeColors.Muted, weight = FontWeight.SemiBold)
            val allOn = selected.size == ready.size
            WText(
                if (allOn) "모두 해제" else "모두 선택", 12, color = WakeColors.GreenDark, weight = FontWeight.Bold,
                modifier = Modifier.bouncyClickable(enabled = !uploading) {
                    selected = if (allOn) emptySet() else ready.map { it.id }.toSet()
                }
            )
        }
        ready.forEach { q ->
            UploadRow(
                question = q,
                checked = q.id in selected,
                enabled = !uploading,
                badge = if (state.isOnServer(q)) "공유됨" else null,
                onToggle = {
                    selected = if (q.id in selected) selected - q.id else selected + q.id
                }
            )
        }
    }

    if (notReady.isNotEmpty()) {
        WText(
            "아직 올릴 수 없는 문제 ${notReady.size}개", 12, color = WakeColors.Muted,
            weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp)
        )
        notReady.forEach { q ->
            UploadRow(question = q, checked = false, enabled = false, badge = q.uploadBlockReason(), onToggle = {})
        }
    }

}

@Composable
private fun UploadRow(
    question: Question,
    checked: Boolean,
    enabled: Boolean,
    badge: String?,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (checked) WakeColors.Mint else Color.White)
            .border(1.dp, if (checked) WakeColors.Green else WakeColors.Border, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onToggle)
            .alpha(if (enabled || checked) 1f else 0.6f)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (checked) WakeColors.Green else Color.White)
                .border(1.5.dp, if (checked) WakeColors.Green else WakeColors.Border, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) WIcon(IconName.Check, 14.dp, Color.White)
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            WText(question.questionText, 13, weight = FontWeight.Bold, lineHeight = 19.sp)
            Row(
                Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (question.correctAnswer.isNotBlank()) {
                    WText("정답 ${question.correctAnswer}", 11, color = WakeColors.GreenDark, weight = FontWeight.SemiBold)
                }
                if (badge != null) {
                    Pill(badge, WakeColors.IvoryMuted, WakeColors.Amber)
                }
            }
        }
    }
}
