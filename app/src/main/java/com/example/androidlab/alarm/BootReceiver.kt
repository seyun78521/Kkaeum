package com.example.androidlab.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// 폰을 껐다 켠 뒤에 불리는 수신기. 재부팅하면 예약이 사라지므로 알람을 다시 예약한다.
// BroadcastReceiver = 시스템이 보내는 알림(방송)을 받는 클래스
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AlarmScheduler.scheduleAll(context)
        }
    }
}
