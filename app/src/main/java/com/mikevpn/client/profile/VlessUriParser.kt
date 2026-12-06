package com.mikevpn.client.profile

import java.net.IDN
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/** Strict parser for common VLESS URI forms used by the public feed and manual import. */
object VlessUriParser {
    private val supportedNetworks = setOf("tcp", "ws", "grpc", "xhttp")

    fun parse(raw: String): VlessProfile {
        val input = raw.trim()
        require(input.length in 1..8_192) { "VLESS link is empty or too long" }
        val uri = try {
            URI(input)
        } catch (_: Exception) {
            throw IllegalArgumentException("Invalid VLESS link")
        }
        require(uri.scheme.equals("vless", ignoreCase = true)) { "Only VLESS links are supported" }
        require(uri.rawUserInfo != null) { "VLESS link is missing its UUID" }
        val uuid = try {
            UUID.fromString(percentDecode(uri.rawUserInfo.substringBefore(':'))).toString()
        } catch (_: Exception) {
            throw IllegalArgumentException("VLESS UUID is invalid")
        }
        val rawHost = uri.host?.takeIf(String::isNotBlank)
            ?: throw IllegalArgumentException("VLESS link is missing a server host")
        val server = if (rawHost.contains(':')) rawHost.lowercase() else IDN.toASCII(rawHost).lowercase()
        val port = uri.port
        require(port in 1..65_535) { "VLESS port is invalid" }

        val query = parseQuery(uri.rawQuery.orEmpty())
        val encryption = query["encryption"]
        require(encryption.isNullOrBlank() || encryption == "none") { "Unsupported VLESS encryption" }
        val network = when (query["type"]?.lowercase().orEmpty()) {
            "", "tcp", "raw" -> "tcp"
            else -> query["type"]!!.lowercase()
        }
        require(network in supportedNetworks) { "Unsupported VLESS transport: $network" }
        val security = query["security"]?.lowercase().orEmpty().ifBlank { "none" }
        require(security in setOf("none", "tls", "reality")) { "Unsupported VLESS security: $security" }
        val serverName = query["sni"]?.trim()?.takeIf(String::isNotEmpty)
        val publicKey = query["pbk"]?.trim()?.takeIf(String::isNotEmpty)
        val shortId = query["sid"]?.trim()?.takeIf(String::isNotEmpty)
        if (security == "reality") {
            require(!serverName.isNullOrBlank()) { "Reality link is missing SNI" }
            require(!publicKey.isNullOrBlank()) { "Reality link is missing its public key" }
        }
        val rawName = uri.rawFragment?.let(::percentDecode)?.trim().orEmpty()
        val name = rawName.take(80).ifBlank { "$server:$port" }
        val alpn = query["alpn"]?.split(',')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()

        return VlessProfile(
            name = name,
            server = server,
            port = port,
            uuid = uuid,
            network = network,
            security = security,
            serverName = serverName,
            fingerprint = query["fp"]?.trim()?.takeIf(String::isNotEmpty),
            publicKey = publicKey,
            shortId = shortId,
            flow = query["flow"]?.trim()?.takeIf(String::isNotEmpty),
            path = query["path"]?.takeIf(String::isNotEmpty),
            hostHeader = query["host"]?.takeIf(String::isNotEmpty),
            serviceName = query["servicename"]?.takeIf(String::isNotEmpty),
            transportMode = query["mode"]?.takeIf(String::isNotEmpty),
            alpn = alpn,
            originalUri = input,
        )
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split('&').mapNotNull { part ->
            if (part.isBlank()) return@mapNotNull null
            val pieces = part.split('=', limit = 2)
            val key = percentDecode(pieces[0]).lowercase()
            val value = pieces.getOrElse(1) { "" }.let(::percentDecode)
            key to value
        }.toMap()
    }

    private fun percentDecode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8)
}
