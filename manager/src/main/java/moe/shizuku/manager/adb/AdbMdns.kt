package moe.shizuku.manager.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.Observer
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket

@RequiresApi(Build.VERSION_CODES.R)
class AdbMdns(
    context: Context, private val serviceType: String,
    private val observer: Observer<Int>
) {

    private var registered = false
    private var running = false
    private var serviceName: String? = null

    /**
     * Host to connect to next to the discovered port. It stays 127.0.0.1 for loopback
     * services, but modern Android can advertise the Wi-Fi interface address instead.
     */
    @Volatile
    var resolvedHost: String = "127.0.0.1"
        private set

    private val listener = DiscoveryListener(this)
    private val nsdManager: NsdManager = context.getSystemService(NsdManager::class.java)

    fun start() {
        if (running) return
        running = true
        if (!registered) {
            nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stop() {
        if (!running) return
        running = false
        if (registered) {
            nsdManager.stopServiceDiscovery(listener)
        }
    }

    private fun onDiscoveryStart() {
        registered = true
    }

    private fun onDiscoveryStop() {
        registered = false
    }

    private fun onServiceFound(info: NsdServiceInfo) {
        nsdManager.resolveService(info, ResolveListener(this))
    }

    private fun onServiceLost(info: NsdServiceInfo) {
        if (info.serviceName == serviceName) observer.onChanged(-1)
    }

    private fun onServiceResolved(resolvedService: NsdServiceInfo) {
        if (!running) return

        val hosts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            resolvedService.hostAddresses.ifEmpty { listOfNotNull(resolvedService.host) }
        } else {
            listOfNotNull(resolvedService.host)
        }
        val localHosts = hosts.filter { isLocalAddress(it) }
        if (localHosts.isEmpty()) return

        val host = localHosts.firstOrNull { it is Inet4Address } ?: localHosts.first()
        // Pairing mDNS can be announced before adbd's pairing socket is reachable via
        // loopback (some OEMs bind only the Wi-Fi address), so don't filter it out here.
        if (serviceType != TLS_PAIRING && !isPortAvailable(host, resolvedService.port)) {
            return
        }

        serviceName = resolvedService.serviceName
        resolvedHost = if (host.isLoopbackAddress) {
            "127.0.0.1"
        } else {
            host.hostAddress ?: "127.0.0.1"
        }
        observer.onChanged(resolvedService.port)
    }

    private fun isLocalAddress(host: InetAddress): Boolean {
        if (host.isLoopbackAddress) return true

        val cleanHostAddress = host.hostAddress?.substringBefore('%') ?: return false
        val onLocalInterface = runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.asSequence()
                ?.any { networkInterface ->
                    networkInterface.inetAddresses
                        .asSequence()
                        .any { it.hostAddress?.substringBefore('%') == cleanHostAddress }
                } == true
        }.getOrDefault(false)
        if (onLocalInterface) return true

        // Background interface enumeration can be restricted on some Android 15/16 builds.
        // A private/link-local address is still the device's own pairing service in that case.
        return serviceType == TLS_PAIRING &&
                (host.isSiteLocalAddress || host.isLinkLocalAddress)
    }

    private fun isPortAvailable(host: InetAddress, port: Int): Boolean {
        val targets = if (host.isLoopbackAddress) {
            listOf(host)
        } else {
            listOf(host, InetAddress.getByName("127.0.0.1"))
        }
        return targets.any { target ->
            try {
                ServerSocket().use {
                    it.bind(InetSocketAddress(target, port), 1)
                }
                false
            } catch (_: IOException) {
                true
            }
        }
    }

    internal class DiscoveryListener(private val adbMdns: AdbMdns) : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {
            Log.v(TAG, "onDiscoveryStarted: $serviceType")

            adbMdns.onDiscoveryStart()
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.v(TAG, "onStartDiscoveryFailed: $serviceType, $errorCode")
        }

        override fun onDiscoveryStopped(serviceType: String) {
            Log.v(TAG, "onDiscoveryStopped: $serviceType")

            adbMdns.onDiscoveryStop()
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.v(TAG, "onStopDiscoveryFailed: $serviceType, $errorCode")
        }

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            Log.v(TAG, "onServiceFound: ${serviceInfo.serviceName}")

            adbMdns.onServiceFound(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            Log.v(TAG, "onServiceLost: ${serviceInfo.serviceName}")

            adbMdns.onServiceLost(serviceInfo)
        }
    }

    internal class ResolveListener(private val adbMdns: AdbMdns) : NsdManager.ResolveListener {
        override fun onResolveFailed(nsdServiceInfo: NsdServiceInfo, i: Int) {}

        override fun onServiceResolved(nsdServiceInfo: NsdServiceInfo) {
            adbMdns.onServiceResolved(nsdServiceInfo)
        }

    }

    companion object {
        const val TLS_CONNECT = "_adb-tls-connect._tcp"
        const val TLS_PAIRING = "_adb-tls-pairing._tcp"
        const val TAG = "AdbMdns"
    }
}
