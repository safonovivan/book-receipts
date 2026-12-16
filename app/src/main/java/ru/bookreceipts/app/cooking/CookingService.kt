package ru.bookreceipts.app.cooking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.bookreceipts.app.BookApplication
import ru.bookreceipts.app.MainActivity
import ru.bookreceipts.app.R
import ru.bookreceipts.app.ui.TimerSignal

class CookingService : Service() {

    companion object {
        private const val CHANNEL_ID = "cooking_timer"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_START = "ru.bookreceipts.app.cooking.START"
        private const val ACTION_STOP = "ru.bookreceipts.app.cooking.STOP"
        const val ACTION_ALARM = "ru.bookreceipts.app.cooking.ALARM"
        private const val EXTRA_SESSION = "session_json"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_OPEN_COOKING = "open_cooking_recipe_id"
        private const val OPEN_REQUEST_CODE = 2
        private const val STOP_REQUEST_CODE = 3
        private const val WAKE_LOCK_TAG = "bookreceipts:cooking"
        private const val WAKE_LOCK_GRACE_MS = 180_000L

        fun start(context: Context, run: CookingRun): Boolean {
            val intent = Intent(context, CookingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_SESSION, CookingSnapshotCodec.encode(run))
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun stopFromUi(context: Context) {
            CookingAlarmScheduler.cancel(context)
            CookingSnapshotStore.clear(context)
            runCatching {
                context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            }
            runCatching { context.stopService(Intent(context, CookingService::class.java)) }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val signal by lazy { TimerSignal(this) }
    private lateinit var runtime: CookingRuntime
    private lateinit var wakeLock: PowerManager.WakeLock

    private var currentRun: CookingRun? = null
    private var tickerJob: Job? = null
    private var alarmJob: Job? = null
    private var alarmActive: Boolean = false
    private var finishedHandledForId: Long? = null

    private val app: BookApplication
        get() = application as BookApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runtime = app.cooking
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            .apply { setReferenceCounted(false) }
        createChannel()
        val initial = buildNotification(null, SystemClock.elapsedRealtime())
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val run = CookingSnapshotCodec.decode(intent.getStringExtra(EXTRA_SESSION))
                if (run == null || !run.timer.running) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                beginRun(run)
            }
            ACTION_ALARM -> handleAlarm(intent)
            ACTION_STOP -> handleStopAction()
            else -> if (currentRun == null) {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        alarmActive = false
        alarmJob?.cancel()
        tickerJob?.cancel()
        serviceScope.cancel()
        runCatching { signal.release() }
        releaseWakeLock()
        removeNotification()
        super.onDestroy()
    }

    private fun beginRun(run: CookingRun) {
        cancelJobs()
        finishedHandledForId = null
        currentRun = run
        runtime.setActive(run)
        CookingSnapshotStore.save(this, run)

        val now = SystemClock.elapsedRealtime()
        val deadline = run.deadlineElapsedMs()
        if (deadline == null) {
            if (run.isFinishedAt(now)) finishRun(run, now) else stopSelf()
            return
        }
        CookingAlarmScheduler.schedule(this, deadline)
        acquireWakeLock((deadline - now).coerceAtLeast(0L) + WAKE_LOCK_GRACE_MS)
        notify(buildNotification(run, now))
        startTicker(run)
    }

    private fun startTicker(run: CookingRun) {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            var lastText: String? = null
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val active = currentRun ?: break
                if (active.id != run.id) break
                if (active.isFinishedAt(now)) {
                    finishRun(active, now)
                    break
                }
                val text = CookingNotification.text(active, now)
                if (text != lastText) {
                    notify(buildNotification(active, now))
                    lastText = text
                }
                delay(200L)
            }
        }
    }

