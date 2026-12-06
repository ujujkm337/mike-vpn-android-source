package com.mikevpn.client

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VariantDiagnosticsTest {
    @AfterEach
    fun clearBuffer() {
        VariantDiagnostics.clear()
    }

    @Test
    fun `event buffer stays bounded and retains newest events`() {
        repeat(315) { VariantDiagnostics.manualCheck() }
        val events = VariantDiagnostics.events.value
        assertEquals(300, events.size)
        assertTrue(events.first().id < events.last().id)
        assertTrue(events.last().summary.contains("проверка"))
    }

    @Test
    fun `blocklist event records summary counts without domain contents`() {
        VariantDiagnostics.blocklistLoaded(domainCount = 12_345, stale = true, fromCache = true)
        val event = VariantDiagnostics.events.value.single()
        assertEquals(DiagnosticLevel.WARNING, event.level)
        assertTrue(event.summary.contains("12345"))
        assertTrue(event.summary.contains("сохранённая копия"))
        assertFalse(event.summary.contains("example.com"))
    }
}
