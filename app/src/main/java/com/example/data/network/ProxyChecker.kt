package com.example.data.network

import com.example.data.model.Proxy
import com.example.data.model.ProxyStatus
import com.example.data.model.ProxyType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom

data class ProxyCheckOutcome(
    val status: ProxyStatus,
    val latencyMs: Long?
)

class ProxyChecker(
    private val random: SecureRandom = SecureRandom()
) {

    suspend fun checkProxy(proxy: Proxy): ProxyCheckOutcome = withContext(Dispatchers.IO) {
        when (proxy.type) {
            ProxyType.MTPROTO -> checkMtProto(proxy)
            ProxyType.SOCKS5 -> checkSocks5(proxy)
            ProxyType.HTTP -> checkHttp(proxy)
        }
    }

    /**
     * Convenience helper returning latency in ms on success, or null if unreachable/invalid.
     */
    suspend fun measureLatencyMs(proxy: Proxy): Long? = checkProxy(proxy).latencyMs

    private fun checkMtProto(proxy: Proxy): ProxyCheckOutcome {
        val socket = Socket()
        return try {
            val startNanos = System.nanoTime()
            socket.connect(InetSocketAddress(proxy.server, proxy.port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = CONNECT_TIMEOUT_MS

            val payload = generateObfuscated2HandshakePayload()
            val out = socket.getOutputStream()
            out.write(payload)
            out.flush()

            val connectAndWriteMs = elapsedMillis(startNanos)

            // Perform 500ms read check: MTProto servers keep the stream open (timeout -> alive).
            socket.soTimeout = MTPROTO_READ_TIMEOUT_MS
            try {
                val readByte = socket.getInputStream().read()
                if (readByte == -1) {
                    ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
                } else {
                    ProxyCheckOutcome(status = ProxyStatus.VALID, latencyMs = connectAndWriteMs)
                }
            } catch (_: SocketTimeoutException) {
                ProxyCheckOutcome(status = ProxyStatus.VALID, latencyMs = connectAndWriteMs)
            }
        } catch (_: SocketTimeoutException) {
            ProxyCheckOutcome(status = ProxyStatus.TIMEOUT, latencyMs = null)
        } catch (_: IOException) {
            ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
        } catch (_: Exception) {
            ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun checkSocks5(proxy: Proxy): ProxyCheckOutcome {
        val socket = Socket()
        return try {
            val startNanos = System.nanoTime()
            socket.connect(InetSocketAddress(proxy.server, proxy.port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = CONNECT_TIMEOUT_MS

            val out = socket.getOutputStream()
            out.write(SOCKS5_GREETING)
            out.flush()

            val input = socket.getInputStream()
            val response = ByteArray(2)
            var totalRead = 0
            while (totalRead < 2) {
                val count = input.read(response, totalRead, 2 - totalRead)
                if (count < 0) break
                totalRead += count
            }

            if (totalRead == 2 && response[0] == 0x05.toByte()) {
                ProxyCheckOutcome(
                    status = ProxyStatus.VALID,
                    latencyMs = elapsedMillis(startNanos)
                )
            } else {
                ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
            }
        } catch (_: SocketTimeoutException) {
            ProxyCheckOutcome(status = ProxyStatus.TIMEOUT, latencyMs = null)
        } catch (_: IOException) {
            ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
        } catch (_: Exception) {
            ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun checkHttp(proxy: Proxy): ProxyCheckOutcome {
        val socket = Socket()
        return try {
            val startNanos = System.nanoTime()
            socket.connect(InetSocketAddress(proxy.server, proxy.port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = CONNECT_TIMEOUT_MS
            ProxyCheckOutcome(
                status = ProxyStatus.VALID,
                latencyMs = elapsedMillis(startNanos)
            )
        } catch (_: SocketTimeoutException) {
            ProxyCheckOutcome(status = ProxyStatus.TIMEOUT, latencyMs = null)
        } catch (_: IOException) {
            ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
        } catch (_: Exception) {
            ProxyCheckOutcome(status = ProxyStatus.INVALID, latencyMs = null)
        } finally {
            runCatching { socket.close() }
        }
    }

    /**
     * Generates a 64-byte random Obfuscated2-style handshake payload adhering to MTProto rules:
     * - byte 0 != 0xef
     * - bytes 0..3 != "POST", "GET ", "HEAD", "HTTP"
     * - bytes 4..7 are not all zeros
     */
    internal fun generateObfuscated2HandshakePayload(): ByteArray {
        val payload = ByteArray(64)
        while (true) {
            random.nextBytes(payload)
            if (isValidObfuscated2Header(payload)) {
                return payload
            }
        }
    }

    internal fun isValidObfuscated2Header(payload: ByteArray): Boolean {
        if (payload.size != 64) return false
        if (payload[0] == 0xef.toByte()) return false

        val prefix = String(payload, 0, 4, Charsets.US_ASCII)
        if (prefix in FORBIDDEN_PREFIXES) return false

        val zeroBytes4To7 =
            payload[4] == 0.toByte() &&
                payload[5] == 0.toByte() &&
                payload[6] == 0.toByte() &&
                payload[7] == 0.toByte()
        if (zeroBytes4To7) return false

        return true
    }

    private fun elapsedMillis(startNanos: Long): Long =
        ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)

    companion object {
        const val CONNECT_TIMEOUT_MS = 3_000
        const val MTPROTO_READ_TIMEOUT_MS = 500
        private val SOCKS5_GREETING = byteArrayOf(0x05, 0x01, 0x00)
        private val FORBIDDEN_PREFIXES = setOf("POST", "GET ", "HEAD", "HTTP")
    }
}
