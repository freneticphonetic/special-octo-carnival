package com.alex.storyshelf.data

import com.alex.storyshelf.domain.*
import org.json.JSONArray
import org.json.JSONObject

data class BookDetails(
    val voice: Int? = null,
    val speed: Float? = null,
    val cadence: Cadence? = null,
    val pronunciation: String = "",
    val paragraphPauseMs: Int? = null,
    val chapterPauseMs: Int? = null,
    val collection: String = "",
    val completed: Boolean = false,
    val opened: Long = 0,
    val bookmarks: List<Bookmark> = emptyList(),
    val visits: List<ListeningVisit> = emptyList(),
    val readingFont: Float? = null,
    val readingTypeface: String? = null,
    val readingSpacing: Float? = null,
    val readingMargin: Float? = null,
    val readingHighlight: Boolean? = null
) {
    fun encode(): JSONObject = JSONObject()
        .put("voice", voice).put("speed", speed?.toDouble()).put("cadence", cadence?.name)
        .put("pronunciation", pronunciation).put("collection", collection)
        .put("paragraphPauseMs", paragraphPauseMs).put("chapterPauseMs", chapterPauseMs)
        .put("readingFont", readingFont?.toDouble()).put("readingTypeface", readingTypeface)
        .put("readingSpacing", readingSpacing?.toDouble()).put("readingMargin", readingMargin?.toDouble())
        .put("readingHighlight", readingHighlight)
        .put("completed", completed).put("opened", opened)
        .put("bookmarks", JSONArray().apply {
            bookmarks.forEach { put(it.position.encode().put("id", it.id).put("name", it.name)) }
        })
        .put("visits", JSONArray().apply {
            visits.forEach { put(it.position.encode().put("time", it.time)) }
        })

    companion object {
        fun decode(text: String?): BookDetails = if (text == null) BookDetails() else
            runCatching { decode(JSONObject(text)) }.getOrDefault(BookDetails())

        internal fun decode(j: JSONObject): BookDetails = BookDetails(
            voice = j.optInt("voice", -1).takeIf { it in Voices.ids.indices },
            speed = j.optDouble("speed").toFloat().takeIf { it in 0.7f..1.5f },
            cadence = Cadence.entries.firstOrNull { it.name == j.optString("cadence") },
            readingFont = j.optDouble("readingFont").toFloat().takeIf { it in 16f..36f },
            readingTypeface = j.optString("readingTypeface").takeIf { it in listOf("SERIF", "SANS", "MONO") },
            readingSpacing = j.optDouble("readingSpacing").toFloat().takeIf { it in 1.2f..2f },
            readingMargin = j.optDouble("readingMargin").toFloat().takeIf { it in 12f..40f },
            readingHighlight = if (j.has("readingHighlight") && !j.isNull("readingHighlight")) j.optBoolean("readingHighlight") else null,
            pronunciation = j.optString("pronunciation").take(40_000),
            paragraphPauseMs = j.optInt("paragraphPauseMs", -1).takeIf { it in 0..800 },
            chapterPauseMs = j.optInt("chapterPauseMs", -1).takeIf { it in 0..1500 },
            collection = j.optString("collection").take(100),
            completed = j.optBoolean("completed"),
            opened = j.optLong("opened").coerceAtLeast(0),
            bookmarks = j.optJSONArray("bookmarks").objects(500).map {
                Bookmark(it.getString("id"), it.getString("name").take(120), it.position())
            },
            visits = j.optJSONArray("visits").objects(100).map {
                ListeningVisit(it.getLong("time"), it.position())
            }
        )
    }
}

private fun JSONArray?.objects(limit: Int): List<JSONObject> =
    if (this == null) emptyList() else (0 until length().coerceAtMost(limit)).mapNotNull(::optJSONObject)

internal fun Position.encode(): JSONObject = JSONObject().put("chapter", chapter).put("offset", offset)
internal fun JSONObject.position(): Position = Position(getInt("chapter"), getInt("offset"))
