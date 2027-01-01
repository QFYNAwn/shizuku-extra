package moe.shizuku.manager.terminal

import moe.shizuku.manager.ServiceMode
import moe.shizuku.manager.utils.EnvironmentUtils
import rikka.shizuku.Shizuku

internal data class TerminalModeInfo(
    val serviceRunning: Boolean,
    val serviceUid: Int,
    val adbAvailable: Boolean,
    val adbRootAvailable: Boolean,
    val rootAvailable: Boolean,
    val defaultMode: TerminalMode,
    val serviceAutoAdbShell: Boolean = false
) {
    val serviceRoot: Boolean
        get() = serviceRunning && (serviceUid == 0 || serviceAutoAdbShell)

    val remoteRootAvailable: Boolean
        get() = serviceRunning && serviceUid == 0

    fun isAvailable(mode: TerminalMode): Boolean {
        return when (mode) {
            TerminalMode.USER -> true
            TerminalMode.ADB -> adbAvailable
            TerminalMode.ADB_ROOT -> adbRootAvailable
            TerminalMode.ROOT -> rootAvailable
        }
    }

    companion object {
        fun detect(): TerminalModeInfo {
            var running = false
            var uid = -1

            try {
                if (Shizuku.pingBinder()) {
                    uid = Shizuku.getUid()
                    if (uid != -1) {
                        running = true
                    }
                }
            } catch (_: Throwable) {
                running = false
            }

            val autoAdbShell = running && ServiceMode.isAutoAdbShell()
            val root = running && (uid == 0 || autoAdbShell)
            val adbAvailable = running && !root
            val adbRootAvailable = root
            val rootAvailable = root || EnvironmentUtils.isRooted()
            val defaultMode = when {
                !running -> TerminalMode.USER
                root -> TerminalMode.ADB_ROOT
                else -> TerminalMode.ADB
            }

            return TerminalModeInfo(
                running, uid, adbAvailable, adbRootAvailable, rootAvailable, defaultMode,
                autoAdbShell
            )
        }
    }
}
