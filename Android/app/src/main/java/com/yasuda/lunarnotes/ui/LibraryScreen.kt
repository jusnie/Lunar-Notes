package com.yasuda.lunarnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasuda.lunarnotes.R
import com.yasuda.lunarnotes.core.Cover
import com.yasuda.lunarnotes.core.NotebookSummary
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The library: every notebook in it, most recently changed first, with the cover it was given on the iPad.
 *
 * A shelf of cloth spines rather than a list of rows: the cover's colour is the one thing that tells one notebook from
 * another at a glance, and it's what the iPad shows too.
 */
@Composable
fun LibraryScreen(
    notebooks: List<NotebookSummary>,
    onOpen: (NotebookSummary) -> Unit,
    onSettings: () -> Unit,
    onCreate: (String) -> Unit,
    creating: Boolean = false,
    error: String? = null,
    modifier: Modifier = Modifier,
) {
    var naming by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("New notebook") },
            text = { OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { naming = false; onCreate(title); title = "" }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
    Column(modifier.fillMaxSize().padding(WindowInsets.safeDrawing.asPaddingValues())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.library_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSettings) { Text(stringResource(R.string.settings_title)) }
        }
        Button(onClick = { naming = true }, enabled = !creating, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.library_new))
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp)) }
        if (notebooks.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.library_empty),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.library_empty_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(notebooks, key = { it.id }) { notebook ->
                    NotebookSpine(notebook, onClick = { onOpen(notebook) })
                }
            }
        }
    }
}

/** One notebook on the shelf: its cloth, its title, how long it is, and when it was last written in. */
@Composable
private fun NotebookSpine(notebook: NotebookSummary, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // The spine: the cloth's colour, with the two riso inks as a pair of rules down it.
        Column(
            Modifier
                .size(width = 44.dp, height = 60.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(clothColor(notebook.cover))),
            verticalArrangement = Arrangement.Bottom,
        ) {
            val inks = notebook.cover?.inks.orEmpty()
            if (inks.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(6.dp).background(Color(inkColor(inks.getOrNull(0)))))
            }
            if (inks.size > 1) {
                Box(Modifier.fillMaxWidth().height(6.dp).background(Color(inkColor(inks.getOrNull(1)))))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = notebook.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle(notebook),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun subtitle(notebook: NotebookSummary): String {
    val pages = if (notebook.pageCount == 1) "1 page" else "${notebook.pageCount} pages"
    val written = notebook.modifiedAt?.let { formatter.format(it) } ?: return pages
    return "$pages · $written"
}

private val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy").withZone(ZoneId.systemDefault())

/** The cloth colours the iPad offers, by the name in the notebook's cover. */
private fun clothColor(cover: Cover?): Int = when (cover?.cloth) {
    "oxblood" -> 0xFF6E2A2A.toInt()
    "tomato" -> 0xFFC9452F.toInt()
    "mustard" -> 0xFFD6A02A.toInt()
    "moss" -> 0xFF3D5A40.toInt()
    "jade" -> 0xFF2F7D6B.toInt()
    "cobalt" -> 0xFF2F4DA0.toInt()
    "navy" -> 0xFF1E2A45.toInt()
    "plum" -> 0xFF5A2F52.toInt()
    "rose" -> 0xFFC98A86.toInt()
    "oat" -> 0xFFCDBF9F.toInt()
    else -> 0xFF56606B.toInt()
}

private fun inkColor(name: String?): Int = when (name) {
    "pink" -> 0xFFFF48B0.toInt()
    "yellow" -> 0xFFFFE800.toInt()
    "teal" -> 0xFF00838A.toInt()
    "blue" -> 0xFF0078BF.toInt()
    else -> 0xFF1C1C21.toInt()
}
