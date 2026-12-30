package com.kkaeum.alarm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kkaeum.alarm.ui.AppState
import com.kkaeum.alarm.ui.WakeApp
import com.kkaeum.alarm.ui.WakeTheme
import java.util.TimeZone

/**
 * 앱의 메인 화면. 화면은 Compose(WakeApp), 알람 저장·예약은 AlarmScheduler 가 맡는다.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var state: AppState
    private var splashStartedAt = 0L

    companion object {
        // 체크 표시 애니메이션(약 670ms)이 끝난 뒤 첫 화면을 그린다.
        private const val SPLASH_MIN_VISIBLE_MS = 670L
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        splashStartedAt = SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)

        TimeZone.setDefault(AlarmScheduler.koreaTimeZone)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        state = AppState(applicationContext)

        handleRingIntent(intent)
        restoreRingingAlarm()

        setContent {
            WakeTheme {
                WakeApp(state)
            }
        }

        holdSplashUntilCheckAnimationFinishes()
    }

    /**
     * 스플래시를 직접 움직이거나 페이드하지 않는다.
     * 체크 애니메이션이 끝날 때까지 첫 앱 프레임만 잠시 보류하고,
     * 이후 스플래시는 Android/One UI의 기본 전환으로 자동 종료된다.
     */
    private fun holdSplashUntilCheckAnimationFinishes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

        val decorView = window.decorView
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val elapsed = SystemClock.elapsedRealtime() - splashStartedAt
                if (elapsed < SPLASH_MIN_VISIBLE_MS) {
                    decorView.postInvalidateOnAnimation()
                    return false
                }

                if (decorView.viewTreeObserver.isAlive) {
                    decorView.viewTreeObserver.removeOnPreDrawListener(this)
                }
                return true
            }
        }
        decorView.viewTreeObserver.addOnPreDrawListener(listener)
    }

    /** 이미 메인 화면이 열려 있을 때 알람이 울리거나 알림을 누르면 여기로 들어온다 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRingIntent(intent)
    }

    /** 알람이 울려서 들어왔으면 메인 화면 위에 문제 창을 띄운다 */
    private fun handleRingIntent(intent: Intent?) {
        if (intent?.hasExtra(AlarmRing.EXTRA_ALARM_ID) == true) {
            state.ringingAlarmId = intent.getIntExtra(AlarmRing.EXTRA_ALARM_ID, 0)
            // 잠금 화면 위에도 문제 창이 보이고 화면이 켜지도록 (문제를 다 풀면 WakeApp 에서 되돌린다)
            AlarmRing.showOverLockScreen(this, true)
        }
    }

    /**
     * 알람이 울리는 중인데 알림이 아니라 앱 아이콘으로 들어온 경우에도 문제 창을 띄운다.
     * (문제를 풀다가 최근 앱에서 지워도 소리는 계속 나기 때문에, 다시 들어오면 밀어서 시작부터 이어져야 한다)
     */
    private fun restoreRingingAlarm() {
        if (state.ringingAlarmId != null) return
        val alarmId = AlarmRing.ringingAlarmId ?: return
        state.ringingAlarmId = alarmId
        AlarmRing.showOverLockScreen(this, true)
    }

    override fun onDestroy() {
        state.close()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        AlarmRing.appVisible = true
    }

    override fun onStop() {
        AlarmRing.appVisible = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // 알람 화면에서 문제를 푼 기록이나 권한 변경을 다시 읽고, 알람 예약도 최신으로 맞춘다
        state.reload()
        AlarmScheduler.scheduleAll(this)
        restoreRingingAlarm()
    }
}
