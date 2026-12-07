package com.irama.player.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Geser-untuk-mengurutkan (drag & drop) di LazyColumn. Item dikenali lewat `key` LazyColumn.
 * Selain menukar urutan, item juga bisa "dijatuhkan" ke item lain (misalnya lagu ke folder).
 */
class ReorderState internal constructor(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val canMove: (Any) -> Boolean,
    private val canDropInto: (dragged: Any, target: Any) -> Boolean,
    private val onMove: (from: Any, to: Any) -> Unit,
) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    /** Item yang sedang "dituju" untuk dijatuhi (misalnya folder), atau null. */
    var dropTargetKey by mutableStateOf<Any?>(null)
        private set

    private var initialOffset by mutableIntStateOf(0)
    private var delta by mutableFloatStateOf(0f)
    internal val scrollChannel = Channel<Float>(Channel.CONFLATED)

    private val draggingInfo: LazyListItemInfo?
        get() = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingKey }

    /** Geseran vertikal (px) untuk item yang sedang di-drag; 0 untuk item lain. */
    fun offsetOf(key: Any): Float {
        if (key != draggingKey) return 0f
        val info = draggingInfo ?: return 0f
        return initialOffset + delta - info.offset
    }

    internal fun start(key: Any) {
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        draggingKey = key
        dropTargetKey = null
        initialOffset = info.offset
        delta = 0f
    }

    internal fun drag(dy: Float) {
        val key = draggingKey ?: return
        delta += dy
        val item = draggingInfo ?: return
        val start = initialOffset + delta
        val end = start + item.size
        val middle = ((start + end) / 2f).toInt()
        val hovered = listState.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != key && middle in it.offset..(it.offset + it.size)
        }

        if (hovered != null && canDropInto(key, hovered.key)) {
            dropTargetKey = hovered.key
        } else {
            dropTargetKey = null
            if (hovered != null && canMove(key) && canMove(hovered.key)) {
                // Jaga supaya daftar tidak melompat kalau item paling atas ikut berpindah
                if (item.index == listState.firstVisibleItemIndex || hovered.index == listState.firstVisibleItemIndex) {
                    val first = listState.firstVisibleItemIndex
                    val firstOffset = listState.firstVisibleItemScrollOffset
                    scope.launch { listState.scrollToItem(first, firstOffset) }
                }
                onMove(key, hovered.key)
            }
        }

        // Gulir otomatis saat item dibawa ke tepi atas/bawah layar
        val vpStart = listState.layoutInfo.viewportStartOffset
        val vpEnd = listState.layoutInfo.viewportEndOffset
        val over = when {
            dy > 0 && end > vpEnd -> end - vpEnd
            dy < 0 && start < vpStart -> start - vpStart
            else -> 0f
        }
        if (over != 0f) scrollChannel.trySend(over)
    }

    internal fun end() {
        draggingKey = null
        dropTargetKey = null
        delta = 0f
        initialOffset = 0
    }
}

@Composable
fun rememberReorderState(
    listState: LazyListState,
    canMove: (Any) -> Boolean,
    canDropInto: (dragged: Any, target: Any) -> Boolean = { _, _ -> false },
    onMove: (from: Any, to: Any) -> Unit,
): ReorderState {
    val scope = rememberCoroutineScope()
    val currentCanMove by rememberUpdatedState(canMove)
    val currentCanDrop by rememberUpdatedState(canDropInto)
    val currentOnMove by rememberUpdatedState(onMove)
    val state = remember(listState) {
        ReorderState(
            listState,
            scope,
            { currentCanMove(it) },
            { a, b -> currentCanDrop(a, b) },
            { a, b -> currentOnMove(a, b) }
        )
    }
    LaunchedEffect(state) {
        for (diff in state.scrollChannel) listState.scrollBy(diff)
    }
    return state
}

/** Menyimpan posisi item di layar, supaya geseran jari dihitung dalam koordinat layar. */
private class CoordsHolder {
    var coords: LayoutCoordinates? = null

    /** Posisi Y jari di layar (bukan relatif item yang ikut bergeser). */
    fun rootY(local: Offset): Float {
        val c = coords
        return if (c != null && c.isAttached) c.localToRoot(local).y else local.y
    }
}

/**
 * Tekan lama lalu geser. Kalau ditekan lama tanpa digeser, [onLongPress] yang dipanggil.
 * Pasang SETELAH `clickable` di rantai Modifier supaya ketukan tidak ikut terpicu.
 */
@Composable
fun Modifier.longPressDrag(
    state: ReorderState,
    key: Any,
    enabled: Boolean = true,
    onLongPress: () -> Unit,
    onDragEnd: (dropTarget: Any?) -> Unit,
): Modifier {
    val haptic = LocalHapticFeedback.current
    val currentLongPress by rememberUpdatedState(onLongPress)
    val currentDragEnd by rememberUpdatedState(onDragEnd)
    val slop = with(LocalDensity.current) { 10.dp.toPx() }
    val holder = remember { CoordsHolder() }
    if (!enabled) return this
    return this
        .onGloballyPositioned { holder.coords = it }
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                state.start(key)
                var lastY = holder.rootY(longPress.position)
                var moved = 0f
                var dragging = false
                var finished = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == longPress.id } ?: break
                        if (change.changedToUpIgnoreConsumed()) {
                            change.consume() // supaya tidak dianggap ketukan
                            break
                        }
                        val y = holder.rootY(change.position)
                        val dy = y - lastY
                        lastY = y
                        if (dy != 0f) {
                            moved += abs(dy)
                            if (moved > slop) dragging = true
                            state.drag(dy)
                        }
                        change.consume()
                    }
                    finished = true
                } finally {
                    val target = state.dropTargetKey
                    state.end()
                    if (finished) {
                        if (dragging) currentDragEnd(target) else currentLongPress()
                    }
                }
            }
        }
}

/** Pegangan ☰ untuk menggeser item (langsung geser, tanpa tekan lama). */
@Composable
fun DragHandle(state: ReorderState, key: Any, onDragEnd: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val holder = remember { CoordsHolder() }
    Box(
        Modifier
            .size(44.dp)
            .onGloballyPositioned { holder.coords = it }
            .pointerInput(key) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    state.start(key)
                    var lastY = holder.rootY(down.position)
                    var finished = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                break
                            }
                            val y = holder.rootY(change.position)
                            val dy = y - lastY
                            lastY = y
                            if (dy != 0f) state.drag(dy)
                            change.consume()
                        }
                        finished = true
                    } finally {
                        state.end()
                        if (finished) currentOnDragEnd()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.DragHandle,
            contentDescription = "Geser untuk memindah",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
