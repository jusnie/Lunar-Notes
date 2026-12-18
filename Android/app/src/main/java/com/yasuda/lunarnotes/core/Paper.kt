package com.yasuda.lunarnotes.core

/**
 * The paper a page is written on: its template and its colour. Both are the iPad's, by the same names, so a notebook
 * saved there opens here on the paper it was written on.
 */
object Paper {
    /** The templates the iPad offers, in its order, and the group it puts each in. */
    val templates: List<String> = listOf(
        "blank", "narrowRuled", "wideRuled", "grid", "dotted", "cornell", "music",
        "engineering", "isometric", "checklist", "penmanship", "dayPlanner", "weekPlanner", "storyboard",
    )

    val templateNames: Map<String, String> = mapOf(
        "blank" to "Blank", "narrowRuled" to "Narrow Ruled", "wideRuled" to "Wide Ruled", "grid" to "Grid",
        "dotted" to "Dotted", "cornell" to "Cornell", "music" to "Music Staff", "engineering" to "Engineering",
        "isometric" to "Isometric", "checklist" to "Checklist", "penmanship" to "Penmanship",
        "dayPlanner" to "Day Planner", "weekPlanner" to "Week Planner", "storyboard" to "Storyboard",
    )

    /** Each colour's paper, as the iPad draws it: a light tint for the page and its ruling's ink. */
    data class Sheet(val paper: Int, val rule: Int, val isDark: Boolean)

    fun sheet(color: String): Sheet = when (color) {
        "ivory" -> Sheet(0xFFFDF9EC.toInt(), 0xFF9AA2B1.toInt(), false)
        "yellow" -> Sheet(0xFFFFF8C3.toInt(), 0xFF9AA2B1.toInt(), false)
        "kraft" -> Sheet(0xFFD9C49F.toInt(), 0xFF8A7451.toInt(), false)
        "sage" -> Sheet(0xFFDDE5D7.toInt(), 0xFF8E9B93.toInt(), false)
        "blush" -> Sheet(0xFFF6E4E0.toInt(), 0xFF9E8A8A.toInt(), false)
        "gray" -> Sheet(0xFFECEDEF.toInt(), 0xFFA5ABB5.toInt(), false)
        "charcoal" -> Sheet(0xFF2A2B2F.toInt(), 0xFF565B66.toInt(), true)
        "chalkboard" -> Sheet(0xFF2B3E36.toInt(), 0xFF5C7468.toInt(), true)
        else -> Sheet(0xFFFFFFFF.toInt(), 0xFFB4BAC5.toInt(), false)
    }

    /** Point sizes the iPad offers, in its units (a point is a point on a page, whatever the device's density). */
    val sizes: Map<String, Pair<Double, Double>> = mapOf(
        "letter" to (612.0 to 792.0),
        "a4" to (595.28 to 841.89),
        "a5" to (419.53 to 595.28),
        "widescreen" to (960.0 to 540.0),
    )

    fun sizeName(key: String): String = when (key) {
        "a4" -> "A4"
        "a5" -> "A5"
        "widescreen" -> "Widescreen"
        else -> "US Letter"
    }

    /** The ruling's spacing, in page points, by template. */
    fun spacing(template: String): Double = when (template) {
        "wideRuled" -> 34.0
        "grid" -> 24.0
        "dotted" -> 24.0
        "engineering" -> 24.0
        "isometric" -> 24.0
        "music" -> 12.0
        "checklist" -> 34.0
        else -> 24.0
    }
}
