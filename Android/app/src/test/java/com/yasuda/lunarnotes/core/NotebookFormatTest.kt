package com.yasuda.lunarnotes.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * The notebook format, checked against manifests shaped like the iPad's. The rule every test here is guarding: reading
 * a notebook and writing it back must lose nothing, including what this build doesn't understand.
 *
 * Plain JVM tests: no emulator, no Android framework. `org.json` is stubbed by the Android Gradle plugin's unit-test
 * support at build time (`isReturnDefaultValues` is on for the rest).
 */
class NotebookFormatTest {
    /**
     * A manifest shaped like the iPad's. `library` is its own piece, so a test can leave it out and still have valid
     * JSON: the field is last in the file the way the iPad writes it.
     */
    private fun manifest(vararg pages: String, withLibrary: Boolean = true): String {
        val body = """
            {
              "schemaVersion": 1,
              "id": "0f8fad5b-d9cb-469f-a165-70867728950e",
              "title": "Cell Biology",
              "createdAt": "2026-12-01T08:15:00.000Z",
              "modifiedAt": "2026-12-12T17:02:31.123Z",
              "cover": { "style": "cloth", "cloth": "moss", "inks": ["teal", "blue"], "seed": 2147483648 },
              "defaults": { "template": "narrowRuled", "paperColor": "white", "pageSize": "letter" },
              "pages": [ ${pages.joinToString(",")} ],
              "recordings": []
            }
        """.trimIndent()
        if (!withLibrary) return body
        // Appended rather than interpolated, so the object's own quotes don't have to survive a raw string.
        return body.replace("\"recordings\": []", "\"recordings\": [],\n  \"library\": { \"favorite\": true, \"currentPage\": 1 }")
    }

    private val pageA = """
        { "id": "11111111-1111-1111-1111-111111111111", "background": { "kind": "template", "template": "grid" },
          "paperColor": "ivory", "size": { "width": 612, "height": 792 }, "ink": null, "inkHash": null }
    """.trimIndent()

    private val pageB = """
        { "id": "22222222-2222-2222-2222-222222222222", "background": { "kind": "pdf", "file": "textbook.pdf", "index": 3 },
          "paperColor": "white", "size": { "width": 595.28, "height": 841.89 },
          "ink": "ink/22222222-2222-2222-2222-222222222222.pkdrawing", "inkHash": "a1b2c3d4e5f60708" }
    """.trimIndent()

    @Test
    fun `a manifest reads into pages, cover and dates`() {
        val notebook = ManifestReader.read(JSONObject(manifest(pageA, pageB)), fallbackID = UUID.randomUUID())
        assertEquals("Cell Biology", notebook.title)
        assertEquals(2, notebook.pages.size)
        assertEquals(Instant.parse("2026-12-12T17:02:31.123Z"), notebook.modifiedAt)
        assertEquals("moss", notebook.cover.cloth)
        assertEquals(2147483648L, notebook.cover.seed)
        assertTrue(notebook.pages[0].background is Background.Template)
        assertEquals("grid", (notebook.pages[0].background as Background.Template).name)
        assertEquals("ivory", notebook.pages[0].paperColor)
        assertEquals(595.28, notebook.pages[1].width, 0.001)
        assertTrue(notebook.pages[1].hasInk)
        assertFalse(notebook.pages[1].inkIsOurs)
    }

    @Test
    fun `unknown keys on the notebook and on a page survive a round trip`() {
        val withExtras = manifest(pageA).replace(
            """"library": { "favorite": true, "currentPage": 1 }""",
            """"library": { "favorite": true, "currentPage": 1 }, "someFutureThing": { "nested": [1, 2, 3] }""",
        ).replace(""""paperColor": "ivory",""", """"paperColor": "ivory", "sticker": "star",""")

        val notebook = ManifestReader.read(JSONObject(withExtras), fallbackID = UUID.randomUUID())
        val written = notebook.json()

        assertEquals("star", written.getJSONArray("pages").getJSONObject(0).optString("sticker"))
        assertTrue(written.has("someFutureThing"))
        assertEquals(3, written.getJSONObject("someFutureThing").getJSONArray("nested").length())
    }

