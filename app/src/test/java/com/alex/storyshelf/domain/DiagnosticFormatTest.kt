package com.alex.storyshelf.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DiagnosticFormatTest {
    @Test fun preparedOpeningMetricIsPreservedWithOlderFields() {
        val formatted = DiagnosticFormat.history("2026-12-25T23:00:00Z | ZipVoice · offline | Snapshot | session ms=100 first PCM ms=0 opening cached=true first heard ms=120")
        assertTrue(formatted.contains("opening cached: true"))
        assertTrue(formatted.contains("first PCM ms: 0"))
        assertFalse(formatted.contains("Raw metrics:"))
    }
    @Test fun filenameUsesLocalDateAndSeconds() {
        assertEquals("StoryShelf-diagnostics-2026-12-08_07-09-50.txt",
            DiagnosticFormat.filename(Instant.parse("2026-12-08T12:09:50Z"), ZoneId.of("America/New_York")))
    }

    @Test fun legacyHistoryRetainsEveryMetricAndUnavailableValue() {
        val raw = "2026-12-03T05:48:26Z | Kokoro · GPU requested | Position changed | session ms=19207 hardware execution=unverified first PCM ms=1134 first heard ms=null max observed chunk RTF=0.38504347826086954 heard source ms=17720 underruns=0 refills=0 thermal start=0 thermal end=0"
        val formatted = DiagnosticFormat.history(raw)
        assertTrue(formatted.contains("Session 1"))
        assertTrue(formatted.contains("first heard ms: unavailable"))
        assertTrue(formatted.contains("max observed chunk RTF: 0.38504347826086954"))
        assertTrue(formatted.contains("thermal end: 0"))
        assertFalse(formatted.contains("Raw metrics:"))
    }

    @Test fun newMetricsAndMalformedRecordsSurviveExport() {
        val raw = "2026-12-08T12:09:50Z | Kokoro · GPU requested | Snapshot | session ms=10 voice ID=af_aoede requested speed=0.8 cadence=BEDTIME effective tempo=0.72 synthesis rate=1.0 pitch ratio=1.0\nold malformed row"
        val formatted = DiagnosticFormat.history(raw)
        assertTrue(formatted.contains("voice ID: af_aoede"))
        assertTrue(formatted.contains("effective tempo: 0.72"))
        assertTrue(formatted.contains("pitch ratio: 1.0"))
        assertTrue(formatted.contains("Legacy record: old malformed row"))
    }
}
