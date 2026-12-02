package com.irama.player.ui

import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Geser-untuk-mengurutkan (drag & drop) di LazyColumn. Item dikenali lewat `key` LazyColumn,
 * jadi item header (bukan lagu) tidak ikut tergeser.
 */
class ReorderState internal constructor(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val canMove: (Any) -> Boolean,
    private val onMove: (from: Any, to: Any) -> Unit,
) {
    var draggingKey by mutableStateOf<Any?>(null)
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
        initialOffset = info.offset
        delta = 0f
    }

    internal fun drag(dy: Float) {
        if (draggingKey == null) return
        delta += dy
        val item = draggingInfo ?: return
        val start = initialOffset + delta
        val end = start + item.size
        val middle = (start + end) / 2f
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != item.key && canMove(it.key) && middle.toInt() in it.offset..(it.offset + it.size)
        }
        if (target != null) {
            // Jaga supaya daftar tidak melompat kalau item paling atas ikut berpindah
            if (item.index == listState.firstVisibleItemIndex || target.index == listState.firstVisibleItemIndex) {
                val first = listState.firstVisibleItemIndex
                val firstOffset = listState.firstVisibleItemScrollOffset
                scope.launch { listState.scrollToItem(first, firstOffset) }
            }
            onMove(item.key, target.key)
        } else {
            val vpStart = listState.layoutInfo.viewportStartOffset
            val vpEnd = listState.layoutInfo.viewportEndOffset
            val over = when {
                delta > 0 -> (end - vpEnd).coerceAtLeast(0f)
                delta < 0 -> (start - vpStart).coerceAtMost(0f)
                else -> 0f
            }
            if (over != 0f) scrollChannel.trySend(over)
        }
    }

    internal fun end() {
        draggingKey = null
        delta = 0f
        initialOffset = 0
    }
}

@Composable
fun rememberReorderState(
    listState: LazyListState,
    canMove: (Any) -> Boolean,
    onMove: (from: Any, to: Any) -> Unit,
): ReorderState {
    val scope = rememberCoroutineScope()
    val currentCanMove by rememberUpdatedState(canMove)
    val currentOnMove by rememberUpdatedState(onMove)
    val state = remember(listState) {
        ReorderState(listState, scope, { currentCanMove(it) }, { a, b -> currentOnMove(a, b) })
    }
    LaunchedEffect(state) {
        for (diff in state.scrollChannel) listState.scrollBy(diff)
    }
    return state
}

/** Pegangan ☰ untuk menggeser item. [onDragEnd] dipanggil saat jari dilepas. */
@Composable
fun DragHandle(state: ReorderState, key: Any, onDragEnd: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        Modifier
            .size(44.dp)
            .pointerInput(key) {
                detectDragGestures(
                    onDragStart = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        state.start(key)
                    },
                    onDragEnd = {
                        state.end()
                        currentOnDragEnd()
                    },
                    onDragCancel = {
                        state.end()
                        currentOnDragEnd()
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        state.drag(amount.y)
                    }
                )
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
