@file:OptIn(ExperimentalMaterial3Api::class)

package com.irama.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.irama.player.data.FolderNode
import com.irama.player.data.FolderPaths
import com.irama.player.data.MediaFiles
import com.irama.player.data.allSongs
import com.irama.player.data.MediaOps
import com.irama.player.data.NamedGroup
import com.irama.player.data.Song
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random

/** Dialog / menu yang sedang tampil di layar utama. */
sealed interface LibDialog {
    data class SongMenu(val song: Song, val playlist: PlaylistView? = null) : LibDialog
    data class FolderMenu(val node: FolderNode) : LibDialog
    data class PlaylistMenu(val playlist: PlaylistView) : LibDialog
    data class RenameSong(val song: Song) : LibDialog
    /** Pilih folder tujuan untuk lagu-lagu. */
    data class MoveTo(val songs: List<Song>) : LibDialog
    /** Pilih folder tujuan untuk memindahkan sebuah folder. */
    data class MoveFolder(val node: FolderNode) : LibDialog
    /** Buat folder di dalam [parent]; kalau [songs] diisi, lagu itu langsung dipindah ke folder baru. */
    data class NewFolder(val parent: String, val songs: List<Song>? = null) : LibDialog
    data class RenameFolder(val node: FolderNode) : LibDialog
    data class DeleteFolder(val node: FolderNode) : LibDialog
    data object NeedAllFiles : LibDialog
    data class DeleteSongs(val songs: List<Song>) : LibDialog
    data class AddToPlaylist(val songs: List<Song>) : LibDialog
    data class NewPlaylist(val songs: List<Song>?) : LibDialog
    data class RenamePlaylist(val playlist: PlaylistView) : LibDialog
    data class DeletePlaylist(val playlist: PlaylistView) : LibDialog
    data class Info(val song: Song) : LibDialog
    data object SpeedPitch : LibDialog
}

/** Aksi yang dipakai dialog; disediakan oleh MainScreen. */
class LibraryActions(
    val vm: PlayerViewModel,
    val allSongs: () -> List<Song>,
    val tree: () -> Map<String, FolderNode>,
    val playlists: () -> List<PlaylistView>,
    val runOp: (MediaOps.Op) -> Unit,
    val openPicker: (PickerRequest) -> Unit,
    val show: (LibDialog?) -> Unit,
    /** Folder dipindah / diganti nama (supaya layar folder yang terbuka ikut pindah). */
    val onFolderRenamed: (oldPath: String, newPath: String) -> Unit,
    val onFolderRemoved: (path: String) -> Unit,
    val share: (Song) -> Unit,
    /** Jalankan [action] kalau izin "Akses semua file" sudah ada; kalau belum, minta izinnya dulu. */
    val withAllFiles: (action: () -> Unit) -> Unit,
    val hasAllFiles: () -> Boolean,
)

