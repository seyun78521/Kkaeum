package com.example.androidlab.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/*
 * 알람음을 계속 재생하는 서비스. 화면이 닫혀도 소리는 서비스가 낸다.
 * 명령(action)에 따라 하는 일이 다르다.
 *  START = 알람음 시작 / PAUSE = 잠깐 멈춤 (문제를 읽는 동안) / RESUME = 다시 재생 / STOP = 끝내기
 * 알림에는 끄기 버튼이 없다. 끄는 일은 울림 화면(AlarmRingActivity)이 한다.
 *
 * 이 파일에 나오는 Kotlin 표기
 *  - Service = 화면 없이 백그라운드에서 도는 안드로이드 부품
 *  - companion object = Java의 static 멤버와 비슷하다. 객체를 만들지 않고 AlarmSoundService.ACTION_START 처럼 쓴다.
 *  - @Volatile = 여러 곳에서 읽고 써도 항상 최신 값을 보게 한다
 */
class AlarmSoundService : Service() {

    private var mediaPlayer: MediaPlayer? = null

    companion object {
        const val ACTION_START = "com.example.androidlab.START_ALARM"
        const val ACTION_STOP = "com.example.androidlab.STOP_ALARM"
        const val ACTION_PAUSE = "com.example.androidlab.PAUSE_ALARM"
        const val ACTION_RESUME = "com.example.androidlab.RESUME_ALARM"

        private const val CHANNEL_ID = "alarm_service_channel"
        private const val NOTIFICATION_ID = 20000

        // 지금 알람이 울리는 중인가? 앱을 직접 열었을 때 울림 화면으로 보내는 데 쓴다.
        @Volatile
        var isRinging = false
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
        isRinging = true
        createNotificationChannel()

        val notification = createNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startPlayback()

        return START_NOT_STICKY
    }

    private fun startPlayback() {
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
        if (mediaPlayer == null) {
            stopSelf() // 재생 중이 아니었다면 서비스를 남겨 두지 않는다
            return
        }
        try {
            mediaPlayer?.pause()
        } catch (e: IllegalStateException) {
            // 준비 중이라 멈출 수 없는 경우
        }
    }

    // 멈춘 소리를 다시 재생한다
    private fun resumePlayback() {
        if (mediaPlayer == null) {
            stopSelf()
            return
        }
        try {
            mediaPlayer?.start()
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

    // 알람이 울리는 동안 보이는 알림. 누르면 울림 화면이 열린다.
    private fun createNotification(): Notification {

        val ringIntent = Intent(
            this,
            AlarmRingActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val ringPendingIntent = PendingIntent.getActivity(
            this,
            0,
            ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("알람이 울리고 있습니다")
            .setContentText("눌러서 문제를 풀면 알람이 꺼집니다.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(ringPendingIntent)
            .build()
    }

    override fun onDestroy() {
        isRinging = false
        stopPlayback()
        super.onDestroy()
    }
}
