package com.yasuda.lunarnotes.core

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.UUID

/** Why a notebook couldn't be read or written, in terms a person can act on. */
class NotebookException(val reason: Reason) : IOException(reason.name) {
    enum class Reason {
        MISSING,
        NOT_A_NOTEBOOK,
        PAGES_UNREADABLE,
        /** A notebook from a newer build: it opens, and is never written back. */
        READ_ONLY,
        UNREADABLE,
    }

    val isReadOnly: Boolean get() = reason == Reason.READ_ONLY
}

/** What the library's list shows without opening a notebook. */
data class NotebookSummary(
    val id: UUID,
    val folder: File,
    val title: String,
    val modifiedAt: Instant?,
    val pageCount: Int,
    val cover: Cover?,
)

/** Where a library lives: a folder holding `<uuid>.lunarnotes` packages, as on the iPad. */
class Library(val root: File) {
    val library: File get() = File(root, "Library")

    /**
     * Every notebook in the library, most recently changed first. A folder that can't be listed is skipped, never taken
     * for a library with no notebooks, which is what keeps a passed-over notebook from looking deleted.
     */
    fun summaries(): List<NotebookSummary> {
        val folders = library.listFiles() ?: return emptyList()
        return folders
            .filter { it.isDirectory && it.name.endsWith(".${NotebookFormat.PACKAGE_EXTENSION}", ignoreCase = true) }
            .mapNotNull { folder -> summary(folder) }
            .sortedByDescending { it.modifiedAt ?: Instant.EPOCH }
    }

    /** A folder's title and cover, read from its manifest alone. A manifest that can't be read still lists the notebook. */
    fun summary(folder: File): NotebookSummary? {
        val id = runCatching { UUID.fromString(folder.nameWithoutExtension) }.getOrNull() ?: return null
        val manifest = File(folder, NotebookFormat.MANIFEST).takeIf { it.isFile }
            ?: File(folder, NotebookFormat.PREVIOUS_MANIFEST).takeIf { it.isFile }
        val root = manifest?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
        return NotebookSummary(
            id = id,
            folder = folder,
            title = root?.optString("title")?.takeIf { it.isNotEmpty() } ?: "Untitled Notebook",
            modifiedAt = NotebookFormat.parseDate(root?.stringOrNull("modifiedAt"))
                ?: manifest?.let { Instant.ofEpochMilli(it.lastModified()) },
            pageCount = root?.optJSONArray("pages")?.length() ?: 0,
            cover = root?.optJSONObject("cover")?.let { Cover.from(it) },
        )
    }

    /** The folder a notebook with this id would have. The iPad writes the UUID in upper case. */
    fun folder(id: UUID): File =
        File(library, "${id.toString().uppercase()}.${NotebookFormat.PACKAGE_EXTENSION}")

    /** Creates a notebook with one blank page before exposing it in the library. */
    fun create(title: String): NotebookSummary {
        val id = UUID.randomUUID()
        val now = Instant.now()
        val defaults = PageDefaults()
        val notebook = Notebook(
            id = id,
            title = title.trim().ifEmpty { "Untitled Notebook" },
            createdAt = now,
            modifiedAt = now,
            cover = Cover(style = "cloth", cloth = "navy", inks = listOf("teal", "blue"), seed = 0L),
            pages = listOf(defaults.newPage(UUID.randomUUID())),
            defaults = defaults,
            passthrough = JSONObject().put("recordings", org.json.JSONArray()),
        )
        val target = folder(id)
        NotebookFile(target, id).write(notebook)
        return summary(target) ?: throw NotebookException(NotebookException.Reason.UNREADABLE)
    }

    fun open(summary: NotebookSummary): NotebookFile = NotebookFile(summary.folder, summary.id)
}

/**
 * One notebook's folder on disk.
 *
 * Nothing here writes a notebook it couldn't first read, and a manifest from a newer build is never written at all.
 * The manifest is copied to `manifest.prev.json` before it's replaced, and the replacement is atomic, so a save that
 * stops halfway leaves the notebook openable.
 */
