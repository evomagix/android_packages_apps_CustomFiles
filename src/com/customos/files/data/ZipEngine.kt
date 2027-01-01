/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipEngine {

    fun listEntries(zipFile: File): List<ZipEntryItem> = runCatching {
        val list = mutableListOf<ZipEntryItem>()
        ZipFile(zipFile).use { zf ->
            val en = zf.entries()
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                list.add(
                    ZipEntryItem(
                        name = e.name,
                        isDirectory = e.isDirectory,
                        sizeBytes = e.size.coerceAtLeast(0L),
                        compressedBytes = e.compressedSize.coerceAtLeast(0L),
                        lastModified = e.time.coerceAtLeast(0L),
                    )
                )
            }
        }
        list.sortedWith(compareByDescending<ZipEntryItem> { it.isDirectory }.thenBy { it.name })
    }.getOrDefault(emptyList())

    fun extractAll(zipFile: File, destDir: File): Int {
        destDir.mkdirs()
        val destCanonical = destDir.canonicalPath + File.separator
        var extracted = 0
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            val buf = ByteArray(65536)
            while (true) {
                val entry = zis.nextEntry ?: break
                val outFile = File(destDir, entry.name)
                // Zip Slip protection
                if (!outFile.canonicalPath.startsWith(destCanonical)) {
                    zis.closeEntry()
                    continue
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            bos.write(buf, 0, n)
                        }
                    }
                    extracted++
                }
                zis.closeEntry()
            }
        }
        return extracted
    }

    fun createZip(
        sources: List<File>,
        outputZip: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> },
    ): Int {
        outputZip.parentFile?.mkdirs()
        val total = FileEngine.countFilesRecursive(sources, isCancelled)
        var added = 0
        var cancelled = false
        val buf = ByteArray(65536)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
            fun addNode(file: File, basePath: String) {
                if (isCancelled()) {
                    cancelled = true
                    return
                }
                val entryName = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"
                if (file.isDirectory) {
                    val children = file.listFiles()
                    if (children.isNullOrEmpty()) {
                        zos.putNextEntry(ZipEntry("$entryName/"))
                        zos.closeEntry()
                        onProgress(added.coerceAtMost(total), total, file.name)
                    } else {
                        for (child in children) {
                            if (isCancelled()) {
                                cancelled = true
                                return
                            }
                            addNode(child, entryName)
                        }
                    }
                } else if (file.isFile) {
                    onProgress(added.coerceAtMost(total), total, file.name)
                    zos.putNextEntry(ZipEntry(entryName))
                    BufferedInputStream(FileInputStream(file)).use { bis ->
                        while (true) {
                            if (isCancelled()) {
                                cancelled = true
                                return
                            }
                            val n = bis.read(buf)
                            if (n <= 0) break
                            zos.write(buf, 0, n)
                        }
                    }
                    zos.closeEntry()
                    added++
                    onProgress(added.coerceAtMost(total), total, file.name)
                }
            }
            for (src in sources) {
                if (isCancelled()) {
                    cancelled = true
                    break
                }
                if (src.exists() && src.canonicalPath != outputZip.canonicalPath) {
                    addNode(src, "")
                }
            }
        }
        if (cancelled) {
            outputZip.delete()
            return -2
        }
        return added
    }
}
