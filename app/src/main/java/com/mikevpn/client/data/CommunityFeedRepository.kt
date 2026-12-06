package com.mikevpn.client.data

import com.google.gson.JsonParser
import com.mikevpn.client.profile.VlessProfile
import com.mikevpn.client.profile.VlessUriParser
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Optional community feed. No profile is activated automatically; the user must choose one. */
class CommunityFeedRepository {
    fun fetchProfiles(): List<VlessProfile> {
        val connection = URL(FEED_URL).openConnection() as HttpsURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "MikeVPN-Android/3.0")
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "Community server list could not be loaded" }
            check(connection.url.protocol.equals("https", ignoreCase = true)) { "Server list redirected to an unsafe URL" }
            val body = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_FEED_BYTES) { "Community server list is too large" }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
            val root = JsonParser.parseString(body).asJsonObject
            require(root.get("schema_version")?.asInt == 3) { "Unsupported community feed format" }
            val nodes = root.getAsJsonArray("nodes") ?: return emptyList()
            val profiles = LinkedHashMap<String, VlessProfile>()
            nodes.take(MAX_NODES).forEach { nodeElement ->
                val node = nodeElement.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                val uri = node.get("uri")?.takeIf { it.isJsonPrimitive }?.asString ?: return@forEach
                val parsed = runCatching { VlessUriParser.parse(uri) }.getOrNull() ?: return@forEach
                profiles.putIfAbsent("${parsed.server}:${parsed.port}:${parsed.uuid}", parsed)
            }
            return profiles.values.sortedBy { it.name.lowercase() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val FEED_URL = "https://raw.githubusercontent.com/ujujkm337/mike-vpn-vless-index/main/vless_feed/public/nodes.json"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_FEED_BYTES = 8 * 1024 * 1024
        private const val MAX_NODES = 1_000
    }
}