class NotebookFile(val folder: File, val id: UUID) {
    val manifestFile: File get() = File(folder, NotebookFormat.MANIFEST)
    val inkDirectory: File get() = File(folder, NotebookFormat.INK_DIRECTORY)
    val assetsDirectory: File get() = File(folder, NotebookFormat.ASSETS_DIRECTORY)

    @Throws(NotebookException::class)
    fun read(): Notebook {
        val manifest = manifestFile.takeIf { it.isFile }
            ?: File(folder, NotebookFormat.PREVIOUS_MANIFEST).takeIf { it.isFile }
            ?: throw NotebookException(NotebookException.Reason.MISSING)
        val text = runCatching { manifest.readText() }.getOrElse {
            throw NotebookException(NotebookException.Reason.UNREADABLE)
        }
        val root = runCatching { JSONObject(text) }.getOrElse {
            throw NotebookException(NotebookException.Reason.NOT_A_NOTEBOOK)
        }
        return ManifestReader.read(root, fallbackID = id)
    }

    @Throws(NotebookException::class)
    fun write(notebook: Notebook) {
        if (notebook.isNewerThanSupported) throw NotebookException(NotebookException.Reason.READ_ONLY)
        if (!folder.isDirectory && !folder.mkdirs()) throw NotebookException(NotebookException.Reason.UNREADABLE)
        val json = notebook.json().toString()
        manifestFile.takeIf { it.isFile }?.let {
            runCatching { it.copyTo(File(folder, NotebookFormat.PREVIOUS_MANIFEST), overwrite = true) }
        }
        val temp = File(folder, "${NotebookFormat.MANIFEST}.writing")
        try {
            temp.writeText(json)
            if (!temp.renameTo(manifestFile)) {
                // A file system that won't rename over an existing file still gets the whole manifest, not a half one.
                manifestFile.writeText(json)
            }
        } catch (failure: IOException) {
            throw NotebookException(NotebookException.Reason.UNREADABLE)
        } finally {
            temp.delete()
        }
    }

