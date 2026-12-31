package com.ab0x.qaema.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ab0x.qaema.core.placeOf
import kotlin.math.abs

/** Moves one row of a list with the finger. The new [order] is only shown while dragging and is written to the list once, on release. */
class Dragger(private val scroll: LazyListState, private val edge: Float, private val real: () -> List<String>, private val commit: (id: String, after: String?, before: String?) -> Unit) {
    var id by mutableStateOf<String?>(null); private set
    var order by mutableStateOf<List<String>>(emptyList()); private set
    private var top by mutableFloatStateOf(0f); private var moved = 0f
    private val heights = HashMap<String, Int>(); private var anchor = ""; private var anchorY = 0f

    private fun row(k: String): LazyListItemInfo? = scroll.layoutInfo.visibleItemsInfo.find { it.key == k }
    /** How far the held row is drawn from its place in the list, so that it stays under the finger. */
    fun lift(): Float { val k = id ?: return 0f; return row(k)?.let { top - it.offset } ?: 0f }

    /** The movable row at this height of the list's own area. */
    fun rowAt(y: Float): String? { val i = scroll.layoutInfo; val at = y + i.viewportStartOffset; val k = i.visibleItemsInfo.find { at >= it.offset && at < it.offset + it.size }?.key as? String; return k?.takeIf { it in real() } }

    fun grab(k: String): Boolean { order = real(); val r = row(k) ?: return false; heights.clear(); moved = 0f; top = r.offset.toFloat(); id = k; measure(); return true }
    fun by(dy: Float) { if (id == null) return; top += dy; moved += dy; settle() }
    fun drop() { val k = id ?: return; follow(); val at = order.indexOf(k); if (at >= 0 && order != real()) commit(k, order.getOrNull(at - 1), order.getOrNull(at + 1)); id = null }

    /** The other person may add, tick or delete while a row is held. */
    private fun follow() { val now = real(); if (order.size != now.size || !now.containsAll(order)) order = order.filter { it in now } + now.filter { it !in order } }

    /** Learns from the rows on the screen, but only when they already show the current order. Otherwise the last measurement still holds. */
    private fun measure() {
        val k = id ?: return; val seen = scroll.layoutInfo.visibleItemsInfo.filter { it.key in order }; val keys = seen.map { it.key as String }; val from = order.indexOf(keys.firstOrNull() ?: return)
        if (from + keys.size > order.size || order.subList(from, from + keys.size) != keys) return
        seen.forEach { heights[it.key as String] = it.size }
        val other = seen.firstOrNull { it.key != k } ?: return; anchor = other.key as String
        anchorY = other.offset.toFloat() - if (order.indexOf(k) < order.indexOf(anchor)) heights[k] ?: 0 else 0
    }
    private fun settle() {
        val k = id ?: return; follow(); if (k !in order) { id = null; return }; measure()
        val rest = order - k; val at = placeOf(top, rest, heights, anchor, anchorY) ?: return
        val new = rest.toMutableList().apply { add(at, k) }; if (new != order) order = new
    }

    /** Called every frame while a row is held: near the top or bottom edge the list scrolls, faster the closer it gets. */
    fun pull(seconds: Float) {
        val k = id ?: return; val i = scroll.layoutInfo; val h = heights[k] ?: return; val over = top + h - (i.viewportEndOffset - edge); val under = i.viewportStartOffset + edge - top
        val push = when { moved < 0 && under > 0 -> -under; moved > 0 && over > 0 -> { val last = row(order.last()); if (last != null && last.offset + last.size <= i.viewportEndOffset) 0f else over } else -> 0f }
        if (push == 0f) return
        // Moved directly. A normal animated scroll would be cancelled as soon as anything else touches the scroll position.
        val went = scroll.dispatchRawDelta(push.coerceIn(-edge, edge) * 11 * seconds); if (abs(went) > 0f) settle()
    }
}

/** The width at the end of each row that holds the grip. */
val GRIP = 48.dp

/**
 * Picks rows up by the grip at once, or by holding anywhere on them, and follows the finger. This belongs to the list and not to the rows,
 * because a list takes rows apart and reuses them while it scrolls, which would cut the drag short.
 */
fun Modifier.dragRows(drag: Dragger, picked: () -> Unit) = pointerInput(drag) {
    awaitEachGesture {
        val down = awaitFirstDown(false, PointerEventPass.Initial); val row = drag.rowAt(down.position.y) ?: return@awaitEachGesture
        val grip = GRIP.toPx().let { if (layoutDirection == LayoutDirection.Rtl) down.position.x < it else down.position.x > size.width - it }; val slop = viewConfiguration.touchSlop
        /** Waits for the finger to move. False if it was lifted first. */
        suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.moves(): Boolean { while (true) { val c = awaitPointerEvent(PointerEventPass.Initial).changes.find { it.id == down.id }; if (c == null || !c.pressed) return false; if ((c.position - down.position).getDistance() > slop) return true } }
        if (grip) { if (!moves()) return@awaitEachGesture } else if (withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { moves() } != null) return@awaitEachGesture
        if (!drag.grab(row)) return@awaitEachGesture; picked()
        try {
            if (grip) currentEvent.changes.forEach { if (it.id == down.id) { drag.by(it.position.y - down.position.y); it.consume() } }
            while (true) { val c = awaitPointerEvent(PointerEventPass.Initial).changes.find { it.id == down.id } ?: break; val dy = c.positionChange().y; c.consume(); if (!c.pressed) break; drag.by(dy) }
        } finally { drag.drop() }
    }
}
