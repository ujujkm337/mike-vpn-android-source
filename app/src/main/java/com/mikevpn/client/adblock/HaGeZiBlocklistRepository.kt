package com.mikevpn.client.adblock

import android.content.Context
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Runtime-only HaGeZi download; the GPL-3.0 list is not bundled/redistributed by the APK. */
class HaGeZiBlocklistRepository(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, "blocklists")
    private val listFile = File(directory, "hagezi-multi-normal.txt")
    private val prefs = appContext.getSharedPreferences("mikevpn_blocklists", Context.MODE_PRIVATE)

    data class Snapshot(
        val domains: Set<String>,
        val lastSuccessfulUpdateMillis: Long,
        val isStale: Boolean,
        val error: String? = null,
        val fromCache: Boolean = false,
    )

    @Synchronized
    fun load(refreshIfDue: Boolean = true): Snapshot {
        val cached = parseCache()
        val lastUpdated = prefs.getLong(KEY_UPDATED_AT, 0L)
        val due = System.currentTimeMillis() - lastUpdated >= UPDATE_INTERVAL_MS
        if (!refreshIfDue || !due) {
            return if (cached != null) Snapshot(cached, lastUpdated, isStale = due, fromCache = true) else
                Snapshot(emptySet(), 0L, isStale = true, error = "Blocklist is not available yet")
        }

        return try {
            val downloaded = downloadAndParse()
            directory.mkdirs()
            val temporary = File(directory, "hagezi-multi-normal.tmp")
            temporary.writeText(downloaded.first, Charsets.UTF_8)
            check(!listFile.exists() || listFile.delete()) { "Could not replace cached blocklist" }
            check(temporary.renameTo(listFile)) { "Could not save cached blocklist" }
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_UPDATED_AT, now).apply()
            Snapshot(downloaded.second, now, isStale = false)
        } catch (_: Exception) {
            if (cached != null) Snapshot(cached, lastUpdated, isStale = true, error = "Using the last saved blocklist", fromCache = true)
            else Snapshot(emptySet(), 0L, isStale = true, error = "Blocklist download failed")
        }
    }

    private fun parseCache(): Set<String>? {
        if (!listFile.isFile || listFile.length() !in 1..MAX_LIST_BYTES.toLong()) return null
        return runCatching { HostsListParser.parse(listFile.readText(Charsets.UTF_8)).domains }
            .getOrNull()?.takeIf { it.size >= MIN_EXPECTED_ENTRIES }
    }

    private fun downloadAndParse(): Pair<String, Set<String>> {
        val connection = URL(LIST_URL).openConnection() as HttpsURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "MikeVPN-Android/3.0")
        connection.setRequestProperty("Accept", "text/plain")
        try {
            check(connection.responseCode == HttpsURLConnection.HTTP_OK) { "Blocklist update failed" }
            check(connection.url.protocol.equals("https", ignoreCase = true)) { "Blocklist redirected to an unsafe URL" }
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_LIST_BYTES) { "Blocklist is too large" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val text = bytes.toString(Charsets.UTF_8)
            val parsed = HostsListParser.parse(text)
            require(parsed.domains.size >= MIN_EXPECTED_ENTRIES) { "Blocklist content is invalid or incomplete" }
            return text to parsed.domains
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val LIST_URL = "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/multi-onlydomains.txt"
        private const val KEY_UPDATED_AT = "hagezi_multi_normal_updated_at"
        private const val UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1_000L
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 40_000
        private const val MAX_LIST_BYTES = 12 * 1024 * 1024
        private const val MIN_EXPECTED_ENTRIES = 10_000
    }
}
