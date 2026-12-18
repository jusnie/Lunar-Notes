package com.yasuda.lunarnotes.core

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * The notebook format, as the iPad writes it: a `<uuid>.lunarnotes` folder holding `manifest.json`, an `ink/` folder
 * with one PencilKit drawing per page, and `assets/` for PDFs and pictures.
 *
 * Reading is lenient in the same way the iPad's is: an unknown key, an unknown template or a malformed field never fails
 * the whole notebook. What isn't understood is kept as JSON and **written back untouched** on a save, so opening a
 * notebook here can never cost the iPad something.
 */
object NotebookFormat {
    const val PACKAGE_EXTENSION = "lunarnotes"
    const val MANIFEST = "manifest.json"
    const val PREVIOUS_MANIFEST = "manifest.prev.json"
    const val INK_DIRECTORY = "ink"
    const val ASSETS_DIRECTORY = "assets"
    const val THUMBS_DIRECTORY = "thumbs"

    /** The schema this build reads and writes. A notebook from a newer one is opened read-only, as on the iPad. */
    const val SCHEMA_VERSION = 1

    /** `ink/<page uuid>.pkdrawing`, the name the iPad gives a page's drawing. */
    fun inkFile(page: UUID): String = "$INK_DIRECTORY/${page.toString().uppercase()}.pkdrawing"

    /** `ink/<page uuid>.drawing`, this build's own name for ink it drew itself. */
    fun androidInkFile(page: UUID): String = "$INK_DIRECTORY/${page.toString().uppercase()}.drawing"

    /**
     * An ISO 8601 date. The iPad writes `2026-12-13T09:41:07.123Z`; whole seconds and other offsets are read too,
     * since the format has changed before and a file may have come from anywhere.
     */
    fun parseDate(text: String?): Instant? {
        if (text.isNullOrBlank()) return null
        return runCatching { Instant.parse(text) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
    }

    // Not `ofPattern` with `SSS`: that seeks a millisecond-of-second field a `ZonedDateTime` doesn't carry the same way
    // and writes `.000` for everything. The fraction is written separately, from the millisecond.
    private val dateWriter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC)

    /**
     * Rounded to the nearest millisecond and written from just above it, exactly as the iPad does: its formatter cuts
     * off rather than rounds, so the date it writes is the millisecond and no more.
     */
    fun formatDate(instant: Instant): String {
        // Rounded half up to the whole millisecond, worked out in microseconds so the half is a real half.
        val microseconds = instant.epochSecond * 1_000_000L + instant.nano / 1_000L
        val snapped = Instant.ofEpochMilli(Math.floorDiv(microseconds + 500L, 1000L))
        val fraction = "%03d".format(snapped.nano / 1_000_000)
        return dateWriter.format(snapped) + "." + fraction + "Z"
    }
}

/** One page: what it is, what it's written on, and which file holds its ink. */
data class Page(
    val id: UUID,
    val background: Background,
    val paperColor: String,
    val width: Double,
    val height: Double,
    val inkHash: String?,
    /** Whether this build drew the ink, rather than PencilKit. */
    val inkIsOurs: Boolean = false,
    /** Keys this build doesn't know, written back as they were. */
    val extra: JSONObject = JSONObject(),
) {
    val hasInk: Boolean get() = inkHash != null

    fun json(): JSONObject = JSONObject(extra.toString()).apply {
        put("id", id.toString().uppercase())
        put("background", background.json())
        put("paperColor", paperColor)
        put("size", JSONObject().put("width", width).put("height", height))
        put("ink", if (inkHash == null) JSONObject.NULL else relativeInkPath())
        put("inkHash", inkHash ?: JSONObject.NULL)
        if (inkIsOurs) put("inkBy", "android")
    }

    /** Where this page's drawing lives in the package, by who drew it. */
    fun relativeInkPath(): String =
        if (inkIsOurs) NotebookFormat.androidInkFile(id) else NotebookFormat.inkFile(id)

    companion object {
        fun from(json: JSONObject): Page? {
            val id = runCatching { UUID.fromString(json.optString("id")) }.getOrNull() ?: return null
            val size = json.optJSONObject("size")
            val width = size?.optDouble("width")?.takeIf { it.isFinite() && it > 0 } ?: 612.0
            val height = size?.optDouble("height")?.takeIf { it.isFinite() && it > 0 } ?: 792.0
            val extra = JSONObject()
            for (key in json.keys()) if (key !in knownKeys) extra.put(key, json.get(key))
            return Page(
                id = id,
                background = Background.from(json.opt("background")),
                paperColor = json.optString("paperColor", "white"),
                width = width,
                height = height,
                inkHash = json.stringOrNull("inkHash"),
                inkIsOurs = json.optString("inkBy") == "android",
                extra = extra,
            )
        }

        private val knownKeys = setOf("id", "background", "paperColor", "size", "ink", "inkHash", "inkBy")
    }
}