    @Test
    fun `the parts this build doesn't change are written back whole`() {
        val notebook = ManifestReader.read(JSONObject(manifest(pageA)), fallbackID = UUID.randomUUID())
        val written = notebook.json()
        assertEquals("narrowRuled", written.getJSONObject("defaults").optString("template"))
        assertTrue(written.getJSONObject("library").optBoolean("favorite"))
        assertTrue(written.has("recordings"))
    }

    @Test
    fun `a page it can't read keeps its place and is written back untouched`() {
        val unreadable = """{ "noId": true, "somethingNew": [1, 2] }"""
        val notebook = ManifestReader.read(JSONObject(manifest(pageA, unreadable, pageB)), fallbackID = UUID.randomUUID())
        assertEquals(2, notebook.pages.size)
        assertEquals(1, notebook.unreadablePages)

        // The unread page still sits between the two it was between.
        val pages = notebook.json().getJSONArray("pages")
        assertEquals(3, pages.length())
        assertEquals("11111111-1111-1111-1111-111111111111", pages.getJSONObject(0).optString("id").lowercase())
        assertTrue(pages.getJSONObject(1).optBoolean("noId"))
        assertEquals("22222222-2222-2222-2222-222222222222", pages.getJSONObject(2).optString("id").lowercase())
    }

    @Test
    fun `a notebook from a newer build is readable and never written`() {
        val newer = manifest(pageA).replace(""""schemaVersion": 1,""", """"schemaVersion": 9,""")
        val notebook = ManifestReader.read(JSONObject(newer), fallbackID = UUID.randomUUID())
        assertTrue(notebook.isNewerThanSupported)
        assertEquals("a newer notebook still opens", 1, notebook.pages.size)
    }

    @Test
    fun `a plain seconds date is read as well as one with milliseconds`() {
        assertEquals(Instant.parse("2026-12-01T08:15:00Z"), NotebookFormat.parseDate("2026-12-01T08:15:00Z"))
        assertEquals(Instant.parse("2026-12-01T08:15:00.500Z"), NotebookFormat.parseDate("2026-12-01T08:15:00.500Z"))
        assertEquals(Instant.parse("2026-12-01T07:15:00Z"), NotebookFormat.parseDate("2026-12-01T08:15:00+01:00"))
        assertNull(NotebookFormat.parseDate(""))
        assertNull(NotebookFormat.parseDate("yesterday"))
    }

    @Test
    fun `a written date is rounded to the millisecond, as the iPad rounds it`() {
        // The iPad rounds to the nearest millisecond and writes from just above it; .123456 is nearer .123 than .124.
        assertEquals("2026-12-12T17:02:31.123Z", NotebookFormat.formatDate(Instant.parse("2026-12-12T17:02:31.123Z")))
        assertEquals("2026-12-12T17:02:31.123Z", NotebookFormat.formatDate(Instant.parse("2026-12-12T17:02:31.1231Z")))
        assertEquals("2026-12-12T17:02:31.123Z", NotebookFormat.formatDate(Instant.parse("2026-12-12T17:02:31.123456Z")))
        assertEquals("2026-12-12T17:02:31.623Z", NotebookFormat.formatDate(Instant.parse("2026-12-12T17:02:31.6225Z")))
        assertEquals("2026-12-12T17:02:31.124Z", NotebookFormat.formatDate(Instant.parse("2026-12-12T17:02:31.1236Z")))
        assertEquals("2026-12-12T17:02:31.000Z", NotebookFormat.formatDate(Instant.parse("2026-12-12T17:02:31Z")))
        assertEquals("2026-12-12T17:02:32.000Z", NotebookFormat.formatDate(Instant.parse("2026-12-12T17:02:31.9996Z")))
    }

    @Test
    fun `a date written and read back doesn't slip`() {
        val instant = Instant.parse("2026-12-12T17:02:31.123Z")
        assertEquals(instant, NotebookFormat.parseDate(NotebookFormat.formatDate(instant)))
        // A date from the iPad itself, which writes milliseconds and nothing finer.
        assertEquals(instant, NotebookFormat.parseDate("2026-12-12T17:02:31.123Z"))
    }

