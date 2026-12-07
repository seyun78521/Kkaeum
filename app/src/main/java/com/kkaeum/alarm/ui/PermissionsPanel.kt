package com.kkaeum.alarm.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat

private fun openSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        // 기기에서 해당 설정 화면을 못 열면 앱 정보 화면으로 대신 보낸다
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        )
    }
}

@Composable
internal fun PermissionsPanel(state: AppState) {
    val context = LocalContext.current
    val tick = state.resumeTick // 설정에서 돌아오면 값이 바뀌어 아래를 다시 확인한다

    val exactOk = remember(tick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }
    val notificationOk = remember(tick) {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val fullScreenOk = remember(tick) {
        Build.VERSION.SDK_INT < 34 ||
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .canUseFullScreenIntent()
    }

    WText(
        "알람이 제시간에 울리고, 잠금 화면에서도 문제 화면이 뜨려면 아래 세 가지가 모두 켜져 있어야 해요.", 12,
        color = WakeColors.Subtle, lineHeight = 20.sp
    )
    Spacer(Modifier.height(16.dp))

    PermissionRow("정확한 알람", "정해진 시각에 정확히 울려요", exactOk) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            openSettings(
                context,
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
            )
        }
    }
    PermissionRow("알림 표시", "알람 알림과 소리를 보여줘요", notificationOk) {
        openSettings(
            context,
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }
    PermissionRow("잠금 화면에 표시", "잠금 화면 위에 문제 화면을 바로 띄워요", fullScreenOk) {
        if (Build.VERSION.SDK_INT >= 34) {
            openSettings(
                context,
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
            )
        }
    }
}

@Composable
private fun PermissionRow(title: String, detail: String, ok: Boolean, onFix: () -> Unit) {
    Row(
        Modifier
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .wakeCard(radius = 18.dp, border = WakeColors.Border)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(
            if (ok) IconName.Check else IconName.Close,
            if (ok) WakeColors.Mint else WakeColors.RedBg,
            if (ok) WakeColors.Green else WakeColors.RedDark,
            size = 40.dp, iconSize = 19.dp, radius = 12.dp
        )
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            WText(title, 14, weight = FontWeight.ExtraBold)
            WText(detail, 10, color = WakeColors.Muted, modifier = Modifier.padding(top = 3.dp))
        }
        if (ok) {
            WText("허용됨", 11, color = WakeColors.Green, weight = FontWeight.Bold)
        } else {
            SmallButton("설정 열기", onFix)
        }
    }
}
