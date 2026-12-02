package com.example.myalarm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myalarm.data.Question

/*
 * 알람이 울린 뒤 보이는 문제 풀이 화면 (화면만 그린다. 읽기/5초 대기/정오답 처리는 AlarmRingActivity 가 한다).
 * 흐름: 울림(밀어서 시작) → 문제 읽는 중 → 5초 안에 A/B/C 선택 → 정답이면 다음 문제 또는 알람 끄기 / 오답이면 계속 울리고 다음 문제
 * 오답일 때는 정답을 알려 주지 않는다. (같은 문제가 또 나와도 답을 외워 풀 수 없게 하려는 것이다)
 */

// 화면이 지금 어느 단계인지
enum class RingPhase { Ringing, Reading, Choosing, Wrong, Correct, Done, NoQuestion }

// 화면에 보여 줄 값들을 담는 상자. 값이 바뀌면 화면이 자동으로 다시 그려진다.
class RingQuizState {
    var phase by mutableStateOf(RingPhase.Ringing)
    var question by mutableStateOf<Question?>(null)   // 지금 푸는 문제
    var selected by mutableStateOf("")                // 마지막으로 고른 답 ("A"/"B"/"C", 안 골랐으면 "")
    var secondsLeft by mutableIntStateOf(0)           // 답을 고를 수 있는 남은 초
    var readFailed by mutableStateOf(false)           // 소리 읽기에 실패했는가
    var solvedCount by mutableIntStateOf(0)           // 지금까지 맞힌 문제 수
    var needCount by mutableIntStateOf(1)             // 알람을 끄려면 맞혀야 하는 문제 수
}

