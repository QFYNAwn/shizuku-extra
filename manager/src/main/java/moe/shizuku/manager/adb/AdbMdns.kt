package moe.shizuku.manager.adb

import android.content.Context
import android.net.ConnectivityManager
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

    private val context: Context = context.applicationContext
    private var registered = false
    private var running = false
    private var serviceName: String? = null
    @Volatile
    private var knownLocalHosts: List<InetAddress> = emptyList()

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
            try {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            } catch (e: Throwable) {
                running = false
                Log.w(TAG, "cannot start discovery for $serviceType", e)
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        if (registered) {
            try {
                nsdManager.stopServiceDiscovery(listener)
            } catch (e: Throwable) {
                Log.w(TAG, "cannot stop discovery for $serviceType", e)
            }
            registered = false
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

        knownLocalHosts = localHosts
        val listeningHost = findListeningHost(localHosts, resolvedService.port)
        // Pairing mDNS can be announced before adbd's pairing socket is reachable via
        // loopback (some OEMs bind only the Wi-Fi address), so don't filter it out here.
        if (serviceType != TLS_PAIRING && listeningHost == null) {
            return
        }
        val host = listeningHost ?: localHosts.firstOrNull { it is Inet4Address } ?: localHosts.first()

        serviceName = resolvedService.serviceName
        resolvedHost = hostAddress(host) ?: "127.0.0.1"
        observer.onChanged(resolvedService.port)
    }

    /**
     * Re-probe the addresses learned from the last mDNS resolution. The pairing service can be
     * announced before its socket is listening, so use this immediately before connecting.
     */
    fun hostForPort(port: Int): String {
        return hostAddress(findListeningHost(knownLocalHosts, port)) ?: resolvedHost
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

        val onActiveNetwork = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val network = cm?.activeNetwork
            val linkProperties = network?.let { cm?.getLinkProperties(it) }
            linkProperties?.linkAddresses?.any {
                it.address.hostAddress?.substringBefore('%') == cleanHostAddress
            } == true
        }.getOrDefault(false)
        if (onActiveNetwork) return true

        // Background interface enumeration can be restricted on some Android 15/16 builds.
        // A private/link-local address is still the device's own pairing service in that case.
        return serviceType == TLS_PAIRING &&
                (host.isSiteLocalAddress || host.isLinkLocalAddress)
    }

    private fun hostAddress(host: InetAddress?): String? {
        if (host == null) return null
        return if (host.isLoopbackAddress) "127.0.0.1" else host.hostAddress
    }

    private fun findListeningHost(hosts: List<InetAddress>, port: Int): InetAddress? {
        val candidates = LinkedHashSet<InetAddress>()
        candidates.addAll(hosts.filter { it is Inet4Address })
        candidates.addAll(hosts)
        candidates.add(InetAddress.getByName("127.0.0.1"))
        return candidates.firstOrNull { isAddressBusy(it, port) }
    }

    private fun isAddressBusy(host: InetAddress, port: Int): Boolean = try {
        ServerSocket().use {
            it.bind(InetSocketAddress(host, port), 1)
        }
        false
    } catch (_: IOException) {
        true
    } catch (_: RuntimeException) {
        false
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
