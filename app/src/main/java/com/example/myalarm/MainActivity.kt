package com.example.myalarm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.myalarm.ui.AppState
import com.example.myalarm.ui.WakeApp
import com.example.myalarm.ui.WakeTheme
import java.util.TimeZone

/**
 * 앱의 메인 화면.
 * 예전에는 XML 레이아웃으로 알람 목록을 그렸지만, 지금은 Compose 화면(WakeApp)이
 * 알람 저장·예약 로직(AlarmScheduler)을 그대로 사용한다.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var state: AppState

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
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

        setContent {
            WakeTheme {
                WakeApp(state)
            }
        }
    }

    override fun onDestroy() {
        state.close()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        AlarmSoundService.visibleScreens++
    }

    override fun onStop() {
        AlarmSoundService.visibleScreens = maxOf(0, AlarmSoundService.visibleScreens - 1)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()

        // 알람이 울리는 중이면 문제 풀기 화면으로 보낸다. (알림이 안 보여도 앱을 열면 끌 수 있게 하려는 것이다)
        if (AlarmSoundService.isRinging) {
            startActivity(
                Intent(this, AlarmRingActivity::class.java)
                    .putExtra(AlarmRingActivity.EXTRA_ALARM_ID, AlarmSoundService.ringingAlarmId)
            )
            return
        }

        // 알람 화면에서 문제를 푼 기록이나 권한 변경을 다시 읽고, 알람 예약도 최신으로 맞춘다
        state.reload()
        AlarmScheduler.scheduleAll(this)
    }
}
