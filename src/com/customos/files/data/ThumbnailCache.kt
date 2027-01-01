/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory LRU thumbnail cache for image and video files.
 * Decodes downsampled bitmaps off the main thread on [Dispatchers.IO].
 */
object ThumbnailCache {

    private val maxCacheKb: Int =
        ((Runtime.getRuntime().maxMemory() / 1024L) / 16L)
            .toInt()
            .coerceIn(4 * 1024, 16 * 1024)

    private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    private fun cacheKey(file: File, sizePx: Int): String =
        "${file.absolutePath}|${file.lastModified()}|$sizePx"

    fun getCached(file: File, sizePx: Int = 256): Bitmap? =
        cache.get(cacheKey(file, sizePx))

    suspend fun loadThumbnail(file: File, sizePx: Int = 256): Bitmap? {
        val key = cacheKey(file, sizePx)
        cache.get(key)?.let { return it }

        val bmp = withContext(Dispatchers.IO) {
            when {
                FileEngine.isImage(file) -> decodeImageThumbnail(file, sizePx)
                FileEngine.isVideo(file) -> decodeVideoThumbnail(file, sizePx)
                else -> null
            }
        }
        if (bmp != null) {
            cache.put(key, bmp)
        }
        return bmp
    }

    private fun decodeImageThumbnail(file: File, sizePx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sample = 1
        while ((bounds.outWidth / (sample * 2)) >= sizePx &&
            (bounds.outHeight / (sample * 2)) >= sizePx
        ) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()

    private fun decodeVideoThumbnail(file: File, sizePx: Int): Bitmap? {
        val thumb = runCatching {
            ThumbnailUtils.createVideoThumbnail(file, Size(sizePx, sizePx), null)
        }.getOrNull()
        if (thumb != null) return thumb

        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.getScaledFrameAtTime(
                    -1L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    sizePx,
                    sizePx
                )
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
    }
}
