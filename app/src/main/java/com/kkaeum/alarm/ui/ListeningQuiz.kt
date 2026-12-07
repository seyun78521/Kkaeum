package com.kkaeum.alarm.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kkaeum.alarm.Problem

/**
 * 듣기 문제 창. 문제 문장은 보여 주지 않고(소리로만 읽는다), 보기 A/B/C 만 보여 준다.
 * TTS 가 실패했을 때만 풀 수 있게 문제 문장을 보여 준다.
 */
@Composable
internal fun ListeningQuizCard(
    title: String,
    problem: Problem,
    round: Int,
    phase: QuizPhase,
    selected: String,
    secondsLeft: Int,
    readFailed: Boolean,
    solvedCount: Int,
    need: Int,
    onChoose: (String) -> Unit
) {
    RingDim {
        Column(
            Modifier
                .padding(20.dp)
                .popIn()
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(28.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(icon = IconName.Volume, background = WakeColors.Green, tint = Color.White, size = 44.dp)
                Pill("정답 $solvedCount / $need", WakeColors.Mint, WakeColors.GreenDark)
            }
            WText(
                "ALARM MISSION · LISTENING", 12, color = WakeColors.Green, weight = FontWeight.Bold,
                letterSpacing = 1.4.sp, modifier = Modifier.padding(top = 24.dp)
            )
            WText(title, 24, weight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))

            key(round) {
                Column {
                    ListeningPanel(phase, secondsLeft, readFailed, problem.text)

                    WText(
                        when (phase) {
                            QuizPhase.Reading -> "다 읽으면 ${CHOOSE_SECONDS}초 동안 답을 고를 수 있어요"
                            QuizPhase.Choosing -> "마지막에 고른 답으로 채점돼요"
                            QuizPhase.Correct -> ""
                            QuizPhase.Wrong -> ""
                        },
                        12, color = WakeColors.Muted, weight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    listOf(
                        "A" to problem.choiceA,
                        "B" to problem.choiceB,
                        "C" to problem.choiceC
                    ).filter { it.second.isNotBlank() }.forEach { (letter, text) ->
                        ChoiceRow(
                            letter = letter,
                            text = text,
                            isSelected = selected == letter,
                            judged = phase == QuizPhase.Correct || phase == QuizPhase.Wrong,
                            isRight = phase == QuizPhase.Correct,
                            enabled = phase == QuizPhase.Choosing,
                            onClick = { onChoose(letter) }
                        )
                    }
                }
            }
        }
    }
}

