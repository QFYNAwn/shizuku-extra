package moe.shizuku.manager.watchdog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.settings.SettingsActivity
import moe.shizuku.manager.utils.UserHandleCompat
import rikka.shizuku.Shizuku

/**
 * Foreground holder for the watchdog.
 *
 * The persistent notification keeps the process out of the ordinary background bucket on many
 * OEM builds, while AlarmManager, binder callbacks and the periodic check retry recovery if the
 * process is frozen or the service is cleared anyway.
 */
class WatchdogService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var foregroundStarted = false
    private var paused = false
    private var recovering = false

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        WatchdogCore.onBinderReceived(this)
        paused = false
        recovering = false
        updateNotification()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        paused = ShizukuSettings.isWatchdogUserStopped()
        recovering = !paused
        updateNotification()
        if (!paused) {
            WatchdogCore.requestRecovery(this)
        }
    }

    private val periodicCheck = object : Runnable {
        override fun run() {
            if (!ShizukuSettings.isWatchdogEnabled()) {
                stopSelf()
                return
            }
            WatchdogCore.requestRecovery(this@WatchdogService)
            handler.postDelayed(this, PERIODIC_CHECK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        paused = ShizukuSettings.isWatchdogUserStopped()
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        handler.postDelayed(periodicCheck, PERIODIC_CHECK_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ShizukuSettings.isWatchdogEnabled() || UserHandleCompat.myUserId() > 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        paused = ShizukuSettings.isWatchdogUserStopped()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foregroundStarted = true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to start the watchdog foreground service", t)
            stopSelf()
            return START_NOT_STICKY
        }

        WatchdogAlarm.schedule(this)

        val deferRecovery = intent?.getBooleanExtra(EXTRA_DEFER_RECOVERY, false) ?: false
        if (!deferRecovery) {
            WatchdogCore.requestRecovery(this)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        handler.removeCallbacks(periodicCheck)
        super.onDestroy()
    }

    private fun updateNotification() {
        if (!foregroundStarted) return
        try {
            getSystemService(NotificationManager::class.java).notify(
                NOTIFICATION_ID,
                buildNotification()
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to update watchdog notification", t)
        }
    }

    private fun buildNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, SettingsActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIFICATION_CHANNEL)
        } else {
            Notification.Builder(this)
        }

        builder
            .setColor(getColor(R.color.notification))
            .setSmallIcon(R.drawable.ic_system_icon)
            .setContentTitle(getString(R.string.notification_watchdog_title))
            .setContentText(
                when {
                    paused -> getString(R.string.notification_watchdog_paused)
                    recovering -> getString(R.string.notification_watchdog_recovering)
                    else -> getString(R.string.notification_watchdog_monitoring)
                }
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(contentIntent)
            .setCategory(Notification.CATEGORY_SERVICE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL,
            getString(R.string.notification_channel_watchdog),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            setShowBadge(false)
            setAllowBubbles(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "WatchdogService"
        private const val NOTIFICATION_CHANNEL = "watchdog"
        private const val NOTIFICATION_ID = 3
        private const val EXTRA_DEFER_RECOVERY = "defer_recovery"
        private const val PERIODIC_CHECK_MS = 60 * 1000L

        fun start(context: Context, deferRecovery: Boolean = false) {
            if (!ShizukuSettings.isWatchdogEnabled()) return
            if (UserHandleCompat.myUserId() > 0) return

            try {
                val intent = Intent(context, WatchdogService::class.java)
                    .putExtra(EXTRA_DEFER_RECOVERY, deferRecovery)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to start the watchdog service", t)
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, WatchdogService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to stop the watchdog service", t)
            }
            WatchdogAlarm.cancel(context)
        }
    }
}
