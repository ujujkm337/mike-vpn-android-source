package com.mikevpn.client.adblock

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HostsListParserTest {
    @Test
    fun `parses hosts file and plain domain lines with comments`() {
        val result = HostsListParser.parse(
            """
            # comment
            0.0.0.0 ads.example tracker.example
            127.0.0.1 bad.example
            plain.example
            ||filter.example^
            0.0.0.0 invalid/path
            """.trimIndent(),
        )
        assertEquals(setOf("ads.example", "tracker.example", "bad.example", "plain.example", "filter.example"), result.domains)
        assertEquals(1, result.rejectedLines)
    }

    @Test
    fun `empty lines and comments are not counted as rejected`() {
        val result = HostsListParser.parse("\n  # only comment\n")
        assertEquals(emptySet<String>(), result.domains)
        assertEquals(0, result.rejectedLines)
    }
}
