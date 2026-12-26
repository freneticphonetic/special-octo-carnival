package com.alex.storyshelf.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Plain text export with stable field labels; old 0.4.0 history stays readable. */
object DiagnosticFormat {
    private val stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss", Locale.ROOT)
    fun filename(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String =
        "StoryShelf-diagnostics-${stamp.format(now.atZone(zone))}.txt"

    private val fields = Regex(" (session ms|hardware execution|first PCM ms|opening cached|first heard ms|max observed chunk RTF|heard source ms|underruns|refills|thermal start|thermal end|voice ID|requested speed|cadence|effective tempo|synthesis rate|pitch ratio|paragraph pause ms|chapter pause ms|queued source ms)=([^=]*?)(?= (?:session ms|hardware execution|first PCM ms|opening cached|first heard ms|max observed chunk RTF|heard source ms|underruns|refills|thermal start|thermal end|voice ID|requested speed|cadence|effective tempo|synthesis rate|pitch ratio|paragraph pause ms|chapter pause ms|queued source ms)=|$)")
    fun history(raw: String): String = buildString {
        val lines = raw.lineSequence().filter { it.isNotBlank() }.toList()
        appendLine("SESSION HISTORY (${lines.size} records; oldest first)")
        if (lines.isEmpty()) appendLine("No recorded playback sessions.")
        lines.forEachIndexed { index, line ->
            appendLine()
            appendLine("Session ${index + 1}")
            val parts = line.split(" | ", limit = 4)
            if (parts.size != 4) {
                appendLine("  Legacy record: $line")
            } else {
                appendLine("  UTC: ${parts[0]}")
                appendLine("  Engine: ${parts[1]}")
                appendLine("  Event: ${parts[2]}")
                val body = " " + parts[3].trim()
                val matches = fields.findAll(body).toList()
                // Keep original records if an unknown schema prevents lossless conversion.
                if (matches.isEmpty() || matches.joinToString("") { it.value } != body) {
                    appendLine("  Raw metrics: ${parts[3]}")
                } else matches.forEach { match ->
                    appendLine("  ${match.groupValues[1]}: ${match.groupValues[2].ifEmpty { "unavailable" }.let { if (it == "null") "unavailable" else it }}")
                }
            }
        }
    }
}
