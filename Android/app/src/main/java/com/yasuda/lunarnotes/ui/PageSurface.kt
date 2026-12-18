package com.yasuda.lunarnotes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as OutlineStroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.yasuda.lunarnotes.core.Paper
import kotlin.math.ceil
import kotlin.math.floor

/** One stroke of ink: where it went, and how wide it was at each point. */
data class Stroke(val points: List<Offset>, val widths: List<Float>) {
    fun path(): Path = Path().also { path ->
        points.forEachIndexed { index, point ->
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
    }
}

/**
 * A page of paper under a sheet of ink, drawn both by hand.
 *
 * Stylus and finger both write, as they do on the iPad. The stylus carries pressure, which narrows the line as the tip
 * lifts; a finger draws at one width. Whatever it isn't yet sure of is drawn live and committed when the drag ends.
 */
@Composable
fun PageSurface(
    template: String,
    paperColor: String,
    pageWidth: Double,
    pageHeight: Double,
    ink: List<Stroke>,
    /** False in reading mode: the page is drawn and nothing is written on it. */
    writing: Boolean = true,
    onStrokesChanged: (List<Stroke>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheet = Paper.sheet(paperColor)
    val live = remember { mutableStateListOf<Stroke>() }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    // A page is drawn in its own points, scaled to whatever the screen gives it, so a stroke written at one size reads
    // the same at another and a page keeps its proportions in split screen.
    fun scale(size: IntSize): Float = if (pageWidth <= 0.0) 1f else (size.width / pageWidth).toFloat()

    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            canvasSize = IntSize(size.width.toInt(), size.height.toInt())
            drawPaper(template, sheet, pageWidth, pageHeight, size.width.toFloat(), size.height.toFloat())
            val factor = scale(IntSize(size.width.toInt(), size.height.toInt()))
            for (stroke in ink) drawStroke(stroke, factor, sheet.isDark)
            for (stroke in live) drawStroke(stroke, factor, sheet.isDark)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(writing, template, paperColor, pageWidth, pageHeight) {
                // In reading mode the page takes no pointer at all, so a hand resting on it draws nothing and a swipe
                // still turns the page.
                if (!writing) return@pointerInput
                detectDragGestures(
                    onDragStart = { start ->
                        val factor = scale(canvasSize)
                        live.clear()
                        live.add(Stroke(listOf(start / factor), listOf(2.2f)))
                    },
                    onDrag = { change, _ ->
                        val factor = scale(canvasSize)
                        val current = live.lastOrNull() ?: return@detectDragGestures
                        val width = if (change.type == PointerType.Stylus) {
                            (1.2f + 2.4f * change.pressure.coerceIn(0.15f, 1f))
                        } else {
                            2.2f
                        }
                        live[live.lastIndex] = current.copy(
                            points = current.points + change.position / factor,
                            widths = current.widths + width,
                        )
                        change.consume()
                    },
                    onDragEnd = {
                        val finished = live.toList()
                        live.clear()
                        if (finished.isNotEmpty()) onStrokesChanged(ink + finished)
                    },
                    onDragCancel = { live.clear() },
                )
            },
    )
}

/** The paper: its tint, then its ruling in the ink the iPad rules it with. */
private fun DrawScope.drawPaper(
    template: String,
    sheet: Paper.Sheet,
    pageWidth: Double,
    pageHeight: Double,
    width: Float,
    height: Float,
) {
    drawRect(Color(sheet.paper))
    val scaleX = (width / pageWidth).toFloat()
    val scaleY = (height / pageHeight).toFloat()
    val rule = Color(sheet.rule)
    val spacing = Paper.spacing(template).toFloat()
    val lineWidth = (1f * scaleX).coerceAtLeast(0.7f)

    fun horizontalLines(fromTop: Float = 0f) {
        var y = fromTop
        // A rule every `spacing` points, worked out in page points so the ruling doesn't crawl as the page is zoomed.
        while (y < pageHeight) {
            val at = (y * scaleY)
            drawLine(rule, Offset(0f, at), Offset(width, at), lineWidth)
            y += spacing
        }
    }

    when (template) {
        "narrowRuled", "wideRuled", "penmanship", "checklist" -> {
            // Ruled paper starts a little below the top edge, as a bound page does.
            var y = spacing
            while (y < pageHeight - spacing) {
                val at = y * scaleY
                drawLine(rule, Offset(0f, at), Offset(width, at), lineWidth)
                y += if (template == "wideRuled") spacing * 1.4f else spacing
            }
            if (template == "penmanship") {
                // A dashed midline between the rules, which a pen's nib follows.
                var mid = spacing * 1.5f
                while (mid < pageHeight - spacing) {
                    drawDashed(rule, mid * scaleY, width)
                    mid += spacing
                }
            }
            if (template == "checklist") {
                // A box at the left of every line.
                var top = spacing
                while (top < pageHeight - spacing) {
                    val y = top * scaleY
                    drawRect(
                        rule,
                        topLeft = Offset(18f * scaleX, y + 5f * scaleY),
                        size = androidx.compose.ui.geometry.Size(13f * scaleX, 13f * scaleY),
                        style = OutlineStroke(width = lineWidth),
                    )
                    top += spacing
                }
            }
        }
        "grid", "engineering", "isometric" -> {
            horizontalLines()
            var x = spacing
            while (x < pageWidth) {
                val at = x * scaleX
                drawLine(rule, Offset(at, 0f), Offset(at, height), lineWidth)
                x += spacing
            }
            if (template == "engineering") {
                // Every fifth line heavier, as an engineering pad's.
                var x5 = spacing * 5
                while (x5 < pageWidth) {
                    drawLine(rule, Offset(x5 * scaleX, 0f), Offset(x5 * scaleX, height), lineWidth * 1.8f)
                    x5 += spacing * 5
                }
            }
            if (template == "isometric") {
                // The same grid turned, which is what makes it isometric rather than square.
                var k = -pageHeight.toFloat()
                while (k < pageWidth) {
                    drawLine(
                        rule.copy(alpha = 0.45f),
                        Offset(k * scaleX, 0f),
                        Offset((k + pageHeight.toFloat()) * scaleX, height),
                        lineWidth,
                    )
                    k += spacing
                }
            }
        }
        "dotted" -> {
            var y = spacing
            while (y < pageHeight) {
                var x = spacing
                while (x < pageWidth) {
                    drawCircle(rule, radius = (1.1f * scaleX).coerceAtLeast(0.8f), center = Offset(x * scaleX, y * scaleY))
                    x += spacing
                }
                y += spacing
            }
        }
        "cornell" -> {
            var y = spacing
            while (y < pageHeight) {
                drawLine(rule, Offset(0f, y * scaleY), Offset(width, y * scaleY), lineWidth)
                y += spacing
            }
            // The cue column and the summary band, which are what make it Cornell rather than ruled.
            drawLine(rule, Offset(2f * spacing * scaleX, 0f), Offset(2f * spacing * scaleX, height), lineWidth * 1.6f)
            drawLine(rule, Offset(0f, height - 8f * spacing * scaleY), Offset(width, height - 8f * spacing * scaleY), lineWidth * 1.6f)
        }
        "music" -> {
            // Staffs of five lines, a gap between them.
            val staffLine = spacing
            var staffTop = spacing * 2
            while (staffTop + staffLine * 4 < pageHeight) {
                for (line in 0..4) {
                    val at = (staffTop + line * staffLine) * scaleY
                    drawLine(rule, Offset(0f, at), Offset(width, at), lineWidth)
                }
                staffTop += staffLine * 8
            }
        }
        "dayPlanner" -> {
            horizontalLines(spacing)
            drawLine(rule, Offset(width * 0.62f, 0f), Offset(width * 0.62f, height), lineWidth * 1.4f)
        }
        "weekPlanner" -> {
            for (column in 1..6) {
                val at = width * column / 7f
                drawLine(rule, Offset(at, 0f), Offset(at, height), lineWidth * 1.2f)
            }
            horizontalLines(spacing)
        }
        "storyboard" -> {
            // A frame per panel, three down and two across, with a caption rule under each.
            val frames = 6
            val columns = 2
            val rows = ceil(frames / columns.toDouble()).toInt()
            val gap = spacing
            val w = (pageWidth.toFloat() - gap * (columns + 1)) / columns
            val h = (pageHeight.toFloat() - gap * (rows + 1)) / rows
            for (index in 0 until frames) {
                val cx = index % columns
                val cy = index / columns
                val left = (gap + cx * (w + gap)) * scaleX
                val top = (gap + cy * (h + gap)) * scaleY
                drawRect(
                    rule,
                    topLeft = Offset(left, top),
                    size = androidx.compose.ui.geometry.Size(w * scaleX, h * scaleY),
                    style = OutlineStroke(width = lineWidth * 1.4f),
                )
                val caption = top + (h - gap) * scaleY
                drawLine(rule, Offset(left, caption), Offset(left + w * scaleX, caption), lineWidth)
            }
        }
        else -> Unit // Blank, and anything this build doesn't know, is paper alone.
    }
}

private fun DrawScope.drawDashed(color: Color, y: Float, width: Float) {
    var x = 0f
    val dash = 6f
    val stride = 14f
    while (x < width) {
        drawLine(color, Offset(x, y), Offset((x + dash).coerceAtMost(width), y), 1f)
        x += stride
    }
}

private fun DrawScope.drawStroke(stroke: Stroke, scale: Float, dark: Boolean) {
    val ink = if (dark) Color(0xFFF2F2F0) else Color(0xFF1B2230)
    if (stroke.points.size == 1) {
        val point = stroke.points.first() * scale
        drawCircle(ink, radius = (stroke.widths.firstOrNull() ?: 2.2f) * scale / 2f, center = point)
        return
    }
    // Each segment is its own line, at the width the pen had there, so pressure reads as a change along the stroke.
    for (index in 1 until stroke.points.size) {
        val from = stroke.points[index - 1] * scale
        val to = stroke.points[index] * scale
        val width = ((stroke.widths.getOrNull(index) ?: 2.2f) * scale).coerceAtLeast(0.5f)
        drawLine(ink, from, to, width, cap = StrokeCap.Round)
    }
}

private operator fun Offset.div(scale: Float): Offset = Offset(x / scale, y / scale)
private operator fun Offset.times(scale: Float): Offset = Offset(x * scale, y * scale)

/** Rounds a page's points to whole pixels only where it matters, so a rule is never drawn twice on one pixel. */
internal fun snapped(value: Float): Float = floor(value) + if (value - floor(value) >= 0.5f) 1f else 0f

internal fun rowsFitting(height: Double, spacing: Double): Int = floor(height / spacing).toInt()
