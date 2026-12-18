package com.yasuda.lunarnotes.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** A point on a page, in the page's own points, with the pen's width there as a fraction of the nib's. */
data class InkPoint(val x: Float, val y: Float, val pressure: Float)

/** One stroke: where the pen went, and how hard it pressed. */
data class InkStroke(val points: List<InkPoint>)

/**
 * This build's own ink file, `ink/<page>.drawing`.
 *
 * Deliberately not PencilKit's format: that's an Apple archive of a private drawing model, and guessing at it would
 * risk writing a file the iPad then fails to open — worse than not drawing at all. This is a plain, documented,
 * gzipped binary that this app reads and writes, and that the iPad leaves alone because the page says `inkBy:
 * "android"`. A page's ink is never converted between the two.
 *
 * The bytes are a gzip stream wrapping this layout, all little-endian:
 * ```
 * 0  4  "LNIK"
 * 4  2  format version (1)
 * 6  16 page UUID
 * 22 4  stroke count
 *     per stroke: 4 point count, then per point: 3 floats (x, y, pressure)
 * EOF 4  CRC32 of everything above
 * ```
 */
object PageInk {
    private const val MAGIC = "LNIK"
    const val VERSION = 1

    fun encode(page: UUID, strokes: List<InkStroke>): ByteArray {
        val raw = ByteArrayOutputStream()
        raw.write(MAGIC.toByteArray(Charsets.US_ASCII))
        raw.write(short(VERSION.toShort()))
        raw.write(pageBytes(page))
        raw.write(int(strokes.size))
        for (stroke in strokes) {
            raw.write(int(stroke.points.size))
            for (point in stroke.points) {
                raw.write(float(point.x))
                raw.write(float(point.y))
                raw.write(float(point.pressure))
            }
        }
        val body = raw.toByteArray()
        val crc = CRC32().apply { update(body) }
        val withChecksum = ByteArrayOutputStream().apply {
            write(body)
            write(int(crc.value.toInt()))
        }
        // Compressed: a page of handwriting is mostly repeated coordinates, and this is a file that gets copied about.
        // GZIP, not a bare deflate stream: a gzip stream carries its own length and checksum, so a file cut short is
        // caught twice over.
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(withChecksum.toByteArray()) }
        return out.toByteArray()
    }

    /** A page's strokes, or an empty list when the file isn't one this build wrote. */
    @Throws(IOException::class)
    fun decode(bytes: ByteArray, expectedPage: UUID? = null): List<InkStroke> {
        val plain = runCatching { GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() } }
            .getOrElse { throw IOException("not a drawing file") }
        if (plain.size < 26) throw IOException("truncated drawing file")
        val body = plain.copyOfRange(0, plain.size - 4)
        val expected = ByteBuffer.wrap(plain, plain.size - 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val actual = CRC32().apply { update(body) }.value.toInt()
        if (expected != actual) throw IOException("drawing file is damaged")
        val buffer = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { buffer.get(it) }.toString(Charsets.US_ASCII)
        if (magic != MAGIC) throw IOException("not a drawing file")
        val version = buffer.short.toInt()
        if (version > VERSION) throw IOException("drawing from a newer build")
        val page = ByteArray(16).also { buffer.get(it) }
        if (expectedPage != null && !page.contentEquals(pageBytes(expectedPage))) {
            throw IOException("drawing belongs to another page")
        }
        val strokes = mutableListOf<InkStroke>()
        val strokeCount = buffer.int
        if (strokeCount < 0 || strokeCount > 100_000) throw IOException("implausible stroke count")
        repeat(strokeCount) {
            val points = buffer.int
            if (points < 0 || points > 100_000 || buffer.remaining() < points * 12) throw IOException("truncated strokes")
            val list = ArrayList<InkPoint>(points)
            repeat(points) { list += InkPoint(buffer.float, buffer.float, buffer.float) }
            strokes += InkStroke(list)
        }
        return strokes
    }

    /** Whether a file is this build's, without decoding it. */
    fun looksLikeOurs(bytes: ByteArray): Boolean {
        val head = runCatching { GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readNBytes(4) } }.getOrNull()
            ?: return false
        return head.toString(Charsets.US_ASCII) == MAGIC
    }

    private fun pageBytes(page: UUID): ByteArray {
        val buffer = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
        buffer.putLong(page.mostSignificantBits)
        buffer.putLong(page.leastSignificantBits)
        return buffer.array()
    }

    private fun short(value: Short): ByteArray =
        ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value).array()

    private fun int(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    private fun float(value: Float): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array()
}