@Composable
fun LibraryDialogHost(
    dialog: LibDialog?,
    favoriteIds: Set<Long>,
    state: PlaybackState,
    actions: LibraryActions,
) {
    val d = dialog ?: return
    val dismiss: () -> Unit = { actions.show(null) }
    val notBlank: (String) -> String? = { if (it.isBlank()) "Nama tidak boleh kosong" else null }

    when (d) {
        is LibDialog.SongMenu -> SongMenuSheet(d, d.song.id in favoriteIds, actions, dismiss)
        is LibDialog.FolderMenu -> FolderMenuSheet(d.node, actions, dismiss)
        is LibDialog.PlaylistMenu -> PlaylistMenuSheet(d.playlist, actions, dismiss)

        is LibDialog.RenameSong -> TextInputDialog(
            title = "Ganti Nama Lagu",
            label = "Judul baru",
            initial = d.song.title,
            confirm = "Simpan",
            validate = notBlank,
            onConfirm = { name ->
                dismiss()
                actions.runOp(MediaOps.Rename(d.song, name.trim()))
            },
            onDismiss = dismiss
        )

        is LibDialog.MoveTo -> {
            val songs = d.songs
            val current = songs.map { FolderPaths.normalize(it.folder) }.distinct().singleOrNull()
            FolderPickerDialog(
                title = if (songs.size == 1) "Pindahkan Lagu ke…" else "Pindahkan ${songs.size} Lagu ke…",
                startPath = current?.let { FolderPaths.parentOf(it) } ?: FolderPaths.ROOT,
                tree = actions.tree(),
                hidden = { false },
                canPick = { it != current },
                onPick = { dest ->
                    dismiss()
                    actions.vm.moveSongsToFolder(songs, dest)
                },
                onNewFolder = { parent -> actions.show(LibDialog.NewFolder(parent, songs)) },
                onDismiss = dismiss
            )
        }

        is LibDialog.MoveFolder -> {
            val node = d.node
            FolderPickerDialog(
                title = "Pindahkan Folder \"${node.name}\" ke…",
                startPath = FolderPaths.parentOf(FolderPaths.parentOf(node.path)),
                tree = actions.tree(),
                hidden = { FolderPaths.isInside(it, node.path) },
                canPick = { it != FolderPaths.parentOf(node.path) && !FolderPaths.isInside(it, node.path) },
                onPick = { dest ->
                    dismiss()
                    actions.onFolderRenamed(node.path, dest + node.name + "/")
                    actions.vm.moveFolder(node, dest)
                },
                onNewFolder = null,
                onDismiss = dismiss
            )
        }

        is LibDialog.NewFolder -> {
            val existing = actions.tree()[d.parent]?.childPaths.orEmpty().map { FolderPaths.nameOf(it).lowercase() }.toSet()
            TextInputDialog(
                title = "Folder Baru di \"${FolderPaths.nameOf(d.parent)}\"",
                label = "Nama folder",
                initial = "",
                confirm = if (d.songs.isNullOrEmpty()) "Buat" else "Buat & Pindahkan",
                validate = {
                    MediaFiles.folderNameError(it)
                        ?: if (it.trim().lowercase() in existing) "Folder dengan nama ini sudah ada" else null
                },
                onConfirm = { name ->
                    dismiss()
                    actions.vm.createFolder(d.parent, name.trim(), d.songs)
                },
                onDismiss = dismiss
            )
        }

        is LibDialog.RenameFolder -> {
            val node = d.node
            val parent = FolderPaths.parentOf(node.path)
            TextInputDialog(
                title = "Ganti Nama Folder",
                label = "Nama baru",
                initial = node.name,
                confirm = "Simpan",
                validate = { MediaFiles.folderNameError(it) },
                onConfirm = { name ->
                    val n = name.trim()
                    dismiss()
                    actions.onFolderRenamed(node.path, "$parent$n/")
                    actions.vm.renameFolder(node, n)
                },
                onDismiss = dismiss
            )
        }

        is LibDialog.DeleteFolder -> {
            val node = d.node
            ConfirmDialog(
                title = "Hapus Folder?",
                message = "Folder \"${node.name}\" beserta ${node.totalSongs} lagu di dalamnya (termasuk subfolder) " +
                    "akan dihapus dari HP. File lain seperti foto atau dokumen tidak ikut dihapus. Ini tidak bisa dibatalkan.",
                confirm = "Hapus",
                destructive = true,
                onConfirm = {
                    dismiss()
                    actions.onFolderRemoved(node.path)
                    actions.vm.deleteFolder(node)
                },
                onDismiss = dismiss
            )
        }

        LibDialog.NeedAllFiles -> NeedAllFilesDialog(dismiss)

        is LibDialog.DeleteSongs -> ConfirmDialog(
            title = if (d.songs.size == 1) "Hapus Lagu?" else "Hapus ${d.songs.size} Lagu?",
            message = if (d.songs.size == 1) "\"${d.songs.first().title}\" akan dihapus dari HP."
            else "${d.songs.size} lagu yang dipilih akan dihapus dari HP. Ini tidak bisa dibatalkan.",
            confirm = "Hapus",
            destructive = true,
            onConfirm = {
                dismiss()
                if (actions.hasAllFiles()) actions.vm.deleteSongFiles(d.songs) else actions.runOp(MediaOps.Delete(d.songs))
            },
            onDismiss = dismiss
        )

        is LibDialog.AddToPlaylist -> AddToPlaylistDialog(d.songs, actions, dismiss)

        is LibDialog.NewPlaylist -> TextInputDialog(
            title = "Playlist Baru",
            label = "Nama playlist",
            initial = "",
            confirm = "Buat",
            validate = notBlank,
            onConfirm = { name ->
                dismiss()
                val songs = d.songs
                val id = actions.vm.createPlaylist(name, songs ?: emptyList())
                if (songs == null) {
                    actions.openPicker(
                        PickerRequest("Tambah lagu ke \"${name.trim()}\"", "Tambah", actions.allSongs()) { chosen ->
                            actions.vm.addToPlaylist(id, chosen)
                        }
                    )
                }
            },
            onDismiss = dismiss
        )

        is LibDialog.RenamePlaylist -> TextInputDialog(
            title = "Ganti Nama Playlist",
            label = "Nama baru",
            initial = d.playlist.name,
            confirm = "Simpan",
            validate = notBlank,
            onConfirm = { name ->
                dismiss()
                actions.vm.renamePlaylist(d.playlist.id, name)
            },
            onDismiss = dismiss
        )

        is LibDialog.DeletePlaylist -> ConfirmDialog(
            title = "Hapus Playlist?",
            message = "Playlist \"${d.playlist.name}\" akan dihapus. Lagu-lagunya tetap ada di HP.",
            confirm = "Hapus",
            destructive = true,
            onConfirm = {
                dismiss()
                actions.vm.deletePlaylist(d.playlist.id)
            },
            onDismiss = dismiss
        )

        is LibDialog.Info -> SongInfoDialog(d.song, dismiss)
        LibDialog.SpeedPitch -> SpeedPitchDialog(state, actions.vm, dismiss)
    }
}

