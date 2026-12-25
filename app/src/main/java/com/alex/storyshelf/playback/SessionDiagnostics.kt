package com.alex.storyshelf.playback

import java.io.File
import java.util.concurrent.Executors

internal class SessionDiagnostics(dir: File) {
    private val file = File(dir, "storyshelf-diagnostics.txt")
    private val worker = Executors.newSingleThreadExecutor()
    private val lock = Any()

    fun append(line: String) {
        worker.execute {
            runCatching {
                synchronized(lock) {
                    if (file.length() > 128 * 1024) {
                        file.writeText(file.readLines().takeLast(160).joinToString("\n", postfix = "\n"))
                    }
                    file.appendText(line)
                }
            }
        }
    }

    fun read(): String = worker.submit<String> {
        synchronized(lock) { if (file.isFile) file.readText() else "" }
    }.get()
    fun close() { worker.shutdown() }
}
