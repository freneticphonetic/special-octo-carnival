package com.alex.storyshelf.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.AtomicFile
import androidx.core.content.FileProvider
import com.alex.storyshelf.domain.DiagnosticFormat
import java.io.File

internal class DiagnosticExport(private val context: Context) {
    private val latest = File(context.filesDir, "diagnostic-exports/latest-diagnostics.txt")
    private val resolver = context.contentResolver

    private fun snapshot(bytes: ByteArray) {
        latest.parentFile?.mkdirs()
        val atomic = AtomicFile(latest)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (t: Throwable) {
            atomic.failWrite(stream)
            throw t
        }
        check(latest.readBytes().contentEquals(bytes)) { "Could not preserve the diagnostic log." }
    }

    private fun write(uri: Uri, bytes: ByteArray) = VerifiedExport.write(bytes,
        { resolver.openOutputStream(uri, "wt") ?: error("Cannot open the log destination.") },
        { resolver.openInputStream(uri) ?: error("Cannot reopen the saved log.") })

    private fun name(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    fun save(report: String, destination: Uri? = null): String {
        val bytes = report.toByteArray(Charsets.UTF_8)
        snapshot(bytes) // Keep a shareable copy even if DocumentsUI or Downloads fails.
        try {
            if (destination != null) {
                write(destination, bytes)
                return "Diagnostic log saved: ${name(destination) ?: "selected file"}"
            }
            check(Build.VERSION.SDK_INT >= 29) { "Choose a destination for the diagnostic log." }
            val filename = DiagnosticFormat.filename()
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Downloads did not create a file.")
            try {
                write(uri, bytes)
                check(resolver.update(uri, ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }, null, null) == 1) { "Downloads did not publish the saved log." }
                return "Diagnostic log saved to Downloads: ${name(uri) ?: filename}"
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } catch (e: Exception) {
            throw IllegalStateException("The diagnostic log could not be saved. A local copy is ready; use Share latest diagnostic log. (${e.javaClass.simpleName})", e)
        }
    }

    fun share() {
        check(latest.isFile && latest.length() > 0) { "Export a diagnostic log first." }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.diagnostics.files", latest)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri("Diagnostic log", uri) }
        context.startActivity(Intent.createChooser(send, "Share diagnostic log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
