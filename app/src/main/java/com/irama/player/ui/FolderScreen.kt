@file:OptIn(ExperimentalMaterial3Api::class)

package com.irama.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.irama.player.data.FolderNode
import com.irama.player.data.FolderPaths
import com.irama.player.data.Song
import com.irama.player.data.allSongs
import kotlin.random.Random

/** Aksi di penjelajah folder (disediakan oleh MainScreen). */
class FolderCallbacks(
    val onOpenFolder: (String) -> Unit,
    val onPlay: PlayAction,
    val onSongMore: (Song) -> Unit,
    val onFolderMore: (FolderNode) -> Unit,
    val onNewFolder: (parent: String) -> Unit,
    val onAddSongsHere: (FolderNode) -> Unit,
    val onReorder: (path: String, songs: List<Song>) -> Unit,
    val onMoveSongsInto: (songs: List<Song>, dest: String) -> Unit,
    val onMoveFolderInto: (node: FolderNode, dest: String) -> Unit,
)

private const val DIR = "d:"

/** Isi sebuah folder: subfolder di atas, lagu di bawahnya. Dipakai di tab Folder dan layar folder. */
@Composable
fun FolderContent(
    node: FolderNode,
    tree: Map<String, FolderNode>,
    currentId: String?,
    favoriteIds: Set<Long>,
    selected: Set<Long>,
    onSelectionChange: (Set<Long>) -> Unit,
    selectionEnabled: Boolean,
    cb: FolderCallbacks,
    bottomPadding: Dp,
) {
    val cs = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val selecting = selected.isNotEmpty()
    var local by remember(node.songs) { mutableStateOf(node.songs) }
    val reorder = rememberReorderState(
        listState = listState,
        canMove = { it is Long },
        canDropInto = { dragged, target ->
            target is String && target.startsWith(DIR) && when (dragged) {
                is Long -> true
                is String -> !FolderPaths.isInside(target.removePrefix(DIR), dragged.removePrefix(DIR))
                else -> false
            }
        },
        onMove = { from, to ->
            val f = local.indexOfFirst { it.id == from }
            val t = local.indexOfFirst { it.id == to }
            if (f >= 0 && t >= 0) local = local.toMutableList().apply { add(t, removeAt(f)) }
        }
    )
    fun toggle(id: Long) {
        onSelectionChange(if (id in selected) selected - id else selected + id)
    }
    val all = remember(node, tree) { node.allSongs(tree) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        item(key = "header") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (all.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth()) {
                        Button(onClick = { cb.onPlay(all, 0, false) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Putar Semua")
                        }
                        Spacer(Modifier.width(10.dp))
                        FilledTonalButton(
                            onClick = { cb.onPlay(all, Random.nextInt(all.size), true) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Acak")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { cb.onNewFolder(node.path) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Folder Baru", maxLines = 1)
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(onClick = { cb.onAddSongsHere(node) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Masukkan Lagu", maxLines = 1)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (selecting) "Ketuk lagu untuk menambah/mengurangi pilihan. Tekan lama lalu geser ke folder untuk memindahkan semua yang dipilih."
                    else "Tekan lama lalu geser lagu untuk mengatur urutan, atau jatuhkan ke atas folder untuk memasukkannya. Folder juga bisa digeser ke folder lain.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        }

        items(node.childPaths, key = { DIR + it }) { childPath ->
            val child = tree[childPath] ?: return@items
            val key = DIR + childPath
            val dragging = reorder.draggingKey == key
            val isTarget = reorder.dropTargetKey == key
            Row(
                modifier = (
                    if (dragging) {
                        Modifier
                            .zIndex(1f)
                            .graphicsLayer {
                                translationY = reorder.offsetOf(key)
                                shadowElevation = 16f
                            }
                            .background(cs.surfaceContainerHighest)
                    } else Modifier.animateItem()
                    )
                    .fillMaxWidth()
                    .background(if (isTarget) cs.primary.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { cb.onOpenFolder(childPath) }
                    .longPressDrag(
                        state = reorder,
                        key = key,
                        onLongPress = { cb.onFolderMore(child) },
                        onDragEnd = { target ->
                            if (target is String) cb.onMoveFolderInto(child, target.removePrefix(DIR))
                        }
                    )
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isTarget) cs.primary else cs.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isTarget) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (isTarget) cs.onPrimary else cs.primary
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        child.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (isTarget) "Lepas untuk memasukkan ke sini"
                        else buildString {
                            append("${child.totalSongs} lagu")
                            if (child.childPaths.isNotEmpty()) append(" • ${child.childPaths.size} folder")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isTarget) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = { cb.onFolderMore(child) }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Menu folder", tint = cs.onSurfaceVariant)
                }
            }
        }

        itemsIndexed(local, key = { _, s -> s.id }) { i, s ->
            val dragging = reorder.draggingKey == s.id
            SongRow(
                s,
                s.mediaId == currentId,
                onClick = { if (selecting) toggle(s.id) else cb.onPlay(local, i, false) },
                onMore = { cb.onSongMore(s) },
                isFavorite = s.id in favoriteIds,
                selected = if (selecting) s.id in selected else null,
                onLongClick = null,
                modifier = if (dragging) {
                    Modifier
                        .zIndex(1f)
                        .graphicsLayer {
                            translationY = reorder.offsetOf(s.id)
                            shadowElevation = 16f
                        }
                        .background(cs.surfaceContainerHighest)
                } else Modifier.animateItem(),
                gestureModifier = Modifier.longPressDrag(
                    state = reorder,
                    key = s.id,
                    onLongPress = { if (selectionEnabled) toggle(s.id) else cb.onSongMore(s) },
                    onDragEnd = { target ->
                        if (target is String) {
                            val songs = if (s.id in selected) local.filter { it.id in selected } else listOf(s)
                            cb.onMoveSongsInto(songs, target.removePrefix(DIR))
                            onSelectionChange(emptySet())
                        } else if (local.map { it.id } != node.songs.map { it.id }) {
                            cb.onReorder(node.path, local)
                        }
                    }
                ),
            )
        }

        if (node.childPaths.isEmpty() && local.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Folder ini masih kosong. Ketuk \"Masukkan Lagu\" untuk mengisinya.",
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }
    }
}

/** Layar sebuah folder (dibuka dari tab Folder). */
@Composable
fun FolderScreen(
    node: FolderNode,
    tree: Map<String, FolderNode>,
    state: PlaybackState,
    favoriteIds: Set<Long>,
    selected: Set<Long>,
    onSelectionChange: (Set<Long>) -> Unit,
    onBack: () -> Unit,
    cb: FolderCallbacks,
    onBulkAddToPlaylist: (List<Song>) -> Unit,
    onBulkMove: (List<Song>) -> Unit,
    onBulkDelete: (List<Song>) -> Unit,
    miniPlayer: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Scaffold(
        containerColor = cs.background,
        topBar = {
            if (selected.isNotEmpty()) {
                val chosen = node.songs.filter { it.id in selected }
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { onSelectionChange(emptySet()) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Batal pilih")
                        }
                    },
                    title = { Text("${selected.size} dipilih") },
                    actions = {
                        IconButton(onClick = {
                            onSelectionChange(
                                if (selected.size == node.songs.size) emptySet() else node.songs.mapTo(HashSet()) { it.id }
                            )
                        }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Pilih semua")
                        }
                        IconButton(onClick = {
                            onBulkAddToPlaylist(chosen)
                            onSelectionChange(emptySet())
                        }) {
                            Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Tambah ke playlist")
                        }
                        IconButton(onClick = {
                            onBulkMove(chosen)
                            onSelectionChange(emptySet())
                        }) {
                            Icon(Icons.Rounded.DriveFileMove, contentDescription = "Pindah ke folder")
                        }
                        IconButton(onClick = {
                            onBulkDelete(chosen)
                            onSelectionChange(emptySet())
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Hapus", tint = cs.error)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surfaceContainerHigh)
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                        }
                    },
                    title = {
                        Column {
                            Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                node.path.ifEmpty { FolderPaths.ROOT_NAME },
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { cb.onFolderMore(node) }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Menu folder")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background)
                )
            }
        },
        bottomBar = miniPlayer,
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            FolderContent(
                node = node,
                tree = tree,
                currentId = state.mediaId,
                favoriteIds = favoriteIds,
                selected = selected,
                onSelectionChange = onSelectionChange,
                selectionEnabled = true,
                cb = cb,
                bottomPadding = 16.dp,
            )
        }
    }
}
