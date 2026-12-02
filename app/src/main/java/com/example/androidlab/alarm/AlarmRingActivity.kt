package com.example.androidlab.alarm

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.androidlab.MainPagerActivity
import com.example.androidlab.R
import com.example.androidlab.data.AppDatabase
import com.example.androidlab.data.Question
import com.example.androidlab.tts.QuestionReader
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * 알람이 울릴 때 뜨는 화면. 잠금 화면 위에도 뜬다.
 * 흐름: 울림 (밀어서 시작) → 문제 읽기 → 5초 안에 A/B/C 선택 → 정답이면 알람 끄기 / 오답이면 계속 울리고 다음 문제
 * 해설은 이 화면에 바로 보여 주지 않는다. 닫으면 앱의 문제 화면으로 가고, 옆으로 밀어서 해설 화면에서 본다.
 * 정답이 입력된 문제가 하나도 없으면 문제 없이 끌 수 있는 버튼을 보여 준다. (알람을 끌 방법이 없어지는 것을 막으려는 것이다)
 *
 * 이 파일에 나오는 Kotlin 표기
 *  - lifecycleScope.launch { ... } = 화면이 살아 있는 동안만 도는 백그라운드 작업을 시작한다.
 *  - 타입 뒤의 ? (예: Question?) = null일 수도 있다는 뜻
 *  - return@launch = 이 작업 블록을 끝낸다
 *  - object : 인터페이스 { } = 이름 없는 클래스를 바로 만든다
 */
class AlarmRingActivity : AppCompatActivity() {

    private lateinit var reader: QuestionReader
    private lateinit var ringingGroup: LinearLayout
    private lateinit var solvingGroup: LinearLayout
    private lateinit var swipeBar: SeekBar
    private lateinit var solveText: TextView
    private lateinit var choiceRow: LinearLayout
    private lateinit var nextButton: Button
    private lateinit var closeButton: Button

    private var alarmId = 0

    // 지금 돌고 있는 "문제 풀기" 작업. 다음 문제로 넘어갈 때 취소한다.
    private var solveJob: Job? = null

    // 지금 푸는 문제와, 사용자가 마지막으로 고른 답("A"/"B"/"C", 안 골랐으면 "")
    private var question: Question? = null
    private var selectedAnswer = ""

    // 답이 확정됐는가? true 가 되면 A/B/C 를 눌러도 답이 바뀌지 않는다.
    private var isConfirmed = false

    // 같은 문제가 연속으로 나오지 않게 직전 문제 번호를 기억한다
    private var lastQuestionId = -1L

    // 알람을 이미 껐는가? (껐다면 소리 멈춤/재개 명령을 보내지 않는다)
    private var alarmStopped = false

    // 정답을 맞힌 문제. 닫을 때 앱 화면에 넘겨서 해설 화면이 보여 줄 수 있게 한다. 못 맞혔으면 null.
    private var solvedQuestion: Question? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        setContentView(R.layout.activity_alarm_ring)

        // 이미 꺼진 알람이면(예: 예전 알림을 눌렀을 때) 화면을 닫는다
        if (!AlarmSoundService.isRinging) {
            finish()
            return
        }

        alarmId = intent.getIntExtra("alarmId", 0)
        reader = QuestionReader(applicationContext, forAlarm = true)

        ringingGroup = findViewById(R.id.ringingGroup)
        solvingGroup = findViewById(R.id.solvingGroup)
        swipeBar = findViewById(R.id.swipeBar)
        solveText = findViewById(R.id.solveText)
        choiceRow = findViewById(R.id.choiceRow)
        nextButton = findViewById(R.id.nextButton)
        closeButton = findViewById(R.id.closeButton)

        // 알람 시각을 보여 준다. 찾지 못하면(알림에서 들어온 경우 등) 비워 둔다.
        val alarm = AlarmScheduler.load(this).find { it.id == alarmId }
        findViewById<TextView>(R.id.ringTimeText).text =
            if (alarm != null) AlarmScheduler.formatAmPm(alarm.hour, alarm.minute) else ""

