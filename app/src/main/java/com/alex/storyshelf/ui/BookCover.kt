package com.alex.storyshelf.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.storyshelf.domain.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Local, bounded decode off the UI thread. Preserve the complete cover, never crop its title. */
@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier, thumbnail: Boolean = false) {
    val image by produceState<ImageBitmap?>(null, book.coverPath, thumbnail) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val path = book.coverPath ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                val limit = if (thumbnail) 256 else 1200
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > limit) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        val cover = image
        if (cover != null) Image(cover, contentDescription = "Cover of ${book.title}", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Column(Modifier.padding(if (thumbnail) 5.dp else 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(book.title, fontFamily = FontFamily.Serif, style = if (thumbnail) MaterialTheme.typography.labelSmall else MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center, maxLines = if (thumbnail) 5 else 8)
            if (!thumbnail && book.author.isNotBlank()) Text(book.author, color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center)
        }
    }
}
