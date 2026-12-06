package com.mikevpn.client.policy

/** Per-domain action to apply when a domain is resolved by the tunnel's DNS path. */
enum class DomainAction {
    PROXY,
    DIRECT,
    BLOCK,
}

enum class DomainDecisionSource {
    ADBLOCK_ALLOWLIST,
    USER_RULE,
    ADBLOCK_LIST,
    DEFAULT,
}

data class DomainDecision(
    val action: DomainAction,
    val source: DomainDecisionSource,
    val matchedDomain: String? = null,
)

enum class AppRoutingMode {
    /** Android VpnService.Builder.addAllowedApplication: only selected packages enter the VPN. */
    ONLY_SELECTED,

    /** Android VpnService.Builder.addDisallowedApplication: all packages except selected enter. */
    ALL_EXCEPT_SELECTED,
}

data class DomainRule(
    val domain: String,
    val action: DomainAction,
)

/**
 * The single source of truth for domain precedence:
 * adblock allowlist -> most-specific user rule -> adblock list -> default action.
 */
class DomainPolicy(
    private val explicitRules: Collection<DomainRule>,
    private val adBlockEnabled: Boolean,
    private val adBlockDomains: Set<String>,
    private val adAllowDomains: Set<String>,
    private val defaultAction: DomainAction = DomainAction.PROXY,
) {
    private val normalizedRules = explicitRules
        .map { it.copy(domain = normalizeDomain(it.domain)) }
        .sortedByDescending { it.domain.length }

    private val normalizedBlock = adBlockDomains.map(::normalizeDomain).toSet()
    private val normalizedAllow = adAllowDomains.map(::normalizeDomain).toSet()

    fun actionFor(rawDomain: String): DomainAction = decisionFor(rawDomain).action

    fun decisionFor(rawDomain: String): DomainDecision {
        val domain = normalizeDomain(rawDomain)
        if (adBlockEnabled) {
            bestMatch(domain, normalizedAllow)?.let { allowed ->
                return DomainDecision(DomainAction.PROXY, DomainDecisionSource.ADBLOCK_ALLOWLIST, allowed)
            }
        }
        normalizedRules.firstOrNull { matches(domain, it.domain) }?.let { rule ->
            return DomainDecision(rule.action, DomainDecisionSource.USER_RULE, rule.domain)
        }
        if (adBlockEnabled) {
            bestMatch(domain, normalizedBlock)?.let { blocked ->
                return DomainDecision(DomainAction.BLOCK, DomainDecisionSource.ADBLOCK_LIST, blocked)
            }
        }
        return DomainDecision(defaultAction, DomainDecisionSource.DEFAULT)
    }

    private fun bestMatch(domain: String, entries: Collection<String>): String? =
        entries.asSequence().filter { matches(domain, it) }.maxByOrNull { it.length }

    private fun matches(domain: String, entry: String): Boolean =
        domain == entry || domain.endsWith(".$entry")

    companion object {
        fun normalizeDomain(raw: String): String {
            val trimmed = raw.trim().trimEnd('.')
            require(trimmed.isNotEmpty()) { "Domain must not be empty" }
            require(!trimmed.contains('/') && !trimmed.contains('@') && !trimmed.contains(':')) {
                "Expected a domain name, not a URL or host:port"
            }
            val ascii = java.net.IDN.toASCII(trimmed).lowercase()
            require(ascii.length <= 253) { "Domain is too long" }
            val labels = ascii.split('.')
            require(labels.all { label ->
                label.isNotEmpty() && label.length <= 63 &&
                    label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
                    label.all { it.isLetterOrDigit() || it == '-' }
            }) { "Invalid domain name" }
            return ascii
        }
    }
}
