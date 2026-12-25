package com.alex.storyshelf.data

import android.graphics.Bitmap
import android.net.Uri
import com.alex.storyshelf.domain.Position
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoverPersistenceTest {
    @Test fun addingAndReplacingCoverPreservesBookAndBookmarkAndRemovesOldArtwork() {
        val app = RuntimeEnvironment.getApplication()
        val library = Library(app)
        val book = library.books().first()
        val position = Position(0, 12)
        library.save(book, position)
        val source = File(app.cacheDir, "cover.png")
        val bitmap = Bitmap.createBitmap(24, 36, Bitmap.Config.ARGB_8888)
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        val updated = library.cover(book, Uri.fromFile(source))
        assertEquals(book.chapters, updated.chapters)
        assertEquals(position, library.position(updated))
        assertTrue(File(requireNotNull(updated.coverPath)).isFile)
        val restored = Library(app).books().first { it.id == book.id }
        assertEquals(updated, restored)
        val replaced = library.cover(restored, Uri.fromFile(source))
        assertFalse(File(requireNotNull(restored.coverPath)).exists())
        assertTrue(File(requireNotNull(replaced.coverPath)).isFile)
        library.remove(replaced)
        assertFalse(File(requireNotNull(replaced.coverPath)).exists())
    }
}
