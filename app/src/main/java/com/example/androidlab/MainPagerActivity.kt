package com.example.androidlab

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.example.androidlab.alarm.AlarmRingActivity
import com.example.androidlab.alarm.AlarmScheduler
import com.example.androidlab.alarm.AlarmSoundService
import com.example.androidlab.alarm.AppVisibility
import com.example.androidlab.data.Question
import com.example.androidlab.pager.AlarmFragment
import com.example.androidlab.pager.ExplanationFragment
import com.example.androidlab.pager.QuizFragment
import com.example.androidlab.pager.QuizViewModel
import com.example.androidlab.pager.toDisplayText
import java.util.TimeZone

/*
 * 앱의 시작 화면. 화면 세 개를 옆으로 밀어서 계속 돌려 보는 틀이다.
 *   알람 설정 → (밀기) → 문제 등록·풀이 → (밀기) → 해설 → (밀기) → 다시 알람 설정 → ...
 *
 * "끝없이 도는" 방법:
 *  페이지 수를 아주 큰 수(Int.MAX_VALUE)로 알려 주고, 시작 위치를 가운데쯤에 둔다.
 *  position % 3 이 0이면 알람, 1이면 문제, 2이면 해설 화면을 보여 준다.
 *  (사용자가 끝까지 밀 수 없을 만큼 크므로 끝없이 도는 것처럼 보인다)
 *
 * 이 파일에 나오는 Kotlin 표기
 *  - % = 나머지 (Java와 같다)
 *  - when (값) { 0 -> ... } = Java의 switch 와 비슷하다
 */

// 화면 개수
private const val PAGE_COUNT = 3

// 문제 화면의 번호 (0 = 알람, 1 = 문제, 2 = 해설)
private const val QUIZ_PAGE = 1

// 시작 위치. 3의 배수여야 첫 화면이 알람 설정 화면(0번)이 된다.
private const val START_POSITION = (Int.MAX_VALUE / 2) / PAGE_COUNT * PAGE_COUNT

// 아래쪽 표시줄에 쓸 화면 이름
private val PAGE_NAMES = arrayOf("알람", "문제", "해설")

class MainPagerActivity : AppCompatActivity() {

    private lateinit var pager: ViewPager2
    private lateinit var indicator: TextView

    // 문제 화면 · 해설 화면과 같이 쓰는 보관함
    private val vm: QuizViewModel by viewModels()

    // 알림 권한을 요청하는 창 (Android 13 이상). 결과는 따로 쓰지 않는다.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 앱 기본 시간대를 한국 시간으로 고정
        TimeZone.setDefault(AlarmScheduler.koreaTimeZone)
        setContentView(R.layout.activity_pager)

        pager = findViewById(R.id.pager)
        indicator = findViewById(R.id.pageIndicator)

        pager.adapter = CyclePagerAdapter(this)

