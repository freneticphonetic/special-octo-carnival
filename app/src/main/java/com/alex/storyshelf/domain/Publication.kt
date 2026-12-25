package com.alex.storyshelf.domain

enum class StyleKind { HEADING, EMPHASIS, STRONG, NOTE }

data class TextStyleRange(val from: Int, val to: Int, val kind: StyleKind)
data class Figure(val offset: Int, val href: String, val alternative: String)
data class ContentsEntry(val title: String, val position: Position, val depth: Int = 0)
data class PublicationLocation(val position: Position, val resource: String?)

fun Book.location(position: Position): PublicationLocation {
    val bounded = clamp(position)
    return PublicationLocation(bounded, chapters[bounded.chapter].href)
}
