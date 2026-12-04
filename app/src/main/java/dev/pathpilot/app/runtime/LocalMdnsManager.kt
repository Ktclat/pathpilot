package dev.pathpilot.app.runtime

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants.IPPROTO_IP
import android.util.Log
import dev.pathpilot.app.settings.MdnsSettings
import java.io.Closeable
import java.io.IOException
import java.io.UncheckedIOException
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketException
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo
import javax.jmdns.impl.JmDNSImpl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class MdnsEndpoint(val serviceName: String, val path: String) {
    MODELS("PathPilot Models", "/v1"),
    MCP("PathPilot MCP", "/mcp"),
}

internal enum class MdnsIssue { UNAVAILABLE, CONFLICT }

internal data class MdnsAdvertisement(
    val domain: String? = null,
    val endpoints: Set<MdnsEndpoint> = emptySet(),
    val issue: MdnsIssue? = null,
)

/** The foreground services share one Wi-Fi multicast lock and one responder per LAN interface. Call on IO. */
internal class LocalMdnsManager(
    private val acquireMulticast: () -> (() -> Unit),
    private val restrictMulticast: (MulticastSocket) -> Closeable?,
) {
    private data class Binding(val address: InetAddress, val interfaceIndex: Int, val hostname: String)

    private class Responder(val dns: JmDNSImpl, val socket: MulticastSocket,
        private val descriptor: Closeable?) : Closeable {
        val services = mutableMapOf<MdnsEndpoint, ServiceInfo>()
        val active: Boolean get() = !dns.isClosing && !dns.isClosed && socket === dns.socket

        override fun close() {
            dns.close()
            descriptor?.close()
        }
    }

    private val ports = mutableMapOf<MdnsEndpoint, Int>()
    private val responders = mutableMapOf<Binding, Responder>()
    private var releaseMulticast: (() -> Unit)? = null
    private val advertisement = MutableStateFlow(MdnsAdvertisement())
    val state = advertisement.asStateFlow()

    @Synchronized
    fun update(endpoint: MdnsEndpoint, port: Int, settings: MdnsSettings, snapshot: LocalAddressSnapshot) {
        ports[endpoint] = port
        val desired = if (settings.enabled) bindings(snapshot, settings.hostname) else emptySet()
        if (desired.isEmpty()) {
            close()
            return
        }
        responders.entries.removeAll { (binding, responder) ->
            if (binding in desired && responder.active) false
            else {
                responder.close()
                true
            }
        }

        var unavailable = false
        for (binding in desired) {
            try {
                if (releaseMulticast == null) releaseMulticast = acquireMulticast()
                val responder = responders.getOrPut(binding) { open(binding) }
                ports.forEach { (service, servicePort) ->
                    val previous = responder.services[service]
                    if (previous?.port != servicePort) {
                        previous?.let(responder.dns::unregisterService)
                        val info = ServiceInfo.create("_http._tcp.local.", service.serviceName,
                            servicePort, 0, 0, mapOf("path" to service.path))
                        responder.dns.registerService(info)
                        responder.services[service] = info
                    }
                }
            } catch (error: IOException) {
                unavailable = true
                bindingFailed(binding, error)
            } catch (error: SecurityException) {
                unavailable = true
                bindingFailed(binding, error)
            }
        }
        if (responders.isEmpty()) releaseLock()
        publish(settings.domain, unavailable)
    }

    @Synchronized
    fun stop(endpoint: MdnsEndpoint) {
        ports.remove(endpoint)
        if (ports.isEmpty()) {
            close()
        } else {
            responders.values.forEach { responder ->
                responder.services.remove(endpoint)?.let(responder.dns::unregisterService)
            }
            responders.keys.firstOrNull()?.let { publish("${it.hostname}.local") }
        }
    }

    private fun bindings(snapshot: LocalAddressSnapshot, hostname: String): Set<Binding> {
        return snapshot.addresses.asSequence()
            .filter { it.kind != LocalAddressKind.VPN && it.kind != LocalAddressKind.CELLULAR }
            .mapNotNull { bindingFor(it, hostname) }
            .distinctBy { it.interfaceIndex }
            .toSet()
    }

    private fun bindingFor(address: LocalAddress, hostname: String): Binding? {
        val ip = InetAddress.getByName(address.ip)
        val link = try {
            if (address.interfaceName.isEmpty()) NetworkInterface.getByInetAddress(ip)
            else NetworkInterface.getByName(address.interfaceName)
        } catch (_: SocketException) {
            return null
        } ?: return null
        return try {
            if (!link.isUp || link.isLoopback || link.isPointToPoint || !link.supportsMulticast() ||
                ip !in link.inetAddresses.toList()) null
            else Binding(InetAddress.getByAddress(hostname, ip.address), link.index, hostname)
        } catch (_: SocketException) {
            // The interface may have disappeared since LocalAddresses took its snapshot.
            null
        }
    }

    private fun open(binding: Binding): Responder {
        val dns = JmDNS.create(binding.address, binding.hostname) as JmDNSImpl
        try {
            val socket = dns.socket
            return Responder(dns, socket, restrictMulticast(socket))
        } catch (error: IOException) {
            dns.close()
            throw error
        }
    }

    private fun publish(domain: String, unavailable: Boolean = false) {
        val matching = responders.values.filter { it.dns.hostName.removeSuffix(".").equals(domain, ignoreCase = true) }
        // Announced means that the responder can answer. The client still has to resolve the name on its link.
        val ready = matching.filter { it.dns.isAnnounced }.flatMap { it.services.keys }.toSet()
        advertisement.value = when {
            ready.isNotEmpty() -> MdnsAdvertisement(domain, ready)
            matching.isNotEmpty() -> MdnsAdvertisement()
            responders.isNotEmpty() -> MdnsAdvertisement(issue = MdnsIssue.CONFLICT)
            unavailable -> MdnsAdvertisement(issue = MdnsIssue.UNAVAILABLE)
            else -> MdnsAdvertisement()
        }
    }

    private fun bindingFailed(binding: Binding, error: Exception) {
        responders.remove(binding)?.close()
        Log.w("PathPilotMdns", "Registration on interface ${binding.interfaceIndex}: ${error.javaClass.simpleName}")
    }

    private fun close() {
        advertisement.value = MdnsAdvertisement()
        responders.values.forEach(Responder::close)
        responders.clear()
        releaseLock()
    }

    private fun releaseLock() {
        releaseMulticast?.invoke()
        releaseMulticast = null
    }

    companion object {
        // Linux defaults to delivering multicast joined by any socket to wildcard-bound sockets.
        // Limit each JmDNS socket to its own interface membership. This option is absent from OsConstants.
        private const val IP_MULTICAST_ALL = 49
        private var instance: LocalMdnsManager? = null

        @Synchronized
        fun get(context: Context): LocalMdnsManager {
            val app = context.applicationContext
            return instance ?: LocalMdnsManager(acquireMulticast = {
                val lock = app.getSystemService(WifiManager::class.java)
                    ?.createMulticastLock("PathPilot:mDNS")?.apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                val release: () -> Unit = { lock?.release() }
                release
            }, restrictMulticast = ::restrictAndroidMulticast).also { instance = it }
        }

        private fun restrictAndroidMulticast(socket: MulticastSocket): Closeable? {
            val descriptor = try {
                ParcelFileDescriptor.fromDatagramSocket(socket)
            } catch (error: UncheckedIOException) {
                throw IOException(error)
            }
            try {
                Os.setsockoptInt(descriptor.fileDescriptor, IPPROTO_IP, IP_MULTICAST_ALL, 0)
            } catch (error: ErrnoException) {
                if (Build.VERSION.SDK_INT < 29) socket.close()
                descriptor.close()
                throw IOException(error)
            }
            if (Build.VERSION.SDK_INT >= 29) {
                descriptor.close()
                return null
            }
            // Before Android 10 this wraps the same descriptor. Close it after JmDNS closes its socket.
            return descriptor
        }
    }
}
