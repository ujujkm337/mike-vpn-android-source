package com.mikevpn.client.policy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DomainPolicyTest {
    @Test
    fun `allow exception wins over adblock and explicit block`() {
        val policy = DomainPolicy(
            explicitRules = listOf(DomainRule("ads.example", DomainAction.BLOCK)),
            adBlockEnabled = true,
            adBlockDomains = setOf("example"),
            adAllowDomains = setOf("ads.example"),
        )
        assertEquals(DomainAction.PROXY, policy.actionFor("sub.ads.example"))
    }

    @Test
    fun `adblock allowlist does not force proxy when adblock is disabled`() {
        val policy = DomainPolicy(
            explicitRules = listOf(DomainRule("ads.example", DomainAction.DIRECT)),
            adBlockEnabled = false,
            adBlockDomains = setOf("ads.example"),
            adAllowDomains = setOf("ads.example"),
        )
        assertEquals(DomainAction.DIRECT, policy.actionFor("ads.example"))
    }

    @Test
    fun `blocklist applies to exact and child domains but not lookalike suffixes`() {
        val policy = DomainPolicy(emptyList(), true, setOf("tracker.test"), emptySet())
        assertEquals(DomainAction.BLOCK, policy.actionFor("tracker.test"))
        assertEquals(DomainAction.BLOCK, policy.actionFor("img.tracker.test"))
        assertEquals(DomainAction.PROXY, policy.actionFor("nottracker.test"))
    }

    @Test
    fun `decision explains winning source and matched suffix`() {
        val policy = DomainPolicy(
            explicitRules = listOf(DomainRule("direct.example", DomainAction.DIRECT)),
            adBlockEnabled = true,
            adBlockDomains = setOf("example"),
            adAllowDomains = setOf("permitted.example"),
        )
        val allow = policy.decisionFor("cdn.permitted.example")
        assertEquals(DomainAction.PROXY, allow.action)
        assertEquals(DomainDecisionSource.ADBLOCK_ALLOWLIST, allow.source)
        assertEquals("permitted.example", allow.matchedDomain)

        val custom = policy.decisionFor("img.direct.example")
        assertEquals(DomainAction.DIRECT, custom.action)
        assertEquals(DomainDecisionSource.USER_RULE, custom.source)
        assertEquals("direct.example", custom.matchedDomain)

        val blocked = policy.decisionFor("other.example")
        assertEquals(DomainAction.BLOCK, blocked.action)
        assertEquals(DomainDecisionSource.ADBLOCK_LIST, blocked.source)
        assertEquals("example", blocked.matchedDomain)
    }

    @Test
    fun `explicit direct and proxy rules override the adblock list`() {
        val policy = DomainPolicy(
            explicitRules = listOf(
                DomainRule("ads.example", DomainAction.DIRECT),
                DomainRule("allowed-tracker.example", DomainAction.PROXY),
            ),
            adBlockEnabled = true,
            adBlockDomains = setOf("example"),
            adAllowDomains = emptySet(),
        )
        assertEquals(DomainAction.DIRECT, policy.actionFor("img.ads.example"))
        assertEquals(DomainAction.PROXY, policy.actionFor("cdn.allowed-tracker.example"))
        assertEquals(DomainAction.BLOCK, policy.actionFor("other.example"))
    }

    @Test
    fun `most specific explicit rule wins`() {
        val policy = DomainPolicy(
            listOf(
                DomainRule("example", DomainAction.DIRECT),
                DomainRule("safe.example", DomainAction.PROXY),
            ),
            false,
            emptySet(),
            emptySet(),
        )
        assertEquals(DomainAction.PROXY, policy.actionFor("safe.example"))
        assertEquals(DomainAction.PROXY, policy.actionFor("x.safe.example"))
        assertEquals(DomainAction.DIRECT, policy.actionFor("other.example"))
    }

    @Test
    fun `domain normalization supports IDN and rejects URL input`() {
        assertEquals("xn--90aimh4f.xn--p1ai", DomainPolicy.normalizeDomain("БЕЛЫЙ.РФ"))
        assertThrows(IllegalArgumentException::class.java) { DomainPolicy.normalizeDomain("https://example.org/path") }
    }
}
