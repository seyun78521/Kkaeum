package com.example.androidlab.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/*
 * 알람 시각이 되면 시스템이 불러 주는 수신기.
 * 하는 일: 다음 알람 예약 → 알람음 서비스 시작 → 울림 화면 띄우기
 *
 * 울림 화면을 띄우는 방법이 앱 상태에 따라 다르다.
 *  - 앱이 열려 있을 때: 알림 팝업 없이 울림 화면(전체 화면)을 바로 띄운다.
 *  - 앱이 닫혀 있거나 화면이 꺼져 있을 때: 알림을 띄우고, 알림(전체 화면 알림)이 울림 화면을 연다.
 * 알림에는 끄기 버튼이 없다. 알람은 울림 화면에서 문제를 풀어야만 꺼진다.
 *
 * 이 파일에 나오는 Kotlin 표기
 *  - apply { ... } = 만든 객체에 설정을 이어서 적는다. 안에서는 그 객체의 이름 없이 속성을 바로 쓴다.
 *  - or = 비트 합치기(Java의 |). 여러 옵션(flag)을 하나로 묶을 때 쓴다.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("alarmId", 0)
        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        // 알람을 울린 뒤 다음 선택 요일의 알람 예약
        val alarm = AlarmScheduler.load(context).find { it.id == alarmId }
        if (alarm != null && alarm.enabled) {
            AlarmScheduler.scheduleNext(context, alarm)
        }

        // 알람음 서비스를 시작한다. 울리는 중이라는 표시를 서비스가 켜지기 전에 먼저 해 둔다.
        AlarmSoundService.isRinging = true
        val serviceIntent = Intent(
            context,
            AlarmSoundService::class.java
        ).apply {
            action = AlarmSoundService.ACTION_START
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }

        // 울림 화면(AlarmRingActivity)을 여는 Intent
        val ringIntent = Intent(
            context,
            AlarmRingActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("alarmId", alarmId)
        }

        // 앱이 열려 있으면 알림 팝업 없이 울림 화면을 바로 띄운다.
        // (알람음 서비스의 알림은 소리 없는 낮은 중요도라서 팝업으로 뜨지 않는다)
        if (AppVisibility.isForeground) {
            try {
                context.startActivity(ringIntent)
                return
            } catch (e: Exception) {
                // 바로 띄우지 못하면 아래의 알림 방식으로 넘어간다
            }
        }

        // ===== 앱이 닫혀 있을 때: 알림으로 울림 화면을 연다 =====

        // 알림 채널 만들기 (Android 8 이상에서 필요). 알람음은 서비스가 내므로 알림 자체의 소리는 끈다.
        val channelId = "alarm_ring_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "알람",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "알람 시간 알림"
                setSound(null, null)
            }
            manager.createNotificationChannel(channel)
        }

        // PendingIntent = "나중에 시스템이 대신 실행해 줄 동작"을 담아 두는 상자
        val ringPendingIntent = PendingIntent.getActivity(
            context,
            alarmId + 10000,
            ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        // setFullScreenIntent = 잠금 화면일 때 알림 대신 울림 화면을 바로 띄운다.
        // setContentIntent = 알림을 눌렀을 때도 울림 화면을 연다. (화면이 켜져 있을 때는 이쪽으로 들어온다)
        val notification = NotificationCompat.Builder(
            context,
            channelId
        )
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("알람 시간이 되었습니다!")
            .setContentText("눌러서 문제를 풀면 알람이 꺼집니다.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(ringPendingIntent)
            .setFullScreenIntent(ringPendingIntent, true)
            .build()

        manager.notify(alarmId, notification)
    }
}
