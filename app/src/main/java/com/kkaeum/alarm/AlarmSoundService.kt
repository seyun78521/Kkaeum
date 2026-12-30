
package com.kkaeum.alarm

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.KeyEvent
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.content.Context
import android.content.pm.ServiceInfo

class AlarmSoundService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var prepared = false

    /** 알람이 울리는 동안 다른 앱(유튜브 등)의 소리를 멈추게 하려고 잡아 두는 오디오 포커스 */
    private var focusRequest: AudioFocusRequest? = null

    /** 문제 창이 보이는 동안(TTS 가 읽는 동안) 소리만 잠시 멈춘 상태인지 */
    private var muted = false

    companion object {
        const val ACTION_START =
            "com.kkaeum.alarm.START_ALARM"

        const val ACTION_STOP =
            "com.kkaeum.alarm.STOP_ALARM"

        /** 서비스(와 알림)는 그대로 두고 소리만 잠시 멈춘다 */
        const val ACTION_MUTE =
            "com.kkaeum.alarm.MUTE_ALARM"

        /** 잠시 멈춘 소리를 다시 울린다 */
        const val ACTION_UNMUTE =
            "com.kkaeum.alarm.UNMUTE_ALARM"
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent?.action == ACTION_STOP) {
            AlarmRing.ringingAlarmId = null
            stopVibration()
            stopPlayback()
            AlarmVolume.restore(this) // 알람 전 폰 음량으로 되돌린다
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_MUTE || intent?.action == ACTION_UNMUTE) {
            val player = mediaPlayer
            if (player == null) {
                // 울리고 있는 알람이 없으면 할 일이 없다
                stopSelf()
                return START_NOT_STICKY
            }
            muted = intent.action == ACTION_MUTE
            if (muted) stopVibration() else startVibration()
            if (prepared) {
                if (muted && player.isPlaying) player.pause()
                if (!muted && !player.isPlaying) player.start()
            }
            return START_NOT_STICKY
        }

        val alarmId = intent?.getIntExtra("alarmId", 0) ?: 0
        // 지금 이 알람이 울리는 중이라고 기억해 둔다 (앱 아이콘으로 들어와도 문제 창을 띄우기 위해)
        AlarmRing.ringingAlarmId = alarmId

        val volume = AlarmScheduler.load(this)
            .find { it.id == alarmId }?.volume ?: 70

        // 앱 화면을 보고 있는 중이면: 알림은 조용하게 두고 바로 문제 화면을 연다
        val inApp = AlarmRing.appVisible
        // 소리 나는 알람 알림을 이 서비스의 포그라운드 알림으로 띄운다. (알람 알림은 이것 하나뿐)
        // 앱이 백그라운드에 있는 동안에는 이 알림의 소리(시스템이 재생)로 울린다.
        goForeground(AlarmRing.buildNotification(this, alarmId, loud = !inApp))
        if (inApp) {
            try {
                startActivity(AlarmRing.ringIntent(this, alarmId))
            } catch (e: Exception) {
                // 화면을 못 열면 평소처럼 소리 나는 알림으로 알린다
                AlarmRing.postRingNotification(this, alarmId)
            }
        }

        // 배율이 아니라 "실제 폰의 알람 음량"을 설정한 값으로 맞춘다
        AlarmVolume.apply(this, volume)
        startPlayback()
        startVibration()
        wakeScreen()

        return START_NOT_STICKY
    }

    private fun goForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                AlarmRing.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(AlarmRing.NOTIFICATION_ID, notification)
        }
    }

    private fun startPlayback() {
        stopPlayback()
        muted = false
        requestAlarmFocus()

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
                // 앱 안에서 줄이지 않고 최대로 둔다. 크기는 폰의 알람 음량(AlarmVolume)이 정한다
                setVolume(1f, 1f)

                setOnPreparedListener {
                    prepared = true
                    if (!muted) it.start()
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

    /**
     * 오디오 포커스를 요청한다. 다른 앱(유튜브 등)은 이 요청을 받으면 소리를 멈추거나 줄인다.
     * 문제를 읽는 동안 소리만 mute 해도 포커스는 그대로 잡고 있고, 알람이 완전히 끝날 때(stopPlayback) 돌려준다.
     */
    private fun requestAlarmFocus() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { }
                    .build()
                focusRequest = request
                am.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            }
            // 포커스를 잡아도 다른 앱이 계속 재생 중이면 "일시정지" 키를 보낸다 (보조 수단)
            Handler(Looper.getMainLooper()).postDelayed({ pauseOtherMedia(am) }, 700L)
        } catch (e: Exception) {
            // 포커스를 못 잡아도 알람 소리는 계속 울린다
        }
    }

    /** 다른 앱(유튜브 등)이 아직 소리를 내고 있으면 미디어 일시정지 키를 보낸다 */
    private fun pauseOtherMedia(am: AudioManager) {
        try {
            if (!am.isMusicActive) return
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        } catch (e: Exception) {
            // 일시정지 키를 못 보내도 알람은 계속 울린다
        }
    }

    private fun abandonAlarmFocus() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
        }
        focusRequest = null
    }

    private fun stopPlayback() {
        abandonAlarmFocus()
        mediaPlayer?.let {
            if (it.isPlaying) {
                it.stop()
            }
            it.release()
        }

        mediaPlayer = null
        prepared = false
    }

    /** 화면이 꺼져 있으면 켠다. (전체 화면 알림이 막혀도 화면은 켜지게 하는 보조 수단) 10초 뒤 자동 해제 */
    private fun wakeScreen() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "kkaeum:ringWake"
            ).acquire(10_000L)
        } catch (e: Exception) {
            // 화면을 못 켜도 소리와 진동은 계속 울린다
        }
    }

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    /** 알람 진동: 소리/진동/무음 모드와 상관없이 알람 용도로 반복해서 울린다 */
    private fun startVibration() {
        try {
            val v = vibrator() ?: return
            if (!v.hasVibrator()) return
            val pattern = longArrayOf(0, 800, 600) // 대기, 진동, 쉼 (처음부터 반복)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(pattern, 0)
                @Suppress("DEPRECATION")
                v.vibrate(
                    effect,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            // 진동을 못 내도 소리는 계속 울린다
        }
    }

    private fun stopVibration() {
        try {
            vibrator()?.cancel()
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        AlarmRing.ringingAlarmId = null
        stopVibration()
        AlarmRing.stopReAlert()
        stopPlayback()
        AlarmVolume.restore(this)
        super.onDestroy()
    }
}
