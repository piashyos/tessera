package app.tessera.data.remote

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import okhttp3.mockwebserver.MockWebServer
import javax.net.SocketFactory
import java.net.UnknownHostException

class LinkPreviewNetworkTest {
    private fun public(url: String) = isPublicHttpsUrl(url.toHttpUrl())

    @Test
    fun `public https hosts and literals pass`() {
        listOf(
            "https://example.com/", "https://sub.example.co.uk:8443/a?b=1", "https://8.8.8.8/", "https://172.32.0.1/",
            "https://172.15.255.255/", "https://[2606:4700:4700::1111]/", "https://localhost.example.com/", "https://notlocal/",
        ).forEach { assertTrue(it, public(it)) }
    }

    @Test
    fun `not https is refused`() {
        listOf("http://example.com/", "http://8.8.8.8/").forEach { assertFalse(it, public(it)) }
    }

    @Test
    fun `local names and local literals are refused`() {
        listOf(
            "https://localhost/", "https://LocalHost./", "https://foo.localhost/", "https://printer.local/", "https://a.b.LOCAL./",
            "https://127.0.0.1/", "https://127.255.0.9/", "https://0.0.0.0/", "https://10.1.2.3/", "https://172.16.0.1/",
            "https://172.31.255.255/", "https://192.168.1.1/", "https://169.254.169.254/", "https://224.0.0.1/",
            "https://[::1]/", "https://[::]/", "https://[fc00::1]/", "https://[fd12:3456::1]/", "https://[fe80::1]/",
            "https://[febf::1]/", "https://2130706433/", "https://127.1/", "https://0/", "https://1.2.3/", "https://3232235777/", "https://[::ffff:192.168.1.1]/", "https://[::ffff:127.0.0.1]/",
        ).forEach { assertFalse(it, public(it)) }
    }

    private fun dns(f: () -> List<InetAddress>) = object : Dns {
        override fun lookup(hostname: String) = f()
    }

    private fun addr(s: String) = InetAddress.getByName(s)

    @Test
    fun `dns drops local addresses and keeps public ones`() {
        val dns = PublicOnlyDns(dns { listOf(addr("192.168.1.5"), addr("93.184.216.34"), addr("fd00::1"), addr("2606:4700::1111")) })
        assertEquals(listOf(addr("93.184.216.34"), addr("2606:4700::1111")), dns.lookup("mixed.example"))
    }

    @Test
    fun `dns with only local addresses is an unknown host`() {
        listOf("127.0.0.1", "::1", "10.0.0.1", "172.20.1.1", "192.168.0.1", "169.254.1.1", "fe80::1", "fc00::5", "0.0.0.0").forEach {
            val dns = PublicOnlyDns(dns { listOf(addr(it)) })
            assertThrows(it, UnknownHostException::class.java) { dns.lookup("lan.example") }
        }
    }

    @Test
    fun `dns passes resolver failures through`() {
        val dns = PublicOnlyDns(dns { throw UnknownHostException("nxdomain") })
        assertThrows(UnknownHostException::class.java) { dns.lookup("nope.example") }
    }

    @Test
    fun `socket factory refuses to connect to local literals`() {
        val factory = PublicOnlySocketFactory()
        listOf(
            "127.0.0.1", "127.1.2.3", "0.0.0.0", "::1", "10.0.0.1", "172.16.5.5", "192.168.1.1", "169.254.169.254",
            "fe80::1", "fc00::1", "fd12::9", "::ffff:10.0.0.1",
        ).forEach { literal ->
            factory.createSocket().use { s ->
                org.junit.Assert.assertThrows(literal, LocalAddressBlockedException::class.java) {
                    s.connect(InetSocketAddress(addr(literal), 443), 1000)
                }
            }
        }
    }

    @Test
    fun `socket factory refuses unresolved addresses and the connecting overloads`() {
        val factory = PublicOnlySocketFactory()
        factory.createSocket().use { s ->
            assertThrows(LocalAddressBlockedException::class.java) { s.connect(InetSocketAddress.createUnresolved("localhost", 80)) }
        }
        assertThrows(java.io.IOException::class.java) { factory.createSocket("localhost", 80) }
        assertThrows(java.io.IOException::class.java) { factory.createSocket(addr("127.0.0.1"), 80) }
    }

    @Test
    fun `socket factory lets an allowed address through`() {
        val server = MockWebServer().apply { start() }
        try {
            PublicOnlySocketFactory { false }.createSocket().use { s ->
                s.connect(InetSocketAddress(addr("127.0.0.1"), server.port), 1000)
                assertTrue(s.isConnected)
            }
        } finally {
            server.shutdown()
        }
    }
}