    /** A page's drawing, exactly as it's stored, or null when the page is blank or its file is gone. */
    fun inkBytes(page: Page): ByteArray? {
        if (!page.hasInk) return null
        val file = File(folder, page.relativeInkPath())
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    /**
     * Ink this build drew, as strokes. Empty for a page drawn on the iPad, which this build can't read and doesn't
     * pretend to: [inkIsFromIPad] is how the screen knows to say so.
     */
    fun readInk(page: Page): List<InkStroke> {
        if (!page.inkIsOurs) return emptyList()
        val bytes = inkBytes(page) ?: return emptyList()
        return runCatching { PageInk.decode(bytes, page.id) }.getOrDefault(emptyList())
    }

    /** Whether a page's ink was drawn on the iPad, which means it's PencilKit's and only the iPad can draw it. */
    fun inkIsFromIPad(page: Page): Boolean = page.hasInk && !page.inkIsOurs

    /**
     * The notebook with a page added after [after], on the notebook's own default paper. The page goes into the
     * placements as well as the page list, so it's written where it was put and not at the end of the file.
     */
    fun addPageAfter(notebook: Notebook, after: Page?): Pair<Notebook, Page> {
        // A null target means in front of the first page, not "after any page": comparing against `after?.id` would
        // match every page once the target is null.
        val index = if (after == null) 0 else notebook.pages.indexOfFirst { it.id == after.id } + 1
        return addPageAt(notebook, index = index.coerceAtLeast(0))
    }

    /**
     * The notebook with a page added at [index] in the page list — 0 in front of the first page, the page count after
     * the last. The page goes into the placements as well as the page list, so it's written where it was put rather
     * than gathered at the end of the file.
     */
    fun addPageAt(notebook: Notebook, index: Int): Pair<Notebook, Page> {
        if (notebook.isNewerThanSupported) throw NotebookException(NotebookException.Reason.READ_ONLY)
        val page = notebook.defaults.newPage(UUID.randomUUID())
        val position = index.coerceIn(0, notebook.pages.size)
        val pages = notebook.pages.toMutableList().apply { add(position, page) }

        // In the placements, the new page goes in front of whatever page now follows it, or after everything if it's
        // last. Unreadable pages have no page to follow, so one being next keeps it in front of the new page.
        val follower = pages.getOrNull(position + 1)
        val placements = notebook.placements.toMutableList()
        val place = when {
            follower == null -> placements.size
            else -> placements.indexOfFirst { it is Placement.Read && it.page.id == follower.id }
                .takeIf { it >= 0 } ?: placements.size
        }
        placements.add(place, Placement.Read(page))
        return notebook.copy(pages = pages, placements = placements) to page
    }

    /**
     * The notebook with its pages as they now stand, keeping every page it couldn't read where it was.
     *
     * This is what a save settles before writing, and it's delicate: a placement list built from the page list alone
     * would drop the unreadable pages, which is the one thing this build must never do. So the unreadable pages keep
     * their places, and the readable ones follow the order of the page list — which is where a page added, deleted or
     * moved has already happened.
     */
    fun settled(notebook: Notebook): Notebook {
        val current = notebook.pages.associateBy { it.id }
        val placed = HashSet<UUID>()
        val placements = ArrayList<Placement>()
        for (placement in notebook.placements) {
            when (placement) {
                // An unreadable page is not the app's to move, and stays exactly where it was.
                is Placement.Unread -> placements += placement
                // Each placement keeps the page it held, by identity — not whichever page is next in the list, which
                // would shuffle a page added in front of it. A page deleted since is dropped.
                is Placement.Read -> current[placement.page.id]?.let {
                    placements += Placement.Read(it)
                    placed += it.id
                }
            }
        }
        // Pages added since the notebook was read have no place yet, and go after the last one that had one.
        for (page in notebook.pages) if (page.id !in placed) placements += Placement.Read(page)
        return notebook.copy(placements = placements)
    }

    /** The page before this one, for a page's ink to be read while the page list stays the notebook's own. */
    fun pageBefore(notebook: Notebook, page: Page): Page? {
        val index = notebook.pages.indexOfFirst { it.id == page.id }
        return if (index > 0) notebook.pages[index - 1] else null
    }

    /**
     * Writes ink this build drew, and returns the page to put in the manifest: its drawing named, its hash set, and
     * `inkBy` saying it's ours. Ink is written before the manifest that names it, as the iPad does, so a save that
     * stops halfway leaves a page whose ink is missing rather than a manifest pointing at nothing.
     *
     * A page with no strokes loses its drawing: an empty page is not a page with an empty drawing.
     */
    fun writeInk(page: Page, strokes: List<InkStroke>): Page {
        if (page.hasInk && !page.inkIsOurs) {
            // PencilKit's drawing is never replaced, not even by an empty page. Nothing is deleted, whatever is passed:
            // the iPad is the only thing that can draw that ink, and this build has no way to tell an empty page from
            // ink it failed to read.
            if (strokes.isEmpty()) return page
            throw NotebookException(NotebookException.Reason.READ_ONLY)
        }
        if (strokes.isEmpty()) {
            File(folder, page.relativeInkPath()).delete()
            return page.copy(inkHash = null, inkIsOurs = false)
        }
        val bytes = PageInk.encode(page.id, strokes)
        val directory = inkDirectory
        if (!directory.isDirectory && !directory.mkdirs()) throw NotebookException(NotebookException.Reason.UNREADABLE)
        val file = File(folder, NotebookFormat.androidInkFile(page.id))
        val temp = File(directory, "${page.id.toString().uppercase()}.drawing.writing")
        try {
            temp.writeBytes(bytes)
            if (!temp.renameTo(file)) file.writeBytes(bytes)
        } catch (failure: IOException) {
            throw NotebookException(NotebookException.Reason.UNREADABLE)
        } finally {
            temp.delete()
        }
        return page.copy(inkHash = hash(bytes), inkIsOurs = true)
    }

    private fun hash(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .take(8).joinToString("") { "%02x".format(it) }
}
