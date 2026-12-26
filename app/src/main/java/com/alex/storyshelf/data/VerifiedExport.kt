package com.alex.storyshelf.data

import java.io.InputStream
import java.io.OutputStream

/** Success requires close/flush and an exact readback from the selected destination. */
internal object VerifiedExport {
    fun write(bytes: ByteArray, output: () -> OutputStream, input: () -> InputStream) {
        require(bytes.isNotEmpty()) { "The diagnostic log is empty." }
        output().use { it.write(bytes); it.flush() }
        input().use { stream ->
            val buffer = ByteArray(8192)
            var offset = 0
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                check(n > 0) { "The saved diagnostic log could not be verified." }
                check(offset + n <= bytes.size) { "The saved diagnostic log has unexpected data." }
                for (i in 0 until n) check(buffer[i] == bytes[offset + i]) {
                    "The saved diagnostic log does not match the exported log."
                }
                offset += n
            }
            check(offset == bytes.size) { "The saved diagnostic log is incomplete." }
        }
    }
}
