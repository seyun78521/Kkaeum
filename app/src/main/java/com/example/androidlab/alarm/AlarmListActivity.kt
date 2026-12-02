package com.example.androidlab.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.androidlab.MainActivity
import com.example.androidlab.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/*
 * 알람 설정 화면 (앱의 시작 화면).
 * 알람 추가 / 수정 / 삭제 / 사용 여부 켜고 끄기, 그리고 "문제 관리" 화면으로 가는 버튼이 있다.
 * 알람이 울리는 중에 앱을 열면 울림 화면(AlarmRingActivity)으로 보낸다.
 *
 * 이 파일에 나오는 Kotlin 표기
 *  - lateinit = onCreate에서 나중에 채우는 변수
 *  - registerForActivityResult = 권한 요청 같은 "결과를 돌려받는 창"을 미리 준비해 둔다
 *  - { _, hour, minute -> ... } = 이름 없는 함수(람다). 안 쓰는 값은 _ 로 적는다.
 */
class AlarmListActivity : AppCompatActivity() {

    private lateinit var timeText: TextView
    private lateinit var alarmList: LinearLayout
    private val alarms = mutableListOf<AlarmItem>()
    private var nextId = 1

    private val dayNames = arrayOf(
        "월", "화", "수", "목", "금", "토", "일"
    )

    private val dayValues = intArrayOf(
        Calendar.MONDAY,
        Calendar.TUESDAY,
        Calendar.WEDNESDAY,
        Calendar.THURSDAY,
        Calendar.FRIDAY,
        Calendar.SATURDAY,
        Calendar.SUNDAY
    )

    private val handler = android.os.Handler(
        android.os.Looper.getMainLooper()
    )

    // 1초마다 현재 시각 글자를 바꾼다
    private val clockRunnable = object : Runnable {
        override fun run() {
            val format = SimpleDateFormat(
                "yyyy년 MM월 dd일 a hh:mm:ss",
                Locale.KOREA
            ).apply {
                timeZone = AlarmScheduler.koreaTimeZone
            }
            timeText.text = format.format(Date())

            handler.postDelayed(this, 1000)
        }
    }

    // 알림 권한을 요청하는 창 (Android 13 이상). 결과는 따로 쓰지 않는다.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 앱 기본 시간대를 한국 시간으로 고정
        TimeZone.setDefault(AlarmScheduler.koreaTimeZone)
        setContentView(R.layout.activity_alarm_list)

        timeText = findViewById(R.id.timeText)
        alarmList = findViewById(R.id.alarmList)

        findViewById<Button>(R.id.addAlarmButton)
            .setOnClickListener { showTimePicker() }

        // 문제 등록, 정답 입력, 서버 공유가 있는 화면으로 간다
        findViewById<Button>(R.id.questionButton)
            .setOnClickListener {
                startActivity(Intent(this, MainActivity::class.java))
            }

        askNotificationPermission()
        loadAlarms()
        handler.post(clockRunnable)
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

    private fun loadAlarms() {
        alarms.clear()
        alarms.addAll(AlarmScheduler.load(this))
        nextId = (alarms.maxOfOrNull { it.id } ?: 0) + 1
        renderAlarms()
    }

    private fun showTimePicker(alarm: AlarmItem? = null) {
        val now = Calendar.getInstance(AlarmScheduler.koreaTimeZone)

        // 마지막 값을 false로 두면 AM/PM(오전/오후) 선택 모드로 표시된다
        TimePickerDialog(
            this,
            { _, hour, minute ->
                showDayPicker(hour, minute, alarm)
            },
            alarm?.hour ?: now.get(Calendar.HOUR_OF_DAY),
            alarm?.minute ?: now.get(Calendar.MINUTE),
            false
        ).show()
    }

