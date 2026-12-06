package com.mikevpn.client.profile

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class VlessUriParserTest {
    @Test
    fun `parses VLESS Reality Vision profile`() {
        val profile = VlessUriParser.parse(
            "vless://9548ef84-b54d-41dc-b17c-9da21d52ba82@vpn.example:443" +
                "?security=reality&type=tcp&sni=site.example&fp=chrome&flow=xtls-rprx-vision" +
                "&pbk=abc_DEF-123&sid=1a2b#Primary%20node",
        )
        assertEquals("Primary node", profile.name)
        assertEquals("vpn.example", profile.server)
        assertEquals(443, profile.port)
        assertEquals("reality", profile.security)
        assertEquals("site.example", profile.serverName)
        assertEquals("xtls-rprx-vision", profile.flow)
        assertEquals("abc_DEF-123", profile.publicKey)
    }

    @Test
    fun `parses grpc service and preserves plus in transport value`() {
        val profile = VlessUriParser.parse(
            "vless://400a220c-4092-4a6c-96e5-55d63d88eb67@13.143.137.15:31010" +
                "?security=reality&type=grpc&sni=front.example&pbk=key&serviceName=grpc%2Bservice&mode=gun",
        )
        assertEquals("grpc", profile.network)
        assertEquals("grpc+service", profile.serviceName)
    }

    @Test
    fun `rejects missing UUID, unsupported security and malformed port`() {
        assertThrows(IllegalArgumentException::class.java) { VlessUriParser.parse("vless://example.org:443") }
        assertThrows(IllegalArgumentException::class.java) {
            VlessUriParser.parse("vless://9548ef84-b54d-41dc-b17c-9da21d52ba82@example.org:443?security=unknown")
        }
        assertThrows(IllegalArgumentException::class.java) {
            VlessUriParser.parse("vless://9548ef84-b54d-41dc-b17c-9da21d52ba82@example.org:99999")
        }
    }

    @Test
    fun `rejects Reality without required keys`() {
        assertThrows(IllegalArgumentException::class.java) {
            VlessUriParser.parse("vless://9548ef84-b54d-41dc-b17c-9da21d52ba82@example.org:443?security=reality")
        }
    }
}
