package moe.shizuku.manager.watchdog

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.Observer
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import moe.shizuku.manager.ServiceMode
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.ShizukuSettings.LaunchMethod
import moe.shizuku.manager.adb.AdbClient
import moe.shizuku.manager.adb.AdbKey
import moe.shizuku.manager.adb.AdbMdns
import moe.shizuku.manager.adb.PreferenceAdbKeyStore
import moe.shizuku.manager.starter.Starter
import moe.shizuku.manager.utils.EnvironmentUtils
import moe.shizuku.manager.utils.UserHandleCompat
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Restarts the Shizuku server when the watchdog notices that it has gone away.
 *
 * The restart path follows how the server was last running: root uses a root shell, while ADB
 * uses the stored wireless-debugging key and mDNS. Manual starts and an explicit user stop always
 * win over an automatic restart.
 */
object WatchdogCore {

    private const val TAG = "WatchdogCore"
    private const val BINDER_GRACE_MS = 8_000L
    private const val RESTART_COOLDOWN_MS = 60_000L
    private const val MDNS_TIMEOUT_MS = 15_000L
    private const val MANUAL_START_GRACE_MS = 8_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val restarting = AtomicBoolean(false)
    private val manualStarts = AtomicInteger(0)

    @Volatile
    private var lastManualStartEnd = 0L

    @Volatile
    private var lastRestartAttempt = 0L

    fun beginManualStart() {
        manualStarts.incrementAndGet()
    }

    fun endManualStart() {
        if (manualStarts.decrementAndGet() < 0) {
            manualStarts.set(0)
        }
        lastManualStartEnd = SystemClock.elapsedRealtime()
    }

    private fun isManualStartInProgress(): Boolean {
        if (manualStarts.get() > 0) return true
        val end = lastManualStartEnd
        return end != 0L && SystemClock.elapsedRealtime() - end < MANUAL_START_GRACE_MS
    }

    /** Called when the user explicitly stops the service from the home screen. */
    fun onUserStopped() {
        ShizukuSettings.setWatchdogUserStopped(true)
    }

    /** Called whenever the manager receives a live binder. */
    fun onBinderReceived(context: Context) {
        ShizukuSettings.setWatchdogUserStopped(false)

        try {
            if (!Shizuku.pingBinder()) return
            val uid = Shizuku.getUid()
            if (uid != -1) {
                val autoAdbShell = ServiceMode.isAutoAdbShell()
                ShizukuSettings.setLastLaunchMode(
                    if (uid == 0 || autoAdbShell) LaunchMethod.ROOT else LaunchMethod.ADB
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to read the service identity", t)
        }
    }

    fun requestRecovery(context: Context) {
        if (!ShizukuSettings.isWatchdogEnabled()) return
        if (ShizukuSettings.isWatchdogUserStopped()) return
        if (isManualStartInProgress()) return
        if (restarting.get()) return

        val appContext = context.applicationContext
        scope.launch {
            try {
                ensureServer(appContext)
            } catch (t: Throwable) {
                Log.w(TAG, "Watchdog recovery failed", t)
            }
        }
    }

    internal fun ensureServer(context: Context) {
        if (UserHandleCompat.myUserId() > 0) return
        if (!ShizukuSettings.isWatchdogEnabled()) return
        if (ShizukuSettings.isWatchdogUserStopped()) return
        if (isManualStartInProgress()) return
        if (!restarting.compareAndSet(false, true)) return

        try {
            if (awaitBinder()) return

            if (!ShizukuSettings.isWatchdogEnabled() ||
                ShizukuSettings.isWatchdogUserStopped() ||
                isManualStartInProgress()
            ) {
                return
            }

            val now = SystemClock.elapsedRealtime()
            if (lastRestartAttempt != 0L &&
                now - lastRestartAttempt < RESTART_COOLDOWN_MS
            ) {
                return
            }
            lastRestartAttempt = now

            when (ShizukuSettings.getLastLaunchMode()) {
                LaunchMethod.ROOT -> restartWithRoot()
                LaunchMethod.ADB -> restartWithAdb(context)
            }
        } finally {
            restarting.set(false)
        }
    }

    private fun awaitBinder(): Boolean {
        if (Shizuku.pingBinder()) return true

        val deadline = SystemClock.elapsedRealtime() + BINDER_GRACE_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            try {
                Thread.sleep(250)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return Shizuku.pingBinder()
            }
            if (Shizuku.pingBinder()) return true
        }
        return false
    }

    private fun restartWithRoot() {
        if (!EnvironmentUtils.isRooted()) {
            Log.w(TAG, "Root restart requested, but su was not found")
            return
        }

        try {
            if (!Shell.getShell().isRoot) {
                Shell.getCachedShell()?.close()
                Log.w(TAG, "Root restart requested, but the root shell is unavailable")
                return
            }
            Shell.cmd(Starter.rootCommand).exec()
        } catch (t: Throwable) {
            Log.w(TAG, "Root restart failed", t)
        }
    }

    private fun restartWithAdb(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Log.w(TAG, "ADB restart is unavailable before Android 11")
            return
        }

        ensureWirelessAdb(context)

        val keyStore = PreferenceAdbKeyStore(ShizukuSettings.getPreferences())
        if (keyStore.get() == null) {
            Log.w(TAG, "ADB restart skipped: no paired ADB key is stored")
            return
        }

        val endpoint = discoverAdbEndpoint(context)
        if (endpoint == null) {
            Log.w(TAG, "ADB restart skipped: no wireless debugging port was found")
            return
        }

        try {
            val key = AdbKey(keyStore, "shizuku")
            AdbClient(endpoint.first, endpoint.second, key).use { client ->
                client.connect()
                client.shellCommand(Starter.internalCommand, null)
            }
            Log.i(TAG, "Restarted through wireless debugging")
        } catch (t: Throwable) {
            Log.w(TAG, "ADB restart failed", t)
        }
    }

    private fun ensureWirelessAdb(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (context.checkSelfPermission(WRITE_SECURE_SETTINGS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val cr = context.contentResolver
        if (Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1) return

        Settings.Global.putInt(cr, "adb_wifi_enabled", 1)
        Settings.Global.putInt(cr, Settings.Global.ADB_ENABLED, 1)
        Settings.Global.putLong(cr, "adb_allowed_connection_time", 0L)
        Log.i(TAG, "Wireless debugging re-enabled for watchdog recovery")
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun discoverAdbEndpoint(context: Context): Pair<String, Int>? {
        val portResult = AtomicInteger(-1)
        val latch = CountDownLatch(1)
        val mdns = AdbMdns(context, AdbMdns.TLS_CONNECT, Observer { port ->
            if (port > 0 && portResult.compareAndSet(-1, port)) {
                latch.countDown()
            }
        })

        return try {
            mdns.start()
            if (!latch.await(MDNS_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                return null
            }
            val port = portResult.get()
            if (port <= 0) {
                return null
            }
            mdns.hostForPort(port) to port
        } finally {
            mdns.stop()
        }
    }
}