// ---------- Menu bawah (bottom sheet) ----------

@Composable
private fun SheetHeader(song: Song?, title: String, subtitle: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArt(song?.uri, Modifier.size(52.dp), corner = 10.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    HorizontalDivider(Modifier.padding(top = 8.dp))
}

@Composable
private fun MenuItem(icon: ImageVector, text: String, destructive: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (destructive) cs.error else cs.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = if (destructive) cs.error else cs.onSurface)
    }
}

@Composable
private fun SongMenuSheet(d: LibDialog.SongMenu, isFavorite: Boolean, a: LibraryActions, dismiss: () -> Unit) {
    val song = d.song
    val playlist = d.playlist
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        SheetHeader(song, song.title, song.artist)
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp)
        ) {
            MenuItem(Icons.Rounded.QueuePlayNext, "Putar berikutnya") {
                dismiss()
                a.vm.playNext(song)
            }
            MenuItem(Icons.Rounded.AddToQueue, "Tambah ke antrean") {
                dismiss()
                a.vm.addToQueue(song)
            }
            MenuItem(
                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (isFavorite) "Hapus dari Favorit" else "Tambah ke Favorit"
            ) {
                dismiss()
                a.vm.toggleFavorite(song)
            }
            MenuItem(Icons.Rounded.PlaylistAdd, "Tambah ke playlist…") {
                a.show(LibDialog.AddToPlaylist(listOf(song)))
            }
            if (playlist != null && !playlist.isFavorites) {
                MenuItem(Icons.Rounded.RemoveCircleOutline, "Keluarkan dari playlist ini") {
                    dismiss()
                    a.vm.removeFromPlaylist(playlist.id, song)
                }
            }
            MenuItem(Icons.Rounded.Edit, "Ganti nama") {
                a.show(LibDialog.RenameSong(song))
            }
            MenuItem(Icons.Rounded.DriveFileMove, "Pindah ke folder…") {
                a.withAllFiles { a.show(LibDialog.MoveTo(listOf(song))) }
            }
            MenuItem(Icons.Rounded.Share, "Bagikan (WhatsApp, dll.)") {
                dismiss()
                a.share(song)
            }
            MenuItem(Icons.Rounded.Info, "Info lagu") {
                a.show(LibDialog.Info(song))
            }
            MenuItem(Icons.Rounded.Delete, "Hapus dari HP", destructive = true) {
                if (a.hasAllFiles()) {
                    a.show(LibDialog.DeleteSongs(listOf(song)))
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    // Android 11+ menampilkan dialog konfirmasi sistem sendiri
                    dismiss()
                    a.runOp(MediaOps.Delete(listOf(song)))
                } else {
                    a.show(LibDialog.DeleteSongs(listOf(song)))
                }
            }
        }
    }
}

