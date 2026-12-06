package com.mikevpn.client.policy

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppRoutingPolicyTest {
    @Test
    fun `only selected mode sends selected packages to VPN`() {
        val policy = AppRoutingPolicy(AppRoutingMode.ONLY_SELECTED, setOf("org.example.browser"))
        assertTrue(policy.includesInVpn("org.example.browser"))
        assertFalse(policy.includesInVpn("org.example.mail"))
    }

    @Test
    fun `all except selected mode excludes selected packages from VPN`() {
        val policy = AppRoutingPolicy(AppRoutingMode.ALL_EXCEPT_SELECTED, setOf("org.example.mail"))
        assertFalse(policy.includesInVpn("org.example.mail"))
        assertTrue(policy.includesInVpn("org.example.browser"))
    }
}
