package dev.pathpilot.app.runtime

import android.content.Context
import android.net.wifi.WifiManager
import dev.pathpilot.app.settings.MdnsSettings
import java.io.IOException
import java.net.InetAddress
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

/** One responder and Wi-Fi multicast lock shared by the two foreground services. Call on IO. */
internal class LocalMdnsManager(private val acquireMulticast: () -> (() -> Unit)) {
    private data class Binding(val address: LocalAddress, val hostname: String)

    private val ports = mutableMapOf<MdnsEndpoint, Int>()
    private val registrations = mutableMapOf<MdnsEndpoint, ServiceInfo>()
    private var binding: Binding? = null
    private var responder: JmDNSImpl? = null
    private var releaseMulticast: (() -> Unit)? = null
    private val advertisement = MutableStateFlow(MdnsAdvertisement())
    val state = advertisement.asStateFlow()

    @Synchronized
    fun update(endpoint: MdnsEndpoint, port: Int, settings: MdnsSettings, snapshot: LocalAddressSnapshot) {
        ports[endpoint] = port
        val address = snapshot.addresses.firstOrNull {
            it.kind == LocalAddressKind.WIFI || it.kind == LocalAddressKind.ETHERNET
        } ?: snapshot.addresses.firstOrNull { it.kind == LocalAddressKind.OTHER }
        val desired = address?.takeIf { settings.enabled }?.let { Binding(it, settings.hostname) }
        if (desired != binding || desired == null && advertisement.value.issue != null) close()
        if (desired == null) return

        try {
            val dns = responder ?: open(desired)
            ports.forEach { (service, servicePort) ->
                val previous = registrations[service]
                if (previous?.port != servicePort) {
                    previous?.let(dns::unregisterService)
                    val info = ServiceInfo.create("_http._tcp.local.", service.serviceName,
                        servicePort, 0, 0, mapOf("path" to service.path))
                    dns.registerService(info)
                    registrations[service] = info
                }
            }
            publish(dns, settings.domain)
        } catch (_: IOException) {
            close()
            advertisement.value = MdnsAdvertisement(issue = MdnsIssue.UNAVAILABLE)
        } catch (_: SecurityException) {
            close()
            advertisement.value = MdnsAdvertisement(issue = MdnsIssue.UNAVAILABLE)
        }
    }

    @Synchronized
    fun stop(endpoint: MdnsEndpoint) {
        ports.remove(endpoint)
        if (ports.isEmpty()) {
            close()
        } else {
            val dns = responder ?: return
            registrations.remove(endpoint)?.let(dns::unregisterService)
            publish(dns, "${requireNotNull(binding).hostname}.local")
        }
    }

    private fun open(desired: Binding): JmDNSImpl {
        releaseMulticast = acquireMulticast()
        val ip = InetAddress.getByName(desired.address.ip)
        val namedAddress = InetAddress.getByAddress(desired.hostname, ip.address)
        return (JmDNS.create(namedAddress, desired.hostname) as JmDNSImpl).also {
            responder = it
            binding = desired
        }
    }

    private fun publish(dns: JmDNSImpl, domain: String) {
        advertisement.value = when {
            !dns.hostName.removeSuffix(".").equals(domain, ignoreCase = true) -> MdnsAdvertisement(issue = MdnsIssue.CONFLICT)
            // JmDNS suppresses query responses during its initial probe.
            !dns.isAnnounced -> MdnsAdvertisement()
            else -> MdnsAdvertisement(domain, registrations.keys.toSet())
        }
    }

    private fun close() {
        advertisement.value = MdnsAdvertisement()
        try {
            responder?.close()
        } finally {
            responder = null
            binding = null
            registrations.clear()
            releaseMulticast?.invoke()
            releaseMulticast = null
        }
    }

    companion object {
        private var instance: LocalMdnsManager? = null

        @Synchronized
        fun get(context: Context): LocalMdnsManager {
            val app = context.applicationContext
            return instance ?: LocalMdnsManager {
                val lock = app.getSystemService(WifiManager::class.java)
                    ?.createMulticastLock("PathPilot:mDNS")?.apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                val release: () -> Unit = { lock?.release() }
                release
            }.also { instance = it }
        }
    }
}