    private fun handleAlarm(intent: Intent) {
        val now = SystemClock.elapsedRealtime()
        val expectedId = intent.getLongExtra(EXTRA_SESSION_ID, -1L)
        val active = currentRun
        if (active != null) {
            if (expectedId > 0L && active.id != expectedId) return
            if (active.isFinishedAt(now)) {
                finishRun(active, now)
            } else if (active.timer.running) {
                active.deadlineElapsedMs()?.let { CookingAlarmScheduler.schedule(this, it) }
            }
            return
        }
        val snapshot = CookingSnapshotStore.load(this)
        if (snapshot == null || !snapshot.timer.running) {
            stopSelf()
            return
        }
        if (expectedId > 0L && snapshot.id != expectedId) {
            stopSelf()
            return
        }
        if (snapshot.isFinishedAt(now)) {
            finishRun(snapshot, now)
        } else {
            beginRun(snapshot)
        }
    }

    private fun finishRun(run: CookingRun, now: Long) {
        if (finishedHandledForId == run.id) return
        if (!run.isFinishedAt(now)) return
        finishedHandledForId = run.id
        val finished = run.finishAt(now)
        val oldTicker = tickerJob
        tickerJob = null
        oldTicker?.cancel()
        currentRun = finished
        runtime.setActive(finished)
        CookingSnapshotStore.save(this, finished)
        CookingAlarmScheduler.cancel(this)
        notify(buildNotification(finished, now))
        acquireWakeLock(CookingAlarmPolicy.wakelockWindowMs())
        startAlarmLoop(finished)
    }

    private fun startAlarmLoop(run: CookingRun) {
        if (alarmJob?.isActive == true) return
        alarmActive = true
        alarmJob = serviceScope.launch {
            val start = SystemClock.elapsedRealtime()
            for (offset in CookingAlarmPolicy.burstOffsetsMs()) {
                if (!alarmActive) break
                val wait = start + offset - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait)
                if (!alarmActive) break
                val active = currentRun
                if (active == null || active.id != run.id) break
                signal.ring()
            }
            if (alarmActive) {
                alarmActive = false
                releaseWakeLock()
            }
        }
    }

    private fun handleStopAction() {
        val run = currentRun ?: runtime.current()
        val now = SystemClock.elapsedRealtime()
        if (run != null) {
            val stopped = if (run.isFinishedAt(now)) run.finishAt(now) else run.pauseAt(now)
            if (runtime.isAttached && runtime.attachedRecipeId == run.recipeId) {
                runtime.postStop(CookingStopRequest(run.id, stopped))
            }
            runtime.clearActive(run.id)
        }
        currentRun = null
        cancelJobs()
        releaseWakeLock()
        CookingAlarmScheduler.cancel(this)
        CookingSnapshotStore.clear(this)
        removeNotification()
        stopSelf()
    }

    private fun cancelJobs() {
        alarmActive = false
        alarmJob?.cancel()
        alarmJob = null
        tickerJob?.cancel()
        tickerJob = null
        runCatching { signal.release() }
    }

    private fun removeNotification() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }

    private fun buildNotification(run: CookingRun?, now: Long): Notification {
        val title = run?.let { CookingNotification.title(it) } ?: "Готовка"
        val text = run?.let { CookingNotification.text(it, now) } ?: "Таймер готовки"
        val finished = run?.isFinishedAt(now) == true
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openIntent(run?.recipeId))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        if (run != null && run.timer.hasDuration) {
            val remaining = if (finished) {
                0
            } else {
                run.timer.remainingAt(now).coerceIn(0, run.timer.totalSec)
            }
            builder.setProgress(run.timer.totalSec, remaining, false)
            builder.addAction(
                Notification.Action.Builder(null, "Открыть", openIntent(run.recipeId)).build()
            )
            builder.addAction(
                Notification.Action.Builder(null, "Остановить", stopIntent()).build()
            )
        }
        return builder.build()
    }

    private fun notify(notification: Notification) {
        val manager = getSystemService(NotificationManager::class.java)
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun openIntent(recipeId: Long?): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_COOKING, recipeId ?: -1L)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun stopIntent(): PendingIntent {
        val intent = Intent(this, CookingService::class.java).setAction(ACTION_STOP)
        return PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        runCatching {
            if (wakeLock.isHeld) wakeLock.release()
            wakeLock.acquire(timeoutMs.coerceAtLeast(1_000L))
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (::wakeLock.isInitialized && wakeLock.isHeld) wakeLock.release()
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Таймер готовки",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Отсчёт шага в режиме готовки"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }
}
