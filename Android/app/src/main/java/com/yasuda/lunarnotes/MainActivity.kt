package com.yasuda.lunarnotes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.yasuda.lunarnotes.core.Library
import com.yasuda.lunarnotes.core.NotebookSummary
import com.yasuda.lunarnotes.ui.EditorScreen
import com.yasuda.lunarnotes.ui.LibraryScreen
import com.yasuda.lunarnotes.ui.SettingsScreen
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The one screen the app has: the library, and a notebook over it when one is open.
 *
 * The library is a folder, as on the iPad: `files/Library/<uuid>.lunarnotes` for each notebook, which is also what a
 * backup of the iPad's library holds, so a notebook can be carried between the two by file.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LunarNotesTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val context = LocalContext.current
                    val library = remember { Library(context.filesDir) }
                    var notebooks by remember { mutableStateOf<List<NotebookSummary>>(emptyList()) }
                    var open by remember { mutableStateOf<NotebookSummary?>(null) }
                    var settings by remember { mutableStateOf(false) }
                    var reload by remember { mutableStateOf(0) }
                    var creating by remember { mutableStateOf(false) }
                    var createError by remember { mutableStateOf<String?>(null) }
                    val scope = rememberCoroutineScope()

                    LaunchedEffect(reload) {
                        notebooks = withContext(Dispatchers.IO) { library.summaries() }
                    }

                    val showing = open
                    when {
                        showing != null -> EditorScreen(
                            file = remember(showing) { library.open(showing) },
                            onClose = {
                                open = null
                                // The title or the date may have changed while it was open.
                                reload++
                            },
                            onSaved = { reload++ },
                        )
                        settings -> SettingsScreen(onClose = { settings = false })
                        else -> LibraryScreen(
                            notebooks = notebooks,
                            onOpen = { open = it },
                            onSettings = { settings = true },
                            creating = creating,
                            error = createError,
                            onCreate = { title ->
                                if (!creating) {
                                    creating = true
                                    createError = null
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) { runCatching { library.create(title) } }
                                        result.onSuccess { open = it; reload++ }
                                            .onFailure { createError = "Couldn't create the notebook. Please try again." }
                                        creating = false
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Paper and ink, the same tints the iPad uses, given a Material colour scheme so the standard parts match. */
@Composable
private fun LunarNotesTheme(content: @Composable () -> Unit) {
    val light = lightColorScheme(
        primary = Color(0xFF2747B8),
        onPrimary = Color.White,
        background = Color(0xFFF8F6F1),
        onBackground = Color(0xFF1B2230),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF1B2230),
        surfaceVariant = Color(0xFFEDEAE2),
        onSurfaceVariant = Color(0xFF5A6270),
    )
    val dark = darkColorScheme(
        primary = Color(0xFF8FA6FF),
        onPrimary = Color(0xFF0B0B0C),
        background = Color(0xFF0B0B0C),
        onBackground = Color(0xFFE8E6E1),
        surface = Color(0xFF15161A),
        onSurface = Color(0xFFE8E6E1),
        surfaceVariant = Color(0xFF1D1F24),
        onSurfaceVariant = Color(0xFFA9AFBA),
    )
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (isDark) dark else light, content = content)
}
