package com.example.myalarm.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myalarm.AlarmScheduler
import com.example.myalarm.AppStore
import com.example.myalarm.ProblemRecord
import com.example.myalarm.SHARED_IMPORT_PREFIX
import com.example.myalarm.questionKey
import java.util.Calendar
import java.util.Locale

/** 달력 날짜 동그라미 크기. 성공한 날을 잇는 초록 띠의 두께도 이 값이다. */
private val CalendarDaySize = 32.dp

@Composable
fun HistoryTab(state: AppState) {
    val tz = AlarmScheduler.koreaTimeZone
    val cal = Calendar.getInstance(tz).apply { timeInMillis = state.now }
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH) + 1
    val today = cal.get(Calendar.DAY_OF_MONTH)
    val monthPrefix = String.format(Locale.US, "%04d-%02d-", year, month)

    // 달력에 보여 줄 달 (monthOffset: 0 = 이번 달, -1 = 지난달 ...)
    var monthOffset by rememberSaveable { mutableStateOf(0) }
    val viewCal = Calendar.getInstance(tz).apply {
        timeInMillis = state.now
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, monthOffset)
    }
    val viewYear = viewCal.get(Calendar.YEAR)
    val viewMonth = viewCal.get(Calendar.MONTH) + 1
    val viewDaysInMonth = viewCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val viewFirstWeekday = viewCal.get(Calendar.DAY_OF_WEEK) - 1 // 일요일 시작 달력
    val viewPrefix = String.format(Locale.US, "%04d-%02d-", viewYear, viewMonth)

    // 그 달에 한 번에 끈 날 / 틀린 문제가 있던 날
    val viewSuccessDays = state.successDays
        .filter { it.startsWith(viewPrefix) }
        .mapNotNull { it.takeLast(2).toIntOrNull() }
        .toSet()
    val viewWrongDays = state.records
        .filter { it.wrong && it.dateKey.startsWith(viewPrefix) }
        .mapNotNull { it.dateKey.takeLast(2).toIntOrNull() }
        .toSet()

    val successDaysInMonth = state.successDays
        .filter { it.startsWith(monthPrefix) }
        .mapNotNull { it.takeLast(2).toIntOrNull() }
        .toSet()

    // 연속 성공: 오늘(또는 오늘 아직 안 끝났으면 어제)부터 거꾸로 센다
    var streak = 0
    val streakCal = Calendar.getInstance(tz).apply { timeInMillis = state.now }
    if (AppStore.dateKey(streakCal.timeInMillis) !in state.successDays) {
        streakCal.add(Calendar.DAY_OF_YEAR, -1)
    }
    while (AppStore.dateKey(streakCal.timeInMillis) in state.successDays) {
        streak++
        streakCal.add(Calendar.DAY_OF_YEAR, -1)
    }

    val thirtyDaysAgo = state.now - 30L * 24 * 60 * 60 * 1000
    val recent = state.records.filter { it.timestamp >= thirtyDaysAgo }
    val wrongRecent = recent.filter { it.wrong }
    val wrongRate = if (recent.isEmpty()) 0 else wrongRecent.size * 100 / recent.size

    Spacer(Modifier.height(12.dp))

    // ---- 이번 달 한 번에 성공 ----
    HeroCard(color = WakeColors.Deep) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                IconBadge(IconName.Flame, Color.White.copy(alpha = 0.1f), Color(0xFF7CE0B7), size = 44.dp, iconSize = 22.dp)
                WText(
                    "이번 달 한 번에 성공", 12, color = Color(0xFFAFD0C3),
                    weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 24.dp)
                )
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                    WText(
                        "${successDaysInMonth.size}", 36,
                        color = Color.White, weight = FontWeight.ExtraBold, letterSpacing = (-2).sp
                    )
                    WText(
                        "일", 18, color = WakeColors.LightMint,
                        modifier = Modifier.padding(start = 4.dp, bottom = 5.dp)
                    )
                }
            }
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.End
            ) {
                WText("연속 성공", 10, color = Color(0xFFAFD0C3), weight = FontWeight.SemiBold)
                WText(
                    "${streak}일째", 18, color = Color.White,
                    weight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }

    // ---- 달력 ----
    Spacer(Modifier.height(20.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .wakeCard(radius = 24.dp)
            .padding(20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                WText("한 번에 끈 날", 16, weight = FontWeight.ExtraBold)
                WText(
                    "초록은 한 번에 끈 날, 빨간 점은 틀린 날", 11,
                    color = WakeColors.Muted, modifier = Modifier.padding(top = 4.dp)
                )
            }
            IconBadge(IconName.Calendar, WakeColors.Mint, WakeColors.Green, size = 40.dp, iconSize = 19.dp)
        }

        // 달력 윗줄: 이전 달 / 년월 / 다음 달
        Row(
            Modifier
                .padding(top = 20.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MonthArrow(forward = false, enabled = true) { monthOffset-- }
            WText("${viewYear}년 ${viewMonth}월", 14, weight = FontWeight.ExtraBold)
            MonthArrow(forward = true, enabled = monthOffset < 0) { monthOffset++ }
        }

        Row(Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()) {
            listOf("일", "월", "화", "수", "목", "금", "토").forEach { day ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    WText(day, 10, color = Color(0xFF9AA6A0), weight = FontWeight.SemiBold)
                }
            }
        }

        // 날짜 칸: 앞쪽 빈칸 + 1일부터 말일까지
        val cells: List<Int?> = List(viewFirstWeekday) { null } + (1..viewDaysInMonth).map { it }
        Column(
            Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    for (i in 0 until 7) {
                        val day = week.getOrNull(i)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                val isToday = monthOffset == 0 && day == today
                                val isFuture = monthOffset == 0 && day > today
                                val isSuccess = day in viewSuccessDays
                                val isMiss = !isSuccess && day in viewWrongDays
                                // 이어서 성공한 날은 옆 칸과 초록 띠로 이어 붙인다 (같은 줄 안에서만)
                                val joinLeft = isSuccess && i > 0 && (day - 1) in viewSuccessDays
                                val joinRight = isSuccess && i < 6 && (day + 1) in viewSuccessDays

                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(CalendarDaySize),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (joinLeft) {
                                        Box(
                                            Modifier
                                                .align(Alignment.CenterStart)
                                                .fillMaxWidth(0.5f)
                                                .fillMaxHeight()
                                                .background(WakeColors.Green)
                                        )
                                    }
                                    if (joinRight) {
                                        Box(
                                            Modifier
                                                .align(Alignment.CenterEnd)
                                                .fillMaxWidth(0.5f)
                                                .fillMaxHeight()
                                                .background(WakeColors.Green)
                                        )
                                    }
                                    Box(
                                        Modifier
                                            .size(CalendarDaySize)
                                            // 오늘은 테두리로 표시한다: 성공 전은 짙은 초록, 성공했으면 연두색
                                            .then(
                                                if (isToday) {
                                                    Modifier.border(
                                                        2.dp,
                                                        if (isSuccess) Color(0xFFBCE8D3) else WakeColors.Deep,
                                                        CircleShape
                                                    )
                                                } else Modifier
                                            )
                                            .then(if (isSuccess) Modifier.background(WakeColors.Green, CircleShape) else Modifier),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        WText(
                                            "$day", 12,
                                            color = when {
                                                isSuccess -> Color.White
                                                isToday -> WakeColors.Deep
                                                isFuture -> Color(0xFFB5BFBA)
                                                else -> Color(0xFF6F7D76)
                                            },
                                            weight = if (isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            align = TextAlign.Center
                                        )
                                        // 틀린 문제가 있던 날은 숫자 아래에 빨간 점
                                        if (isMiss) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .padding(bottom = 3.dp)
                                                    .size(4.dp)
                                                    .background(WakeColors.Red, CircleShape)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- 오답률 ----
    Spacer(Modifier.height(28.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        SectionTitle("문제 오답률", "최근 30일 풀이 기준", Modifier.weight(1f))
        WText("${wrongRate}%", 24, color = WakeColors.Red, weight = FontWeight.ExtraBold)
    }
    Spacer(Modifier.height(16.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .wakeCard(radius = 22.dp)
            .padding(20.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFFE5F3EC))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(wrongRate / 100f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFEF7666))
            )
        }
        Row(Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                WText("전체 문제", 10, color = WakeColors.Muted, weight = FontWeight.SemiBold)
                WText("${recent.size}개", 18, weight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp))
            }
            Column(Modifier.weight(1f)) {
                WText("틀린 문제", 10, color = WakeColors.Muted, weight = FontWeight.SemiBold)
                WText(
                    "${wrongRecent.size}개", 18, color = WakeColors.Red,
                    weight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }

    // ---- 틀린 문제 모아보기 ----
    Spacer(Modifier.height(28.dp))
    SectionTitle("틀린 문제 모아보기", "헷갈렸던 문제를 다시 확인해 보세요")
    Spacer(Modifier.height(16.dp))

    val wrongList = state.records.filter { it.wrong }.sortedByDescending { it.timestamp }.take(20)
    if (wrongList.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .wakeCard(radius = 22.dp)
                .padding(vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            WText("아직 틀린 문제가 없어요", 12, color = WakeColors.Muted)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        wrongList.forEach { record ->
            val date = record.dateKey.split("-").let {
                if (it.size == 3) "${it[1].toIntOrNull() ?: 0}월 ${it[2].toIntOrNull() ?: 0}일" else ""
            }
            // 풀이 기록에는 해설이 없으므로, 저장된 문제에서 같은 문제를 찾아 해설을 가져온다.
            // 해설이 비어 있거나 "공유받은 문제" 표시뿐이면 해설 없음으로 본다.
            val explanation = state.questions
                .firstOrNull { questionKey(it.questionText) == questionKey(record.problem) }
                ?.explanation
                ?.takeIf { it.isNotBlank() && !it.startsWith(SHARED_IMPORT_PREFIX) }
            WrongProblemCard(record = record, date = date, explanation = explanation)
        }
    }
}

/** 달력 윗줄의 이전 달/다음 달 화살표. 다음 달이 없으면(이번 달) 흐리게 하고 눌리지 않게 한다. */
@Composable
private fun MonthArrow(forward: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .bouncyClickable(enabled = enabled, shape = CircleShape, onClick = onClick)
            .size(32.dp),
        contentAlignment = Alignment.Center
    ) {
        WIcon(
            IconName.Chevron, 16.dp,
            if (enabled) Color(0xFF506159) else Color(0xFFD3DAD6),
            Modifier.rotate(if (forward) 0f else 180f)
        )
    }
}

/** 틀린 문제 한 칸. 누르면 아래로 늘어나면서 해설이 나오고, 다시 누르면 접힌다. */
@Composable
private fun WrongProblemCard(record: ProblemRecord, date: String, explanation: String?) {
    var expanded by rememberSaveable(record.timestamp) { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(if (expanded) 220 else 150, easing = FastOutSlowInEasing),
        label = "wrongCardArrow"
    )
    val redText = Color(0xFFD65A49)

    Column(
        Modifier
            .fillMaxWidth()
            .wakeCard(radius = 22.dp)
            // 누른 자리에서 회색이 퍼지는 눌림 효과 (카드 크기는 그대로)
            .fillClickable(shape = RoundedCornerShape(22.dp)) { expanded = !expanded }
            .padding(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(WakeColors.RedBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    WText("오답", 10, color = redText, weight = FontWeight.Bold)
                }
                WText(record.category, 10, color = WakeColors.Muted, weight = FontWeight.Medium)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WText(date, 10, color = Color(0xFF9AA6A0))
                WIcon(
                    IconName.Chevron, 14.dp, Color(0xFF9AA6A0),
                    Modifier.rotate(arrowRotation)
                )
            }
        }
        WText(
            record.problem, 18, weight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp, modifier = Modifier.padding(top = 16.dp)
        )
        Row(
            Modifier
                .padding(top = 16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WText("내 답 ", 12, color = WakeColors.Muted)
            Text2(record.submitted, WakeColors.Red, struck = true)
            WText("   정답 ", 12, color = WakeColors.Muted)
            Text2(record.answer, WakeColors.Green, struck = false)
        }

        AnimatedVisibility(
            visible = expanded,
            // 칸이 커지는 건 이 효과 하나뿐이다. (바깥 칸에 animateContentSize 를 또 걸면 두 효과가 어긋난다)
            // 위에서부터 아래로 펼쳐지고, 접힐 때는 위로 말려 올라간다.
            enter = expandVertically(
                animationSpec = tween(240, easing = FastOutSlowInEasing),
                expandFrom = Alignment.Top
            ) + fadeIn(tween(240, easing = LinearEasing)),
            exit = shrinkVertically(
                animationSpec = tween(160, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Top
            ) + fadeOut(tween(160, easing = LinearEasing))
        ) {
            Column(
                Modifier
                    .padding(top = 14.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(WakeColors.RedBg)
                    .padding(14.dp)
            ) {
                WText("해설", 10, color = redText, weight = FontWeight.Bold)
                WText(
                    explanation ?: "해설이 없어요", 12,
                    color = if (explanation != null) WakeColors.Subtle else WakeColors.Muted,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun Text2(text: String, color: Color, struck: Boolean) {
    androidx.compose.material3.Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.ExtraBold,
        textDecoration = if (struck) TextDecoration.LineThrough else null
    )
}