/**
 * The `defaults` object: the paper a new page is made on, and the size it's made at.
 *
 * The iPad keeps this object so a notebook started on ruled ivory keeps making ruled ivory; new pages here have to
 * match, or a notebook written on both devices grows a run of pages in the wrong ruling. As with `library`, only the
 * three fields this build uses are read and everything else is carried through.
 */
data class PageDefaults(
    val template: String = "narrowRuled",
    val paperColor: String = "white",
    val pageSize: String = "letter",
    /** Every other key in the object, written back as it was. */
    val extra: JSONObject = JSONObject(),
) {
    fun json(): JSONObject = JSONObject(extra.toString()).apply {
        put("template", template)
        put("paperColor", paperColor)
        put("pageSize", pageSize)
    }

    /** The size in points a page of this default is made at. */
    val points: Pair<Double, Double> get() = Paper.sizes[pageSize] ?: Paper.sizes.getValue("letter")

    /** A new page on this paper, as the iPad makes one. */
    fun newPage(id: UUID): Page = Page(
        id = id,
        background = Background.Template(template),
        paperColor = paperColor,
        width = points.first,
        height = points.second,
        inkHash = null,
    )

    companion object {
        private val knownKeys = setOf("template", "paperColor", "pageSize")

        fun from(json: JSONObject?): PageDefaults {
            val source = json ?: JSONObject()
            val extra = JSONObject()
            for (key in source.keys()) if (key !in knownKeys) extra.put(key, source.get(key))
            return PageDefaults(
                template = source.stringOrNull("template") ?: "narrowRuled",
                paperColor = source.stringOrNull("paperColor") ?: "white",
                pageSize = source.stringOrNull("pageSize") ?: "letter",
                extra = extra,
            )
        }
    }
}

/**
 * The `library` object: what the app remembers about a notebook rather than what's on its pages.
 *
 * Only the two fields this build uses are read and written — where you stopped reading, and when you last opened it —
 * and every other field (`favorite`, `deletedAt`, `folderID`, and anything newer) is carried through exactly as it came,
 * because a favourite set on the iPad must survive a page being read on a phone.
 */
data class LibraryState(
    val currentPage: Int = 0,
    val lastOpenedAt: Instant? = null,
    /** Every other key in the object, written back as it was. */
    val extra: JSONObject = JSONObject(),
) {
    fun json(): JSONObject = JSONObject(extra.toString()).apply {
        put("currentPage", currentPage)
        put("lastOpenedAt", lastOpenedAt?.let { NotebookFormat.formatDate(it) } ?: JSONObject.NULL)
    }

    companion object {
        private val knownKeys = setOf("currentPage", "lastOpenedAt")

        fun from(json: JSONObject?): LibraryState {
            val source = json ?: JSONObject()
            val extra = JSONObject()
            for (key in source.keys()) if (key !in knownKeys) extra.put(key, source.get(key))
            return LibraryState(
                currentPage = source.optInt("currentPage", 0).coerceAtLeast(0),
                lastOpenedAt = NotebookFormat.parseDate(source.stringOrNull("lastOpenedAt")),
                extra = extra,
            )
        }
    }
}

