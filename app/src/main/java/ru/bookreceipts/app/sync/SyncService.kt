package ru.bookreceipts.app.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import ru.bookreceipts.app.BookApplication
import ru.bookreceipts.app.MainActivity
import ru.bookreceipts.app.R

class SyncService : Service() {

    companion object {
        private const val CHANNEL_ID = "sync_session"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_STOP = "ru.bookreceipts.app.sync.STOP"
        private const val EXTRA_OPEN_SYNC = "open_sync"

        fun start(context: Context) {
            val intent = Intent(context, SyncService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var finishJob: Job? = null

    private val app: BookApplication
        get() = application as BookApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(
            NOTIFICATION_ID,
            buildNotification(SyncUiState.Busy("Готовим сеанс…")),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        observeState()
        watchIdle()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            app.sync.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        app.sync.cancel("Приложение закрыто")
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeState() {
        serviceScope.launch {
            app.sync.uiState.collect { state ->
                notify(buildNotification(state))
                when (state) {
                    is SyncUiState.Done,
                    is SyncUiState.Failed,
                    is SyncUiState.Cancelled -> {
                        finishJob?.cancel()
                        finishJob = serviceScope.launch {
                            delay(4000)
                            stopSelf()
                        }
                    }
                    else -> {
                        finishJob?.cancel()
                        finishJob = null
                    }
                }
            }
        }
    }

    private fun watchIdle() {
        serviceScope.launch {
            while (true) {
                delay(1000)
                val state = app.sync.uiState.value
                if (state is SyncUiState.Idle && !app.sync.isActive) {
                    stopSelf()
                    return@launch
                }
            }
        }
    }

    private fun notify(notification: Notification) {
        val manager = getSystemService(NotificationManager::class.java)
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun buildNotification(state: SyncUiState): Notification {
        val text = textFor(state)
        val active = state !is SyncUiState.Done &&
            state !is SyncUiState.Failed &&
            state !is SyncUiState.Cancelled &&
            state !is SyncUiState.Idle

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_sync)
            .setContentTitle("Синхронизация")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent())
            .setOngoing(active)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)

        if (active) {
            builder.setProgress(0, 0, true)
            builder.addAction(
                Notification.Action.Builder(
                    null,
                    "Остановить",
                    stopIntent()
                ).build()
            )
        }

        return builder.build()
    }

    private fun textFor(state: SyncUiState): String = when (state) {
        is SyncUiState.HostWaiting ->
            "Ждём подключения · ${state.address}:${state.port}"
        is SyncUiState.HostConfirm ->
            "Подключается ${state.deviceName}. Разрешите на телефоне"
        is SyncUiState.GuestConfirm ->
            "Сверьте код ${state.pairCode} на двух экранах"
        is SyncUiState.Busy -> state.message
        is SyncUiState.Done -> "Готово: ${state.message.replaceFirstChar { it.lowercase() }}"
        is SyncUiState.Failed -> "Не получилось: ${state.message}"
        is SyncUiState.Cancelled -> state.message
        SyncUiState.Idle -> "Сеанс завершён"
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_SYNC, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun stopIntent(): PendingIntent {
        val intent = Intent(this, SyncService::class.java).setAction(ACTION_STOP)
        return PendingIntent.getService(
            this,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Синхронизация",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Обмен рецептами с другим телефоном"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }
}
