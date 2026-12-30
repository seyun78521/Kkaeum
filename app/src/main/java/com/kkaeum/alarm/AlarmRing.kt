package com.kkaeum.alarm

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.core.app.NotificationCompat

/**
 * 알람이 울린 뒤의 흐름을 모아 둔 곳.
 *
 * 1. 알람 시간 → 소리가 울리고, full-screen intent 로 메인 화면(MainActivity)이 바로 뜬다.
 *    (잠금 화면 위에도 뜨고 화면도 켠다. 폰을 쓰고 있을 때는 시스템이 상단 팝업으로 보여 준다)
 * 2. MainActivity 는 EXTRA_ALARM_ID 를 보고 메인 화면 위에 문제 창(AlarmRingOverlay)을 띄운다.
 * 3. "준비됐어요"를 누르면 소리를 잠시 멈추고(mute) 카운트다운 → TTS 로 문제를 읽는다.
 * 4. 문제를 다 풀기 전에 다른 화면으로 나가면 알림을 다시 소리 나는 알림으로 바꾼다.
 *    (화면이 안 보이는 앱의 소리는 최신 안드로이드가 음소거하므로, 백그라운드에서는 알림 소리로 울린다)
 * 5. 다 풀면 소리 서비스와 알림을 모두 정리한다(dismiss).
 */
object AlarmRing {

    /**
     * 시험용 스위치. true 면 알림 소리를 끄고 소리 서비스(MediaPlayer) 소리만으로 알람을 울린다.
     * 백그라운드에서도 서비스 소리가 들리는지 확인하려는 용도. false 로 바꾸면 이전 동작(알림 소리)으로 돌아간다.
     */
    const val SERVICE_SOUND_ONLY = true

    const val EXTRA_ALARM_ID = "ringAlarmId"

    /** 메인 화면을 열고 문제 창을 띄우는 PendingIntent (full-screen intent 와 알림 누르기에 같이 쓴다) */
    /**
     * 앱 화면이 지금 사용자에게 보이고 있는가. MainActivity 의 onStart/onStop 에서 바꾼다.
     * 보이고 있으면 알람이 울릴 때 알림을 띄우지 않고 바로 문제 화면을 연다.
     */
    @Volatile
    var appVisible = false

    /**
     * 지금 소리 서비스가 울리고 있는 알람 번호 (안 울리면 null).
     * 최근 앱에서 앱을 지워도 소리 서비스는 계속 울리는데, 그때 알림이 아니라 앱 아이콘으로 들어오면
     * 인텐트에 알람 번호가 없어서 문제 창이 안 뜬다. 그래서 메모리에 따로 기억해 두고 MainActivity 가 읽는다.
     * (소리 서비스와 앱은 같은 프로세스라서, 프로세스가 죽으면 소리도 멈추고 이 값도 같이 사라진다)
     */
    @Volatile
    var ringingAlarmId: Int? = null

