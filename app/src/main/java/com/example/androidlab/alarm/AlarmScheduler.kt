package com.example.androidlab.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/*
 * 알람을 저장하고(SharedPreferences) 시스템 알람(AlarmManager)에 예약하는 도구.
 * 알람 목록은 JSON 글자로 바꿔서 폰에 저장한다.
 *
 * 이 파일에 나오는 Kotlin 표기
 *  - object = 객체가 딱 하나만 있는 클래스. AlarmScheduler.load(...) 처럼 바로 부를 수 있다. (Java의 static 메서드 모음과 비슷하다)
 *  - ?: return result = 왼쪽이 null이면 함수를 끝내고 result를 돌려준다
 */
object AlarmScheduler {
    private const val PREFS = "MyAlarmPrefs"
    private const val KEY = "alarms"
    val koreaTimeZone: TimeZone = TimeZone.getTimeZone("Asia/Seoul")

    // 24시간(0~23)을 "오전/오후 hh:mm" 글자로 바꾼다
    fun formatAmPm(hour: Int, minute: Int): String {
        val amPm = if (hour < 12) "오전" else "오후"
        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return String.format(Locale.KOREA, "%s %02d:%02d", amPm, displayHour, minute)
    }

    // 저장된 알람 목록을 읽어 온다. 저장된 것이 없으면 빈 목록.
    fun load(context: Context): MutableList<AlarmItem> {
        val result = mutableListOf<AlarmItem>()
        val json = context.getSharedPreferences(
            PREFS, Context.MODE_PRIVATE
        ).getString(KEY, null) ?: return result

        try {
            val array = JSONArray(json)

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val days = mutableSetOf<Int>()

                if (item.has("days")) {
                    val savedDays = item.getJSONArray("days")
                    for (j in 0 until savedDays.length()) {
                        days.add(savedDays.getInt(j))
                    }
                } else {
                    // 요일 정보가 없는 예전 알람은 매일 울리는 것으로 본다
                    days.addAll(
                        listOf(
                            Calendar.MONDAY, Calendar.TUESDAY,
                            Calendar.WEDNESDAY, Calendar.THURSDAY,
                            Calendar.FRIDAY, Calendar.SATURDAY,
                            Calendar.SUNDAY
                        )
                    )
                }

                result.add(
                    AlarmItem(
                        item.getInt("id"),
                        item.getInt("hour"),
                        item.getInt("minute"),
                        item.optBoolean("enabled", true),
                        days
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return result
    }

    // 알람 목록을 JSON 글자로 바꿔서 저장한다
    fun save(context: Context, alarms: List<AlarmItem>) {
        val array = JSONArray()

        for (alarm in alarms) {
            val daysArray = JSONArray()
            alarm.days.sorted().forEach { daysArray.put(it) }

            array.put(
                JSONObject().apply {
                    put("id", alarm.id)
                    put("hour", alarm.hour)
                    put("minute", alarm.minute)
                    put("enabled", alarm.enabled)
                    put("days", daysArray)
                }
            )
        }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, array.toString())
            .apply()
    }

    // 알람 하나의 예약을 취소한다
    fun cancel(context: Context, alarm: AlarmItem) {
        val intent = Intent(context, AlarmReceiver::class.java)

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val manager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        manager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    // 알람 하나의 "다음 울릴 시각"을 찾아서 예약한다.
    // 오늘부터 7일 뒤까지 하루씩 보면서, 선택한 요일이고 지금보다 미래인 첫 날짜를 쓴다.
    fun scheduleNext(context: Context, alarm: AlarmItem) {
        cancel(context, alarm)

        if (!alarm.enabled || alarm.days.isEmpty()) return

        val manager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        // Android 12 이상은 "정확한 알람" 권한이 없으면 예약할 수 없다
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !manager.canScheduleExactAlarms()
        ) return

        val now = Calendar.getInstance(koreaTimeZone)
        var nextTime: Calendar? = null

        for (offset in 0..7) {
            val candidate = Calendar.getInstance(koreaTimeZone).apply {
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, alarm.hour)
                set(Calendar.MINUTE, alarm.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            if (candidate.get(Calendar.DAY_OF_WEEK) in alarm.days &&
                candidate.timeInMillis > now.timeInMillis
            ) {
                nextTime = candidate
                break
            }
        }

        val time = nextTime ?: return

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("alarmId", alarm.id)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        // 절전 모드(Doze)에서도 정확한 시각에 울리게 예약한다
        manager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            time.timeInMillis,
            pendingIntent
        )
    }

    // 저장된 모든 알람을 다시 예약한다
    fun scheduleAll(context: Context) {
        load(context).forEach { scheduleNext(context, it) }
    }
}
