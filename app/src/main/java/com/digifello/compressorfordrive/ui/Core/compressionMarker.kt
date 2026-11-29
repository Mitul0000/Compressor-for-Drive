package com.digifello.compressorfordrive.ui.Core

import android.content.ContentResolver
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File

/**
 * A small tag written inside every JPEG the app compresses ("CompressorForDrive/1 level=BALANCED").
 * It travels with the file, so the app still knows a photo was compressed after a reinstall, a cleared
 * app, or a move to another phone.
 */
object CompressionMarker {
    private const val PREFIX = "CompressorForDrive"

    fun tag(level: CompressionLevel) = "$PREFIX/1 level=${level.name}"

    /** The level a file was compressed at, or null when it carries no tag. */
    fun levelOf(software: String?): CompressionLevel? {
        val tag = software.orEmpty()
        if (!tag.startsWith(PREFIX)) return null
        return CompressionLevel.entries.firstOrNull { tag.endsWith("level=${it.name}") }
    }

    /** True when the tag says "compressed at this level or a stronger one". */
    fun covers(found: CompressionLevel?, wanted: CompressionLevel) =
        found != null && found.ordinal >= wanted.ordinal

    fun readLevel(file: File): CompressionLevel? = try {
        levelOf(ExifInterface(file.absolutePath).getAttribute(ExifInterface.TAG_SOFTWARE))
    } catch (_: Exception) {
        null
    }

    private fun readLevel(resolver: ContentResolver, media: LocalMedia): CompressionLevel? = try {
        resolver.openInputStream(media.uri)?.use { levelOf(ExifInterface(it).getAttribute(ExifInterface.TAG_SOFTWARE)) }
    } catch (_: Exception) {
        null
    }

    /**
     * Used when scanning. Walks the list in order and drops JPEGs that are already compressed at this level
     * or stronger (they are also remembered in the log, so the next scan is quick), until [limit] files that
     * still need work have been found. The rest of the list is returned unchecked.
     */
    suspend fun dropAlreadyCompressed(
        resolver: ContentResolver,
        items: List<LocalMedia>,
        level: CompressionLevel,
        store: ProcessedStore,
        limit: Int,
    ): Pair<List<LocalMedia>, List<LocalMedia>> = coroutineScope {
        val keep = ArrayList<LocalMedia>()
        val removed = ArrayList<LocalMedia>()
        var index = 0
        while (index < items.size && keep.size < limit) {
            val chunk = items.subList(index, minOf(items.size, index + (limit - keep.size)))
            index += chunk.size
            val found = chunk.map { m ->
                async(Dispatchers.IO) { if (m.mime == "image/jpeg") readLevel(resolver, m) else null }
            }.awaitAll()
            chunk.forEachIndexed { i, m ->
                val lvl = found[i]
                if (CompressionMarker.covers(lvl, level)) {
                    store.markCompressed(m, m.size, lvl!!)
                    removed.add(m)
                } else {
                    keep.add(m)
                }
            }
        }
        (keep + items.subList(index, items.size)) to removed
    }
}