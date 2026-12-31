package moe.shizuku.manager.management

import android.content.pm.PackageInfo

data class AppItem(
    val packageInfo: PackageInfo,
    val label: String,
    val packageName: String,
    val uid: Int,
    val hasShizukuApi: Boolean,
    val isSystem: Boolean
)
