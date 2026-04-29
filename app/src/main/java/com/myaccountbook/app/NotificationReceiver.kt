package com.myaccountbook.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.util.Calendar

class NotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // 재부팅 후 알람 재등록
            val prefs = context.getSharedPreferences("mab_notif", Context.MODE_PRIVATE)
            val time = prefs.getString("notif_time", null) ?: return
            schedule(context, time)
            return
        }
        // 알림 표시
        showNotification(context)
        // 내일 같은 시간에 재등록
        val prefs = context.getSharedPreferences("mab_notif", Context.MODE_PRIVATE)
        val savedTime = prefs.getString("notif_time", null)
        if (savedTime != null) schedule(context, savedTime)
    }

    companion object {
        private const val CHANNEL_ID  = "mab_reminder"
        private const val NOTIF_ID    = 1001
        private const val REQUEST_CODE = 2001

        fun schedule(context: Context, time: String) {
            val parts = time.split(":")
            if (parts.size != 2) return
            val hour   = parts[0].toIntOrNull() ?: return
            val minute = parts[1].toIntOrNull() ?: return

            // SharedPreferences에 저장 (재부팅 복원용)
            context.getSharedPreferences("mab_notif", Context.MODE_PRIVATE)
                .edit().putString("notif_time", time).apply()

            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = buildPendingIntent(context)

            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }

            // Android 12+ 정확한 알람 권한 확인 후 분기
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                // 권한 없으면 부정확 알람으로 폴백 (±15분 오차 있음)
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            }
        }

        fun cancel(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(buildPendingIntent(context))
            context.getSharedPreferences("mab_notif", Context.MODE_PRIVATE)
                .edit().remove("notif_time").apply()
        }

        private fun buildPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, NotificationReceiver::class.java)
            return PendingIntent.getBroadcast(
                context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun showNotification(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(CHANNEL_ID, "가계부 리마인드", NotificationManager.IMPORTANCE_DEFAULT)
                nm.createNotificationChannel(ch)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("마이가계부 📒")
                .setContentText("오늘 가계부 아직 안 썼어요! 잊기 전에 기록해보세요 📝")
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(NOTIF_ID, notif)
        }
    }
}
