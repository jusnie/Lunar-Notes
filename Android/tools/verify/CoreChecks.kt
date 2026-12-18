import com.yasuda.lunarnotes.core.*
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Drives the notebook core the way the app does: read a notebook shaped like the iPad's, write ink on a page, save,
 * read it back, and check the promises in the README hold. Run by verify.sh on a plain JVM.
 *
 * The unit tests cover the pieces; this covers the whole path through the store, including the files it writes.
 */
fun main() {
    var failures = 0
    fun check(name: String, condition: Boolean) {
        println((if (condition) "ok   " else "FAIL ") + name)
        if (!condition) failures++
    }

    val root = File(System.getProperty("java.io.tmpdir"), "lunarnotes-checks-${UUID.randomUUID()}")
    val folder = File(root, "Library/0F8FAD5B-D9CB-469F-A165-70867728950E.lunarnotes")
    folder.mkdirs()
    File(folder, "ink").mkdirs()

    val manifest = """
        {
          "schemaVersion": 1,
          "id": "0F8FAD5B-D9CB-469F-A165-70867728950E",
          "title": "Cell Biology",
          "createdAt": "2026-12-01T08:15:00.000Z",
          "modifiedAt": "2026-12-12T17:02:31.123Z",
          "cover": { "style": "cloth", "cloth": "moss", "inks": ["teal", "blue"], "seed": 2147483648 },
          "defaults": { "template": "narrowRuled", "paperColor": "white", "pageSize": "letter" },
          "pages": [
            { "id": "11111111-1111-1111-1111-111111111111", "background": { "kind": "template", "template": "grid" },
              "paperColor": "ivory", "size": { "width": 612, "height": 792 }, "ink": null, "inkHash": null,
              "sticker": "star" },
            { "id": "22222222-2222-2222-2222-222222222222",
              "background": { "kind": "pdf", "file": "textbook.pdf", "index": 3 },
              "paperColor": "white", "size": { "width": 595.28, "height": 841.89 },
              "ink": "ink/22222222-2222-2222-2222-222222222222.pkdrawing", "inkHash": "a1b2c3d4e5f60708" }
          ],
          "recordings": [ { "id": "33333333-3333-3333-3333-333333333333", "file": "recordings/33333333.m4a" } ],
          "library": { "favorite": true, "currentPage": 1 },
          "someFutureThing": { "nested": [1, 2, 3] }
        }
    """.trimIndent()
    File(folder, "manifest.json").writeText(manifest)
    File(folder, "ink/22222222-2222-2222-2222-222222222222.pkdrawing").writeBytes(byteArrayOf(0x62, 0x70, 0x6C, 0x69, 0x73, 0x74))

    // --- the library lists it, with the iPad's cover and title
    val library = Library(root)
    val summaries = library.summaries()
    check("the library finds the notebook", summaries.size == 1)
    check("the title comes from the manifest", summaries.firstOrNull()?.title == "Cell Biology")
    check("the cover's cloth comes through", summaries.firstOrNull()?.cover?.cloth == "moss")
    check("the page count comes through", summaries.firstOrNull()?.pageCount == 2)
    check("the modified date comes through", summaries.firstOrNull()?.modifiedAt?.toString() == "2026-12-12T17:02:31.123Z")

    // --- read it
    val file = NotebookFile(folder, UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"))
    val notebook = file.read()
    check("both pages read", notebook.pages.size == 2)
    check("an unknown page key is kept", notebook.pages[0].extra.opt("sticker") == "star")
    check("the iPad's ink is recognised as PencilKit's", file.inkIsFromIPad(notebook.pages[1]))
    check("PencilKit ink reads as no strokes, not as damage", file.readInk(notebook.pages[1]).isEmpty())
    check("the page is a PDF page", (notebook.pages[1].background as? Background.Pdf)?.index == 3)

    // --- write ink on page one, and save
    val strokes = listOf(
        InkStroke(listOf(InkPoint(100f, 200f, 0.9f), InkPoint(102f, 204f, 0.7f), InkPoint(106f, 210f, 0.5f))),
        InkStroke(listOf(InkPoint(50f, 50f, 0.3f))),
    )
    val drawn = file.writeInk(notebook.pages[0], strokes)
    check("the drawn page now has ink", drawn.hasInk)
    check("the drawn page's ink is ours", drawn.inkIsOurs)
    check("the drawing is named for Android", drawn.relativeInkPath().endsWith(".drawing"))
    check("the drawing file exists", File(folder, drawn.relativeInkPath()).isFile)
    check("the PencilKit page's ink was left alone", file.inkBytes(notebook.pages[1])?.size == 6)
    val refusedPencil = runCatching {
        file.writeInk(notebook.pages[1], listOf(InkStroke(listOf(InkPoint(1f, 1f, 1f)))))
    }.exceptionOrNull()
    check("drawing over a PencilKit page is refused", refusedPencil is NotebookException)
    check("blanking a PencilKit page leaves it as it was", file.writeInk(notebook.pages[1], emptyList()).hasInk)
    check("the PencilKit file is still there afterwards", file.inkBytes(notebook.pages[1])?.size == 6)

    file.write(notebook.copy(pages = listOf(drawn, notebook.pages[1]), modifiedAt = java.time.Instant.now()))

    // --- read it back: ink, order, and everything untouched
    val again = file.read()
    val ink = file.readInk(again.pages[0])
    check("the ink comes back", ink.size == 2 && ink[0].points.size == 3)
    check("the ink comes back in the right place", kotlin.math.abs(ink[0].points[0].x - 100f) < 0.001f)
    check("pressure comes back", kotlin.math.abs(ink[0].points[2].pressure - 0.5f) < 0.001f)
    check("the second page is still PencilKit's", file.inkIsFromIPad(again.pages[1]))

    val written = JSONObject(File(folder, "manifest.json").readText())
    check("the manifest keeps its page order", written.getJSONArray("pages").getJSONObject(0).optString("id").startsWith("11111111"))
    check("the manifest says whose ink it is", written.getJSONArray("pages").getJSONObject(0).optString("inkBy") == "android")
    check("an unknown page key survives", written.getJSONArray("pages").getJSONObject(0).optString("sticker") == "star")
    check("an unknown manifest key survives", written.has("someFutureThing"))
    check("recordings are untouched", written.has("recordings"))
    check("defaults are untouched", written.getJSONObject("defaults").optString("template") == "narrowRuled")
    check("library state is untouched", written.getJSONObject("library").optBoolean("favorite"))
    check("the old manifest was kept", File(folder, "manifest.prev.json").isFile)
    check("the modified date moved", again.modifiedAt.isAfter(java.time.Instant.parse("2026-12-12T17:02:31Z")))

    // --- reading state and adding a page, through the store
    val reopened = file.read()
    // Where the reader was, as the fixture had it, survived two saves.
    check("the place you stopped reading survived the earlier saves", reopened.library.currentPage == 1)
    check("the notebook's favourite survived, though this build never read it", reopened.library.extra.optBoolean("favorite"))
    reopened.library = reopened.library.copy(currentPage = 1)
    val (grown, added) = file.addPageAt(reopened, index = 0)
    check("a new page goes in front", grown.pages.first().id == added.id)
    check("a new page is made on the notebook's own paper", added.paperColor == "white")
    file.write(file.settled(grown))
    val afterAdd = file.read()
    check("the new page is read back first", afterAdd.pages.first().id == added.id)
    check("the pages after it kept their order", afterAdd.pages[1].id.toString().startsWith("11111111"))
    check("and the last one too", afterAdd.pages.last().id.toString().startsWith("22222222"))
    check("the reading place is read back", afterAdd.library.currentPage == 1)

    // --- a notebook from a newer build opens and refuses to save
    val newerFolder = File(root, "Library/AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE.lunarnotes")
    newerFolder.mkdirs()
    File(newerFolder, "manifest.json").writeText(manifest.replace("\"schemaVersion\": 1,", "\"schemaVersion\": 9,"))
    val newerFile = NotebookFile(newerFolder, UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"))
    val newer = newerFile.read()
    check("a newer notebook opens", newer.pages.size == 2)
    check("a newer notebook is marked read-only", newer.isNewerThanSupported)
    val refused = runCatching { newerFile.write(newer) }.exceptionOrNull()
    check("writing a newer notebook is refused", refused is NotebookException && refused.isReadOnly)
    check("a newer notebook is left byte for byte", File(newerFolder, "manifest.json").readText().contains("\"schemaVersion\": 9,"))

    // --- an unreadable page keeps its place
    val oddFolder = File(root, "Library/BBBBBBBB-CCCC-DDDD-EEEE-FFFFFFFFFFFF.lunarnotes")
    oddFolder.mkdirs()
    val odd = manifest.replace(
        """{ "id": "22222222-2222-2222-2222-222222222222",""",
        """{ "noId": true, "somethingNew": [1, 2] },
           { "id": "22222222-2222-2222-2222-222222222222",""",
    )
    File(oddFolder, "manifest.json").writeText(odd)
    val oddFile = NotebookFile(oddFolder, UUID.randomUUID())
    val oddNotebook = oddFile.read()
    check("an unreadable page is counted", oddNotebook.unreadablePages == 1)
    oddFile.write(oddNotebook)
    val oddPages = JSONObject(File(oddFolder, "manifest.json").readText()).getJSONArray("pages")
    check("the unreadable page keeps its place", oddPages.length() == 3 && oddPages.getJSONObject(1).optBoolean("noId"))
    check("the page after it is in order", oddPages.getJSONObject(2).optString("id").startsWith("22222222"))

    // --- a folder that isn't a notebook isn't listed
    File(root, "Library/notes.txt").writeText("hello")
    File(root, "Library/not-a-uuid.lunarnotes").mkdirs()
    check("only notebook folders are listed", Library(root).summaries().size == 3)

    val created = Library(root).create("  My notes  ")
    val fresh = Library(root).open(created).read()
    check("a new notebook is listed with its title", created.title == "My notes" && Library(root).summaries().any { it.id == created.id })
    check("a new notebook opens with one writable page", fresh.pages.size == 1 && !fresh.isNewerThanSupported)
    val blankTitle = Library(root).create("  ")
    check("an empty title gets a sensible name", blankTitle.title == "Untitled Notebook")

    println()
    println(if (failures == 0) "all checks passed" else "$failures check(s) failed")
    root.deleteRecursively()
    if (failures != 0) kotlin.system.exitProcess(1)
}
