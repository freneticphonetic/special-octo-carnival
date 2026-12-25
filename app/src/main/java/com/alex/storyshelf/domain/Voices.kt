package com.alex.storyshelf.domain

/** Stable persisted voice IDs. The original custom IDs (2–101) never move. */
object Voices {
    private val presets = linkedMapOf(
        0 to "Aster", 1 to "Iris",
        1000 to "Rowan (synthetic reference)", 1001 to "Sage (synthetic reference)",
        1002 to "Linden (synthetic reference)", 1003 to "Wren (synthetic reference)"
    )
    @Volatile private var custom: List<String> = emptyList()
    const val STOCK_COUNT = 2 // Original custom-ID offset; never change.
    val customCount: Int get() = custom.size
    val available: List<Int> get() = presets.keys.toList() + custom.indices.map { it + STOCK_COUNT }
    val ids: List<String> get() = available.map(::id)
    fun isPreset(id: Int) = id in presets
    fun id(id: Int): String = if (isPreset(id)) "stock-$id" else "custom-${id - STOCK_COUNT}"
    fun label(id: Int): String = presets[id] ?: custom.getOrNull(id - STOCK_COUNT) ?: "Unavailable voice"
    fun validOrDefault(id: Int): Int = if (id in available) id else 0
    fun replaceCustom(names: List<String>) { custom = names.toList() }
}
