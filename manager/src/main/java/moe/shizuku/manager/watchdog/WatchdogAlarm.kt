package moe.shizuku.manager.watchdog

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log

object WatchdogAlarm {

    private const val TAG = "WatchdogAlarm"
    private const val INTERVAL_MS = 15 * 60 * 1000L
    private const val REQUEST_CODE = 200
    private const val ACTION_CHECK = "moe.shizuku.manager.action.WATCHDOG_CHECK"

    private fun pendingIntent(context: Context): PendingIntent {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, WatchdogAlarmReceiver::class.java).setAction(ACTION_CHECK),
            flags
        )
    }

    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            alarmManager.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + INTERVAL_MS,
                INTERVAL_MS,
                pendingIntent(context)
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to schedule the watchdog check", t)
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            alarmManager.cancel(pendingIntent(context))
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to cancel the watchdog check", t)
        }
    }
}
