package moe.shizuku.manager.terminal

import moe.shizuku.manager.utils.EnvironmentUtils
import rikka.shizuku.Shizuku

internal data class TerminalModeInfo(
    val serviceRunning: Boolean,
    val serviceUid: Int,
    val shellContext: Boolean,
    val adbAvailable: Boolean,
    val adbRootAvailable: Boolean,
    val rootAvailable: Boolean,
    val defaultMode: TerminalMode
) {
    val serviceRoot: Boolean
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
            var context: String? = null

            try {
                if (Shizuku.pingBinder()) {
                    uid = Shizuku.getUid()
                    if (uid != -1) {
                        running = true
                        context = try {
                            Shizuku.getSELinuxContext()
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }
            } catch (_: Throwable) {
                running = false
            }

            val root = running && uid == 0
            val shell = root && context?.contains(":shell:") == true
            val adbAvailable = running && !root
            val adbRootAvailable = root && shell
            val rootAvailable = root || EnvironmentUtils.isRooted()
            val defaultMode = when {
                !running -> TerminalMode.USER
                root && shell -> TerminalMode.ADB_ROOT
                root -> TerminalMode.ROOT
                else -> TerminalMode.ADB
            }

            return TerminalModeInfo(
                running, uid, shell, adbAvailable, adbRootAvailable, rootAvailable, defaultMode
            )
        }
    }
}
