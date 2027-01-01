package moe.shizuku.manager.management

import android.content.Context
import android.content.pm.PackageInfo
import moe.shizuku.manager.utils.ShizukuSystemApis
import moe.shizuku.manager.utils.UserHandleCompat
import java.util.concurrent.ConcurrentHashMap

object AppLabelCache {

    private val labels = ConcurrentHashMap<String, String>()

    fun get(context: Context, packageInfo: PackageInfo, myUserId: Int): String {
        val ai = packageInfo.applicationInfo ?: return packageInfo.packageName
        val userId = UserHandleCompat.getUserId(ai.uid)
        val locale = context.resources.configuration.locales[0].toLanguageTag()
        val key = "${packageInfo.packageName}:${ai.uid}:${packageInfo.lastUpdateTime}:$myUserId:$locale"

        labels[key]?.let { return it }

        val base = try {
            ai.loadLabel(context.packageManager).toString()
        } catch (_: Throwable) {
            packageInfo.packageName
        }
        val label = if (userId != myUserId) {
            val userName = try {
                ShizukuSystemApis.getUserInfo(userId).name
            } catch (_: Throwable) {
                userId.toString()
            }
            "$base - $userName ($userId)"
        } else {
            base
        }
        labels[key] = label
        return label
    }

    fun clear() {
        labels.clear()
    }
}
