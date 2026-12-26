package com.alex.storyshelf.data

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class VerifiedExportTest {
    private val report = "STORYSHELF DIAGNOSTICS\nWren · ready\n".toByteArray(Charsets.UTF_8)
    @Test fun completeUtf8LogIsClosedAndReadBackBeforeSuccess() {
        var closed = false
        val output = object : ByteArrayOutputStream() { override fun close() { closed = true } }
        VerifiedExport.write(report, { output }, {
            assertTrue(closed)
            ByteArrayInputStream(output.toByteArray())
        })
        assertArrayEquals(report, output.toByteArray())
    }
    @Test fun emptyDestinationCannotReportSuccess() {
        assertTrue(runCatching {
            VerifiedExport.write(report, { ByteArrayOutputStream() }, { ByteArrayInputStream(byteArrayOf()) })
        }.isFailure)
    }
    @Test fun truncatedOrChangedOrAppendedDataCannotReportSuccess() {
        for (actual in listOf(report.copyOf(4), report.copyOf().apply { this[0] = 0 }, report + 0)) {
            assertTrue(runCatching {
                VerifiedExport.write(report, { ByteArrayOutputStream() }, { ByteArrayInputStream(actual) })
            }.isFailure)
        }
    }
    @Test fun closeFailureCannotReachVerificationOrSuccess() {
        var read = false
        assertTrue(runCatching {
            VerifiedExport.write(report, { object : ByteArrayOutputStream() {
                override fun close() { throw IOException("Provider failed to commit") }
            } }, { read = true; ByteArrayInputStream(report) })
        }.isFailure)
        assertFalse(read)
    }
    @Test fun unreadableDestinationCannotReportSuccess() {
        assertTrue(runCatching {
            VerifiedExport.write(report, { ByteArrayOutputStream() }, { throw IOException("Permission lost") })
        }.isFailure)
    }
}
