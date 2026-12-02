package com.example.myalarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.example.myalarm.data.AppDatabase
import com.example.myalarm.data.Question
import com.example.myalarm.tts.QuestionReader
import com.example.myalarm.ui.RingPhase
import com.example.myalarm.ui.RingQuizScreen
import com.example.myalarm.ui.RingQuizState
import com.example.myalarm.ui.WakeTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * 알람이 울릴 때 뜨는 화면. 잠금 화면 위에도 뜨고, 뒤로가기로 닫을 수 없다.
 * 흐름: 울림 (밀어서 시작) → 문제 읽기 → 5초 안에 A/B/C 선택 → 정답이면 다음 문제(또는 알람 끄기) / 오답이면 계속 울리고 다음 문제
 * 알람을 끄려면 정답을 "난이도에 정한 수"만큼 맞혀야 한다. (쉬움 2 / 보통 3 / 어려움 5)
 * 정답이 입력된 문제가 하나도 없으면 문제 없이 끌 수 있다. (알람을 끌 방법이 없어지는 것을 막으려는 것이다)
 * EXTRA_TEST = true 이면 "알람 테스트"용이다. 알람음/알림/풀이 기록은 건드리지 않고 문제만 풀어 본다.
 */
class AlarmRingActivity : ComponentActivity() {

    private lateinit var reader: QuestionReader
    private val state = RingQuizState()      // 화면에 보여 줄 값들

    private var alarmId = 0
    private var isTest = false

    // 지금 돌고 있는 "문제 풀기" 작업. 다음 문제로 넘어갈 때 취소한다.
    private var solveJob: Job? = null

    // 답이 확정됐는가? true 가 되면 A/B/C 를 눌러도 답이 바뀌지 않는다.
    private var isConfirmed = false

    private var lastQuestionId = -1L                 // 직전 문제 (연속으로 나오지 않게)
    private val solvedIds = mutableSetOf<Long>()     // 이번 알람에서 맞힌 문제들
    private var anyWrong = false                     // 한 번이라도 틀렸는가
    private var alarmStopped = false                 // 알람을 이미 껐는가

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val newId = intent.getIntExtra(EXTRA_ALARM_ID, 0)
        val newTest = intent.getBooleanExtra(EXTRA_TEST, false)

