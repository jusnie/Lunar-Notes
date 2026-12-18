package com.yasuda.lunarnotes.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.UUID

/** This build's ink file: it must read back exactly what it wrote, and refuse anything it didn't write. */
class PageInkTest {
    private val page: UUID = UUID.fromString("22222222-2222-2222-2222-222222222222")

    private val strokes = listOf(
        InkStroke(listOf(InkPoint(10.5f, 20.25f, 0.8f), InkPoint(11f, 21f, 0.6f))),
        InkStroke(listOf(InkPoint(0f, 0f, 1f))),
    )

    @Test
    fun `ink reads back as it was written`() {
        val decoded = PageInk.decode(PageInk.encode(page, strokes), page)
        assertEquals(strokes.size, decoded.size)
        decoded.zip(strokes).forEach { (got, want) ->
            assertEquals(want.points.size, got.points.size)
            got.points.zip(want.points).forEach { (a, b) ->
                assertEquals(b.x, a.x, 1e-4f)
                assertEquals(b.y, a.y, 1e-4f)
                assertEquals(b.pressure, a.pressure, 1e-4f)
            }
        }
    }

    @Test
    fun `ink is compressed`() {
        val encoded = PageInk.encode(page, strokes)
        // A gzip stream, so a page of handwriting doesn't cost a megabyte on disk.
        assertEquals(0x1f, encoded[0].toInt() and 0xFF)
        assertEquals(0x8b, encoded[1].toInt() and 0xFF)
        assertTrue(PageInk.looksLikeOurs(encoded))
    }

    @Test
    fun `empty ink is a file that reads back as no strokes`() {
        val decoded = PageInk.decode(PageInk.encode(page, emptyList()), page)
        assertTrue(decoded.isEmpty())
    }

    @Test(expected = IOException::class)
    fun `a drawing for another page is refused`() {
        PageInk.decode(PageInk.encode(page, strokes), UUID.randomUUID())
    }

    @Test(expected = IOException::class)
    fun `a damaged drawing is refused rather than half-read`() {
        val encoded = PageInk.encode(page, strokes)
        // Flip a byte in the middle of the compressed stream: the checksum must catch it.
        encoded[encoded.size / 2] = (encoded[encoded.size / 2].toInt() xor 0xFF).toByte()
        PageInk.decode(encoded, page)
    }

    @Test
    fun `something that isn't a drawing isn't mistaken for one`() {
        assertFalse(PageInk.looksLikeOurs("not a drawing at all".toByteArray()))
        assertFalse(PageInk.looksLikeOurs(ByteArray(0)))
    }

    @Test(expected = IOException::class)
    fun `a PencilKit drawing is refused as ink this build can't read`() {
        // PencilKit's files are an Apple archive, not gzip: they must fail here rather than be misread as strokes.
        PageInk.decode(byteArrayOf(0x62, 0x70, 0x6C, 0x69, 0x73, 0x74, 0x30, 0x30), page)
    }
}
