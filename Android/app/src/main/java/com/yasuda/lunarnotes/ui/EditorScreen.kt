package com.yasuda.lunarnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yasuda.lunarnotes.R
import com.yasuda.lunarnotes.core.Background
import com.yasuda.lunarnotes.core.InkPoint
import com.yasuda.lunarnotes.core.InkStroke
import com.yasuda.lunarnotes.core.Notebook
import com.yasuda.lunarnotes.core.NotebookFile
import com.yasuda.lunarnotes.core.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID

/**
 * A notebook, one page at a time.
 *
 * Ink written here is this build's own (`ink/<page>.drawing`), never written over PencilKit's: a page drawn on the iPad
 * keeps its file, and says so rather than showing a blank sheet. The notebook is written back when the screen closes,
 * and only if something changed.
 */
@Composable
fun EditorScreen(
    file: NotebookFile,
    onClose: () -> Unit,
    onSaved: (Notebook) -> Unit,
    modifier: Modifier = Modifier,
) {
    var notebook by remember { mutableStateOf<Notebook?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var dirty by remember { mutableStateOf(false) }
    // Strokes by page: read from each page's drawing when the notebook opens, and written back when it saves.
    val ink = remember { mutableStateMapOf<UUID, List<Stroke>>() }
    // Pages whose ink was drawn on in this session. Only these are written, so a page nobody touched keeps its file.
    val touched = remember { mutableStateMapOf<UUID, Boolean>() }

    LaunchedEffect(file) {
        withContext(Dispatchers.IO) { runCatching { file.read() } }
            .onSuccess { loaded ->
                // Where you stopped last time. A notebook from a newer build is left exactly as it is, and simply
                // opening one doesn't write it: the date is only recorded alongside a change you made.
                val resumed = if (loaded.isNewerThanSupported) loaded else loaded.copy(
                    library = loaded.library.copy(lastOpenedAt = Instant.now()),
                )
                notebook = resumed
                dirty = false
                for (page in resumed.pages) ink[page.id] = file.readInk(page).toStrokes()
            }
            .onFailure { failure = it.message ?: it.javaClass.simpleName }
    }

    /**
     * Writes the ink of every page that changed, then the notebook, which now names those pages' drawings. Ink first,
     * as the iPad does, so a manifest never points at a drawing that isn't there. Nothing is written for a notebook
     * from a newer build.
     */
    fun save(close: Boolean = false) {
        val current = notebook ?: return
        if (dirty) {
            try {
                val rewritten = current.pages.map { page ->
                    if (touched[page.id] == true) file.writeInk(page, ink[page.id].orEmpty().toInk()) else page
                }
                // The placements are settled by the store, not rebuilt from the page list here: rebuilt from the list
                // they'd drop the pages the store couldn't read, which a save must never do.
                val saved = file.settled(
                    current.copy(pages = rewritten, modifiedAt = Instant.now()),
                )
                file.write(saved)
                notebook = saved
                touched.clear()
                dirty = false
                onSaved(saved)
            } catch (error: Exception) {
                failure = error.message ?: error.javaClass.simpleName
                return
            }
        }
        if (close) onClose()
    }

    DisposableEffect(file) { onDispose { save() } }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        val current = notebook
        when {
            failure != null -> Text(
                text = failure.orEmpty(),
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            current == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            current.pages.isEmpty() -> Text(
                text = stringResource(R.string.editor_no_ink),
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            else -> NotebookPages(
                notebook = current,
                startPage = current.library.currentPage.coerceIn(0, current.pages.lastIndex),
                onPageShown = { index ->
                    if (current.library.currentPage != index) {
                        current.library = current.library.copy(currentPage = index)
                        dirty = true
                    }
                },
                ink = ink,
                onInk = { page, strokes ->
                    ink[page.id] = strokes
                    touched[page.id] = true
                    dirty = true
                },
                onAddPage = { at ->
                    val (grown, _) = file.addPageAfter(current, after = current.pages.getOrNull(at))
                    notebook = grown
                    dirty = true
                },
                onClose = { save(close: true) },
            )
        }
    }
}

@Composable
private fun NotebookPages(
    notebook: Notebook,
    startPage: Int,
    onPageShown: (Int) -> Unit,
    ink: SnapshotStateMap<UUID, List<Stroke>>,
    onInk: (Page, List<Stroke>) -> Unit,
    onAddPage: (Int) -> Unit,
    onClose: () -> Unit,
) {
    var reading by remember { mutableStateOf(false) }
    val pager = rememberPagerState(initialPage = startPage) { notebook.pages.size }
    LaunchedEffect(pager.currentPage) { onPageShown(pager.currentPage) }
    Column(Modifier.fillMaxSize().padding(WindowInsets.safeDrawing.asPaddingValues())) {
        TopBar(
            title = notebook.title,
            pageNumber = pager.currentPage + 1,
            pageCount = notebook.pages.size,
            reading = reading,
            onToggleReading = { reading = !reading },
            onAddPage = { onAddPage(pager.currentPage) },
            onClose = onClose,
        )
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
            val page = notebook.pages[index]
            PageFrame(page) {
                Box(Modifier.fillMaxSize()) {
                    PageSurface(
                        template = page.templateName(),
                        paperColor = page.paperColor,
                        pageWidth = page.width,
                        pageHeight = page.height,
                        ink = ink[page.id].orEmpty(),
                        writing = !reading,
                        onStrokesChanged = { strokes -> onInk(page, strokes) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (page.hasInk && !page.inkIsOurs) {
                        Text(
                            text = stringResource(R.string.editor_ink_unsupported),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    title: String,
    pageNumber: Int,
    pageCount: Int,
    reading: Boolean,
    onToggleReading: () -> Unit,
    onAddPage: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TextButton(onClick = onClose) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.editor_back),
                modifier = Modifier.size(20.dp),
            )
            Text(stringResource(R.string.editor_back))
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        // Reading hides the pen: a page turned to with a hand resting on it shouldn't take a stroke. Writing brings
        // it back. The pair is the same idea as the iPad's read-and-write, without a mode to get lost in.
        TextButton(onClick = onToggleReading) {
            Text(stringResource(if (reading) R.string.editor_write else R.string.editor_read))
        }
        if (!reading) TextButton(onClick = onAddPage) { Text(stringResource(R.string.editor_add_page)) }
        Text(
            text = stringResource(R.string.page_of, pageNumber, pageCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/**
 * A page's sheet at its own proportions, sitting on a desk: as tall as it can be, or as wide as it can be, whichever
 * leaves it smaller, so a landscape page and a portrait one are both wholly on screen.
 */
@Composable
private fun PageFrame(page: Page, content: @Composable () -> Unit) {
    val ratio = (page.width / page.height).toFloat().takeIf { it.isFinite() && it > 0f } ?: (612f / 792f)
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        // The sheet takes the larger of the two fits: as wide as the screen allows, or as tall, whichever is smaller.
        Box(
            Modifier
                .aspectRatio(ratio)
                .shadow(3.dp)
                .background(Color.White),
        ) {
            content()
        }
    }
}

private fun Page.templateName(): String = when (val background = this.background) {
    is Background.Template -> background.name
    else -> "blank"
}

/** This build's stored strokes as the ones the screen draws, and back. */
private fun List<InkStroke>.toStrokes(): List<Stroke> = map { stored ->
    Stroke(
        points = stored.points.map { Offset(it.x, it.y) },
        widths = stored.points.map { 1.2f + 2.4f * it.pressure.coerceIn(0.15f, 1f) },
    )
}

private fun List<Stroke>.toInk(): List<InkStroke> = map { drawn ->
    InkStroke(
        drawn.points.mapIndexed { index, point ->
            val width = drawn.widths.getOrNull(index) ?: 2.2f
            InkPoint(point.x, point.y, ((width - 1.2f) / 2.4f).coerceIn(0f, 1f))
        },
    )
}
