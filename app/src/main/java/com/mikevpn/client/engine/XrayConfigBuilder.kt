package com.mikevpn.client.engine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.mikevpn.client.policy.DomainAction
import com.mikevpn.client.policy.DomainPolicy
import com.mikevpn.client.policy.DomainRule
import com.mikevpn.client.profile.VlessProfile

/** The app-owned policy passed to the Xray config compiler. */
data class XrayRoutingSnapshot(
    val adBlockEnabled: Boolean = true,
    val adBlockDomains: Set<String> = emptySet(),
    val adAllowlist: Set<String> = emptySet(),
    val domainRules: List<DomainRule> = emptyList(),
)

/** Builds a minimal Xray config; it intentionally supports VLESS only in this first client stage. */
object XrayConfigBuilder {
    const val DEFAULT_MTU = 1_500

    fun build(
        profile: VlessProfile,
        routing: XrayRoutingSnapshot = XrayRoutingSnapshot(),
        mtu: Int = DEFAULT_MTU,
    ): String {
        require(mtu in 1_280..9_000) { "MTU is outside the supported range" }
        val config = JsonObject()
        config.add("log", JsonObject().apply { addProperty("loglevel", "warning") })

        val tunSettings = JsonObject().apply {
            addProperty("name", "xray0")
            addProperty("MTU", mtu)
            addProperty("userLevel", 0)
        }
        val sniffing = JsonObject().apply {
            addProperty("enabled", true)
            addProperty("routeOnly", true)
            add("destOverride", JsonArray().apply {
                add("http")
                add("tls")
                add("quic")
            })
        }
        config.add("inbounds", JsonArray().apply {
            add(JsonObject().apply {
                addProperty("tag", "tun")
                addProperty("protocol", "tun")
                add("settings", tunSettings)
                add("sniffing", sniffing)
            })
        })

        val outbounds = JsonArray()
        outbounds.add(buildVlessOutbound(profile))
        outbounds.add(JsonObject().apply {
            addProperty("tag", "direct")
            addProperty("protocol", "freedom")
            add("settings", JsonObject())
        })
        outbounds.add(JsonObject().apply {
            addProperty("tag", "block")
            addProperty("protocol", "blackhole")
            add("settings", JsonObject().apply {
                add("response", JsonObject().apply { addProperty("type", "none") })
            })
        })
        outbounds.add(buildDnsOutbound(routing))
        config.add("outbounds", outbounds)

        config.add("dns", JsonObject().apply {
            // Built-in DNS resolver traffic gets its own routing tag so upstream DNS
            // queries are sent through the selected VLESS outbound, not the raw network.
            addProperty("tag", "dns-proxy")
            add("servers", JsonArray().apply {
                add("1.1.1.1")
                add("9.9.9.9")
            })
        })
        config.add("routing", JsonObject().apply {
            addProperty("domainStrategy", "AsIs")
            add("rules", buildRoutingRules(routing))
        })
        return config.toString()
    }

