package com.example

import com.example.data.model.Proxy
import com.example.data.model.ProxyStatus
import com.example.data.model.ProxyType
import com.example.data.network.ProxyChecker
import com.example.data.network.ProxyFetcher
import com.example.ui.viewmodel.ProxyDiscoveryUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class ProxyScannerUnitTest {

    private val fetcher = ProxyFetcher()
    private val checker = ProxyChecker()

    @Test
    fun parseLines_supportsAllRequiredFormatsAndUrlDecoding() {
        val raw = """
            # Comment line
            
            tg://proxy?server=mt1.example.com&port=443&secret=ee1234567890abcdef%3D%3D
            https://t.me/proxy?server=198.51.100.10&port=8443&secret=dddeadbeef001122
            tg://socks?server=socks1.example.com&port=1080&user=alice%40mail&pass=p%40ss%21
            https://t.me/socks?server=198.51.100.20&port=1081
            socks5://bob:s3cr%25t@198.51.100.30:9050
            http://admin:qwerty@198.51.100.40:8080
            https://198.51.100.41:8443/path
            203.0.113.55:1080
            invalid line without port
            badhost:99999
        """.trimIndent()

        val proxies = fetcher.parseLines(raw, "https://example.com/list.txt")
        assertEquals(8, proxies.size)

        // 1. tg://proxy
        assertEquals(ProxyType.MTPROTO, proxies[0].type)
        assertEquals("mt1.example.com", proxies[0].server)
        assertEquals(443, proxies[0].port)
        assertEquals("ee1234567890abcdef==", proxies[0].secret)

        // 2. https://t.me/proxy
        assertEquals(ProxyType.MTPROTO, proxies[1].type)
        assertEquals("198.51.100.10", proxies[1].server)
        assertEquals(8443, proxies[1].port)
        assertEquals("dddeadbeef001122", proxies[1].secret)

        // 3. tg://socks with credentials
        assertEquals(ProxyType.SOCKS5, proxies[2].type)
        assertEquals("alice@mail", proxies[2].username)
        assertEquals("p@ss!", proxies[2].password)

        // 4. https://t.me/socks without credentials
        assertEquals(ProxyType.SOCKS5, proxies[3].type)
        assertNull(proxies[3].username)

        // 5. socks5://user:pass@host:port
        assertEquals(ProxyType.SOCKS5, proxies[4].type)
        assertEquals("bob", proxies[4].username)
        assertEquals("s3cr%t", proxies[4].password)
        assertEquals(9050, proxies[4].port)

        // 6. http://user:pass@host:port
        assertEquals(ProxyType.HTTP, proxies[5].type)
        assertEquals("admin", proxies[5].username)
        assertEquals("qwerty", proxies[5].password)
        assertEquals(8080, proxies[5].port)

        // 7. https://host:port
        assertEquals(ProxyType.HTTP, proxies[6].type)
        assertEquals("198.51.100.41", proxies[6].server)
        assertEquals(8443, proxies[6].port)

        // 8. Bare host:port -> SOCKS5
        assertEquals(ProxyType.SOCKS5, proxies[7].type)
        assertEquals("203.0.113.55", proxies[7].server)
        assertEquals(1080, proxies[7].port)
    }

    @Test
    fun obfuscated2Payload_adheresToMtProtoConstraints() {
        repeat(200) {
            val payload = checker.generateObfuscated2HandshakePayload()
            assertEquals(64, payload.size)
            assertTrue(checker.isValidObfuscated2Header(payload))
        }
    }

    @Test
    fun checkProxy_verifiesSocks5AndHttpAgainstLocalServer() = runBlocking {
        // Verify SOCKS5 handshake
        ServerSocket(0).use { serverSocket ->
            val port = serverSocket.localPort
            val serverJob = launch(Dispatchers.IO) {
                serverSocket.accept().use { client ->
                    val greeting = ByteArray(3)
                    client.getInputStream().read(greeting)
                    if (greeting[0] == 0x05.toByte()) {
                        client.getOutputStream().write(byteArrayOf(0x05, 0x00))
                        client.getOutputStream().flush()
                    }
                }
            }

            val result = checker.checkProxy(
                Proxy(server = "127.0.0.1", port = port, type = ProxyType.SOCKS5)
            )
            serverJob.join()
            assertEquals(ProxyStatus.VALID, result.status)
            assertNotNull(result.latencyMs)
        }

        // Verify HTTP TCP connect check
        ServerSocket(0).use { serverSocket ->
            val port = serverSocket.localPort
            val serverJob = launch(Dispatchers.IO) {
                serverSocket.accept().use { /* accept and close */ }
            }

            val result = checker.checkProxy(
                Proxy(server = "127.0.0.1", port = port, type = ProxyType.HTTP)
            )
            serverJob.join()
            assertEquals(ProxyStatus.VALID, result.status)
            assertNotNull(result.latencyMs)
        }
    }

    @Test
    fun sortedProxies_placesValidLowestLatencyFirst() {
        val state = ProxyDiscoveryUiState(
            proxies = listOf(
                Proxy("a.example.com", 443, ProxyType.MTPROTO, status = ProxyStatus.INVALID),
                Proxy("b.example.com", 443, ProxyType.MTPROTO, status = ProxyStatus.VALID, latencyMs = 180),
                Proxy("c.example.com", 443, ProxyType.MTPROTO, status = ProxyStatus.UNTESTED),
                Proxy("d.example.com", 443, ProxyType.MTPROTO, status = ProxyStatus.VALID, latencyMs = 45)
            )
        )

        val sorted = state.sortedProxies
        assertEquals("d.example.com", sorted[0].server)
        assertEquals("b.example.com", sorted[1].server)
        assertEquals("c.example.com", sorted[2].server)
        assertEquals("a.example.com", sorted[3].server)
        assertEquals(112L, state.averageLatencyMs)
    }
}