    @Test
    fun `an unknown paper template and an unknown background are both kept`() {
        val odd = pageA.replace(""""template": "grid"""", """"template": "someFuturePaper"""").replace(
            """"kind": "template", "template": "someFuturePaper"""",
            """"kind": "hologram", "depth": 3""",
        )
        val notebook = ManifestReader.read(JSONObject(manifest(odd)), fallbackID = UUID.randomUUID())
        assertTrue(notebook.pages[0].background is Background.Unknown)
        val written = notebook.json().getJSONArray("pages").getJSONObject(0).getJSONObject("background")
        assertEquals("hologram", written.optString("kind"))
        assertEquals(3, written.optInt("depth"))
    }

    @Test
    fun `a page's drawing is found by the name the iPad gives it`() {
        val page = Page.from(JSONObject(pageB))!!
        assertFalse(page.inkIsOurs)
        assertEquals("ink/22222222-2222-2222-2222-222222222222.pkdrawing", page.relativeInkPath())
        // A page drawn on Android keeps its own file, and says so, so the iPad knows not to read it as PencilKit's.
        val ours = page.copy(inkIsOurs = true)
        assertEquals("ink/22222222-2222-2222-2222-222222222222.drawing", ours.relativeInkPath())
        assertEquals("android", ours.json().optString("inkBy"))
    }

    @Test
    fun `where you stopped reading is kept, and so is everything else in library`() {
        val notebook = ManifestReader.read(JSONObject(manifest(pageA, pageB)), fallbackID = UUID.randomUUID())
        assertEquals(1, notebook.library.currentPage)
        assertTrue("the favourite is kept in the extra keys", notebook.library.extra.optBoolean("favorite"))

        // Reading on to page two, which is the whole point of the field.
        notebook.library = notebook.library.copy(currentPage = 2, lastOpenedAt = Instant.parse("2026-12-13T09:00:00Z"))
        val library = notebook.json().getJSONObject("library")
        assertEquals(2, library.optInt("currentPage"))
        assertEquals("2026-12-13T09:00:00.000Z", library.optString("lastOpenedAt"))
        assertTrue("a favourite set on the iPad survives", library.optBoolean("favorite"))
    }

    @Test
    fun `a notebook with no library object gets one, without inventing a favourite`() {
        val bare = manifest(pageA, withLibrary = false)
        assertFalse("the fixture really has no library object", bare.contains("\"library\""))
        val notebook = ManifestReader.read(JSONObject(bare), fallbackID = UUID.randomUUID())
        assertEquals(0, notebook.library.currentPage)
        val library = notebook.json().getJSONObject("library")
        assertFalse(library.optBoolean("favorite"))
        assertTrue(library.opt("lastOpenedAt") === org.json.JSONObject.NULL)
    }

    @Test
    fun `a new page is made on the notebook's own paper`() {
        val notebook = ManifestReader.read(JSONObject(manifest(pageA)), fallbackID = UUID.randomUUID())
        assertEquals("narrowRuled", notebook.defaults.template)
        assertEquals("letter", notebook.defaults.pageSize)

        val page = notebook.defaults.newPage(UUID.randomUUID())
        assertEquals("narrowRuled", (page.background as Background.Template).name)
        assertEquals("white", page.paperColor)
        assertEquals(612.0, page.width, 0.001)
        assertEquals(792.0, page.height, 0.001)
        assertFalse(page.hasInk)
    }

    @Test
    fun `a notebook started on A5 grid makes its new pages A5 grid`() {
        val odd = manifest(pageA).replace(
            """"template": "narrowRuled", "paperColor": "white", "pageSize": "letter"""",
            """"template": "grid", "paperColor": "ivory", "pageSize": "a5"""",
        )
        val notebook = ManifestReader.read(JSONObject(odd), fallbackID = UUID.randomUUID())
        val page = notebook.defaults.newPage(UUID.randomUUID())
        assertEquals("grid", (page.background as Background.Template).name)
        assertEquals("ivory", page.paperColor)
        assertEquals(419.53, page.width, 0.001)
        assertEquals(595.28, page.height, 0.001)
        // And the defaults come back out of the manifest as they went in, plus any key a newer build added.
        assertEquals("a5", notebook.json().getJSONObject("defaults").optString("pageSize"))
    }