    /** 알람 문제 화면(메인 화면 위의 문제 창)을 여는 인텐트 */
    fun ringIntent(context: Context, alarmId: Int): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_ALARM_ID, alarmId)
            // 이미 메인 화면이 열려 있으면 새로 만들지 않고 onNewIntent 로 받는다
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }

    fun pendingIntent(context: Context, alarmId: Int): PendingIntent {
        return PendingIntent.getActivity(
            context,
            alarmId + 40000,
            ringIntent(context, alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * 시스템이 "알림 소리"를 실제로 내 줄 수 있는 상태인가.
     * 무음/진동 모드에서는 시스템이 알림 소리를 내지 않으므로, 그때는 소리 서비스(MediaPlayer)가 대신 울려야 한다.
     */
    fun notificationCanSound(context: Context): Boolean {
        if (SERVICE_SOUND_ONLY) return false
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    /** 소리만 잠시 멈춘다. 소리 서비스는 살아 있으므로 나중에 unmuteSound 로 다시 울릴 수 있다. */
    fun muteSound(context: Context) = sendToSoundService(context, AlarmSoundService.ACTION_MUTE)

    /** 잠시 멈춘 소리를 다시 울린다. (문제를 안 풀고 다른 화면으로 나갔을 때) */
    fun unmuteSound(context: Context) = sendToSoundService(context, AlarmSoundService.ACTION_UNMUTE)

    /**
     * 알람이 울리는 동안 보이는 알림은 이 번호 하나뿐이다.
     * 소리 서비스의 포그라운드 알림과 알람 알림을 하나로 합쳐서, 알림이 2개씩 뜨지 않게 한다.
     */
    const val NOTIFICATION_ID = 20000

    /** 소리가 나는 알람 알림 채널 (채널의 소리 설정은 만든 뒤 바꿀 수 없어서 예전 무음 채널과 이름을 다르게 했다) */
    private const val RING_CHANNEL_ID = "wake_alarm_ring_channel"

    /** 시험용(SERVICE_SOUND_ONLY): 팝업은 뜨지만 소리와 진동이 없는 채널 */
    private const val RING_SILENT_CHANNEL_ID = "wake_alarm_ring_silent_channel"

    /** 문제 화면이 보이는 동안 쓰는 조용한 알림 채널 */
    private const val QUIET_CHANNEL_ID = "alarm_service_channel"

    /**
     * 알람 알림을 만든다.
     *
     * loud = true : 알람 소리를 반복해서 내는 알림 (FLAG_INSISTENT). 화면이 꺼져 있으면 문제 화면을 바로 띄운다.
     *   왜 알림으로 소리를 내나?
     *   최신 안드로이드(AudioHardening)는 화면이 안 보이는 앱이 내는 소리를 음소거한다. 알람 앱도 예외가 아니라서,
     *   폰을 쓰는 중에 알람이 울려 상단 팝업만 뜨면 소리 서비스(MediaPlayer)의 소리가 막힌다.
     *   알림 소리는 시스템이 대신 재생하므로 막히지 않는다.
     * loud = false: 소리 없는 알림. 문제 화면이 보이는 동안 쓴다. (그동안은 소리 서비스가 울린다)
     *   소리 서비스가 살아 있으려면 알림이 꼭 하나 있어야 해서 지우지 않고 조용한 알림으로 바꿔 둔다.
     */
    fun buildNotification(
        context: Context,
        alarmId: Int,
        loud: Boolean,
        fullScreen: Boolean = true
    ): Notification {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    RING_CHANNEL_ID,
                    "알람",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "알람 시간 알림 (알람 소리가 납니다)"
                    setSound(
                        soundUri,
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    enableVibration(true)
                    setBypassDnd(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    RING_SILENT_CHANNEL_ID,
                    "알람 (소리 없음)",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setBypassDnd(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    QUIET_CHANNEL_ID,
                    "알람 소리 서비스",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }

        val alarm = AlarmScheduler.load(context).find { it.id == alarmId }
        val name = AlarmScheduler.displayName(alarm?.label)
        val ringPendingIntent = pendingIntent(context, alarmId)

        val builder = NotificationCompat.Builder(
            context,
            when {
                !loud -> QUIET_CHANNEL_ID
                SERVICE_SOUND_ONLY -> RING_SILENT_CHANNEL_ID
                else -> RING_CHANNEL_ID
            }
        )
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("$name 시간이에요!")
            .setContentText("영어 문제를 풀어야 알람이 꺼져요.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(ringPendingIntent)
            .addAction(android.R.drawable.ic_menu_edit, "문제 풀기", ringPendingIntent)

        if (loud) {
            builder.setPriority(NotificationCompat.PRIORITY_MAX)
            // 알람이 처음 울릴 때만 화면을 띄운다. 문제를 풀다가 화면을 끈 뒤 다시 올리는 알림에는
            // 쓰지 않는다. (쓰면 화면이 꺼진 채로 앱이 바로 다시 떠서 소리 대신 문제가 반복된다)
            if (fullScreen) builder.setFullScreenIntent(ringPendingIntent, true)
            // SERVICE_SOUND_ONLY 일 때 소리는 무음 채널(RING_SILENT_CHANNEL_ID)이 막는다.
            // setSilent(true)는 팝업/전체 화면 알림(화면 켜기)까지 억제할 수 있어서 여기서는 쓰지 않는다.
            if (!SERVICE_SOUND_ONLY) {
                builder.setSound(soundUri, AudioManager.STREAM_ALARM) // 안드로이드 8 미만용
            }
        } else {
            builder
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
        }

        val notification = builder.build()
        // 소리 나는 알림은 조용한 알림으로 바뀌거나 지워질 때까지 소리를 계속 반복한다
        if (loud && !SERVICE_SOUND_ONLY) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        return notification
    }

    /** 알람 알림을 소리 나는 알림으로 바꾼다. (문제를 다 풀기 전에 다른 화면으로 나갔을 때) */
    fun postRingNotification(context: Context, alarmId: Int, fullScreen: Boolean = true) {
        notify(context, buildNotification(context, alarmId, loud = true, fullScreen = fullScreen))
        startReAlert(context, alarmId)
    }

    /** 알람 알림을 조용한 알림으로 바꾼다. (문제 화면이 보일 때. 소리는 소리 서비스가 이어서 낸다) */
    fun quietRingNotification(context: Context, alarmId: Int) {
        stopReAlert()
        notify(context, buildNotification(context, alarmId, loud = false))
    }

    /** 알림 소리를 다시 울리는 간격. 너무 짧으면 소리가 끊겨 들리고, 너무 길면 멈춘 동안이 길어진다. */
    private const val RE_ALERT_INTERVAL_MS = 7000L

    private val handler = Handler(Looper.getMainLooper())
    private var reAlertRunnable: Runnable? = null

    /**
     * 소리 나는 알림을 일정 간격으로 다시 올린다.
     * 알림창을 내리거나 알림을 보기만 해도 시스템이 그 알림의 소리를 꺼 버리므로,
     * 문제를 풀 때까지(또는 앱 화면이 보일 때까지) 소리가 다시 울리도록 계속 갱신한다.
     */
    fun startReAlert(context: Context, alarmId: Int) {
        stopReAlert()
        if (SERVICE_SOUND_ONLY) return
        val app = context.applicationContext
        val runnable = object : Runnable {
            override fun run() {
                notify(app, buildNotification(app, alarmId, loud = true, fullScreen = false))
                handler.postDelayed(this, RE_ALERT_INTERVAL_MS)
            }
        }
        reAlertRunnable = runnable
        handler.postDelayed(runnable, RE_ALERT_INTERVAL_MS)
    }

    fun stopReAlert() {
        reAlertRunnable?.let { handler.removeCallbacks(it) }
        reAlertRunnable = null
    }

    private fun notify(context: Context, notification: Notification) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // 알림 권한이 없으면 띄울 수 없다
        }
    }

    /** 문제를 다 풀었을 때: 소리 서비스와 알림을 모두 정리한다. */
    fun dismiss(context: Context, alarmId: Int) {
        ringingAlarmId = null
        stopReAlert()
        sendToSoundService(context, AlarmSoundService.ACTION_STOP)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIFICATION_ID)
        manager.cancel(alarmId) // 예전 버전이 알람 번호로 띄운 알림이 남아 있으면 같이 지운다
    }

    private fun sendToSoundService(context: Context, action: String) {
        try {
            context.startService(
                Intent(context, AlarmSoundService::class.java).setAction(action)
            )
        } catch (e: IllegalStateException) {
            // 소리 서비스가 이미 끝났는데 앱이 백그라운드라 새로 시작할 수 없는 경우. 울릴 소리가 없으니 무시한다.
        }
    }

    /**
     * 알람이 울리는 동안에는 메인 화면을 잠금 화면 위에 띄우고 화면을 켜 둔다.
     * 문제를 다 풀면 false 로 되돌려, 평소에는 잠금 화면 위에 뜨지 않게 한다.
     */
    fun showOverLockScreen(activity: Activity, on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(on)
            activity.setTurnScreenOn(on)
        } else {
            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (on) activity.window.addFlags(flags) else activity.window.clearFlags(flags)
        }
        if (on) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