@Composable
private fun FolderMenuSheet(node: FolderNode, a: LibraryActions, dismiss: () -> Unit) {
    val all = node.allSongs(a.tree())
    val isRoot = node.path.isEmpty()
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        SheetHeader(
            all.firstOrNull(),
            node.name,
            "${node.totalSongs} lagu • ${node.childPaths.size} folder" + if (isRoot) "" else " • ${node.path}"
        )
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp)
        ) {
            if (all.isNotEmpty()) {
                MenuItem(Icons.Rounded.PlayArrow, "Putar semua (termasuk subfolder)") {
                    dismiss()
                    a.vm.play(all, 0)
                }
                MenuItem(Icons.Rounded.Shuffle, "Putar acak") {
                    dismiss()
                    a.vm.play(all, Random.nextInt(all.size), shuffle = true)
                }
            }
            MenuItem(Icons.Rounded.CreateNewFolder, "Buat folder di dalamnya…") {
                a.withAllFiles { a.show(LibDialog.NewFolder(node.path)) }
            }
            MenuItem(Icons.Rounded.Add, "Masukkan lagu ke folder ini…") {
                dismiss()
                a.withAllFiles {
                    a.openPicker(
                        PickerRequest(
                            "Masukkan ke \"${node.name}\"",
                            "Pindahkan",
                            a.allSongs().filter { FolderPaths.normalize(it.folder) != node.path }
                        ) { chosen -> a.vm.moveSongsToFolder(chosen, node.path) }
                    )
                }
            }
            if (!isRoot) {
                MenuItem(Icons.Rounded.Edit, "Ganti nama folder") {
                    a.withAllFiles { a.show(LibDialog.RenameFolder(node)) }
                }
                MenuItem(Icons.Rounded.DriveFileMove, "Pindahkan folder ke…") {
                    a.withAllFiles { a.show(LibDialog.MoveFolder(node)) }
                }
                MenuItem(Icons.Rounded.Delete, "Hapus folder & lagunya", destructive = true) {
                    a.withAllFiles { a.show(LibDialog.DeleteFolder(node)) }
                }
            }
        }
    }
}

@Composable
private fun PlaylistMenuSheet(p: PlaylistView, a: LibraryActions, dismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        SheetHeader(p.songs.firstOrNull(), p.name, "${p.songs.size} lagu")
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp)
        ) {
            if (p.songs.isNotEmpty()) {
                MenuItem(Icons.Rounded.PlayArrow, "Putar") {
                    dismiss()
                    a.vm.play(p.songs, 0)
                }
                MenuItem(Icons.Rounded.Shuffle, "Putar acak") {
                    dismiss()
                    a.vm.play(p.songs, Random.nextInt(p.songs.size), shuffle = true)
                }
            }
            MenuItem(Icons.Rounded.Add, "Tambah lagu…") {
                dismiss()
                a.openPicker(
                    PickerRequest("Tambah ke \"${p.name}\"", "Tambah", a.allSongs()) { chosen ->
                        a.vm.addToPlaylist(p.id, chosen)
                    }
                )
            }
            if (!p.isFavorites) {
                MenuItem(Icons.Rounded.Edit, "Ganti nama playlist") {
                    a.show(LibDialog.RenamePlaylist(p))
                }
                MenuItem(Icons.Rounded.Delete, "Hapus playlist", destructive = true) {
                    a.show(LibDialog.DeletePlaylist(p))
                }
            }
        }
    }
}

// ---------- Dialog pilihan ----------

@Composable
private fun ChoiceRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = cs.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Pemilih folder tujuan yang bisa dijelajahi (masuk ke subfolder / naik ke atas). */
@Composable
private fun FolderPickerDialog(
    title: String,
    startPath: String,
    tree: Map<String, FolderNode>,
    hidden: (String) -> Boolean,
    canPick: (String) -> Boolean,
    onPick: (String) -> Unit,
    onNewFolder: ((parent: String) -> Unit)?,
    onDismiss: () -> Unit,
) {
    var current by remember { mutableStateOf(if (tree.containsKey(startPath)) startPath else FolderPaths.ROOT) }
    val node = tree[current] ?: tree[FolderPaths.ROOT]
    val children = node?.childPaths.orEmpty().filter { !hidden(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Column {
                Text(title)
                Text(
                    "📁 " + (if (current.isEmpty()) FolderPaths.ROOT_NAME else current),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                if (current.isNotEmpty()) {
                    item(key = "up") {
                        val parent = FolderPaths.parentOf(current)
                        ChoiceRow(Icons.Rounded.ArrowUpward, "Naik ke \"${FolderPaths.nameOf(parent)}\"", null) {
                            current = parent
                        }
                    }
                }
                if (onNewFolder != null) {
                    item(key = "new") {
                        ChoiceRow(Icons.Rounded.CreateNewFolder, "Folder baru di sini…", null) { onNewFolder(current) }
                    }
                }
                items(children, key = { it }) { c ->
                    val n = tree[c]
                    ChoiceRow(
                        Icons.Rounded.Folder,
                        FolderPaths.nameOf(c),
                        "${n?.totalSongs ?: 0} lagu • ${n?.childPaths?.size ?: 0} folder"
                    ) { current = c }
                }
                if (children.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "Tidak ada subfolder di sini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(current) }, enabled = canPick(current)) { Text("Pindah ke sini") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun NeedAllFilesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
        title = { Text("Izinkan Akses Semua File") },
        text = {
            Text(
                "Supaya Irama bisa membuat folder, memindah lagu, dan memindah folder di mana saja " +
                    "(misalnya PRIBADI/MP3) seperti file manager, nyalakan izin \"Akses semua file\" untuk Irama.\n\n" +
                    "Setelah dinyalakan, kembali ke Irama lalu ulangi langkahnya."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                val pkg = Uri.parse("package:${context.packageName}")
                try {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg))
                } catch (e: Exception) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    } catch (ignored: Exception) {
                    }
                }
            }) { Text("Buka Pengaturan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Nanti") } }
    )
}

