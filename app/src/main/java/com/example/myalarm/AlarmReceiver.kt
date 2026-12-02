package com.example.myalarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("alarmId", 0)
        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (intent.action == ACTION_STOP) {
            AlarmSoundService.isRinging = false
            context.stopService(
                Intent(context, AlarmSoundService::class.java)
            )
            manager.cancel(alarmId)
            return
        }

        // 알람을 울린 뒤 다음 선택 요일의 알람 예약
        val alarms = AlarmScheduler.load(context)
        val alarm = alarms.find { it.id == alarmId }

        if (alarm != null && alarm.enabled) {
            AlarmScheduler.scheduleNext(context, alarm)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // 소리는 AlarmSoundService가 내므로 알림 채널 자체는 조용하게 둔다.
            val channel = NotificationChannel(
                CHANNEL_ID,
                "알람",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "알람 시간 알림"
                setSound(null, null)
                enableVibration(true)
            }

            manager.createNotificationChannel(channel)
        }

        // 문제 화면이 서비스보다 먼저 열려도 "울리는 중"으로 보이도록 서비스를 켜기 전에 먼저 표시해 둔다
        AlarmSoundService.isRinging = true
        AlarmSoundService.ringingAlarmId = alarmId

        val serviceIntent = Intent(
            context,
            AlarmSoundService::class.java
        ).apply {
            action = AlarmSoundService.ACTION_START
            putExtra("alarmId", alarmId)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }

        // 알람 문제 화면. 잠금 화면 위에도 뜨도록 full-screen intent 로 연결한다.
        val ringPendingIntent = AlarmRingActivity.pendingIntent(context, alarmId)

        val label = alarm?.label?.takeIf { it.isNotBlank() } ?: "알람"

        val notification = NotificationCompat.Builder(
            context,
            CHANNEL_ID
        )
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("$label 알람 시간이에요!")
            .setContentText("문제를 풀어야 알람을 끌 수 있어요.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(true)
            .setContentIntent(ringPendingIntent)
            .setFullScreenIntent(ringPendingIntent, true)
            .addAction(
                android.R.drawable.ic_menu_edit,
                "문제 풀고 끄기",
                ringPendingIntent
            )
            .build()

        if (AlarmSoundService.visibleScreens > 0) {
            // 앱을 보고 있는 중이면 팝업 없이 바로 "밀어서 시작" 화면으로 간다
            try {
                context.startActivity(
                    Intent(context, AlarmRingActivity::class.java).apply {
                        putExtra(AlarmRingActivity.EXTRA_ALARM_ID, alarmId)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
                return
            } catch (e: Exception) {
                // 화면을 직접 못 띄우면 아래 팝업 알림으로 대신한다
            }
        }

        manager.notify(alarmId, notification)
    }

    companion object {
        const val ACTION_STOP =
            "com.example.myalarm.ACTION_STOP"

        private const val CHANNEL_ID = "wake_alarm_channel"
    }
}