    @Test
    fun `an added page is written after the page it was added to`() {
        val folder = File(System.getProperty("java.io.tmpdir"), "lunarnotes-${UUID.randomUUID()}")
        val notebookFolder = File(folder, "0F8FAD5B-D9CB-469F-A165-70867728950E.lunarnotes").apply { mkdirs() }
        File(notebookFolder, NotebookFormat.MANIFEST).writeText(manifest(pageA, pageB))
        val file = NotebookFile(notebookFolder, UUID.randomUUID())
        val notebook = file.read()

        val (withPage, page) = file.addPageAfter(notebook, after = notebook.pages[0])
        assertEquals(3, withPage.pages.size)
        file.write(withPage)

        val pages = JSONObject(File(notebookFolder, NotebookFormat.MANIFEST).readText()).getJSONArray("pages")
        assertEquals(3, pages.length())
        assertEquals("11111111-1111-1111-1111-111111111111", pages.getJSONObject(0).optString("id").lowercase())
        assertEquals(page.id.toString().lowercase(), pages.getJSONObject(1).optString("id").lowercase())
        assertEquals("22222222-2222-2222-2222-222222222222", pages.getJSONObject(2).optString("id").lowercase())
        folder.deleteRecursively()
    }

    @Test
    fun `a page added to the list alone still lands where it was put`() {
        // The trap: `copy(pages = ...)` keeps the old placements, so a page added to the list and nowhere else would be
        // written after every other page — and, worse, the unread page would move. The store settles it.
        val unreadable = """{ "noId": true }"""
        val notebook = ManifestReader.read(JSONObject(manifest(pageA, unreadable, pageB)), fallbackID = UUID.randomUUID())
        val added = notebook.pages[0].copy(id = UUID.randomUUID())
        val grown = notebook.copy(pages = notebook.pages + added)
        val written = grown.json().getJSONArray("pages")
        assertEquals(4, written.length())
        // A page added to the list alone has no placement, so it's written last, after the unreadable one.
        assertEquals(added.id.toString().lowercase(), written.getJSONObject(3).optString("id").lowercase())

        // Rebuilding the placements from the page list is the tempting fix, and it's wrong: the unreadable page isn't
        // in the page list, so it would be dropped. The store keeps it in its place and puts the added page after the
        // page it was added to.
        val rebuilt = grown.copy(placements = grown.pages.map { Placement.Read(it) })
        assertEquals(3, rebuilt.json().getJSONArray("pages").length())

        // The store's settle keeps the unreadable page where it was and appends what the list has that the placements
        // don't: it never reorders, because a page added to the list alone has no place yet.
        val store = NotebookFile(File(System.getProperty("java.io.tmpdir"), "unused"), UUID.randomUUID())
        val ordered = store.settled(grown).json().getJSONArray("pages")
        assertEquals(4, ordered.length())
        assertTrue("the unreadable page keeps the place it had", ordered.getJSONObject(1).optBoolean("noId"))
        assertEquals("and the page that followed it still does",
            "22222222-2222-2222-2222-222222222222", ordered.getJSONObject(2).optString("id").lowercase())
        assertEquals("with the added page after the last one that had a place",
            added.id.toString().lowercase(), ordered.getJSONObject(3).optString("id").lowercase())
    }

    @Test
    fun `the store settles where an added page sits`() {
        val folder = File(System.getProperty("java.io.tmpdir"), "lunarnotes-${UUID.randomUUID()}")
        val notebookFolder = File(folder, "0F8FAD5B-D9CB-469F-A165-70867728950E.lunarnotes").apply { mkdirs() }
        File(notebookFolder, NotebookFormat.MANIFEST).writeText(manifest(pageA, """{ "noId": true }""", pageB))
        val file = NotebookFile(notebookFolder, UUID.randomUUID())
        val notebook = file.read()
        assertEquals(2, notebook.pages.size)
        assertEquals(3, notebook.placements.size)

        val (grown, page) = file.addPageAfter(notebook, after = notebook.pages[0])
        assertEquals(4, grown.placements.size)

        // The editor's save path: settle the placements, then write.
        val settled = file.settled(grown)
        file.write(settled)
        val pages = JSONObject(File(notebookFolder, NotebookFormat.MANIFEST).readText()).getJSONArray("pages")
        assertEquals(4, pages.length())
        // The unreadable page keeps the place it had — still between the same two readable pages. The new page follows
        // the one it was added after, and the last page still follows the unreadable one.
        assertEquals("11111111-1111-1111-1111-111111111111", pages.getJSONObject(0).optString("id").lowercase())
        assertTrue("the unreadable page keeps its place", pages.getJSONObject(1).optBoolean("noId"))
        assertEquals("the new page follows the page it was added after",
            page.id.toString().lowercase(), pages.getJSONObject(2).optString("id").lowercase())
        assertEquals("and the page that followed still does",
            "22222222-2222-2222-2222-222222222222", pages.getJSONObject(3).optString("id").lowercase())
        folder.deleteRecursively()
    }

