package com.digifello.compressorfordrive.ui.Core

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Remembers which files were already handled, so nothing is compressed twice and files that
 * could not be shrunk are not retried on every scan. A file counts as "new" again if its size changes.
 */
class ProcessedStore(private val file: File) {

    /** [size] is the file size after the run; [before] is the size it had before (to spot a gallery that has not refreshed yet). */
    private class Entry(val size: Long, val level: Int, val compressed: Boolean, val before: Long = -1L)

    private val map = HashMap<String, Entry>()

    init {
        if (file.exists()) {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 4) {
                    val size = p[1].toLongOrNull()
                    val level = p[2].toIntOrNull()
                    val before = p.getOrNull(4)?.toLongOrNull() ?: -1L
                    if (size != null && level != null) map[p[0]] = Entry(size, level, p[3] == "1", before)
                }
            }
        }
    }

    @Synchronized
    fun shouldProcess(item: LocalMedia, level: CompressionLevel): Boolean {
        val e = map[item.key] ?: return true
        // The gallery can still report the old size for a moment after a file is replaced: that still counts as done.
        val sameFile = e.size == item.size || (e.compressed && e.before == item.size)
        if (!sameFile) return true
        // Already handled at this level or a stronger one: leave it alone. Only a stronger level tries again.
        return e.level < level.ordinal
    }

    @Synchronized
    fun markCompressed(item: LocalMedia, newSize: Long, level: CompressionLevel) =
        put(item.key, Entry(newSize, level.ordinal, true, item.size))

    @Synchronized
    fun markSkipped(item: LocalMedia, level: CompressionLevel) =
        put(item.key, Entry(item.size, level.ordinal, false))

    private fun put(key: String, e: Entry) {
        map[key] = e
        try {
            file.appendText("$key\t${e.size}\t${e.level}\t${if (e.compressed) 1 else 0}\t${e.before}\n")
        } catch (_: IOException) {
        }
    }

    companion object {
        fun forApp(context: Context) = ProcessedStore(File(context.applicationContext.filesDir, "processed.tsv"))
    }
}