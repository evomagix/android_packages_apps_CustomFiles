/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.data

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileEngine {

    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "dng")
    private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts")
    private val AUDIO_EXT = setOf("mp3", "flac", "wav", "ogg", "opus", "m4a", "aac", "amr", "mid")
    private val DOC_EXT = setOf("pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "epub", "rtf", "odt")
    private val CODE_EXT = setOf(
        "txt", "md", "json", "xml", "yaml", "yml", "kt", "java", "c", "cpp", "h", "hpp",
        "py", "sh", "mk", "bp", "gradle", "properties", "prop", "conf", "cfg", "ini",
        "log", "csv", "html", "htm", "css", "js", "ts", "sql", "rc", "te", "cil"
    )
    private val ARCHIVE_EXT = setOf("zip", "jar", "apk", "tar", "gz", "tgz", "7z", "rar", "xz", "bz2")

    fun isImage(file: File): Boolean =
        !file.isDirectory && file.extension.lowercase(Locale.ROOT) in IMAGE_EXT

    fun isVideo(file: File): Boolean =
        !file.isDirectory && file.extension.lowercase(Locale.ROOT) in VIDEO_EXT

    fun supportsThumbnail(file: File): Boolean = isImage(file) || isVideo(file)

    fun detectViewer(file: File): ViewerType {
        val ext = file.extension.lowercase(Locale.ROOT)
        return when {
            ext == "pdf" -> ViewerType.PDF
            ext == "zip" || ext == "jar" -> ViewerType.ZIP
            ext in IMAGE_EXT -> ViewerType.IMAGE
            ext in AUDIO_EXT -> ViewerType.AUDIO
            ext in VIDEO_EXT -> ViewerType.VIDEO
            ext in CODE_EXT -> ViewerType.TEXT_CODE
            else -> ViewerType.EXTERNAL
        }
    }

    fun getStorageRoots(context: Context, isEs: Boolean): List<StorageRoot> {
        val roots = mutableListOf<StorageRoot>()
        val sm = context.getSystemService(StorageManager::class.java)
        val seenPaths = hashSetOf<String>()

        sm?.storageVolumes?.forEach { vol ->
            val dir = vol.directory ?: return@forEach
            if (!dir.exists()) return@forEach
            val path = dir.absolutePath
            if (!seenPaths.add(path)) return@forEach
            val stat = runCatching { StatFs(path) }.getOrNull()
            val total = stat?.totalBytes ?: 0L
            val free = stat?.availableBytes ?: 0L
            val label = when {
                vol.isPrimary -> if (isEs) "Almacenamiento interno" else "Internal storage"
                vol.isRemovable -> vol.getDescription(context)?.takeIf { it.isNotBlank() }
                    ?: (if (isEs) "USB / SD externa" else "USB / External SD")
                else -> vol.getDescription(context) ?: dir.name
            }
            roots.add(StorageRoot(path, label, path, total, free, vol.isRemovable))
        }

        if (roots.isEmpty()) {
            val primary = Environment.getExternalStorageDirectory()
            if (primary != null && primary.exists()) {
                val stat = runCatching { StatFs(primary.absolutePath) }.getOrNull()
                roots.add(
                    StorageRoot(
                        primary.absolutePath,
                        if (isEs) "Almacenamiento interno" else "Internal storage",
                        primary.absolutePath,
                        stat?.totalBytes ?: 0L,
                        stat?.availableBytes ?: 0L,
                        false
                    )
                )
            }
        }
        return roots
    }

    fun listDirectory(dir: File, showHidden: Boolean, sortMode: SortMode): List<FileItem> {
        val raw = dir.listFiles() ?: return emptyList()
        val items = raw
            .filter { showHidden || !it.name.startsWith(".") }
            .map { FileItem(it) }
        return sortItems(items, sortMode)
    }

    fun sortItems(items: List<FileItem>, sortMode: SortMode): List<FileItem> {
        val baseComparator: Comparator<FileItem> = when (sortMode) {
            SortMode.NAME_ASC -> compareBy { it.name.lowercase(Locale.ROOT) }
            SortMode.NAME_DESC -> compareByDescending { it.name.lowercase(Locale.ROOT) }
            SortMode.DATE_DESC -> compareByDescending<FileItem> { it.lastModified }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortMode.SIZE_DESC -> compareByDescending<FileItem> { it.sizeBytes }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortMode.TYPE -> compareBy<FileItem> { it.extension }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        }
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(baseComparator))
    }

    fun queryCategory(category: FileCategory, limit: Int = 500): List<FileItem> {
        val root = Environment.getExternalStorageDirectory() ?: return emptyList()
        if (category == FileCategory.DOWNLOADS) {
            val dl = File(root, Environment.DIRECTORY_DOWNLOADS)
            return if (dl.exists()) listDirectory(dl, false, SortMode.DATE_DESC) else emptyList()
        }
        val results = mutableListOf<FileItem>()
        fun walk(dir: File, depth: Int) {
            if (depth > 6 || results.size >= limit) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (results.size >= limit) return
                val name = f.name
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (name == "Android") continue
                    walk(f, depth + 1)
                } else {
                    val ext = f.extension.lowercase(Locale.ROOT)
                    val match = when (category) {
                        FileCategory.IMAGES -> ext in IMAGE_EXT
                        FileCategory.VIDEOS -> ext in VIDEO_EXT
                        FileCategory.AUDIO -> ext in AUDIO_EXT
                        FileCategory.DOCUMENTS -> ext in DOC_EXT || ext in CODE_EXT
                        FileCategory.ARCHIVES -> ext in ARCHIVE_EXT
                        FileCategory.APKS -> ext == "apk"
                        FileCategory.DOWNLOADS -> false
                    }
                    if (match) results.add(FileItem(f))
                }
            }
        }
        walk(root, 0)
        return results.sortedByDescending { it.lastModified }
    }

    fun searchRecursive(root: File, query: String, showHidden: Boolean, limit: Int = 250): List<FileItem> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val results = mutableListOf<FileItem>()
        fun walk(dir: File, depth: Int) {
            if (depth > 7 || results.size >= limit) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (results.size >= limit) return
                if (!showHidden && f.name.startsWith(".")) continue
                if (f.name.lowercase(Locale.ROOT).contains(q)) {
                    results.add(FileItem(f))
                }
                if (f.isDirectory) {
                    walk(f, depth + 1)
                }
            }
        }
        walk(root, 0)
        return results
    }

    fun countFilesRecursive(sources: List<File>, isCancelled: () -> Boolean = { false }): Int {
        var total = 0
        fun walk(f: File) {
            if (isCancelled()) return
            if (f.isDirectory) {
                val children = f.listFiles()
                if (children.isNullOrEmpty()) {
                    total++
                } else {
                    for (c in children) walk(c)
                }
            } else if (f.exists()) {
                total++
            }
        }
        for (src in sources) walk(src)
        return total.coerceAtLeast(sources.size)
    }

    fun copyOrMove(
        sources: List<File>,
        targetDir: File,
        move: Boolean,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> },
    ): Int {
        val total = countFilesRecursive(sources, isCancelled)
        var done = 0
        var count = 0
        for (src in sources) {
            if (isCancelled()) break
            if (!src.exists()) continue
            val dest = uniqueTarget(targetDir, src.name)
            // Prevent copying a directory into itself
            if (src.isDirectory && dest.canonicalPath.startsWith(src.canonicalPath + File.separator)) {
                continue
            }
            onProgress(done, total, src.name)
            val ok = if (move) {
                if (src.renameTo(dest)) {
                    done += countFilesRecursive(listOf(dest), isCancelled)
                    onProgress(done.coerceAtMost(total), total, src.name)
                    true
                } else {
                    val copied = copyRecursive(src, dest, isCancelled) { name ->
                        done++
                        onProgress(done.coerceAtMost(total), total, name)
                    }
                    copied && !isCancelled() && src.deleteRecursively()
                }
            } else {
                copyRecursive(src, dest, isCancelled) { name ->
                    done++
                    onProgress(done.coerceAtMost(total), total, name)
                }
            }
            if (ok) count++
        }
        return count
    }

    private fun copyRecursive(
        src: File,
        dst: File,
        isCancelled: () -> Boolean = { false },
        onFileCopied: (String) -> Unit = {},
    ): Boolean = runCatching {
        if (isCancelled()) return@runCatching false
        if (src.isDirectory) {
            dst.mkdirs()
            val children = src.listFiles()
            if (children.isNullOrEmpty()) {
                onFileCopied(src.name)
            } else {
                for (child in children) {
                    if (isCancelled()) return@runCatching false
                    if (!copyRecursive(child, File(dst, child.name), isCancelled, onFileCopied)) {
                        return@runCatching false
                    }
                }
            }
        } else {
            dst.parentFile?.mkdirs()
            var cancelled = false
            src.inputStream().use { input ->
                dst.outputStream().use { output ->
                    val buf = ByteArray(65536)
                    while (true) {
                        if (isCancelled()) {
                            cancelled = true
                            break
                        }
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                    }
                }
            }
            if (cancelled) {
                dst.delete()
                return@runCatching false
            }
            onFileCopied(src.name)
        }
        true
    }.getOrDefault(false)

    private const val TRASH_DIR_NAME = ".customfiles_trash"

    private fun trashBaseDir(context: Context): File {
        val extRoot = Environment.getExternalStorageDirectory()
        val extTrash = if (extRoot != null && extRoot.canWrite()) File(extRoot, TRASH_DIR_NAME) else null
        return if (extTrash != null && (extTrash.exists() || extTrash.mkdirs())) {
            extTrash
        } else {
            File(context.cacheDir, "trash").apply { mkdirs() }
        }
    }

    fun moveToTrash(context: Context, files: List<File>): TrashBatch {
        val batchDir = File(trashBaseDir(context), "batch_${System.currentTimeMillis()}").apply { mkdirs() }
        val entries = mutableListOf<Pair<File, File>>()
        for (src in files) {
            if (!src.exists()) continue
            val trashed = uniqueTarget(batchDir, src.name)
            val moved = src.renameTo(trashed) || (copyRecursive(src, trashed) && src.deleteRecursively())
            if (moved) {
                entries.add(trashed to src)
            }
        }
        return TrashBatch(batchDir, entries)
    }

    fun restoreTrash(batch: TrashBatch): Int {
        var restored = 0
        for ((trashed, original) in batch.entries) {
            if (!trashed.exists()) continue
            original.parentFile?.mkdirs()
            val target = if (original.exists()) uniqueTarget(original.parentFile ?: original, original.name) else original
            val ok = trashed.renameTo(target) || (copyRecursive(trashed, target) && trashed.deleteRecursively())
            if (ok) restored++
        }
        batch.trashDir.deleteRecursively()
        return restored
    }

    fun purgeTrash(batch: TrashBatch) {
        runCatching { batch.trashDir.deleteRecursively() }
    }

    fun purgeAllStaleTrash(context: Context) {
        runCatching {
            val extRoot = Environment.getExternalStorageDirectory()
            if (extRoot != null) {
                File(extRoot, TRASH_DIR_NAME).deleteRecursively()
            }
            File(context.cacheDir, "trash").deleteRecursively()
        }
    }

    fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($i)$ext")
            i++
        }
        return candidate
    }

    fun computeSha256(file: File): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(65536)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    fun getMimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun shareFiles(context: Context, files: List<File>) {
        val uris = ArrayList<android.net.Uri>()
        for (f in files) {
            if (f.isFile) {
                runCatching {
                    uris.add(FileProvider.getUriForFile(context, "com.customos.files.fileprovider", f))
                }
            }
        }
        if (uris.isEmpty()) return
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = getMimeType(files.first())
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, null)) }
    }

    fun openExternal(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "com.customos.files.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, getMimeType(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatDate(ms: Long): String =
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(ms))
}
