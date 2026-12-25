package com.alex.storyshelf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alex.storyshelf.ui.ReaderModel
import com.alex.storyshelf.ui.ReaderScreen
import com.alex.storyshelf.ui.ReadingTheme

class MainActivity : ComponentActivity() {
    private val model: ReaderModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val theme = state.options.theme
            val dark = isSystemInDarkTheme()
            val palette = when (theme) {
                ReadingTheme.CONTRAST -> darkColorScheme(
                    primary = Color.White, onPrimary = Color.Black, background = Color.Black, onBackground = Color.White,
                    surface = Color.Black, onSurface = Color.White, onSurfaceVariant = Color.White, outline = Color.White,
                    primaryContainer = Color.Black, onPrimaryContainer = Color.White,
                    secondaryContainer = Color.White, onSecondaryContainer = Color.Black
                )
                ReadingTheme.QUIET -> darkColorScheme(
                    primary = Color(0xFFE2D2B9), surface = Color(0xFF211F1C), onSurface = Color(0xFFE3DDD4),
                    secondaryContainer = Color(0xFF423A30), onSecondaryContainer = Color(0xFFF4E7D8)
                )
                else -> if (theme == ReadingTheme.DARK || theme == ReadingTheme.SYSTEM && dark) {
                    darkColorScheme(primary = Color(0xFFE6C18C), secondaryContainer = Color(0xFF494239))
                } else {
                    lightColorScheme(primary = Color(0xFF74552D), surface = Color(0xFFFFFBF4), secondaryContainer = Color(0xFFF2E2C8))
                }
            }
            MaterialTheme(colorScheme = palette) { ReaderScreen(state, model) }
        }
    }
}