        // 화면이 바뀔 때마다 아래 표시줄을 갱신한다
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateIndicator(position % PAGE_COUNT)
            }
        })

        // 처음 켰을 때만 시작 위치로 옮긴다. (화면 회전 등으로 다시 만들어질 때는 보던 위치를 유지한다)
        if (savedInstanceState == null) {
            pager.setCurrentItem(START_POSITION, false)
            askNotificationPermission() // 알림 허락도 처음 켰을 때 한 번만 묻는다
            handleSolvedIntent(intent)  // 울림 화면에서 정답을 맞히고 넘어온 경우
        }
        updateIndicator(pager.currentItem % PAGE_COUNT)
    }

    // 앱이 이미 열려 있을 때 울림 화면에서 돌아오면 새로 만들지 않고 여기로 들어온다
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSolvedIntent(intent)
    }

    // 앱 화면이 보이는 동안만 true. 알람이 울릴 때 AlarmReceiver 가 보고, 앱이 열려 있으면 알림 팝업을 건너뛴다.
    override fun onStart() {
        super.onStart()
        AppVisibility.isForeground = true
    }

    override fun onStop() {
        AppVisibility.isForeground = false
        super.onStop()
    }

    // 울림 화면에서 정답을 맞히고 닫았을 때: 그 문제를 해설 화면에 넘기고, 문제 화면으로 이동한다.
    // 사용자는 문제 화면에서 옆으로 밀어서 해설을 본다.
    private fun handleSolvedIntent(intent: Intent) {
        if (!intent.hasExtra(EXTRA_ID)) return

        val q = Question(
            id = intent.getLongExtra(EXTRA_ID, 0L),
            questionText = intent.getStringExtra(EXTRA_TEXT) ?: "",
            choiceA = intent.getStringExtra(EXTRA_A) ?: "",
            choiceB = intent.getStringExtra(EXTRA_B) ?: "",
            choiceC = intent.getStringExtra(EXTRA_C) ?: "",
            correctAnswer = intent.getStringExtra(EXTRA_ANSWER) ?: "",
            explanation = intent.getStringExtra(EXTRA_EXPLANATION) ?: ""
        )
        intent.removeExtra(EXTRA_ID) // 같은 Intent 로 다시 처리하지 않게 지운다

        vm.explainQuestion = q
        vm.quizStatus = "정답입니다! 알람을 껐습니다.\n\n" + q.toDisplayText() +
                "\n\n정답: ${q.correctAnswer}\n\n(옆으로 밀면 해설을 볼 수 있습니다)"

        // 지금 위치가 속한 3개 묶음 안에서 문제 화면(1번)으로 옮긴다
        val current = pager.currentItem
        pager.setCurrentItem(current - current % PAGE_COUNT + QUIZ_PAGE, false)
    }

    override fun onResume() {
        super.onResume()

        // 알람이 울리는 중이면 문제 풀기 화면으로 보낸다. (알림이 안 보여도 앱을 열면 끌 수 있게 하려는 것이다)
        if (AlarmSoundService.isRinging) {
            startActivity(Intent(this, AlarmRingActivity::class.java))
            return
        }

        AlarmScheduler.scheduleAll(this)
    }

    // Android 13 이상은 알림을 보내려면 사용자 허락이 필요하다
    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 아래 표시줄: 지금 화면은 ●, 나머지는 ○. 예) "● 알람   ○ 문제   ○ 해설"
    private fun updateIndicator(page: Int) {
        indicator.text = PAGE_NAMES.indices.joinToString("     ") { i ->
            (if (i == page) "●" else "○") + " " + PAGE_NAMES[i]
        }
    }

    companion object {
        private const val EXTRA_ID = "solvedId"
        private const val EXTRA_TEXT = "solvedText"
        private const val EXTRA_A = "solvedA"
        private const val EXTRA_B = "solvedB"
        private const val EXTRA_C = "solvedC"
        private const val EXTRA_ANSWER = "solvedAnswer"
        private const val EXTRA_EXPLANATION = "solvedExplanation"

        // 울림 화면에서 정답을 맞힌 뒤 앱 화면을 여는 Intent 를 만든다.
        // 문제 내용을 Intent 에 담아 보낸다. (DB 를 다시 읽지 않아도 바로 화면에 쓸 수 있다)
        // CLEAR_TOP + SINGLE_TOP = 앱이 이미 열려 있으면 새로 만들지 않고 그 화면으로 돌아온다.
        fun createSolvedIntent(context: Context, q: Question): Intent =
            Intent(context, MainPagerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_ID, q.id)
                putExtra(EXTRA_TEXT, q.questionText)
                putExtra(EXTRA_A, q.choiceA)
                putExtra(EXTRA_B, q.choiceB)
                putExtra(EXTRA_C, q.choiceC)
                putExtra(EXTRA_ANSWER, q.correctAnswer)
                putExtra(EXTRA_EXPLANATION, q.explanation)
            }
    }

    // 화면(Fragment)을 만들어 ViewPager2에 공급하는 어댑터
    private class CyclePagerAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {

        // 페이지가 끝없이 있는 것처럼 아주 큰 수를 알려 준다
        override fun getItemCount(): Int = Int.MAX_VALUE

        // position 번째 화면을 만든다. 3으로 나눈 나머지로 어떤 화면인지 고른다.
        override fun createFragment(position: Int): Fragment = when (position % PAGE_COUNT) {
            0 -> AlarmFragment()
            1 -> QuizFragment()
            else -> ExplanationFragment()
        }
    }
}
