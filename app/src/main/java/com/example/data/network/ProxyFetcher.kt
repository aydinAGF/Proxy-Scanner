package com.example.data.network

import android.content.Context
import android.net.Uri
import com.example.data.model.Proxy
import com.example.data.model.ProxyType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

class ProxyFetcher(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    suspend fun fetchFromUrl(url: String): Result<List<Proxy>> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "MTProxyScout/1.0")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                parseLines(rawText = body, sourceUrl = url)
            }
        }
    }

    suspend fun fetchFromContentUri(
        context: Context,
        uriString: String
    ): Result<List<Proxy>> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(uriString)
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                it.readText()
            } ?: throw IOException("Unable to open local file")
            parseLines(rawText = text, sourceUrl = uriString)
        }
    }

    fun parseLines(rawText: String, sourceUrl: String? = null): List<Proxy> {
        if (rawText.isBlank()) return emptyList()
        val seen = LinkedHashMap<String, Proxy>()
        rawText.lineSequence().forEach { line ->
            parseLine(line, sourceUrl)?.let { proxy ->
                seen.putIfAbsent(proxy.uniqueKey, proxy)
            }
        }
        return seen.values.toList()
    }

    fun parseLine(rawLine: String, sourceUrl: String? = null): Proxy? {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//")) {
            return null
        }

        // Remove surrounding angle brackets or quotes if copied from chat/markdown
        val candidate = trimmed.trim('<', '>', '"', '\'', ',', ';')
        if (candidate.isEmpty()) return null

        val lower = candidate.lowercase()

        return when {
            lower.startsWith("tg://proxy") ||
                lower.startsWith("https://t.me/proxy") ||
                lower.startsWith("http://t.me/proxy") ||
                lower.startsWith("https://telegram.me/proxy") ||
                lower.startsWith("http://telegram.me/proxy") -> {
                parseTelegramQueryProxy(candidate, ProxyType.MTPROTO, sourceUrl)
            }

            lower.startsWith("tg://socks") ||
                lower.startsWith("https://t.me/socks") ||
                lower.startsWith("http://t.me/socks") ||
                lower.startsWith("https://telegram.me/socks") ||
                lower.startsWith("http://telegram.me/socks") -> {
                parseTelegramQueryProxy(candidate, ProxyType.SOCKS5, sourceUrl)
            }

            lower.startsWith("socks5://") || lower.startsWith("socks5h://") -> {
                parseAuthorityProxy(
                    raw = candidate.substringAfter("://"),
                    type = ProxyType.SOCKS5,
                    sourceUrl = sourceUrl
                )
            }

            lower.startsWith("http://") || lower.startsWith("https://") -> {
                parseAuthorityProxy(
                    raw = candidate.substringAfter("://"),
                    type = ProxyType.HTTP,
                    sourceUrl = sourceUrl
                )
            }

            else -> parseBareHostPort(candidate, sourceUrl)
        }
    }

    private fun parseTelegramQueryProxy(
        url: String,
        type: ProxyType,
        sourceUrl: String?
    ): Proxy? {
        val queryIndex = url.indexOf('?')
        if (queryIndex < 0 || queryIndex == url.lastIndex) return null
        val queryPart = url.substring(queryIndex + 1).substringBefore('#')
        val params = parseQueryParams(queryPart)

        val server = params["server"]?.trim().orEmpty()
        val port = params["port"]?.trim()?.toIntOrNull() ?: return null
        if (!isValidHost(server) || port !in 1..65535) return null

        return when (type) {
            ProxyType.MTPROTO -> {
                val secret = params["secret"]?.trim()?.takeIf { it.isNotEmpty() }
                Proxy(
                    server = server,
                    port = port,
                    type = ProxyType.MTPROTO,
                    secret = secret,
                    sourceUrl = sourceUrl
                )
            }

            ProxyType.SOCKS5 -> {
                val user = params["user"]?.takeIf { it.isNotEmpty() }
                val pass = params["pass"]?.takeIf { it.isNotEmpty() }
                Proxy(
                    server = server,
                    port = port,
                    type = ProxyType.SOCKS5,
                    username = user,
                    password = pass,
                    sourceUrl = sourceUrl
                )
            }

            ProxyType.HTTP -> null
        }
    }

    private fun parseAuthorityProxy(
        raw: String,
        type: ProxyType,
        sourceUrl: String?
    ): Proxy? {
        val authority = raw
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (authority.isEmpty()) return null

        val atIndex = authority.lastIndexOf('@')
        val userInfo = if (atIndex >= 0) authority.substring(0, atIndex) else null
        val hostPortPart = if (atIndex >= 0) authority.substring(atIndex + 1) else authority

        val (host, port) = splitHostPort(hostPortPart) ?: return null
        if (!isValidHost(host) || port !in 1..65535) return null

        var username: String? = null
        var password: String? = null
        if (!userInfo.isNullOrEmpty()) {
            val colonIndex = userInfo.indexOf(':')
            if (colonIndex >= 0) {
                username = percentDecode(userInfo.substring(0, colonIndex)).takeIf { it.isNotEmpty() }
                password = percentDecode(userInfo.substring(colonIndex + 1)).takeIf { it.isNotEmpty() }
            } else {
                username = percentDecode(userInfo).takeIf { it.isNotEmpty() }
            }
        }

        return Proxy(
            server = host,
            port = port,
            type = type,
            username = username,
            password = password,
            sourceUrl = sourceUrl
        )
    }

    private fun parseBareHostPort(line: String, sourceUrl: String?): Proxy? {
        if (line.contains("://") || line.any { it.isWhitespace() }) return null
        val (host, port) = splitHostPort(line) ?: return null
        if (!isValidHost(host) || port !in 1..65535) return null

        return Proxy(
            server = host,
            port = port,
            type = ProxyType.SOCKS5,
            sourceUrl = sourceUrl
        )
    }

    private fun splitHostPort(hostPort: String): Pair<String, Int>? {
        val trimmed = hostPort.trim()
        if (trimmed.isEmpty()) return null

        // Handle bracketed IPv6: [2001:db8::1]:1080
        if (trimmed.startsWith('[')) {
            val closeBracket = trimmed.indexOf(']')
            if (closeBracket <= 1) return null
            val host = trimmed.substring(1, closeBracket)
            val remainder = trimmed.substring(closeBracket + 1)
            if (!remainder.startsWith(':')) return null
            val port = remainder.substring(1).toIntOrNull() ?: return null
            return host to port
        }

        val colonIndex = trimmed.lastIndexOf(':')
        if (colonIndex <= 0 || colonIndex == trimmed.lastIndex) return null
        // Reject unbracketed IPv6 with multiple colons
        if (trimmed.indexOf(':') != colonIndex) return null

        val host = trimmed.substring(0, colonIndex).trim()
        val port = trimmed.substring(colonIndex + 1).trim().toIntOrNull() ?: return null
        return host to port
    }

    private fun isValidHost(host: String): Boolean {
        if (host.isBlank() || host.length > 253) return false
        if (host.any { it.isWhitespace() || it == '/' || it == '?' || it == '#' }) return false
        // Require either a dot (IPv4 / hostname) or colon (IPv6) or localhost
        return host.contains('.') || host.contains(':') || host.equals("localhost", ignoreCase = true)
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        query.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val eqIndex = pair.indexOf('=')
            if (eqIndex > 0) {
                val key = percentDecode(pair.substring(0, eqIndex)).lowercase()
                val value = percentDecode(pair.substring(eqIndex + 1))
                result[key] = value
            }
        }
        return result
    }

    /**
     * Decodes RFC 3986 percent-encoded sequences (%XX) as UTF-8 while preserving
     * literal '+' characters commonly found in unencoded Base64 MTProto secrets.
     */
    private fun percentDecode(input: String): String {
        if (!input.contains('%')) return input
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '%' && i + 2 < input.length) {
                val hi = Character.digit(input[i + 1], 16)
                val lo = Character.digit(input[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val bytes = c.toString().toByteArray(StandardCharsets.UTF_8)
            out.write(bytes)
            i++
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