/** What a page shows under the writing: a ruled sheet, a PDF's page, or a picture. */
sealed class Background {
    /** A paper template, by the name the iPad gives it (`narrowRuled`, `grid`, …). */
    data class Template(val name: String) : Background() {
        override fun json(): JSONObject = JSONObject().put("kind", "template").put("template", name)
    }

    /** A page of a PDF in the notebook's assets: `file` is its name, `index` the page in it. */
    data class Pdf(val file: String, val index: Int) : Background() {
        override fun json(): JSONObject = JSONObject().put("kind", "pdf").put("file", file).put("index", index)
    }

    /** A picture in the notebook's assets. */
    data class Image(val file: String) : Background() {
        override fun json(): JSONObject = JSONObject().put("kind", "image").put("file", file)
    }

    /** Something this build doesn't know, carried through a save unchanged. */
    data class Unknown(val raw: Any?) : Background() {
        override fun json(): Any = raw ?: JSONObject.NULL
    }

    abstract fun json(): Any

    companion object {
        fun from(raw: Any?): Background {
            val object0 = raw as? JSONObject ?: return Unknown(raw)
            return when (object0.optString("kind")) {
                "template" -> object0.stringOrNull("template")?.let { Template(it) } ?: Unknown(raw)
                "pdf" -> {
                    val file = object0.stringOrNull("file")
                    val index = object0.optInt("index", -1)
                    if (file != null && index >= 0) Pdf(file, index) else Unknown(raw)
                }
                "image" -> object0.stringOrNull("file")?.let { Image(it) } ?: Unknown(raw)
                else -> Unknown(raw)
            }
        }
    }
}

/** The cloth, print or first page on the library's shelf. Read and written as-is. */
data class Cover(
    val style: String,
    val cloth: String,
    val inks: List<String>,
    val seed: Long,
    val extra: JSONObject = JSONObject(),
) {
    fun json(): JSONObject = JSONObject(extra.toString()).apply {
        put("style", style)
        put("cloth", cloth)
        put("inks", JSONArray(inks))
        put("seed", seed)
    }

    companion object {
        private val knownKeys = setOf("style", "cloth", "inks", "seed")

        fun from(json: JSONObject?): Cover {
            val source = json ?: JSONObject()
            val extra = JSONObject()
            for (key in source.keys()) if (key !in knownKeys) extra.put(key, source.get(key))
            val inks = source.optJSONArray("inks")?.let { array ->
                (0 until array.length()).mapNotNull { index -> array.stringOrNull(index) }
            } ?: emptyList()
            return Cover(
                style = source.optString("style", "cloth"),
                cloth = source.optString("cloth", "slate"),
                inks = inks.ifEmpty { listOf("teal", "blue") },
                seed = source.optLong("seed", 0L),
                extra = extra,
            )
        }
    }
}

/**
 * A notebook: the whole of `manifest.json`.
 *
 * `pages` are the ones this build read, in order. `placements` says where every page sat in the file, including the
 * ones it couldn't read, so a save writes the file back in its original order rather than gathering the unread ones
 * at the end.
 */
