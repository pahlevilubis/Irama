package com.irama.player.data

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Operasi folder & file langsung di penyimpanan HP (seperti file manager). Butuh izin
 * "Akses semua file". Di Android 11+ setiap pindah/ganti nama lewat sini juga langsung
 * memperbarui database media Android, jadi playlist, favorit, dan jumlah putar tetap nyambung.
 */
object FileOps {

    val root: File get() = Environment.getExternalStorageDirectory()

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    fun dirOf(path: String): File = if (path.isEmpty()) root else File(root, path.trimEnd('/'))

    fun pathOf(dir: File): String {
        val rel = dir.absolutePath.removePrefix(root.absolutePath).trim('/')
        return if (rel.isEmpty()) FolderPaths.ROOT else "$rel/"
    }

    fun folderExists(path: String): Boolean = try {
        dirOf(path).isDirectory
    } catch (e: Exception) {
        true
    }

    private fun songFile(song: Song): File =
        if (song.path.isNotBlank()) File(song.path) else File(dirOf(FolderPaths.normalize(song.folder)), song.displayName)

    /** Nama yang belum dipakai di [dir], misalnya "lagu (2).mp3". */
    private fun freeName(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 2
        while (true) {
            f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            if (!f.exists()) return f
            i++
        }
    }

    /** Buat folder [name] di dalam [parent]; mengembalikan path folder baru. */
    fun createFolder(parent: String, name: String): String {
        val d = File(dirOf(parent), name.trim())
        if (d.exists()) throw IOException("Folder \"${name.trim()}\" sudah ada di sini")
        if (!d.mkdirs()) throw IOException("Tidak bisa membuat folder")
        return pathOf(d)
    }

    /** Pindahkan lagu ke folder [dest]. Mengembalikan (berhasil, gagal, file baru). */
    fun moveSongs(songs: List<Song>, dest: String): Triple<Int, Int, List<String>> {
        val destDir = dirOf(dest)
        if (!destDir.exists()) destDir.mkdirs()
        var ok = 0
        var failed = 0
        val moved = ArrayList<String>()
        for (song in songs) {
            val src = songFile(song)
            if (src.parentFile?.absolutePath == destDir.absolutePath) {
                ok++
                continue
            }
            val target = freeName(destDir, src.name)
            if (src.exists() && src.renameTo(target)) {
                ok++
                moved += src.absolutePath
                moved += target.absolutePath
            } else {
                failed++
            }
        }
        return Triple(ok, failed, moved)
    }

    /** Pindahkan folder [src] beserta isinya ke dalam [destParent]; mengembalikan path barunya. */
    fun moveFolder(src: String, destParent: String): String {
        if (src.isEmpty()) throw IOException("Folder utama tidak bisa dipindah")
        if (FolderPaths.isInside(destParent, src)) throw IOException("Folder tidak bisa dipindah ke dalam dirinya sendiri")
        if (FolderPaths.parentOf(src) == destParent) return src
        val s = dirOf(src)
        val d = File(dirOf(destParent), s.name)
        if (d.exists()) throw IOException("Di tujuan sudah ada folder bernama \"${s.name}\"")
        if (!s.renameTo(d)) throw IOException("Gagal memindahkan folder")
        return pathOf(d)
    }

    fun renameFolder(src: String, newName: String): String {
        if (src.isEmpty()) throw IOException("Folder utama tidak bisa diganti namanya")
        val s = dirOf(src)
        val d = File(s.parentFile, newName.trim())
        if (d.absolutePath == s.absolutePath) return src
        if (d.exists()) throw IOException("Sudah ada folder bernama \"${newName.trim()}\"")
        if (!s.renameTo(d)) throw IOException("Gagal mengganti nama folder")
        return pathOf(d)
    }

    /** Hapus file lagu. Mengembalikan (berhasil, gagal). */
    fun deleteSongs(songs: List<Song>): Pair<Int, Int> {
        var ok = 0
        var failed = 0
        for (song in songs) {
            val f = songFile(song)
            if (!f.exists() || f.delete()) ok++ else failed++
        }
        return ok to failed
    }

    /**
     * Hapus folder: lagu-lagunya dihapus, lalu folder-folder yang jadi kosong ikut dihapus.
     * File lain (foto, dokumen) di dalamnya tidak disentuh, jadi foldernya tetap ada kalau masih berisi.
     */
    fun deleteFolder(path: String, songs: List<Song>): Pair<Int, Int> {
        if (path.isEmpty()) throw IOException("Folder utama tidak bisa dihapus")
        val result = deleteSongs(songs)
        deleteEmptyDirs(dirOf(path))
        return result
    }

    private fun deleteEmptyDirs(dir: File) {
        if (!dir.isDirectory) return
        dir.listFiles()?.filter { it.isDirectory }?.forEach { deleteEmptyDirs(it) }
        if (dir.listFiles().isNullOrEmpty()) dir.delete()
    }

    /** Minta Android membaca ulang file yang berubah (cadangan; biasanya sudah otomatis). */
    suspend fun scan(context: Context, paths: List<String>) {
        if (paths.isEmpty()) return
        withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                val left = AtomicInteger(paths.size)
                MediaScannerConnection.scanFile(context.applicationContext, paths.toTypedArray(), null) { _, _ ->
                    if (left.decrementAndGet() == 0 && cont.isActive) cont.resume(Unit)
                }
            }
        }
    }
}
