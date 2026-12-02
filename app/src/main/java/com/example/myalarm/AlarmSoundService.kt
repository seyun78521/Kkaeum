
package com.example.myalarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat

/*
 * 알람음을 계속 재생하는 서비스. 화면이 닫혀도 소리는 서비스가 낸다.
 * 명령(action)에 따라 하는 일이 다르다.
 *  START = 알람음 시작 / PAUSE = 잠깐 멈춤 (문제를 읽는 동안) / RESUME = 다시 재생 / STOP = 끝내기
 * 알람마다 정한 볼륨(0~100%)을 적용한다.
 */
class AlarmSoundService : Service() {

    private var mediaPlayer: MediaPlayer? = null

    companion object {
        const val ACTION_START =
            "com.example.myalarm.START_ALARM"

        const val ACTION_STOP =
            "com.example.myalarm.STOP_ALARM"

        const val ACTION_PAUSE =
            "com.example.myalarm.PAUSE_ALARM"

        const val ACTION_RESUME =
            "com.example.myalarm.RESUME_ALARM"

        // 지금 알람이 울리는 중인가? 앱을 직접 열었을 때 문제 화면으로 보내는 데 쓴다.
        @Volatile
        var isRinging = false

        // 우리 앱 화면(메인/알람 문제 화면)이 지금 보이는 중인가? 보이는 중이면 팝업 알림 없이 바로 문제 화면을 띄운다.
        @Volatile
        var visibleScreens = 0

        // 울리고 있는 알람 번호 (isRinging 이 true 일 때만 의미가 있다)
        @Volatile
        var ringingAlarmId = 0

        private const val CHANNEL_ID = "alarm_service_channel"
        private const val NOTIFICATION_ID = 20000
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {
            ACTION_STOP -> {
                isRinging = false
                stopPlayback()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                pausePlayback()
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                resumePlayback()
                return START_NOT_STICKY
            }
        }

        // 여기부터는 알람음 시작
        val alarmId = intent?.getIntExtra("alarmId", 0) ?: 0
        isRinging = true
        ringingAlarmId = alarmId
        val volume = AlarmScheduler.load(this)
            .find { it.id == alarmId }?.volume ?: 70

        createNotificationChannel()

        val notification = createNotification(alarmId)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startPlayback(volume / 100f)

        return START_NOT_STICKY
    }

    private fun startPlayback(volume: Float) {
        stopPlayback()

        val uri = RingtoneManager.getDefaultUri(
            RingtoneManager.TYPE_ALARM
        ) ?: RingtoneManager.getDefaultUri(
            RingtoneManager.TYPE_RINGTONE
        )

        if (uri == null) {
            stopSelf()
            return
        }

        try {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()
                )

                setDataSource(this@AlarmSoundService, uri)
                isLooping = true
                // 알람마다 설정한 볼륨(0~100%)을 적용한다
                setVolume(volume, volume)

                setOnPreparedListener {
                    it.start()
                }

                setOnErrorListener { _, _, _ ->
                    stopSelf()
                    true
                }

                prepareAsync()
            }
        } catch (e: Exception) {
            stopPlayback()
            stopSelf()
        }
    }

    // 소리를 잠깐 멈춘다. (준비 중이면 멈출 수 없어서 오류가 날 수 있으므로 무시한다)
    private fun pausePlayback() {
        val player = mediaPlayer
        if (player == null) {
            stopSelf() // 재생 중이 아니었다면 서비스를 남겨 두지 않는다
            return
        }
        try {
            player.pause()
        } catch (e: IllegalStateException) {
            // 준비 중이라 멈출 수 없는 경우
        }
    }

    // 멈춘 소리를 다시 재생한다
    private fun resumePlayback() {
        val player = mediaPlayer
        if (player == null) {
            stopSelf()
            return
        }
        try {
            player.start()
        } catch (e: IllegalStateException) {
            // 준비 중이면 준비가 끝날 때 어차피 시작된다
        }
    }

    private fun stopPlayback() {
        mediaPlayer?.let {
            if (it.isPlaying) {
                it.stop()
            }
            it.release()
        }

        mediaPlayer = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "알람 소리 서비스",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(alarmId: Int): Notification {

        // 소리 알림에서도 바로 끌 수 없고, 문제 화면으로 이동해 풀어야 끌 수 있다.
        val ringPendingIntent = AlarmRingActivity.pendingIntent(this, alarmId)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("알람이 울리고 있습니다")
            .setContentText("문제를 풀어야 알람을 끌 수 있어요.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(ringPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_edit,
                "문제 풀고 끄기",
                ringPendingIntent
            )
            .build()
    }

    override fun onDestroy() {
        isRinging = false
        stopPlayback()
        super.onDestroy()
    }
}
