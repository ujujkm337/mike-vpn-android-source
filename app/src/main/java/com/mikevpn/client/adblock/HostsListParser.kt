package com.mikevpn.client.adblock

import com.mikevpn.client.policy.DomainPolicy

/** Small, strict parser for common hosts-file and plain-domain adblock feeds. */
object HostsListParser {
    data class Result(
        val domains: Set<String>,
        val rejectedLines: Int,
    )

    fun parse(text: String): Result {
        val domains = linkedSetOf<String>()
        var rejected = 0
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            val fields = line.split(Regex("\\s+")).filter(String::isNotEmpty)
            val candidates = when {
                fields.size >= 2 && (fields.first() == "0.0.0.0" || fields.first() == "127.0.0.1" || fields.first() == "::1") -> fields.drop(1)
                fields.size == 1 -> listOf(fields.single().removePrefix("||").removeSuffix("^").removePrefix("*."))
                else -> emptyList()
            }
            if (candidates.isEmpty()) {
                rejected++
                return@forEach
            }
            var acceptedOnLine = false
            candidates.forEach { candidate ->
                val domain = candidate.trim().trim('.')
                try {
                    domains += DomainPolicy.normalizeDomain(domain)
                    acceptedOnLine = true
                } catch (_: IllegalArgumentException) {
                    // Ignore malformed entries; count a line rejected only if none were valid.
                }
            }
            if (!acceptedOnLine) rejected++
        }
        return Result(domains, rejected)
    }
}
