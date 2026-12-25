package com.alex.storyshelf.domain

/** Indices are append-only: a persisted book preference must never change speaker. */
object Voices {
    private val stock = listOf("Narrator 1", "Narrator 2")
    @Volatile private var custom: List<String> = emptyList()
    val ids: List<String> get() = stock.indices.map { "stock-$it" } + custom.indices.map { "custom-$it" }
    fun label(id: Int): String = (stock + custom).getOrNull(id) ?: "Unavailable voice"
    fun replaceCustom(names: List<String>) { custom = names.toList() }
    const val STOCK_COUNT = 2
}
