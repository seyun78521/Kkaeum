package com.example.androidlab.pager

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.example.androidlab.R
import com.example.androidlab.alarm.AlarmItem
import com.example.androidlab.alarm.AlarmScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/*
 * 알람 설정 화면 (예전 AlarmListActivity 를 Fragment 로 옮긴 것).
 * 알람 추가 / 수정 / 삭제 / 사용 여부 켜고 끄기.
 *
 * 예전과 달라진 점
 *  - "문제 관리" 버튼이 없다. 옆으로 밀면 문제 화면이 나온다.
 *  - 알림 권한 요청, 울리는 중인지 확인, 알람 재예약은 MainPagerActivity 가 한다.
 *  - 시계는 이 화면이 눈앞에 있을 때만 돈다. (onResume 에서 시작, onPause 에서 멈춤)
 *  - 화면 안에서 this 대신 requireContext() 를 쓴다. (Fragment 는 Context 가 아니라서)
 */
class AlarmFragment : Fragment(R.layout.fragment_alarm) {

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

    private val handler = Handler(Looper.getMainLooper())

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

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        timeText = view.findViewById(R.id.timeText)
        alarmList = view.findViewById(R.id.alarmList)

        view.findViewById<Button>(R.id.addAlarmButton)
            .setOnClickListener { showTimePicker() }

        loadAlarms()
    }

    override fun onResume() {
        super.onResume()
        handler.post(clockRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(clockRunnable)
        super.onPause()
    }

    private fun loadAlarms() {
        alarms.clear()
        alarms.addAll(AlarmScheduler.load(requireContext()))
        nextId = (alarms.maxOfOrNull { it.id } ?: 0) + 1
        renderAlarms()
    }

    private fun showTimePicker(alarm: AlarmItem? = null) {
        val now = Calendar.getInstance(AlarmScheduler.koreaTimeZone)

        // 마지막 값을 false로 두면 AM/PM(오전/오후) 선택 모드로 표시된다
        TimePickerDialog(
            requireContext(),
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

        android.app.AlertDialog.Builder(requireContext())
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
                        requireContext(),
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

                AlarmScheduler.save(requireContext(), alarms)
                renderAlarms()
                requestPermissionAndSchedule()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun deleteAlarm(alarm: AlarmItem) {
        android.app.AlertDialog.Builder(requireContext())
            .setTitle("알람 삭제")
            .setMessage(
                "${AlarmScheduler.formatAmPm(alarm.hour, alarm.minute)} 알람을 삭제할까요?"
            )
            .setPositiveButton("삭제") { _, _ ->
                AlarmScheduler.cancel(requireContext(), alarm)
                alarms.removeAll { it.id == alarm.id }
                AlarmScheduler.save(requireContext(), alarms)
                renderAlarms()

                Toast.makeText(
                    requireContext(),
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
        val context = requireContext()
        val manager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !manager.canScheduleExactAlarms()
        ) {
            Toast.makeText(
                context,
                "정확한 알람 권한을 허용해 주세요.",
                Toast.LENGTH_LONG
            ).show()

            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
            startActivity(intent)
            return
        }

        AlarmScheduler.scheduleAll(context)

        Toast.makeText(
            context,
            "알람이 저장되고 예약되었습니다.",
            Toast.LENGTH_SHORT
        ).show()

        // Android 14 이상은 잠금 화면 위에 화면을 띄우는 권한이 꺼져 있을 수 있다
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val notificationManager = context.getSystemService(NotificationManager::class.java)
            if (!notificationManager.canUseFullScreenIntent()) {
                Toast.makeText(
                    context,
                    "잠금 화면에서 문제 화면이 뜨도록 전체 화면 알림을 허용해 주세요.",
                    Toast.LENGTH_LONG
                ).show()

                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:${context.packageName}")
                )
                startActivity(intent)
            }
        }
    }

    // 알람 목록을 화면에 그린다. (한 줄 = 시각 + 요일 + 사용 스위치 + 수정 + 삭제)
    private fun renderAlarms() {
        val context = requireContext()
        alarmList.removeAllViews()

        for (alarm in alarms) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 12, 8, 12)
            }

            val info = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }

            val timeLabel = TextView(context).apply {
                text = AlarmScheduler.formatAmPm(alarm.hour, alarm.minute)
                textSize = 24f
            }

            val selectedDays = dayNames.filterIndexed { index, _ ->
                dayValues[index] in alarm.days
            }.joinToString(" ")

            val description = TextView(context).apply {
                text = "알람 ${alarm.id} · $selectedDays"
                textSize = 14f
            }

            info.addView(timeLabel)
            info.addView(description)

            val toggle = Switch(context).apply {
                text = "사용"
                isChecked = alarm.enabled

                setOnCheckedChangeListener { _, checked ->
                    alarm.enabled = checked
                    AlarmScheduler.save(context, alarms)

                    if (checked) {
                        requestPermissionAndSchedule()
                    } else {
                        AlarmScheduler.cancel(context, alarm)
                    }
                }
            }

            val editButton = Button(context).apply {
                text = "수정"
                setOnClickListener {
                    showTimePicker(alarm)
                }
            }

            val deleteButton = Button(context).apply {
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
}
