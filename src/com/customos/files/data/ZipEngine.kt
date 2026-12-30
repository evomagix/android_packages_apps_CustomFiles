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

    fun createZip(sources: List<File>, outputZip: File): Int {
        outputZip.parentFile?.mkdirs()
        var added = 0
        val buf = ByteArray(65536)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
            fun addNode(file: File, basePath: String) {
                val entryName = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"
                if (file.isDirectory) {
                    val children = file.listFiles()
                    if (children.isNullOrEmpty()) {
                        zos.putNextEntry(ZipEntry("$entryName/"))
                        zos.closeEntry()
                    } else {
                        for (child in children) {
                            addNode(child, entryName)
                        }
                    }
                } else if (file.isFile) {
                    zos.putNextEntry(ZipEntry(entryName))
                    BufferedInputStream(FileInputStream(file)).use { bis ->
                        while (true) {
                            val n = bis.read(buf)
                            if (n <= 0) break
                            zos.write(buf, 0, n)
                        }
                    }
                    zos.closeEntry()
                    added++
                }
            }
            for (src in sources) {
                if (src.exists() && src.canonicalPath != outputZip.canonicalPath) {
                    addNode(src, "")
                }
            }
        }
        return added
    }
}
