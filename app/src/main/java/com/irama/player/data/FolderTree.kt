package com.irama.player.data

/**
 * Satu folder di penjelajah folder (bertingkat seperti file manager).
 * [path] relatif dari penyimpanan utama dan diakhiri "/", misalnya "PRIBADI/MP3/". Root = "".
 */
data class FolderNode(
    val path: String,
    val name: String,
    val childPaths: List<String>,
    /** Lagu yang langsung ada di folder ini (bukan di subfolder), sudah terurut. */
    val songs: List<Song>,
    /** Jumlah lagu termasuk semua subfolder. */
    val totalSongs: Int,
)

object FolderPaths {
    const val ROOT = ""
    const val ROOT_NAME = "Penyimpanan HP"

    fun normalize(p: String): String {
        val t = p.trim().trim('/')
        return if (t.isEmpty()) ROOT else "$t/"
    }

    fun parentOf(path: String): String {
        val t = path.trimEnd('/')
        val i = t.lastIndexOf('/')
        return if (i < 0) ROOT else t.substring(0, i + 1)
    }

    fun nameOf(path: String): String =
        if (path.isEmpty()) ROOT_NAME else path.trimEnd('/').substringAfterLast('/')

    /** true kalau [path] adalah [ancestor] itu sendiri atau ada di dalamnya. */
    fun isInside(path: String, ancestor: String): Boolean = ancestor.isEmpty() || path.startsWith(ancestor)
}

/**
 * Bangun pohon folder dari lokasi lagu-lagu + folder buatan pengguna (yang mungkin masih kosong).
 * [folderExists] dipakai untuk membuang folder buatan pengguna yang sudah dihapus dari luar Irama.
 */
fun buildFolderTree(
    songs: List<Song>,
    data: FolderData,
    folderExists: (String) -> Boolean,
): Map<String, FolderNode> {
    val direct = songs.groupBy { FolderPaths.normalize(it.folder) }
    val paths = HashSet<String>()
    paths += FolderPaths.ROOT

    fun addWithAncestors(p: String) {
        var cur = p
        while (cur.isNotEmpty() && paths.add(cur)) cur = FolderPaths.parentOf(cur)
    }
    direct.keys.forEach { addWithAncestors(it) }
    data.created.filter { folderExists(it) }.forEach { addWithAncestors(FolderPaths.normalize(it)) }

    val children = paths.filter { it.isNotEmpty() }.groupBy { FolderPaths.parentOf(it) }
    val total = HashMap<String, Int>()
    for ((p, list) in direct) {
        var cur = p
        while (true) {
            total[cur] = (total[cur] ?: 0) + list.size
            if (cur.isEmpty()) break
            cur = FolderPaths.parentOf(cur)
        }
    }

    return paths.associateWith { p ->
        val order = data.orders[p]
        val own = direct[p].orEmpty()
        val sorted = if (order.isNullOrEmpty()) {
            own.sortedBy { it.title.lowercase() }
        } else {
            val pos = HashMap<Long, Int>(order.size * 2)
            order.forEachIndexed { i, id -> pos[id] = i }
            own.sortedWith(compareBy<Song>({ pos[it.id] ?: Int.MAX_VALUE }, { it.title.lowercase() }))
        }
        FolderNode(
            path = p,
            name = FolderPaths.nameOf(p),
            childPaths = children[p].orEmpty().sortedBy { FolderPaths.nameOf(it).lowercase() },
            songs = sorted,
            totalSongs = total[p] ?: 0,
        )
    }
}

/** Semua lagu di folder ini dan subfoldernya. */
fun FolderNode.allSongs(tree: Map<String, FolderNode>): List<Song> {
    val out = ArrayList<Song>()
    fun walk(n: FolderNode) {
        out += n.songs
        n.childPaths.forEach { c -> tree[c]?.let { walk(it) } }
    }
    walk(this)
    return out
}
