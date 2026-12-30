package com.kkaeum.alarm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kkaeum.alarm.AlarmRing
import com.kkaeum.alarm.AlarmScheduler
import com.kkaeum.alarm.AppStore
import com.kkaeum.alarm.Difficulty
import com.kkaeum.alarm.Problem
import com.kkaeum.alarm.ProblemGenerator
import com.kkaeum.alarm.data.AppDatabase
import kotlinx.coroutines.delay

/** 알람 문제 창의 단계 */
private enum class RingStep {
    /** DB 에서 문제를 불러오는 중 */
    Loading,

    /** 풀 문제가 없음 → "알람 끄기" 버튼만 */
    Empty,

    /** "준비됐나요?" — 알람 소리가 계속 울리고, 밀어서 시작해야 다음으로 넘어간다 */
    Ready,

    /** 3 · 2 · 1 카운트다운 (소리는 멈춘 상태) */
    Countdown,

    /** 듣기 문제 풀이 (소리는 멈춘 상태) */
    Solve,

    /** 다 풀었음 → "수고하셨어요!" 카드 (알람은 이미 꺼짐) */
    Finished
}

/** 듣기 문제 한 개 안에서의 단계 */
internal enum class QuizPhase {
    /** TTS 로 문제와 보기를 읽는 중. 아직 답을 고를 수 없다. */
    Reading,

    /** 다 읽었음. 5초 동안 답을 고를 수 있고, 마지막에 고른 답으로 채점한다. */
    Choosing,

    /** 채점 결과: 정답 */
    Correct,

    /** 채점 결과: 오답 또는 무응답 (정답 수에 포함되지 않는다) */
    Wrong
}

/** 다 읽은 뒤 답을 고를 수 있는 시간(초) */
internal const val CHOOSE_SECONDS = 5

/**
 * 알람이 울릴 때 메인 화면 위에 뜨는 문제 창.
 *
 * 순서: "준비됐나요?"(알람 소리 계속) → 밀어서 시작 → 소리 멈춤 → 3 · 2 · 1
 *   → 문제와 보기 A/B/C 를 소리로만 읽어 준다 (문제 문장은 화면에 보여 주지 않는다)
 *   → 다 읽으면 5초 동안 보기를 고를 수 있고, 5초가 지나면 마지막에 고른 답으로 채점한다
 *   → 정답이면 정답 수 +1, 오답(무응답 포함)이면 정답 수는 그대로 두고 다음 문제로 넘어간다
 *   → 정답 수가 난이도에 정한 개수에 이르면 알람이 꺼진다.
 *
 * 소리를 밀어서 시작한 뒤에 멈추는 이유: 화면이 자동으로 뜨자마자 소리를 끄면 자고 있는 사람이 깨지 않는다.
 *
 * 5초 안에 아무것도 고르지 않으면(무응답) 오답 화면을 보여 준 뒤 알람 소리를 다시 울리고 "준비됐나요?"(밀어서 시작)부터 다시 시작한다.
 * 다 풀기 전에 다른 화면으로 나가면(앱 전환, 홈, 화면 끄기) 알람 소리를 다시 울린다.
 * 돌아오면: 카운트다운 중이었으면 "준비됐나요?"부터 다시, 문제를 풀던 중이었으면 소리를 멈추고 지금 문제를 처음부터 다시 읽어 준다.
 */