    private fun showDayPicker(
        hour: Int,
        minute: Int,
        alarm: AlarmItem? = null
    ) {
        val selected = BooleanArray(7) { index ->
            if (alarm == null) {
                true
            } else {
                dayValues[index] in alarm.days
            }
        }

        android.app.AlertDialog.Builder(this)
            .setTitle(
                if (alarm == null) "반복할 요일 선택"
                else "알람 수정 - 반복할 요일"
            )
            .setMultiChoiceItems(
                dayNames, selected
            ) { _, which, checked ->
                selected[which] = checked
            }
            .setPositiveButton("저장") { _, _ ->
                val days = mutableSetOf<Int>()

                for (i in selected.indices) {
                    if (selected[i]) days.add(dayValues[i])
                }

                if (days.isEmpty()) {
                    Toast.makeText(
                        this,
                        "반복할 요일을 하나 이상 선택해 주세요.",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setPositiveButton
                }

                if (alarm == null) {
                    val newAlarm = AlarmItem(
                        id = nextId++,
                        hour = hour,
                        minute = minute,
                        days = days
                    )
                    alarms.add(newAlarm)
                } else {
                    alarm.hour = hour
                    alarm.minute = minute
                    alarm.days.clear()
                    alarm.days.addAll(days)
                }

                AlarmScheduler.save(this, alarms)
                renderAlarms()
                requestPermissionAndSchedule()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun deleteAlarm(alarm: AlarmItem) {
        android.app.AlertDialog.Builder(this)
            .setTitle("알람 삭제")
            .setMessage(
                "${AlarmScheduler.formatAmPm(alarm.hour, alarm.minute)} 알람을 삭제할까요?"
            )
            .setPositiveButton("삭제") { _, _ ->
                AlarmScheduler.cancel(this, alarm)
                alarms.removeAll { it.id == alarm.id }
                AlarmScheduler.save(this, alarms)
                renderAlarms()

                Toast.makeText(
                    this,
                    "알람이 삭제되었습니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // 알람에 필요한 권한을 확인하고 예약한다.
    // 정확한 알람 권한(Android 12 이상) → 예약 → 잠금 화면 위 표시 권한(Android 14 이상) 순서다.
    private fun requestPermissionAndSchedule() {
        val manager = getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !manager.canScheduleExactAlarms()
        ) {
            Toast.makeText(
                this,
                "정확한 알람 권한을 허용해 주세요.",
                Toast.LENGTH_LONG
            ).show()

            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }

        AlarmScheduler.scheduleAll(this)

        Toast.makeText(
            this,
            "알람이 저장되고 예약되었습니다.",
            Toast.LENGTH_SHORT
        ).show()

        // Android 14 이상은 잠금 화면 위에 화면을 띄우는 권한이 꺼져 있을 수 있다
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val notificationManager = getSystemService(NotificationManager::class.java)
            if (!notificationManager.canUseFullScreenIntent()) {
                Toast.makeText(
                    this,
                    "잠금 화면에서 문제 화면이 뜨도록 전체 화면 알림을 허용해 주세요.",
                    Toast.LENGTH_LONG
                ).show()

                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        }
    }

    // 알람 목록을 화면에 그린다. (한 줄 = 시각 + 요일 + 사용 스위치 + 수정 + 삭제)
    private fun renderAlarms() {
        alarmList.removeAllViews()

        for (alarm in alarms) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 12, 8, 12)
            }

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            val timeLabel = TextView(this).apply {
                text = AlarmScheduler.formatAmPm(alarm.hour, alarm.minute)
                textSize = 24f
            }

            val selectedDays = dayNames.filterIndexed { index, _ ->
                dayValues[index] in alarm.days
            }.joinToString(" ")

            val description = TextView(this).apply {
                text = "알람 ${alarm.id} · $selectedDays"
                textSize = 14f
            }

            info.addView(timeLabel)
            info.addView(description)

            val toggle = Switch(this).apply {
                text = "사용"
                isChecked = alarm.enabled

                setOnCheckedChangeListener { _, checked ->
                    alarm.enabled = checked
                    AlarmScheduler.save(this@AlarmListActivity, alarms)

                    if (checked) {
                        requestPermissionAndSchedule()
                    } else {
                        AlarmScheduler.cancel(
                            this@AlarmListActivity, alarm
                        )
                    }
                }
            }

            val editButton = Button(this).apply {
                text = "수정"
                setOnClickListener {
                    showTimePicker(alarm)
                }
            }

            val deleteButton = Button(this).apply {
                text = "삭제"
                setOnClickListener {
                    deleteAlarm(alarm)
                }
            }

            row.addView(
                info,
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )
            row.addView(toggle)
            row.addView(editButton)
            row.addView(deleteButton)

            alarmList.addView(row)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockRunnable)
        super.onDestroy()
    }
}