@Composable
private fun AddToPlaylistDialog(songs: List<Song>, a: LibraryActions, dismiss: () -> Unit) {
    val playlists = a.playlists()
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Tambah ke Playlist") },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item {
                    ChoiceRow(Icons.Rounded.Add, "Playlist baru…", null) {
                        a.show(LibDialog.NewPlaylist(songs))
                    }
                }
                items(playlists, key = { it.id }) { p ->
                    ChoiceRow(
                        if (p.isFavorites) Icons.Rounded.Favorite else Icons.Rounded.QueueMusic,
                        p.name,
                        "${p.songs.size} lagu"
                    ) {
                        dismiss()
                        a.vm.addToPlaylist(p.id, songs)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = dismiss) { Text("Batal") } }
    )
}

@Composable
private fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirm: String,
    validate: (String) -> String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, selection = TextRange(0, initial.length))) }
    var touched by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val error = validate(value.text)
    val shownError = if (touched) error else null
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = {
                    value = it
                    touched = true
                },
                label = { Text(label) },
                singleLine = true,
                isError = shownError != null,
                supportingText = if (shownError != null) {
                    { Text(shownError) }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
            )
        },
        confirmButton = {
            TextButton(onClick = { if (error == null) onConfirm(value.text) }, enabled = error == null) {
                Text(confirm)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun SongInfoDialog(song: Song, onDismiss: () -> Unit) {
    val added = if (song.dateAdded > 0) {
        SimpleDateFormat("d MMM yyyy, HH.mm", Locale.forLanguageTag("id-ID")).format(Date(song.dateAdded * 1000))
    } else "-"
    val format = song.extension.removePrefix(".").uppercase(Locale.ROOT).ifBlank { song.mime.ifBlank { "-" } }
    val rows = listOf(
        "Judul" to song.title,
        "Artis" to song.artist,
        "Album" to song.album,
        "Durasi" to formatTime(song.durationMs),
        "Format" to format,
        "Ukuran" to String.format(Locale.US, "%.1f MB", song.sizeBytes / 1_048_576.0),
        "Nama file" to song.displayName.ifBlank { "-" },
        "Folder" to song.folder.ifBlank { "-" },
        "Ditambahkan" to added,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Info Lagu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                rows.forEach { (k, v) ->
                    Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(v, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 10.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}

@Composable
private fun SpeedPitchDialog(state: PlaybackState, vm: PlayerViewModel, onDismiss: () -> Unit) {
    var speed by remember { mutableFloatStateOf(state.speed) }
    var pitch by remember { mutableFloatStateOf(state.pitchSemitones) }
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerHigh,
        title = { Text("Kecepatan & Nada") },
        text = {
            Column {
                Text(
                    "Kecepatan: ${String.format(Locale.US, "%.2f", speed)}x",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = speed,
                    onValueChange = {
                        speed = (it * 20).roundToInt() / 20f
                        vm.setSpeedPitch(speed, pitch)
                    },
                    valueRange = 0.5f..2f,
                    steps = 29
                )
                Spacer(Modifier.width(8.dp))
                val p = pitch.roundToInt()
                Text(
                    "Nada: " + when {
                        p > 0 -> "+$p (lebih tinggi)"
                        p < 0 -> "$p (lebih rendah)"
                        else -> "normal"
                    },
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = pitch,
                    onValueChange = {
                        pitch = it.roundToInt().toFloat()
                        vm.setSpeedPitch(speed, pitch)
                    },
                    valueRange = -6f..6f,
                    steps = 11
                )
                Text(
                    "Tips karaoke: turunkan nada kalau lagunya terlalu tinggi untuk suaramu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Selesai") } },
        dismissButton = {
            TextButton(onClick = {
                speed = 1f
                pitch = 0f
                vm.setSpeedPitch(1f, 0f)
            }) { Text("Reset") }
        }
    )
}