    private fun buildVlessOutbound(profile: VlessProfile): JsonObject {
        val user = JsonObject().apply {
            addProperty("id", profile.uuid)
            addProperty("encryption", "none")
            profile.flow?.let { addProperty("flow", it) }
        }
        val settings = JsonObject().apply {
            add("vnext", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("address", profile.server)
                    addProperty("port", profile.port)
                    add("users", JsonArray().apply { add(user) })
                })
            })
        }
        val streamSettings = JsonObject().apply {
            addProperty("network", profile.network)
            addProperty("security", profile.security)
            when (profile.security) {
                "reality" -> add("realitySettings", JsonObject().apply {
                    addProperty("show", false)
                    addProperty("serverName", profile.serverName)
                    profile.fingerprint?.let { addProperty("fingerprint", it) }
                    addProperty("publicKey", profile.publicKey)
                    profile.shortId?.let { addProperty("shortId", it) }
                    addProperty("spiderX", "/")
                })
                "tls" -> add("tlsSettings", JsonObject().apply {
                    profile.serverName?.let { addProperty("serverName", it) }
                    profile.fingerprint?.let { addProperty("fingerprint", it) }
                    addProperty("allowInsecure", false)
                    if (profile.alpn.isNotEmpty()) {
                        add("alpn", JsonArray().apply { profile.alpn.forEach { value -> add(value) } })
                    }
                })
            }
            when (profile.network) {
                "ws" -> add("wsSettings", JsonObject().apply {
                    profile.path?.let { addProperty("path", it) }
                    profile.hostHeader?.let { host ->
                        add("headers", JsonObject().apply { addProperty("Host", host) })
                    }
                })
                "grpc" -> add("grpcSettings", JsonObject().apply {
                    profile.serviceName?.let { addProperty("serviceName", it) }
                    addProperty("multiMode", profile.transportMode.equals("multi", ignoreCase = true))
                })
                "xhttp" -> add("xhttpSettings", JsonObject().apply {
                    profile.hostHeader?.let { addProperty("host", it) }
                    profile.path?.let { addProperty("path", it) }
                    profile.transportMode?.let { addProperty("mode", it) }
                })
            }
        }
        return JsonObject().apply {
            addProperty("tag", "proxy")
            addProperty("protocol", "vless")
            add("settings", settings)
            add("streamSettings", streamSettings)
        }
    }

    private fun buildDnsOutbound(snapshot: XrayRoutingSnapshot): JsonObject {
        val dnsRules = JsonArray()
        val userRules = normalizedUserRules(snapshot)

        // The adblock exception list is a permission to resolve and use these domains.
        // Keep it first, matching DomainPolicy's precedence over every other rule.
        if (snapshot.adBlockEnabled) {
            addDnsRule(dnsRules, normalize(snapshot.adAllowlist), action = "hijack")
        }

        // User routing rules must be evaluated before adblock NXDOMAIN rules. Explicit
        // BLOCK rules return NXDOMAIN; PROXY/DIRECT rules hijack into Xray's resolver so
        // a matching adblock entry cannot suppress the lookup.
        userRules.forEach { rule ->
            addDnsRule(
                dnsRules,
                listOf(rule.domain),
                action = if (rule.action == DomainAction.BLOCK) "return" else "hijack",
                rCode = if (rule.action == DomainAction.BLOCK) 3 else null,
            )
        }

        if (snapshot.adBlockEnabled) {
            addDnsRule(dnsRules, blockedAdDomains(snapshot, userRules), action = "return", rCode = 3)
        }
        return JsonObject().apply {
            addProperty("tag", "dns-out")
            addProperty("protocol", "dns")
            add("settings", JsonObject().apply { add("rules", dnsRules) })
        }
    }

    private fun buildRoutingRules(snapshot: XrayRoutingSnapshot): JsonArray {
        val rules = JsonArray()
        // Keep resolver upstream queries inside the selected VLESS tunnel.
        rules.add(JsonObject().apply {
            addProperty("type", "field")
            add("inboundTag", JsonArray().apply { add("dns-proxy") })
            addProperty("outboundTag", "proxy")
        })
        // Intercept system DNS sent to the VPN interface and pass it to Xray's DNS outbound.
        listOf("udp", "tcp").forEach { network ->
            rules.add(JsonObject().apply {
                addProperty("type", "field")
                add("inboundTag", JsonArray().apply { add("tun") })
                addProperty("network", network)
                addProperty("port", "53")
                addProperty("outboundTag", "dns-out")
            })
        }

        // The explicit adblock allowlist wins first. Then apply the most-specific user
        // rule, so a user's PROXY/DIRECT decision can override an adblock entry. The
        // remaining adblock rules run last and therefore cannot shadow that exception.
        if (snapshot.adBlockEnabled) addDomainRule(rules, normalize(snapshot.adAllowlist), "proxy")
        normalizedUserRules(snapshot).forEach { rule ->
            val tag = when (rule.action) {
                DomainAction.PROXY -> "proxy"
                DomainAction.DIRECT -> "direct"
                DomainAction.BLOCK -> "block"
            }
            addDomainRule(rules, listOf(rule.domain), tag)
        }
        if (snapshot.adBlockEnabled) {
            addDomainRule(rules, blockedAdDomains(snapshot, normalizedUserRules(snapshot)), "block")
        }
        return rules
    }

    private fun normalizedUserRules(snapshot: XrayRoutingSnapshot): List<DomainRule> =
        snapshot.domainRules
            .map { it.copy(domain = DomainPolicy.normalizeDomain(it.domain)) }
            .sortedByDescending { it.domain.length }

    /** Adblock domains covered by a user allow/direct/proxy rule are not blocked. */
    private fun blockedAdDomains(
        snapshot: XrayRoutingSnapshot,
        userRules: List<DomainRule>,
    ): List<String> {
        val allow = normalize(snapshot.adAllowlist)
        val userAllowRules = userRules.filter { it.action != DomainAction.BLOCK }
        return normalize(snapshot.adBlockDomains).filterNot { blocked ->
            allow.any { allowed -> matchesDomainOrSubdomain(blocked, allowed) } ||
                userAllowRules.any { rule -> matchesDomainOrSubdomain(blocked, rule.domain) }
        }
    }

    private fun matchesDomainOrSubdomain(domain: String, parent: String): Boolean =
        domain == parent || domain.endsWith(".$parent")

    private fun addDnsRule(
        rules: JsonArray,
        domains: Collection<String>,
        action: String,
        rCode: Int? = null,
    ) {
        val normalized = normalize(domains)
        if (normalized.isEmpty()) return
        rules.add(JsonObject().apply {
            addProperty("action", action)
            rCode?.let { addProperty("rCode", it) }
            add("domain", domainArray(normalized))
        })
    }

    private fun addDomainRule(rules: JsonArray, domains: Collection<String>, outboundTag: String) {
        val normalized = normalize(domains)
        if (normalized.isEmpty()) return
        rules.add(JsonObject().apply {
            addProperty("type", "field")
            add("domain", domainArray(normalized))
            addProperty("outboundTag", outboundTag)
        })
    }

    private fun domainArray(domains: Collection<String>) = JsonArray().apply {
        domains.forEach { add("domain:$it") }
    }

    private fun normalize(domains: Collection<String>): List<String> = domains
        .asSequence()
        .mapNotNull { raw -> runCatching { DomainPolicy.normalizeDomain(raw) }.getOrNull() }
        .distinct()
        .toList()
}
