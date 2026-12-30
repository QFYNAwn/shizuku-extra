package moe.shizuku.manager.terminal

import androidx.annotation.StringRes
import moe.shizuku.manager.R

internal enum class TerminalMode(@StringRes val labelRes: Int, val prompt: String) {
    USER(R.string.terminal_mode_user, "user$ "),
    ADB(R.string.terminal_mode_adb, "adb$ "),
    ADB_ROOT(R.string.terminal_mode_adb_root, "adb-root# "),
    ROOT(R.string.terminal_mode_root, "root# ");

    val isRoot: Boolean
        get() = this == ADB_ROOT || this == ROOT
}
