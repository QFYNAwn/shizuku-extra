package moe.shizuku.manager.watchdog

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.shizuku.manager.ShizukuSettings

/**
 * A system-held fallback trigger for the watchdog. It also runs when the foreground service's
 * process has been frozen or cleared by an OEM.
 */
class WatchdogAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (!ShizukuSettings.isWatchdogEnabled()) return

        val appContext = context.applicationContext
        WatchdogService.start(appContext, deferRecovery = true)

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WatchdogCore.ensureServer(appContext)
            } catch (t: Throwable) {
                Log.w("WatchdogAlarm", "Watchdog check failed", t)
            } finally {
                pending.finish()
            }
        }
    }
}
