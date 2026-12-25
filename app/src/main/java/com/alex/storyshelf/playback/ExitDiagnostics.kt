package com.alex.storyshelf.playback

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.time.Instant

/** OS exit metadata survives native aborts that cannot reach Kotlin exception handlers. */
internal object ExitDiagnostics {
    fun report(context: Context): String {
        if (Build.VERSION.SDK_INT < 30) return "Process exit history requires Android 11 or later.\n"
        return runCatching {
            val manager = context.getSystemService(ActivityManager::class.java)
                ?: return@runCatching "Process exit history unavailable.\n"
            val exits = manager.getHistoricalProcessExitReasons(null, 0, 5)
            buildString {
                appendLine("PROCESS EXIT HISTORY (${exits.size} records; newest first)")
                if (exits.isEmpty()) appendLine("No previous exits reported by Android.")
                exits.forEach {
                    appendLine("UTC=${Instant.ofEpochMilli(it.timestamp)} reason=${it.reason} status=${it.status}")
                }
                appendLine("Android reason codes: 4=Java crash, 5=native crash, 6=ANR, 3=low memory.")
            }
        }.getOrDefault("Process exit history unavailable.\n")
    }
}
