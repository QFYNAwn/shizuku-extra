package moe.shizuku.manager.authorization

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import moe.shizuku.manager.BuildConfig
import moe.shizuku.manager.Manifest
import moe.shizuku.manager.utils.Logger.LOGGER
import moe.shizuku.manager.utils.ShizukuSystemApis
import rikka.shizuku.Shizuku
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object AuthorizationManager {

    private const val FLAG_ALLOWED = 1 shl 1
    private const val FLAG_DENIED = 1 shl 2
    private const val MASK_PERMISSION = FLAG_ALLOWED or FLAG_DENIED
    private const val PACKAGE_CACHE_TTL_MS = 5 * 60 * 1000L

    private val grantedCache = ConcurrentHashMap<Int, Boolean>()
    private val packageCacheLock = Any()
    private val packageCacheGeneration = AtomicInteger(0)

    @Volatile
    private var packagesCache: CachedPackages? = null

    private class CachedPackages(
        val generation: Int,
        val at: Long,
        val packages: List<PackageInfo>
    )

    fun getPackages(): List<PackageInfo> {
        val generation = packageCacheGeneration.get()
        packagesCache?.let {
            if (it.generation == generation &&
                SystemClock.elapsedRealtime() - it.at < PACKAGE_CACHE_TTL_MS
            ) {
                return it.packages
            }
        }

        synchronized(packageCacheLock) {
            val currentGeneration = packageCacheGeneration.get()
            packagesCache?.let {
                if (it.generation == currentGeneration &&
                    SystemClock.elapsedRealtime() - it.at < PACKAGE_CACHE_TTL_MS
                ) {
                    return it.packages
                }
            }

            val packages: MutableList<PackageInfo> = ArrayList()
            for (user in ShizukuSystemApis.getUsers(useCache = false)) {
                try {
                    packages.addAll(
                        ShizukuSystemApis.getInstalledPackages(
                            (PackageManager.GET_META_DATA or PackageManager.GET_PERMISSIONS).toLong(),
                            user.id
                        )
                    )
                } catch (e: Throwable) {
                    LOGGER.w(e, "getInstalledPackages")
                }
            }
            packages.removeAll {
                it.applicationInfo == null || BuildConfig.APPLICATION_ID == it.packageName
            }
            packages.sortWith(
                compareBy<PackageInfo>(
                    { (it.applicationInfo!!.flags and ApplicationInfo.FLAG_SYSTEM) != 0 },
                    { it.packageName },
                    { it.applicationInfo!!.uid }
                )
            )

            val result = CachedPackages(
                currentGeneration,
                SystemClock.elapsedRealtime(),
                packages.toList()
            )
            if (currentGeneration == packageCacheGeneration.get()) {
                packagesCache = result
            }
            return result.packages
        }
    }

    fun invalidatePackageCache() {
        packageCacheGeneration.incrementAndGet()
        packagesCache = null
    }

    fun isShizukuClient(packageInfo: PackageInfo): Boolean {
        val permissions = packageInfo.requestedPermissions ?: return false
        return permissions.contains(Manifest.permission.API_V23) ||
            permissions.contains(Manifest.permission.API_V23_COMPAT)
    }

    fun invalidateGrantedCache() {
        grantedCache.clear()
    }

    fun invalidateGrantedCache(uid: Int) {
        grantedCache.remove(uid)
    }

    fun granted(packageName: String, uid: Int): Boolean {
        grantedCache[uid]?.let { return it }
        val result = if (Shizuku.isPreV11()) {
            ShizukuSystemApis.checkPermission(Manifest.permission.API_V23, packageName, uid / 100000) == PackageManager.PERMISSION_GRANTED
        } else {
            (Shizuku.getFlagsForUid(uid, MASK_PERMISSION) and FLAG_ALLOWED) == FLAG_ALLOWED
        }
        grantedCache[uid] = result
        return result
    }

    fun grant(packageName: String, uid: Int) {
        if (Shizuku.isPreV11()) {
            ShizukuSystemApis.grantRuntimePermission(packageName, Manifest.permission.API_V23, uid / 100000)
        } else {
            Shizuku.updateFlagsForUid(uid, MASK_PERMISSION, FLAG_ALLOWED)
        }
        grantedCache[uid] = true
    }

    fun revoke(packageName: String, uid: Int) {
        if (Shizuku.isPreV11()) {
            ShizukuSystemApis.revokeRuntimePermission(packageName, Manifest.permission.API_V23, uid / 100000)
        } else {
            Shizuku.updateFlagsForUid(uid, MASK_PERMISSION, 0)
        }
        grantedCache[uid] = false
    }
}