@Composable
fun AlarmRingOverlay(alarmId: Int, onDone: () -> Unit) {
    val context = LocalContext.current
    val alarm = remember(alarmId) { AlarmScheduler.load(context).find { it.id == alarmId } }
    val title = "${AlarmScheduler.displayName(alarm?.label)} 시간이에요!"
    val count = alarm?.difficulty?.count ?: Difficulty.NORMAL.count

    var step by remember(alarmId) { mutableStateOf(RingStep.Loading) }
    // 낼 수 있는 문제 전체 (오답이면 다시 나올 수 있다)
    var pool by remember(alarmId) { mutableStateOf<List<Problem>>(emptyList()) }
    // 알람을 끄려면 맞혀야 하는 문제 수 (등록된 문제가 적으면 그만큼으로 줄인다)
    var need by remember(alarmId) { mutableIntStateOf(count) }
    var solvedCount by remember(alarmId) { mutableIntStateOf(0) }
    // 이미 맞힌 문제 (같은 문제를 두 번 맞혀서 끄지 않게)
    var solvedTexts by remember(alarmId) { mutableStateOf<Set<String>>(emptySet()) }
    // 이번 알람에서 이미 나온 문제 (틀리면 이 문제들을 빼고 다음 문제를 고른다)
    var shownTexts by remember(alarmId) { mutableStateOf<Set<String>>(emptySet()) }
    var current by remember(alarmId) { mutableStateOf<Problem?>(null) }
    var phase by remember(alarmId) { mutableStateOf(QuizPhase.Reading) }
    // 마지막에 고른 답 ("A"/"B"/"C", 안 골랐으면 "")
    var selected by remember(alarmId) { mutableStateOf("") }
    var secondsLeft by remember(alarmId) { mutableIntStateOf(CHOOSE_SECONDS) }
    // TTS 로 읽지 못했으면 풀 수 있게 문제 문장을 보여 준다
    var readFailed by remember(alarmId) { mutableStateOf(false) }
    // 문제마다 1씩 늘어난다. 이 값이 바뀌면 새 문제를 읽기 시작한다.
    var round by remember(alarmId) { mutableIntStateOf(0) }
    // 화면이 보이는 중인지 (안 보이면 문제 읽기/시간 재기를 멈춘다)
    var visible by remember { mutableStateOf(true) }
    var anyWrong by remember(alarmId) { mutableStateOf(false) }
    // 필요한 만큼 다 맞혀서 알람을 이미 껐는지 (마무리 카드로 넘어가기 직전)
    var alarmOff by remember(alarmId) { mutableStateOf(false) }
    // 한 번도 안 틀리고 다 풀었는지 (마무리 카드에 표시)
    var perfect by remember(alarmId) { mutableStateOf(false) }
    // 마무리 인사는 알람 시각 기준 (알람을 못 찾으면 지금 시각)
    val period = remember(alarmId) {
        DayPeriod.of(
            alarm?.hour ?: java.util.Calendar.getInstance(AlarmScheduler.koreaTimeZone)
                .get(java.util.Calendar.HOUR_OF_DAY)
        )
    }

    val speaker = remember { QuestionSpeaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }

    /**
     * 다음 문제를 고른다.
     * 1) 이번 알람에서 아직 한 번도 안 나온 문제 중에서 무작위로 고른다. (맞힌 문제, 틀린 문제 모두 제외)
     * 2) 모든 문제가 한 번씩 나왔으면, 아직 못 맞힌 문제를 다시 낸다. 이때도 방금 틀린 문제는 가능하면 피한다.
     *    (저장된 문제가 적으면 다시 나올 수밖에 없다)
     */
    fun pickNext(): Problem? {
        val unsolved = pool.filter { it.text !in solvedTexts }.ifEmpty { pool }
        val notShown = unsolved.filter { it.text !in shownTexts }
        if (notShown.isNotEmpty()) return notShown.random()

        // 한 바퀴 다 돌았다 → 못 맞힌 문제로 새 바퀴를 시작한다
        shownTexts = emptySet()
        val notJustNow = unsolved.filter { it.text != current?.text }
        return notJustNow.ifEmpty { unsolved }.randomOrNull()
    }

    // 문제를 다 풀기 전에는 뒤로가기로 닫을 수 없다 (마무리 카드는 뒤로가기로 닫힌다)
    BackHandler(enabled = true) {
        if (step == RingStep.Finished) onDone()
    }

    LaunchedEffect(alarmId) {
        val questions = AppDatabase.getInstance(context).questionDao().getAll()
        pool = ProblemGenerator.savedPool(questions)
        need = minOf(count, pool.size)
        current = pickNext()
        step = if (pool.isEmpty()) RingStep.Empty else RingStep.Ready
    }

    // ---- 문제 한 개 풀기: 읽기 → 5초 고르기 → 채점 → 다음 문제 ----
    // 화면을 나가면(visible = false) 이 작업이 취소되고, 돌아오면 지금 문제를 처음부터 다시 읽는다.
    LaunchedEffect(step, round, visible) {
        if (step != RingStep.Solve || !visible) return@LaunchedEffect
        // 다 맞힌 직후 화면을 나갔다 돌아왔다 → 마무리 카드로
        if (alarmOff) {
            step = RingStep.Finished
            return@LaunchedEffect
        }
        val q = current ?: return@LaunchedEffect

        // 채점이 끝난 뒤 다음 문제로 넘어가기 전에 나갔다 돌아온 경우 → 같은 문제를 다시 내지 않고 바로 다음 문제로
        if (phase == QuizPhase.Correct || phase == QuizPhase.Wrong) {
            current = pickNext()
            phase = QuizPhase.Reading
            round += 1
            return@LaunchedEffect
        }

        shownTexts = shownTexts + q.text
        selected = ""
        readFailed = false
        secondsLeft = CHOOSE_SECONDS
        phase = QuizPhase.Reading
        delay(400) // 화면이 바뀐 뒤 잠깐 쉬고 읽는다
        readFailed = !speaker.read(q)

        phase = QuizPhase.Choosing
        for (sec in CHOOSE_SECONDS downTo 1) {
            secondsLeft = sec
            delay(1000)
        }
        secondsLeft = 0

        // 마지막에 고른 답으로 확정한다
        val answer = selected
        if (answer.equals(q.stringAnswer, ignoreCase = true)) {
            phase = QuizPhase.Correct
            solvedCount += 1
            solvedTexts = solvedTexts + q.text
            AppStore.recordProblemResult(context.applicationContext, q, null)

            if (solvedCount >= need) {
                // 알람부터 끄고, "정답이에요!"를 잠깐 보여 준 뒤 마무리 카드로 넘어간다
                speaker.stop()
                AlarmRing.dismiss(context, alarmId)
                // 한 번도 안 틀리고 끈 날만 "한 번에 끈 날"로 기록
                if (!anyWrong) AppStore.markSuccessDay(context.applicationContext)
                perfect = !anyWrong
                alarmOff = true
                delay(1200)
                step = RingStep.Finished
                return@LaunchedEffect
            }
        } else {
            // 오답/무응답: 정답 수에는 넣지 않는다. 정답은 알려 주지 않는다 (같은 문제가 또 나와도 외워서 풀 수 없게)
            phase = QuizPhase.Wrong
            anyWrong = true
            AppStore.recordProblemResult(context.applicationContext, q, answer.ifEmpty { "(무응답)" })
        }

        delay(1600) // 결과를 잠깐 보여 준다
        current = pickNext()
        phase = QuizPhase.Reading
        round += 1

        // 무응답 = 자고 있을 수 있다 → 문제 화면을 나갔을 때와 똑같이 처리한다.
        // 오답 화면을 보여 준 뒤, 알람 소리를 다시 울리고 "준비됐나요?"(밀어서 시작)부터 다시 시작한다.
        // 밀어서 시작하면 소리가 멈추고 3 · 2 · 1 뒤에 다음 문제를 읽어 준다.
        if (answer.isEmpty()) {
            AlarmRing.unmuteSound(context)
            step = RingStep.Ready
        }
    }

    // ---- 다른 화면으로 나갔다가 돌아올 때 ----
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestStep by rememberUpdatedState(step)
    val latestAlarmOff by rememberUpdatedState(alarmOff)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    visible = false
                    // 이미 다 풀어서 알람이 꺼졌으면 할 일이 없다
                    if (latestStep == RingStep.Finished || latestAlarmOff) return@LifecycleEventObserver
                    // 문제를 안 풀고 나갔다 → 알람을 다시 울린다.
                    // 화면이 안 보이는 앱의 소리는 시스템이 음소거하므로(AudioHardening), 소리 서비스는 멈추고
                    // 시스템이 재생하는 "소리 나는 알림"으로 울린다. (두 소리가 겹치지 않게)
                    speaker.stop()
                    // 시험 모드(SERVICE_SOUND_ONLY): 알림은 소리가 없으니 소리 서비스가 계속 울려야 한다
                    if (AlarmRing.SERVICE_SOUND_ONLY) AlarmRing.unmuteSound(context)
                    else AlarmRing.muteSound(context)
                    // 화면을 끈 상태에서는 앱을 다시 띄우지 않는다 (fullScreen = false)
                    AlarmRing.postRingNotification(context, alarmId, fullScreen = false)
                    // 카운트다운이 안 보는 사이에 끝나 버리지 않게 "준비됐나요?"로 되돌린다
                    if (latestStep == RingStep.Countdown) step = RingStep.Ready
                }

                Lifecycle.Event.ON_START -> {
                    if (latestStep != RingStep.Finished && !latestAlarmOff) {
                        // 화면이 보인다 → 알림을 조용한 알림으로 바꾸고, 소리 서비스가 이어서 울린다
                        AlarmRing.quietRingNotification(context, alarmId)
                        if (latestStep == RingStep.Solve) {
                            // 문제를 풀던 중에 돌아왔다 → 소리를 멈춘다. (visible 이 바뀌면 지금 문제를 다시 읽는다)
                            AlarmRing.muteSound(context)
                        } else if (latestStep != RingStep.Countdown) {
                            // "준비됐나요?" 화면: 밀어서 시작할 때까지 알람이 울린다
                            AlarmRing.unmuteSound(context)
                        }
                    }
                    visible = true
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when (step) {
        RingStep.Loading -> RingDim { }

        RingStep.Empty -> NoProblemsScreen(
            title = title,
            onDismiss = {
                AlarmRing.dismiss(context, alarmId)
                onDone()
            }
        )

        RingStep.Ready, RingStep.Countdown -> CountdownCard(
            title = title,
            counting = step == RingStep.Countdown,
            onReady = {
                // TTS 로 문제를 읽어야 하므로 알람 소리를 잠시 멈춘다
                AlarmRing.muteSound(context)
                step = RingStep.Countdown
            },
            onFinished = { step = RingStep.Solve }
        )

        RingStep.Solve -> current?.let { q ->
            ListeningQuizCard(
                title = title,
                problem = q,
                round = round,
                phase = phase,
                selected = selected,
                secondsLeft = secondsLeft,
                readFailed = readFailed,
                solvedCount = solvedCount,
                need = need,
                onChoose = { letter ->
                    // 5초 동안은 여러 번 바꿔 골라도 되고, 마지막에 고른 답만 남는다
                    if (phase == QuizPhase.Choosing) selected = letter
                }
            )
        }

        RingStep.Finished -> AlarmFinishCard(
            period = period,
            perfect = perfect,
            onClose = onDone
        )
    }
}

/** 메인 화면이 비쳐 보이게 어둡게 덮는 배경. 뒤에 있는 화면은 눌리지 않는다. */
@Composable
internal fun RingDim(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(RingDimColor)
            .pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
