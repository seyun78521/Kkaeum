package com.example.myalarm

import android.content.Context
import android.media.AudioManager
import kotlin.math.roundToInt

/**
 * 알람 볼륨(0~100%)을 "폰의 실제 알람 음량(STREAM_ALARM)"에 적용한다.
 *
 * - 알람이 울릴 때: 설정한 비율만큼 실제 알람 음량을 맞춘다. (예: 최대 7단계 폰에서 70% → 5단계)
 *   MediaPlayer 소리, 알림 소리, TTS(USAGE_ALARM) 모두 이 알람 음량을 따른다.
 * - 알람이 끝날 때: 알람이 울리기 전의 음량으로 되돌린다.
 *   (앱이 죽었다 살아나도 되돌릴 수 있도록 원래 값을 SharedPreferences 에 적어 둔다)
 */
object AlarmVolume {

    private const val PREFS = "alarm_volume_state"
    private const val KEY_ORIGINAL = "original_index"

    private fun audioManager(context: Context) =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** percent(0~100)를 이 폰의 알람 음량 단계(0~max)로 바꾼다. 0% 가 아니면 최소 1단계는 들리게 한다. */
    fun toIndex(context: Context, percent: Int): Int {
        val max = audioManager(context).getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val index = (max * percent.coerceIn(0, 100) / 100f).roundToInt()
        return if (percent > 0) index.coerceIn(1, max) else 0
    }

    /** 실제 폰의 알람 음량을 percent 에 맞춘다. 원래 음량은 처음 한 번만 저장해 둔다. */
    fun apply(context: Context, percent: Int) {
        val am = audioManager(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (!prefs.contains(KEY_ORIGINAL)) {
            prefs.edit()
                .putInt(KEY_ORIGINAL, am.getStreamVolume(AudioManager.STREAM_ALARM))
                .apply()
        }

        // 알람 음량이 음소거 상태면 풀어 준다
        try {
            am.adjustStreamVolume(AudioManager.STREAM_ALARM, AudioManager.ADJUST_UNMUTE, 0)
        } catch (e: SecurityException) {
            // 방해 금지 설정 등으로 막히면 무시
        }

        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, toIndex(context, percent), 0)
        } catch (e: SecurityException) {
            // 방해 금지 설정 등으로 막히면 무시
        }
    }

    /** 알람이 울리기 전의 알람 음량으로 되돌린다. */
    fun restore(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_ORIGINAL)) return
        val original = prefs.getInt(KEY_ORIGINAL, -1)
        prefs.edit().remove(KEY_ORIGINAL).apply()
        if (original < 0) return
        try {
            audioManager(context).setStreamVolume(AudioManager.STREAM_ALARM, original, 0)
        } catch (e: SecurityException) {
            // 무시
        }
    }
}
