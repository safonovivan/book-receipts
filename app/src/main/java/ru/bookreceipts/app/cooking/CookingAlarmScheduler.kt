package ru.bookreceipts.app.cooking

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object CookingAlarmScheduler {
    private const val REQUEST_CODE = 4202
    private const val ACTION_ALARM = "ru.bookreceipts.app.cooking.EXACT_ALARM"

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, CookingAlarmReceiver::class.java).setAction(ACTION_ALARM)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(context: Context, deadlineElapsedMs: Long): Boolean {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) return false
        return runCatching {
            manager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                deadlineElapsedMs,
                pendingIntent(context)
            )
            true
        }.getOrDefault(false)
    }

    fun cancel(context: Context) {
        runCatching {
            context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(context))
        }
    }
}