@Composable
fun RingQuizScreen(
    state: RingQuizState,
    heading: String,
    title: String,
    timeText: String,
    onSlideDone: () -> Unit,
    onChoose: (String) -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val q = state.question
    val phase = state.phase
    val needCount = state.needCount
    val canChoose = phase == RingPhase.Reading || phase == RingPhase.Choosing

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xE60B2119))
            // 어두운 바깥 영역을 눌러도 뒤 화면이 눌리지 않게 막는다
            .pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .padding(20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(28.dp)
        ) {
            IconBadge(
                icon = IconName.Alarm,
                background = WakeColors.Green,
                tint = Color.White,
                size = 44.dp
            )

            // 머리말: "ALARM MISSION · 1 / 3"
            val shown = (state.solvedCount + 1).coerceAtMost(needCount)
            WText(
                text = if (phase == RingPhase.Ringing || phase == RingPhase.NoQuestion) heading
                else "$heading · $shown / $needCount",
                size = 12,
                color = WakeColors.Green,
                weight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                modifier = Modifier.padding(top = 24.dp)
            )
            WText(title, 24, weight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))

            when (phase) {
                RingPhase.Ringing -> RingingPart(timeText, onSlideDone)

                RingPhase.NoQuestion -> {
                    Notice("정답이 입력된 문제가 없어요.\n문제 없이 알람을 끌 수 있어요.")
                    PrimaryButton("알람 끄기", onClose)
                }

                else -> if (q != null) {
                    // 문제 문장
                    Box(
                        Modifier
                            .padding(top = 20.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(WakeColors.IvoryMuted)
                            .padding(20.dp)
                    ) {
                        // 채점 전에는 문장을 숨기고 "Question"만 보여 준다. (소리로 듣고 풀게 하려는 것이다)
                        // 채점 후(정답/오답/완료)에 문장을 보여 준다. 소리 읽기에 실패했을 때는 풀 수 있게 바로 보여 준다.
                        val reveal = !canChoose || state.readFailed
                        WText(
                            if (reveal) q.questionText else "English Question",
                            18, weight = FontWeight.Bold, lineHeight = 26.sp,
                            color = if (reveal) WakeColors.Ink else Color(0xFF121A16)
                        )
                    }

                    // 안내 글 (단계마다 다르다)
                    val guide = when (phase) {
                        RingPhase.Reading -> "읽는 중... (A / B / C 를 골라도 돼요)"
                        RingPhase.Choosing -> "읽기 끝! ${state.secondsLeft}초 안에 답을 골라 주세요"
                        else -> ""
                    }
                    if (guide.isNotEmpty()) {
                        WText(guide, 13, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
                        WText(
                            "마지막에 고른 답으로 확정돼요",
                            11, color = WakeColors.Muted, modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    // 보기 A/B/C
                    Column(Modifier.padding(top = 12.dp)) {
                        listOf("A" to q.choiceA, "B" to q.choiceB, "C" to q.choiceC).forEach { (letter, text) ->
                            val isSelected = state.selected == letter
                            val isCorrect = (phase == RingPhase.Correct || phase == RingPhase.Done) &&
                                    q.correctAnswer == letter
                            val isWrong = phase == RingPhase.Wrong && isSelected

                            Row(
                                Modifier
                                    .padding(bottom = 10.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            isCorrect -> Color(0xFFDFF4EA)
                                            isWrong -> Color(0xFFFFEBE7)
                                            isSelected -> WakeColors.Mint
                                            else -> Color(0xFFF7F6F9)
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        when {
                                            isCorrect -> Color(0xFF30B983)
                                            isWrong -> Color(0xFFFF6C5C)
                                            isSelected -> WakeColors.Green
                                            else -> Color(0xFFE5E2EC)
                                        },
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable(enabled = canChoose) { onChoose(letter) }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected || isCorrect) WakeColors.Green else Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    WText(
                                        letter, 13, weight = FontWeight.ExtraBold,
                                        color = if (isSelected || isCorrect) Color.White else WakeColors.Subtle
                                    )
                                }
                                WText(
                                    text, 14, weight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 12.dp), lineHeight = 20.sp
                                )
                            }
                        }
                    }

                    if (state.readFailed) {
                        Notice("읽기에 실패했어요. 소리 설정을 확인해 주세요.")
                    }

                    // 결과 글 + 버튼
                    when (phase) {
                        RingPhase.Wrong -> {
                            val result = if (state.selected.isEmpty()) "답을 고르지 않았어요."
                            else "오답이에요. (내 답: ${state.selected})"
                            Notice("$result\n알람이 계속 울려요.", WakeColors.RedDark)
                            PrimaryButton("다음 문제", onNext)
                        }

                        RingPhase.Correct -> {
                            Notice("정답이에요! (${state.solvedCount} / $needCount)", WakeColors.GreenDark)
                            PrimaryButton("다음 문제", onNext)
                        }

                        RingPhase.Done -> {
                            Notice("정답이에요! 알람을 껐어요.", WakeColors.GreenDark)
                            if (q.explanation.isNotBlank()) {
                                Column(
                                    Modifier
                                        .padding(top = 12.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(WakeColors.MintSoft)
                                        .padding(12.dp)
                                ) {
                                    WText("해설", 11, color = WakeColors.GreenDark, weight = FontWeight.Bold)
                                    WText(
                                        q.explanation, 12, color = WakeColors.Subtle,
                                        lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                            PrimaryButton("닫기", onClose)
                        }

                        else -> {}
                    }
                }
            }
        }
    }
}

// 울림 단계: 알람 시각 + 오른쪽 끝까지 밀어서 시작
@Composable
private fun RingingPart(timeText: String, onSlideDone: () -> Unit) {
    var slide by remember { mutableFloatStateOf(0f) }

    if (timeText.isNotEmpty()) {
        WText(
            timeText, 34, weight = FontWeight.ExtraBold, color = WakeColors.Deep,
            align = TextAlign.Center, modifier = Modifier
                .padding(top = 20.dp)
                .fillMaxWidth()
        )
    }
    Notice("밀어서 시작하면 문제를 읽어 줘요.\n정답을 맞혀야 알람이 꺼져요.")

    Slider(
        value = slide,
        onValueChange = { slide = it },
        // 손을 떼었을 때 90% 이상이면 시작, 아니면 처음으로 되돌린다
        onValueChangeFinished = {
            if (slide >= 0.9f) onSlideDone() else slide = 0f
        },
        modifier = Modifier.padding(top = 20.dp),
        colors = SliderDefaults.colors(
            thumbColor = WakeColors.Green,
            activeTrackColor = WakeColors.Green,
            inactiveTrackColor = WakeColors.Mint
        )
    )
    WText(
        "→ 밀어서 문제 풀기", 12, color = WakeColors.Muted,
        align = TextAlign.Center, modifier = Modifier.fillMaxWidth()
    )
}

// 안내/결과 글
@Composable
private fun Notice(text: String, color: Color = WakeColors.Subtle) {
    WText(
        text, 13, color = color, weight = FontWeight.Medium,
        lineHeight = 20.sp, modifier = Modifier.padding(top = 12.dp)
    )
}

// 초록색 큰 버튼
@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(WakeColors.Green)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        WText(text, 14, color = Color.White, weight = FontWeight.Bold)
    }
}
