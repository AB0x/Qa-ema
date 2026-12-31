package com.ab0x.qaema.core

/**
 * Where a dragged row belongs. [rest] is every other row in order, [anchor] is one of them whose top would be at [anchorY] if the dragged row
 * were not there, and [top] is the dragged row's top. Rows that were never on the screen count as average height.
 */
fun placeOf(top: Float, rest: List<String>, heights: Map<String, Int>, anchor: String, anchorY: Float): Int? {
    val a = rest.indexOf(anchor); if (a < 0 || heights.isEmpty()) return null
    val usual = heights.values.average().toFloat(); fun h(i: Int) = heights[rest[i]]?.toFloat() ?: usual
    var y = anchorY; for (i in 0 until a) y -= h(i)
    var k = 0; for (i in rest.indices) { if (top <= y + h(i) / 2) break; k++; y += h(i) }
    return k
}
