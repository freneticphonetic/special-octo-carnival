package com.alex.storyshelf.domain
import org.junit.Assert.*
import org.junit.Test
class VoicesTest {
    @Test fun appendedVoicesPreserveExistingIds() {
        try {
            Voices.replaceCustom(emptyList())
            val presets = Voices.ids
            Voices.replaceCustom(listOf("Sample A"))
            assertEquals(presets, Voices.ids.take(presets.size))
            assertEquals("Sample A", Voices.label(Voices.STOCK_COUNT))
            Voices.replaceCustom(listOf("Sample A", "Sample B"))
            assertEquals("custom-0", Voices.id(Voices.STOCK_COUNT))
            assertEquals(6, presets.size)
            assertEquals("Sample A", Voices.label(2))
            assertTrue(1003 in Voices.available)
            assertEquals(1003, Voices.validOrDefault(1003))
        } finally { Voices.replaceCustom(emptyList()) }
    }
}
