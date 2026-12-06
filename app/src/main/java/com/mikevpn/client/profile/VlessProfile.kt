package com.mikevpn.client.profile

/** A validated VLESS endpoint; the URI contains credentials and must never be logged. */
data class VlessProfile(
    val name: String,
    val server: String,
    val port: Int,
    val uuid: String,
    val network: String,
    val security: String,
    val serverName: String?,
    val fingerprint: String?,
    val publicKey: String?,
    val shortId: String?,
    val flow: String?,
    val path: String?,
    val hostHeader: String?,
    val serviceName: String?,
    val transportMode: String?,
    val alpn: List<String>,
    val originalUri: String,
)