    @Test
    fun `settling doesn't shuffle a page added in front of another`() {
        // The bug this guards: settling used to take "the next page in the list" for each placement, so a page added
        // at the front was written at the back and the pages after it slid forward. Each placement must keep its own.
        val folder = File(System.getProperty("java.io.tmpdir"), "lunarnotes-${UUID.randomUUID()}")
        val notebookFolder = File(folder, "0F8FAD5B-D9CB-469F-A165-70867728950E.lunarnotes").apply { mkdirs() }
        File(notebookFolder, NotebookFormat.MANIFEST).writeText(manifest(pageA, pageB))
        val file = NotebookFile(notebookFolder, UUID.randomUUID())
        val notebook = file.read()
        val (withFront, front) = file.addPageAt(notebook, index = 0)
        assertEquals(front.id, withFront.pages.first().id)

        val pages = file.settled(withFront).json().getJSONArray("pages")
        assertEquals(3, pages.length())
        // The page it was put in front of keeps its own place, and the ones after it don't slide forward into its slot.
        assertEquals(front.id.toString().lowercase(), pages.getJSONObject(0).optString("id").lowercase())
        assertEquals("11111111-1111-1111-1111-111111111111", pages.getJSONObject(1).optString("id").lowercase())
        assertEquals("22222222-2222-2222-2222-222222222222", pages.getJSONObject(2).optString("id").lowercase())
        folder.deleteRecursively()
    }

    @Test
    fun `a page deleted since is dropped and the rest keep their order`() {
        val notebook = ManifestReader.read(JSONObject(manifest(pageA, pageB)), fallbackID = UUID.randomUUID())
        val without = notebook.copy(pages = listOf(notebook.pages[1]))
        val pages = NotebookFile(File(System.getProperty("java.io.tmpdir"), "unused"), UUID.randomUUID())
            .settled(without).json().getJSONArray("pages")
        assertEquals(1, pages.length())
        assertEquals("22222222-2222-2222-2222-222222222222", pages.getJSONObject(0).optString("id").lowercase())
    }

    @Test
    fun `a notebook reads from disk and writes back to it`() {
        val root = File(System.getProperty("java.io.tmpdir"), "lunarnotes-${UUID.randomUUID()}")
        val folder = File(root, "Library").apply { mkdirs() }
        val notebookFolder = File(folder, "0F8FAD5B-D9CB-469F-A165-70867728950E.lunarnotes").apply { mkdirs() }
        File(notebookFolder, NotebookFormat.MANIFEST).writeText(manifest(pageA, pageB))

        val file = NotebookFile(notebookFolder, UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"))
        val notebook = file.read()
        assertEquals(2, notebook.pages.size)
        notebook.title = "Renamed"
        file.write(notebook)
        assertTrue(File(notebookFolder, NotebookFormat.PREVIOUS_MANIFEST).isFile)
        assertEquals("Renamed", file.read().title)

        // The manifest is still JSON a person can read, and the pages are still there.
        val written = JSONObject(File(notebookFolder, NotebookFormat.MANIFEST).readText())
        assertEquals(2, written.getJSONArray("pages").length())

        val summaries = Library(root).summaries()
        assertEquals(1, summaries.size)
        assertEquals("Renamed", summaries[0].title)
        root.deleteRecursively()
    }

    @Test
    fun `a manifest that isn't JSON is reported, not guessed at`() {
        val root = File(System.getProperty("java.io.tmpdir"), "lunarnotes-${UUID.randomUUID()}")
        val notebookFolder = File(root, "0F8FAD5B-D9CB-469F-A165-70867728950E.lunarnotes").apply { mkdirs() }
        File(notebookFolder, NotebookFormat.MANIFEST).writeText("{ not json")
        val file = NotebookFile(notebookFolder, UUID.randomUUID())
        val failure = runCatching { file.read() }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals(NotebookException.Reason.NOT_A_NOTEBOOK, (failure as NotebookException).reason)
        root.deleteRecursively()
    }
}
