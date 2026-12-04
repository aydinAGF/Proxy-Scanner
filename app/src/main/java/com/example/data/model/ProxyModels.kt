package com.example.data.model

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class ProxyType {
    MTPROTO,
    SOCKS5,
    HTTP
}

enum class ProxyStatus {
    UNTESTED,
    VALID,
    INVALID,
    TIMEOUT
}

data class Proxy(
    val server: String,
    val port: Int,
    val type: ProxyType,
    val secret: String? = null,
    val username: String? = null,
    val password: String? = null,
    val sourceUrl: String? = null,
    val isChecking: Boolean = false,
    val status: ProxyStatus = ProxyStatus.UNTESTED,
    val latencyMs: Long? = null
) {
    val uniqueKey: String
        get() = "${type.name}|${server.lowercase()}:$port|${secret.orEmpty()}|${username.orEmpty()}"

    val hasAuth: Boolean
        get() = !username.isNullOrBlank() || !password.isNullOrBlank()

    val supportsTelegramLaunch: Boolean
        get() = type == ProxyType.MTPROTO || type == ProxyType.SOCKS5

    fun displayPrimaryLine(): String = when (type) {
        ProxyType.MTPROTO -> "tg://proxy?server=$server&port=$port"
        ProxyType.SOCKS5 -> "tg://socks?server=$server&port=$port"
        ProxyType.HTTP -> "http://${formatHost(server)}:$port"
    }

    fun shortSecretPreview(): String? {
        val value = secret?.takeIf { it.isNotBlank() } ?: return null
        return if (value.length > 8) "${value.take(8)}..." else value
    }

    fun shareableUri(): String = when (type) {
        ProxyType.MTPROTO -> buildString {
            append("tg://proxy?server=")
            append(encodeQueryValue(server))
            append("&port=")
            append(port)
            if (!secret.isNullOrBlank()) {
                append("&secret=")
                append(encodeQueryValue(secret))
            }
        }

        ProxyType.SOCKS5 -> buildString {
            append("tg://socks?server=")
            append(encodeQueryValue(server))
            append("&port=")
            append(port)
            if (!username.isNullOrBlank()) {
                append("&user=")
                append(encodeQueryValue(username))
            }
            if (!password.isNullOrBlank()) {
                append("&pass=")
                append(encodeQueryValue(password))
            }
        }

        ProxyType.HTTP -> buildString {
            append("http://")
            if (!username.isNullOrBlank()) {
                append(encodeQueryValue(username))
                if (!password.isNullOrEmpty()) {
                    append(":")
                    append(encodeQueryValue(password))
                }
                append("@")
            }
            append(formatHost(server))
            append(":")
            append(port)
        }
    }

    private fun formatHost(host: String): String =
        if (host.contains(':') && !host.startsWith('[')) "[$host]" else host

    private fun encodeQueryValue(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
