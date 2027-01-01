/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.data

import java.io.File

enum class FileCategory(val labelEs: String, val labelEn: String) {
    IMAGES("Imágenes", "Images"),
    VIDEOS("Vídeos", "Videos"),
    AUDIO("Audio", "Audio"),
    DOCUMENTS("Documentos", "Documents"),
    ARCHIVES("Comprimidos", "Archives"),
    APKS("APKs", "APKs"),
    DOWNLOADS("Descargas", "Downloads"),
}

enum class SortMode(val labelEs: String, val labelEn: String) {
    NAME_ASC("Nombre (A–Z)", "Name (A–Z)"),
    NAME_DESC("Nombre (Z–A)", "Name (Z–A)"),
    DATE_DESC("Más recientes", "Newest first"),
    SIZE_DESC("Mayor tamaño", "Largest first"),
    TYPE("Tipo", "Type"),
}

enum class ViewerType {
    PDF,
    TEXT_CODE,
    IMAGE,
    AUDIO,
    VIDEO,
    ZIP,
    EXTERNAL,
}

data class StorageRoot(
    val id: String,
    val label: String,
    val path: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val isRemovable: Boolean,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class FileItem(
    val file: File,
    val name: String = file.name,
    val path: String = file.absolutePath,
    val isDirectory: Boolean = file.isDirectory,
    val sizeBytes: Long = if (file.isDirectory) 0L else file.length(),
    val lastModified: Long = file.lastModified(),
    val childCount: Int = -1,
    val extension: String = if (file.isDirectory) "" else file.extension.lowercase(),
)

data class TrashBatch(
    val trashDir: File,
    val entries: List<Pair<File, File>>,
)

data class ZipEntryItem(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val lastModified: Long,
)

enum class ClipboardOp {
    COPY,
    MOVE,
}

data class FileClipboard(
    val paths: List<String>,
    val operation: ClipboardOp,
)
