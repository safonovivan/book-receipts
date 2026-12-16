package ru.bookreceipts.app.cooking

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

object CookingSnapshotStore {
    private const val PREFS = "cooking"
    private const val KEY_RUN = "active_run"
    private const val KEY_BOOT = "boot_count"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun bootCount(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)

    fun save(context: Context, run: CookingRun) {
        val boot = bootCount(context)
        prefs(context).edit()
            .putString(KEY_RUN, CookingSnapshotCodec.encode(run))
            .putInt(KEY_BOOT, boot)
            .commit()
    }

    fun load(context: Context): CookingRun? {
        val p = prefs(context)
        val raw = p.getString(KEY_RUN, null) ?: return null
        val savedBoot = p.getInt(KEY_BOOT, -1)
        val nowBoot = bootCount(context)
        if (savedBoot >= 0 && nowBoot >= 0 && savedBoot != nowBoot) {
            clear(context)
            return null
        }
        val run = CookingSnapshotCodec.decode(raw)
        if (run == null) {
            clear(context)
            return null
        }
        if (run.timer.running && run.timer.anchorMs > SystemClock.elapsedRealtime() + 5_000L) {
            clear(context)
            return null
        }
        return run
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_RUN).remove(KEY_BOOT).commit()
    }

    fun clearIfExpired(context: Context) {
        val run = load(context) ?: return
        if (run.isFinishedAt(SystemClock.elapsedRealtime()) || !run.timer.running) {
            clear(context)
        }
    }
}