        // 이미 열려 있는 화면과 다른 알람(또는 테스트<->실제)이면 새 알람 기준으로 다시 시작한다.
        // 같은 알람의 알림을 다시 눌렀을 때는 풀던 문제를 그대로 둔다.
        if (newId != alarmId || newTest != isTest) {
            setIntent(intent)
            recreate()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()

        alarmId = intent.getIntExtra(EXTRA_ALARM_ID, 0)
        isTest = intent.getBooleanExtra(EXTRA_TEST, false)

        // 이미 꺼진 알람이면(예: 예전 알림을 눌렀을 때) 화면을 닫는다
        if (!isTest && !AlarmSoundService.isRinging) {
            finish()
            return
        }

        // 테스트는 알람 볼륨이 아니라 보통 미디어 볼륨으로 읽는다
        // 테스트·연습도 알람 볼륨 스트림으로 읽는다. (미디어 볼륨이 0이어도 들리게 한다)
        reader = QuestionReader(applicationContext, forAlarm = true)

        val alarm = AlarmScheduler.load(this).find { it.id == alarmId }
        val difficulty = alarm?.difficulty ?: Difficulty.NORMAL
        val label = alarm?.label?.takeIf { it.isNotBlank() } ?: "알람"
        val practiceTitle = intent.getStringExtra(EXTRA_TITLE)
        val timeText = if (alarm != null) AlarmScheduler.formatAmPm(alarm.hour, alarm.minute) else ""
        state.needCount = difficulty.count

        setContent {
            WakeTheme {
                // 알람을 끄기 전에는 뒤로가기로 나갈 수 없다
                BackHandler(enabled = true) { }

                RingQuizScreen(
                    state = state,
                    heading = if (practiceTitle != null) "PRACTICE" else if (isTest) "ALARM TEST" else "ALARM MISSION",
                    title = practiceTitle ?: "$label 알람이에요!",
                    timeText = timeText,
                    onSlideDone = { loadNextQuestion() },
                    onChoose = { selectAnswer(it) },
                    onNext = { loadNextQuestion() },
                    onClose = {
                        stopAlarm()
                        finish()
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AlarmSoundService.visibleScreens++
    }

    override fun onResume() {
        super.onResume()
        // 문제 화면이 보이면 위에 떠 있던 "문제 풀고 끄기" 팝업은 자동으로 치운다.
        // (소리 서비스의 상시 알림은 남아 있어서, 화면을 나가도 다시 돌아올 수 있다)
        if (!isTest) {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(alarmId)
        }
    }

    override fun onStop() {
        AlarmSoundService.visibleScreens = maxOf(0, AlarmSoundService.visibleScreens - 1)
        super.onStop()
    }

    // 잠금 화면 위에 화면을 띄우고, 화면을 켜고, 꺼지지 않게 한다
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // 정답이 입력된 문제를 랜덤으로 1개 꺼내 읽어 준다.
    // 다 읽은 뒤 5초를 기다렸다가, 답을 확정하고 정오답을 처리한다.
    private fun loadNextQuestion() {
        solveJob?.cancel()
        solveJob = lifecycleScope.launch {
            val dao = AppDatabase.getInstance(applicationContext).questionDao()

            // 정답이 입력된 문제 수. 문제가 모자라면 필요한 정답 수를 줄인다. (같은 문제를 여러 번 풀지 않게)
            val answeredCount = dao.getAll().count { it.correctAnswer.isNotEmpty() }
            if (answeredCount == 0) {
                showNoQuestion()
                return@launch
            }
            state.needCount = minOf(state.needCount, answeredCount)

            // 직전 문제나 이미 맞힌 문제가 나오면 최대 10번 다시 뽑는다
            var picked = dao.getRandomWithAnswer()
            var tries = 0
            while (picked != null &&
                (picked.id == lastQuestionId && answeredCount > 1 || picked.id in solvedIds) &&
                tries < 10
            ) {
                picked = dao.getRandomWithAnswer()
                tries++
            }
            val q: Question = picked ?: run {
                showNoQuestion()
                return@launch
            }

            lastQuestionId = q.id
            state.question = q
            state.selected = ""
            state.readFailed = false
            isConfirmed = false
            state.phase = RingPhase.Reading

            // 문제를 읽는 동안에는 알람음을 잠깐 멈춘다
            sendToService(AlarmSoundService.ACTION_PAUSE)

            // 소리로 읽는다. 다 읽을 때까지 여기서 기다린다. (실패하면 false)
            state.readFailed = !reader.read(q)

            // 읽기가 끝난 뒤 5초 동안 답을 바꿀 수 있다
            state.phase = RingPhase.Choosing
            for (sec in 5 downTo 1) {
                state.secondsLeft = sec
                delay(1000)
            }

            // 마지막에 고른 답으로 확정하고 결과를 처리한다
            isConfirmed = true
            showResult(q)
        }
    }

    // 정답이 입력된 문제가 하나도 없을 때
    private fun showNoQuestion() {
        sendToService(AlarmSoundService.ACTION_RESUME)
        state.phase = RingPhase.NoQuestion
    }

    // A/B/C 를 눌렀을 때: 확정되기 전까지는 여러 번 눌러도 마지막에 누른 것만 남는다
    private fun selectAnswer(letter: String) {
        if (state.question == null || isConfirmed) return
        state.selected = letter
    }

    // 확정 후 결과 처리.
    // 정답: 필요한 수만큼 맞혔으면 알람을 끈다 / 오답이나 무응답: 알람이 다시 울리고 "다음 문제" 버튼이 나온다.
    private fun showResult(q: Question) {
        if (state.selected == q.correctAnswer) {
            solvedIds.add(q.id)
            state.solvedCount++
            recordResult(q, null)

            if (state.solvedCount >= state.needCount) {
                stopAlarm()
                // 한 번도 안 틀리고 끈 날만 "한 번에 끈 날"로 기록
                if (!isTest && !anyWrong) AppStore.markSuccessDay(applicationContext)
                state.phase = RingPhase.Done
            } else {
                state.phase = RingPhase.Correct
            }
        } else {
            anyWrong = true
            recordResult(q, state.selected.ifEmpty { "(무응답)" })
            sendToService(AlarmSoundService.ACTION_RESUME)
            state.phase = RingPhase.Wrong
        }
    }

    // 풀이 기록에 남긴다. firstWrong = 틀린 답 (맞혔으면 null). 테스트는 기록하지 않는다.
    private fun recordResult(q: Question, firstWrong: String?) {
        if (isTest) return
        AppStore.recordProblemResult(applicationContext, q.toProblem(), firstWrong)
    }

    // 알람음 서비스에 명령(PAUSE / RESUME)을 보낸다. 실패해도 화면이 죽지 않게 오류는 무시한다.
    private fun sendToService(action: String) {
        if (isTest || alarmStopped) return
        try {
            startService(
                Intent(this, AlarmSoundService::class.java).apply {
                    this.action = action
                }
            )
        } catch (e: Exception) {
            // 백그라운드 제한 등으로 보내지 못한 경우
        }
    }

    // 알람을 완전히 끈다. 소리 서비스를 끝내고 알림을 지운다. (테스트는 아무것도 하지 않는다)
    private fun stopAlarm() {
        if (isTest || alarmStopped) return
        alarmStopped = true

        AlarmSoundService.isRinging = false
        startService(
            Intent(this, AlarmSoundService::class.java).apply {
                action = AlarmSoundService.ACTION_STOP
            }
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(alarmId)
    }

    override fun onDestroy() {
        solveJob?.cancel()
        if (::reader.isInitialized) {
            reader.shutdown()
            // 알람이 안 꺼진 채 화면이 닫히면, 멈춰 둔 알람음을 다시 켠다
            sendToService(AlarmSoundService.ACTION_RESUME)
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ALARM_ID = "alarmId"
        const val EXTRA_TEST = "test"
        const val EXTRA_TITLE = "title"   // 내 문제 연습일 때 화면 제목

        /** 알림에서 이 화면을 여는 PendingIntent */
        fun pendingIntent(context: Context, alarmId: Int): PendingIntent {
            val intent = Intent(context, AlarmRingActivity::class.java).apply {
                putExtra(EXTRA_ALARM_ID, alarmId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            return PendingIntent.getActivity(
                context,
                alarmId + 30000,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** "알람 테스트"로 이 화면을 여는 Intent */
        fun testIntent(context: Context, alarmId: Int, title: String? = null): Intent =
            Intent(context, AlarmRingActivity::class.java).apply {
                putExtra(EXTRA_ALARM_ID, alarmId)
                putExtra(EXTRA_TEST, true)
                if (title != null) putExtra(EXTRA_TITLE, title)
            }
    }
}
