package app.tessera.data.remote

import okhttp3.Dns
import okhttp3.HttpUrl
import java.net.Inet6Address
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.UnknownHostException
import javax.net.SocketFactory

private val IPV4_LITERAL = Regex("\\d{1,3}(\\.\\d{1,3}){3}")
private val DIGITS_AND_DOTS = Regex("[0-9.]+")

/**
 * The production rule for link-card fetches (the url may come from someone else's shared note):
 * https only, and not the local network — `localhost`, `*.local`, or an IP literal in a loopback,
 * private, link-local or unspecified range.
 */
fun isPublicHttpsUrl(url: HttpUrl): Boolean {
    if (!url.isHttps) return false
    val host = url.host.lowercase().trimEnd('.')
    if (host.isEmpty() || host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return false
    // `2130706433`, `127.1`, `0` — numeric IPv4 shorthand that resolvers (and OkHttp's RouteSelector) turn into an
    // address behind our back. No real site is named like this; refuse everything that is not a dotted quad.
    if (DIGITS_AND_DOTS.matches(host) && !IPV4_LITERAL.matches(host)) return false
    if (host.contains(':') || IPV4_LITERAL.matches(host)) {
        // A literal never goes to DNS, so this cannot block or leak.
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return !isLocalAddress(address)
    }
    return true
}

/** loopback, 0.0.0.0, 10/8, 172.16/12, 192.168/16, 169.254/16, fc00::/7, fe80::/10 (+ fec0::/10, multicast). */
internal fun isLocalAddress(a: InetAddress): Boolean =
    a.isLoopbackAddress || a.isAnyLocalAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress ||
        // `isSiteLocalAddress` only knows the deprecated fec0::/10; unique-local fc00::/7 is the first byte 0xFC/0xFD.
        (a is Inet6Address && (a.address[0].toInt() and 0xFE) == 0xFC)

/**
 * Resolves with [delegate] and drops local addresses, so a name that points into the LAN (or a
 * redirect hop to one) never gets a connection. Nothing left → [UnknownHostException].
 */
class PublicOnlyDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        delegate.lookup(hostname).filterNot(::isLocalAddress).ifEmpty { throw UnknownHostException("local address: $hostname") }
}

class LocalAddressBlockedException(address: SocketAddress) : IOException("blocked local address: $address")

/**
 * The last line of defence: a socket that refuses to `connect` to a local address, whatever put it
 * there — a name, a redirect hop, a numeric host OkHttp resolves itself. Checked on the resolved
 * address, so nothing reaches the network. [isBlocked] is the injectable part; tests loosen it for MockWebServer.
 * OkHttp only uses the unconnected `createSocket()`; the connecting overloads are refused.
 */
class PublicOnlySocketFactory(
    private val isBlocked: (InetSocketAddress) -> Boolean = { isLocalAddress(it.address) },
) : SocketFactory() {
    override fun createSocket(): Socket = GuardedSocket(isBlocked)

    override fun createSocket(host: String?, port: Int): Socket = throw IOException("unsupported")

    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        throw IOException("unsupported")

    override fun createSocket(host: InetAddress?, port: Int): Socket = throw IOException("unsupported")

    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        throw IOException("unsupported")

    private class GuardedSocket(private val isBlocked: (InetSocketAddress) -> Boolean) : Socket() {
        override fun connect(endpoint: SocketAddress?) = connect(endpoint, 0)

        override fun connect(endpoint: SocketAddress?, timeout: Int) {
            // An unresolved address would be resolved by the JDK behind our back: refuse it too.
            if (endpoint !is InetSocketAddress || endpoint.isUnresolved || isBlocked(endpoint)) {
                throw LocalAddressBlockedException(endpoint ?: InetSocketAddress(0))
            }
            super.connect(endpoint, timeout)
        }
    }
}