/** 문제 문장 자리: 읽는 중 / 남은 시간 / 채점 결과를 보여 준다 */
@Composable
private fun ListeningPanel(phase: QuizPhase, secondsLeft: Int, readFailed: Boolean, text: String) {
    val bg = when (phase) {
        QuizPhase.Correct -> Color(0xFFDFF4EA)
        QuizPhase.Wrong -> WakeColors.RedBg
        else -> WakeColors.IvoryMuted
    }
    Column(
        Modifier
            .padding(vertical = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (phase) {
            QuizPhase.Reading -> {
                SoundWave()
                WText(
                    "문제를 읽고 있어요", 18, weight = FontWeight.Bold,
                    align = TextAlign.Center, modifier = Modifier.padding(top = 12.dp)
                )
                WText(
                    "화면에는 문제가 나오지 않아요. 잘 들어 보세요!", 13, color = WakeColors.Subtle,
                    align = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)
                )
            }

            QuizPhase.Choosing -> {
                WText(
                    "$secondsLeft", 44, weight = FontWeight.ExtraBold, color = WakeColors.Green,
                    align = TextAlign.Center
                )
                WText(
                    "초 안에 답을 골라 주세요", 15, weight = FontWeight.Bold,
                    align = TextAlign.Center, modifier = Modifier.padding(top = 2.dp)
                )
                val progress by animateFloatAsState(
                    targetValue = secondsLeft / CHOOSE_SECONDS.toFloat(),
                    animationSpec = tween(900, easing = LinearEasing),
                    label = "chooseTime"
                )
                Box(
                    Modifier
                        .padding(top = 14.dp)
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(WakeColors.IvoryDeep)
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(3.dp))
                            .background(WakeColors.Green)
                    )
                }
            }

            QuizPhase.Correct -> WText(
                "정답이에요!", 20, weight = FontWeight.ExtraBold, color = WakeColors.GreenDark,
                align = TextAlign.Center, modifier = Modifier.boing(true, skipInitial = false)
            )

            QuizPhase.Wrong -> {
                WText(
                    "오답이에요", 20, weight = FontWeight.ExtraBold, color = WakeColors.RedDark,
                    align = TextAlign.Center
                )
                WText(
                    "정답 수에 들어가지 않아요. 다음 문제로 넘어갈게요.", 13, color = WakeColors.Subtle,
                    align = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        // 소리로 읽지 못했을 때만 문제 문장을 보여 준다 (소리 없이도 알람을 끌 수 있게)
        if (readFailed && (phase == QuizPhase.Choosing || phase == QuizPhase.Reading)) {
            WText(
                "소리로 읽지 못해서 문제를 보여 드려요", 11, color = WakeColors.RedDark,
                modifier = Modifier.padding(top = 14.dp)
            )
            WText(
                text, 16, weight = FontWeight.Bold, lineHeight = 24.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
internal fun ChoiceRow(
    letter: String,
    text: String,
    isSelected: Boolean,
    judged: Boolean,
    isRight: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    /** 연습용: 채점 뒤 정답 보기도 초록으로 알려 준다 (알람에서는 정답을 알려 주지 않는다) */
    isAnswer: Boolean = false,
    revealAnswer: Boolean = false
) {
    // 채점 뒤에는 내가 고른 보기만 정답(초록)/오답(빨강)으로 표시한다. 오답일 때 정답은 알려 주지 않는다.
    val markRight = judged && ((isSelected && isRight) || (revealAnswer && isAnswer))
    val markWrong = judged && isSelected && !isRight
    val bg = when {
        markRight -> Color(0xFFDFF4EA)
        markWrong -> Color(0xFFFFEBE7)
        isSelected -> WakeColors.Mint
        else -> Color(0xFFF7F6F9)
    }
    val border = when {
        markRight -> Color(0xFF30B983)
        markWrong -> Color(0xFFFF6C5C)
        isSelected -> WakeColors.Green
        else -> Color(0xFFE5E2EC)
    }
    Row(
        Modifier
            .padding(bottom = 10.dp)
            .shake(if (markWrong) 1 else 0)
            .boing(isSelected && !judged || markRight)
            .fillMaxWidth()
            .alpha(if (enabled || judged || isSelected) 1f else 0.55f)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    when {
                        markWrong -> WakeColors.Red
                        isSelected || markRight -> WakeColors.Green
                        else -> Color.White
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            WText(
                letter, 13, weight = FontWeight.ExtraBold,
                color = if (isSelected || markRight) Color.White else WakeColors.Subtle
            )
        }
        WText(
            text, 14, weight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp), lineHeight = 20.sp
        )
    }
}

/** 읽는 중임을 보여 주는 소리 막대 */
@Composable
internal fun SoundWave() {
    val transition = rememberInfiniteTransition(label = "wave")
    Row(
        Modifier.height(36.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(0, 180, 360, 120, 300).forEach { offset ->
            val h by transition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(520, delayMillis = offset, easing = FastOutSlowInEasing),
                    RepeatMode.Reverse
                ),
                label = "bar"
            )
            Box(
                Modifier
                    .width(6.dp)
                    .height(36.dp * h)
                    .clip(RoundedCornerShape(3.dp))
                    .background(WakeColors.Green)
            )
        }
    }
}
