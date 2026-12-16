package ru.bookreceipts.app.cooking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class CookingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val snapshot = CookingSnapshotStore.load(context) ?: return
        if (!snapshot.timer.running) return
        if (snapshot.deadlineElapsedMs() == null) return
        val serviceIntent = Intent(context, CookingService::class.java)
            .setAction(CookingService.ACTION_ALARM)
            .putExtra(CookingService.EXTRA_SESSION_ID, snapshot.id)
        runCatching { ContextCompat.startForegroundService(context, serviceIntent) }
    }
}
