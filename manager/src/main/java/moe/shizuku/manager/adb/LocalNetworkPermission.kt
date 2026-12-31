package moe.shizuku.manager.adb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android 16+ Local Network Protection gates mDNS discovery of the wireless-debugging
 * service and the loopback socket used for pairing/connect.
 *
 * Android 16 temporarily uses NEARBY_WIFI_DEVICES; Android 17 uses ACCESS_LOCAL_NETWORK.
 * ACCESS_LOCAL_NETWORK is not available in the SDK 36 constants, so use its string name.
 */
object LocalNetworkPermission {

    private const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

    fun required(): String? = when {
        Build.VERSION.SDK_INT >= 37 -> ACCESS_LOCAL_NETWORK
        Build.VERSION.SDK_INT >= 36 -> Manifest.permission.NEARBY_WIFI_DEVICES
        else -> null
    }

    fun granted(context: Context): Boolean {
        val permission = required() ?: return true
        return try {
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            true
        }
    }
}
