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
            assertEquals("custom-0", Voices.ids[Voices.STOCK_COUNT])
        } finally { Voices.replaceCustom(emptyList()) }
    }
}
