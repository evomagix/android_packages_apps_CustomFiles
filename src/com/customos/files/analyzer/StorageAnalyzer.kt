/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.analyzer

import android.os.Environment
import android.os.StatFs
import com.customos.files.data.FileEngine
import java.io.File
import java.util.Locale

data class FolderUsage(
    val path: String,
    val name: String,
    val bytes: Long,
    val fileCount: Int,
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<File>,
) {
    val wastedBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class StorageAnalysisReport(
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val imagesBytes: Long,
    val videosBytes: Long,
    val audioBytes: Long,
    val docsBytes: Long,
    val archivesBytes: Long,
    val otherBytes: Long,
    val topFolders: List<FolderUsage>,
    val largeFiles: List<File>,
    val duplicateGroups: List<DuplicateGroup>,
)

object StorageAnalyzer {

    private val IMG = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "dng")
    private val VID = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")
    private val AUD = setOf("mp3", "flac", "wav", "ogg", "opus", "m4a", "aac")
    private val DOC = setOf("pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "epub", "json", "xml")
    private val ARC = setOf("zip", "7z", "rar", "tar", "gz", "apk")

    fun analyze(): StorageAnalysisReport {
        val root = Environment.getExternalStorageDirectory()
        val stat = runCatching { StatFs(root.absolutePath) }.getOrNull()
        val total = stat?.totalBytes ?: 0L
        val free = stat?.availableBytes ?: 0L
        val used = (total - free).coerceAtLeast(0L)

        var imgBytes = 0L
        var vidBytes = 0L
        var audBytes = 0L
        var docBytes = 0L
        var arcBytes = 0L
        var othBytes = 0L

        val topFolderList = mutableListOf<FolderUsage>()
        val largeFiles = mutableListOf<File>()
        val bySize = HashMap<Long, MutableList<File>>()

        fun walkFolder(dir: File, depth: Int): Pair<Long, Int> {
            if (depth > 8) return 0L to 0
            val children = dir.listFiles() ?: return 0L to 0
            var bytes = 0L
            var files = 0
            for (f in children) {
                if (f.isDirectory) {
                    val (subB, subF) = walkFolder(f, depth + 1)
                    bytes += subB
                    files += subF
                } else if (f.isFile) {
                    val len = f.length()
                    bytes += len
                    files++
                    when (f.extension.lowercase(Locale.ROOT)) {
                        in IMG -> imgBytes += len
                        in VID -> vidBytes += len
                        in AUD -> audBytes += len
                        in DOC -> docBytes += len
                        in ARC -> arcBytes += len
                        else -> othBytes += len
                    }
                    if (len >= 25L * 1024L * 1024L) {
                        largeFiles.add(f)
                    }
                    // Candidate for duplicate detection (>= 64 KB, skip Android/data churn)
                    if (len >= 65_536L && !f.absolutePath.contains("/Android/data/")) {
                        bySize.getOrPut(len) { mutableListOf() }.add(f)
                    }
                }
            }
            return bytes to files
        }

        root.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val (b, c) = walkFolder(child, 1)
                if (b > 0L) {
                    topFolderList.add(FolderUsage(child.absolutePath, child.name, b, c))
                }
            } else if (child.isFile) {
                val len = child.length()
                othBytes += len
                if (len >= 25L * 1024L * 1024L) largeFiles.add(child)
            }
        }

        // Pass 2: SHA-256 only for same-size candidates (up to 400 files to stay responsive)
        val duplicateGroups = mutableListOf<DuplicateGroup>()
        var hashedCount = 0
        for ((size, candidates) in bySize.entries.sortedByDescending { it.key }) {
            if (candidates.size < 2 || hashedCount >= 400) continue
            val byHash = HashMap<String, MutableList<File>>()
            for (f in candidates) {
                if (hashedCount >= 400) break
                val h = FileEngine.computeSha256(f)
                hashedCount++
                if (h.isNotEmpty()) {
                    byHash.getOrPut(h) { mutableListOf() }.add(f)
                }
            }
            for ((hash, group) in byHash) {
                if (group.size >= 2) {
                    duplicateGroups.add(DuplicateGroup(hash, size, group))
                }
            }
        }

        return StorageAnalysisReport(
            totalBytes = total,
            usedBytes = used,
            freeBytes = free,
            imagesBytes = imgBytes,
            videosBytes = vidBytes,
            audioBytes = audBytes,
            docsBytes = docBytes,
            archivesBytes = arcBytes,
            otherBytes = othBytes,
            topFolders = topFolderList.sortedByDescending { it.bytes }.take(15),
            largeFiles = largeFiles.sortedByDescending { it.length() }.take(40),
            duplicateGroups = duplicateGroups.sortedByDescending { it.wastedBytes }.take(30),
        )
    }
}
