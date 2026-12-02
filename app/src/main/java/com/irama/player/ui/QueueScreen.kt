@file:OptIn(ExperimentalMaterial3Api::class)

package com.irama.player.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** Antrean lagu: geser ☰ untuk mengubah urutan, × untuk mengeluarkan, ketuk untuk memutar. */
@Composable
fun QueueScreen(
    queue: List<QueueEntry>,
    currentIndex: Int,
    onBack: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearUpcoming: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    // Salinan lokal supaya geseran terasa langsung; disinkronkan lagi setelah selesai
    var local by remember { mutableStateOf(queue) }
    val reorder = rememberReorderState(
        listState = listState,
        canMove = { it is String },
        onMove = { from, to ->
            val f = local.indexOfFirst { it.key == from }
            val t = local.indexOfFirst { it.key == to }
            if (f >= 0 && t >= 0) local = local.toMutableList().apply { add(t, removeAt(f)) }
        }
    )
    LaunchedEffect(queue) {
        if (reorder.draggingKey == null) local = queue
    }
    LaunchedEffect(Unit) {
        if (currentIndex > 0) listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
    }
    val currentKey = queue.getOrNull(currentIndex)?.key

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Antrean")
                        Text(
                            "${queue.size} lagu",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    if (currentIndex in 0 until queue.size - 1) {
                        TextButton(onClick = onClearUpcoming) { Text("Kosongkan berikutnya") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background)
            )
        }
    ) content@{ padding ->
        if (queue.isEmpty()) {
            Text(
                "Antrean kosong. Putar lagu dulu, atau pilih \"Tambah ke antrean\" dari menu lagu.",
                color = cs.onSurfaceVariant,
                modifier = Modifier
                    .padding(padding)
                    .padding(24.dp)
            )
            return@content
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item(key = 0) {
                Text(
                    "Geser ☰ untuk mengatur urutan",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            items(local, key = { it.key }) { entry ->
                val dragging = reorder.draggingKey == entry.key
                val isCurrent = entry.key == currentKey
                Row(
                    modifier = (
                        if (dragging) {
                            Modifier
                                .zIndex(1f)
                                .graphicsLayer {
                                    translationY = reorder.offsetOf(entry.key)
                                    shadowElevation = 16f
                                }
                                .background(cs.surfaceContainerHighest)
                        } else Modifier.animateItem()
                        )
                        .fillMaxWidth()
                        .clickable {
                            val realIndex = queue.indexOfFirst { it.key == entry.key }
                            if (realIndex >= 0) onPlayIndex(realIndex)
                        }
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArt(Uri.parse(entry.mediaId), Modifier.size(46.dp), corner = 8.dp, iconSize = 18.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isCurrent) cs.primary else cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (isCurrent) "Sedang diputar • ${entry.artist}" else entry.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isCurrent) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = cs.primary)
                    } else {
                        IconButton(onClick = {
                            val realIndex = queue.indexOfFirst { it.key == entry.key }
                            if (realIndex >= 0) onRemove(realIndex)
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Keluarkan dari antrean", tint = cs.onSurfaceVariant)
                        }
                    }
                    DragHandle(reorder, entry.key) {
                        // Terapkan perpindahan ke pemutar: posisi asli → posisi baru
                        val from = queue.indexOfFirst { it.key == entry.key }
                        val to = local.indexOfFirst { it.key == entry.key }
                        if (from >= 0 && to >= 0 && from != to) onMove(from, to)
                    }
                }
            }
        }
    }
}