        // 뒤로 가기 버튼으로 화면을 닫지 못하게 막는다
        onBackPressedDispatcher.addCallback(this) { }

        // 막대를 오른쪽 끝(90 이상)까지 밀고 손을 떼면 문제 풀기를 시작한다. 아니면 처음으로 되돌린다.
        swipeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {
                if (swipeBar.progress >= 90) {
                    startSolving()
                } else {
                    swipeBar.progress = 0
                }
            }
        })

        findViewById<Button>(R.id.choiceAButton).setOnClickListener { selectAnswer("A") }
        findViewById<Button>(R.id.choiceBButton).setOnClickListener { selectAnswer("B") }
        findViewById<Button>(R.id.choiceCButton).setOnClickListener { selectAnswer("C") }

        nextButton.setOnClickListener { loadNextQuestion() }

        // 알람을 끄고 화면을 닫는다. 정답을 맞힌 뒤, 또는 문제가 하나도 없을 때 보인다.
        // 정답을 맞혔다면 앱의 문제 화면으로 이동한다. (그 문제의 해설은 옆으로 밀어서 볼 수 있다)
        closeButton.setOnClickListener {
            stopAlarm()
            val solved = solvedQuestion
            if (solved != null) {
                startActivity(MainPagerActivity.createSolvedIntent(this, solved))
            }
            finish()
        }
    }

    // 잠금 화면 위에 화면을 띄우고, 화면을 켜고, 꺼지지 않게 한다
    @Suppress("DEPRECATION")
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // 울림 화면에서 문제 풀이 화면으로 바꾼다
    private fun startSolving() {
        ringingGroup.visibility = View.GONE
        solvingGroup.visibility = View.VISIBLE
        loadNextQuestion()
    }

    // 정답이 입력된 문제를 랜덤으로 1개 꺼내 읽어 준다.
    // 다 읽은 뒤 5초를 기다렸다가, 답을 확정하고 정오답을 처리한다.
    private fun loadNextQuestion() {
        solveJob?.cancel()
        solveJob = lifecycleScope.launch {
            val dao = AppDatabase.getInstance(applicationContext).questionDao()

            // 직전과 같은 문제가 나오면 최대 3번 다시 뽑는다. (문제가 1개뿐이면 같은 문제가 나온다)
            var picked = dao.getRandomWithAnswer()
            var tries = 0
            while (picked != null && picked.id == lastQuestionId && tries < 3) {
                picked = dao.getRandomWithAnswer()
                tries++
            }

            // 정답이 입력된 문제가 없으면 문제 없이 끌 수 있게 한다
            if (picked == null) {
                showNoQuestion()
                return@launch
            }

            val q: Question = picked
            question = q
            lastQuestionId = q.id
            selectedAnswer = ""
            isConfirmed = false

            choiceRow.visibility = View.VISIBLE
            nextButton.visibility = View.GONE
            closeButton.visibility = View.GONE

            // 문제를 읽는 동안에는 알람음을 잠깐 멈춘다
            pauseAlarmSound()
            showSolveScreen("읽는 중... (A / B / C 를 골라도 됩니다)")

            // 소리로 읽는다. 다 읽을 때까지 여기서 기다린다. (실패하면 false)
            val readOk = reader.read(q)

            // 읽기가 끝난 뒤 5초 동안 답을 바꿀 수 있다
            showSolveScreen("읽기 끝! 5초 안에 답을 골라 주세요")
            delay(5000)

            // 마지막에 고른 답으로 확정하고 결과를 처리한다
            isConfirmed = true
            showResult(q, readOk)
        }
    }

    // 정답이 입력된 문제가 하나도 없을 때
    private fun showNoQuestion() {
        resumeAlarmSound()
        choiceRow.visibility = View.GONE
        nextButton.visibility = View.GONE
        solveText.text = "정답이 입력된 문제가 없습니다.\n문제 없이 알람을 끌 수 있습니다."
        closeButton.text = "알람 끄기"
        closeButton.visibility = View.VISIBLE
    }

    // A/B/C 버튼을 눌렀을 때: 확정되기 전까지는 여러 번 눌러도 마지막에 누른 것만 남는다
    private fun selectAnswer(letter: String) {
        if (question == null || isConfirmed) return

        selectedAnswer = letter
        showSolveScreen("답을 골라 주세요 (마지막에 고른 답으로 확정됩니다)")
    }

    // 문제 풀기 화면을 글자로 그린다. 안내 글 + 문제 + 지금 고른 답
    private fun showSolveScreen(guide: String) {
        val q = question ?: return

        val selected = selectedAnswer.ifEmpty { "(아직 안 골랐음)" }
        solveText.text = guide + "\n\n" + questionToText(q) + "\n\n선택한 답: $selected"
    }

    // 확정 후 결과 처리.
    // 정답: 알람을 끈다 (해설은 앱 화면에서) / 오답이나 무응답: 알람이 다시 울리고 "다음 문제" 버튼이 나온다.
    // (오답일 때는 정답을 알려 주지 않는다. 다음 문제에서 같은 문제가 나와도 답을 외워 풀 수 없게 하려는 것이다)
    private fun showResult(q: Question, readOk: Boolean) {
        val readNote = if (readOk) "" else "(읽기에 실패했습니다. 소리 설정을 확인해 주세요)\n\n"
        choiceRow.visibility = View.GONE

        if (selectedAnswer == q.correctAnswer) {
            stopAlarm()
            solvedQuestion = q

            // 해설은 여기서 보여 주지 않는다. 닫은 뒤 앱 화면에서 옆으로 밀어서 본다.
            var text = readNote + "정답입니다! 알람을 껐습니다.\n\n" +
                    questionToText(q) + "\n\n정답: ${q.correctAnswer}"
            if (q.explanation.isNotEmpty()) {
                text += "\n\n해설은 닫은 뒤 앱 화면에서 옆으로 밀어서 볼 수 있습니다."
            }
            solveText.text = text

            closeButton.text = "닫기"
            closeButton.visibility = View.VISIBLE
        } else {
            resumeAlarmSound()

            val result = if (selectedAnswer.isEmpty()) {
                "답을 고르지 않았습니다."
            } else {
                "오답입니다. (내 답: $selectedAnswer)"
            }
            solveText.text = readNote + questionToText(q) + "\n\n" + result + "\n알람이 계속 울립니다."

            nextButton.visibility = View.VISIBLE
        }
    }

    // 문제를 화면에 보여줄 글로 만든다
    private fun questionToText(q: Question): String =
        "${q.questionText}\n\nA. ${q.choiceA}\nB. ${q.choiceB}\nC. ${q.choiceC}"

    // ===== 알람음 제어 =====

    private fun pauseAlarmSound() = sendToService(AlarmSoundService.ACTION_PAUSE)

    private fun resumeAlarmSound() = sendToService(AlarmSoundService.ACTION_RESUME)

    // 알람음 서비스에 명령(PAUSE / RESUME)을 보낸다. 실패해도 화면이 죽지 않게 오류는 무시한다.
    private fun sendToService(action: String) {
        if (alarmStopped) return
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

    // 알람을 완전히 끈다. 소리 서비스를 끝내고 알림을 지운다.
    private fun stopAlarm() {
        if (alarmStopped) return
        alarmStopped = true

        AlarmSoundService.isRinging = false
        stopService(Intent(this, AlarmSoundService::class.java))

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(alarmId)
    }

    override fun onDestroy() {
        solveJob?.cancel()
        if (::reader.isInitialized) {
            reader.shutdown()
        }
        // 알람이 안 꺼진 채 화면이 닫히면, 멈춰 둔 알람음을 다시 켠다
        resumeAlarmSound()
        super.onDestroy()
    }
}