data class Notebook(
    val id: UUID,
    var title: String,
    val createdAt: Instant,
    var modifiedAt: Instant,
    var cover: Cover,
    var pages: List<Page>,
    val placements: List<Placement> = pages.map { Placement.Read(it) },
    /**
     * Where the reader stopped, and when the notebook was last opened, with every other key of `library` kept as it came.
     */
    var library: LibraryState = LibraryState(),
    /** The paper new pages are made on. */
    var defaults: PageDefaults = PageDefaults(),
    /**
     * Keys this build doesn't read at all — `defaults`, `recordings` and anything newer — written back exactly as they
     * came. This build has no business rewriting a recording list it never read.
     */
    val passthrough: JSONObject = JSONObject(),
    val schemaVersion: Int = NotebookFormat.SCHEMA_VERSION,
) {
    /** A notebook from a newer build is opened, never changed, as on the iPad. */
    val isNewerThanSupported: Boolean get() = schemaVersion > NotebookFormat.SCHEMA_VERSION

    /** How many pages this build couldn't read at all, and so leaves exactly as they were. */
    val unreadablePages: Int get() = placements.count { it is Placement.Unread }

    fun json(): JSONObject {
        // The carried-through keys go in first, so a key this build does write is written from what it knows.
        val root = JSONObject(passthrough.toString())
        root.put("schemaVersion", schemaVersion)
        root.put("id", id.toString().uppercase())
        root.put("title", title)
        root.put("createdAt", NotebookFormat.formatDate(createdAt))
        root.put("modifiedAt", NotebookFormat.formatDate(modifiedAt))
        root.put("cover", cover.json())
        root.put("library", library.json())
        root.put("defaults", defaults.json())
        val array = JSONArray()
        val current = pages.associateBy { it.id }
        for (placement in placements) {
            when (placement) {
                // A page still in the notebook is written from what's in memory; the one it was read as is only a
                // reminder of its place. A page deleted since is dropped, and a page added since comes after.
                is Placement.Read -> current[placement.page.id]?.let { array.put(it.json()) }
                is Placement.Unread -> array.put(placement.raw)
            }
        }
        val placed = placements.filterIsInstance<Placement.Read>().map { it.page.id }.toSet()
        for (page in pages) if (page.id !in placed) array.put(page.json())
        root.put("pages", array)
        return root
    }
}

/** Where a page sat in the manifest's `pages`, read or not. */
sealed class Placement {
    data class Read(val page: Page) : Placement()
    data class Unread(val raw: Any) : Placement()
}

/**
 * Builds a notebook from the parsed manifest, keeping every placement. Kept apart from the data class so the reading
 * rules live in one place and can be tested without a file.
 */
object ManifestReader {
    fun read(root: JSONObject, fallbackID: UUID): Notebook {
        val schema = root.optInt("schemaVersion", NotebookFormat.SCHEMA_VERSION)
        val newer = schema > NotebookFormat.SCHEMA_VERSION
        val rawPages = when {
            !root.has("pages") -> JSONArray()
            root.opt("pages") is JSONArray -> root.getJSONArray("pages")
            newer -> JSONArray()
            else -> throw NotebookException(NotebookException.Reason.PAGES_UNREADABLE)
        }
        val pages = ArrayList<Page>()
        val placements = ArrayList<Placement>()
        for (index in 0 until rawPages.length()) {
            val raw = rawPages.opt(index)
            val page = (raw as? JSONObject)?.let { Page.from(it) }
            if (page != null) {
                pages += page
                placements += Placement.Read(page)
            } else {
                placements += Placement.Unread(raw ?: JSONObject.NULL)
            }
        }
        val createdAt = NotebookFormat.parseDate(root.stringOrNull("createdAt")) ?: Instant.now()
        // Every key this build reads is written from what it read; every other key is carried through whole, so a
        // manifest comes back with nothing dropped and nothing added.
        val passthrough = JSONObject()
        for (key in root.keys()) if (key !in knownKeys) passthrough.put(key, root.get(key))
        return Notebook(
            id = runCatching { UUID.fromString(root.optString("id")) }.getOrNull() ?: fallbackID,
            title = root.optString("title", "Untitled Notebook"),
            createdAt = createdAt,
            modifiedAt = NotebookFormat.parseDate(root.stringOrNull("modifiedAt")) ?: createdAt,
            cover = Cover.from(root.optJSONObject("cover")),
            pages = pages,
            placements = placements,
            library = LibraryState.from(root.optJSONObject("library")),
            defaults = PageDefaults.from(root.optJSONObject("defaults")),
            passthrough = passthrough,
            schemaVersion = schema,
        )
    }

    /**
     * Keys the reader actually takes apart. Everything else — `defaults`, `recordings`, and anything a newer build
     * adds — is carried through whole. Listing a key here that the reader doesn't read would drop it.
     */
    private val knownKeys = setOf(
        "schemaVersion", "id", "title", "createdAt", "modifiedAt", "cover", "pages", "library", "defaults",
    )

}

internal fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).takeIf { it.isNotEmpty() }
}

internal fun JSONArray.stringOrNull(index: Int): String? {
    if (index >= length() || isNull(index)) return null
    return optString(index).takeIf { it.isNotEmpty() }
}
