/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.customos.files.analyzer.StorageAnalysisReport
import com.customos.files.analyzer.StorageAnalyzer
import com.customos.files.data.FileEngine
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyzerScreen(
    isEs: Boolean,
    onJumpToFolder: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<StorageAnalysisReport?>(null) }
    var scanning by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var pendingDeleteFiles by remember { mutableStateOf<List<File>?>(null) }

    LaunchedEffect(tick) {
        scanning = true
        report = withContext(Dispatchers.IO) { StorageAnalyzer.analyze() }
        scanning = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEs) "Analizador de almacenamiento" else "Storage Analyzer", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = { tick++ }, enabled = !scanning) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        val r = report
        if (scanning || r == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(if (isEs) "Analizando carpetas y duplicados SHA-256…" else "Scanning folders & SHA-256 duplicates…")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${FileEngine.formatSize(r.usedBytes)} / ${FileEngine.formatSize(r.totalBytes)}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            LinearProgressIndicator(
                                progress = { if (r.totalBytes > 0) (r.usedBytes.toFloat() / r.totalBytes).coerceIn(0f, 1f) else 0f },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(6.dp))
                            )
                            val cats = listOf(
                                (if (isEs) "Vídeos" else "Videos") to r.videosBytes,
                                (if (isEs) "Imágenes" else "Images") to r.imagesBytes,
                                (if (isEs) "Documentos" else "Docs") to r.docsBytes,
                                (if (isEs) "Audio" else "Audio") to r.audioBytes,
                                (if (isEs) "Comprimidos/APKs" else "Archives/APKs") to r.archivesBytes,
                                (if (isEs) "Otros" else "Other") to r.otherBytes,
                            )
                            cats.forEach { (label, bytes) ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, style = MaterialTheme.typography.bodySmall)
                                    Text(FileEngine.formatSize(bytes), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = if (isEs) "Carpetas que más ocupan" else "Heaviest folders",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(r.topFolders, key = { it.path }) { folder ->
                    Card(
                        onClick = { onJumpToFolder(folder.path) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folder.name, fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (isEs) "${folder.fileCount} archivos" else "${folder.fileCount} files",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(FileEngine.formatSize(folder.bytes), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                item {
                    Text(
                        text = if (isEs) "Duplicados exactos SHA-256 (${r.duplicateGroups.size})"
                        else "Exact SHA-256 duplicates (${r.duplicateGroups.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (r.duplicateGroups.isEmpty()) {
                    item {
                        Text(
                            text = if (isEs) "Sin duplicados detectados." else "No duplicates detected.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(r.duplicateGroups, key = { it.sha256 }) { group ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${group.files.first().name} ×${group.files.size} (${FileEngine.formatSize(group.wastedBytes)} extra)",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                group.files.forEach { f ->
                                    Text(f.absolutePath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingDeleteFiles = group.files.drop(1)
                                    }
                                ) {
                                    Text(if (isEs) "Conservar 1 y borrar ${group.files.size - 1}" else "Keep 1 & delete ${group.files.size - 1}")
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = if (isEs) "Archivos grandes (> 25 MB)" else "Large files (> 25 MB)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(r.largeFiles, key = { it.absolutePath }) { f ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text(
                                "${FileEngine.formatSize(f.length())} • ${f.parent ?: ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            pendingDeleteFiles = listOf(f)
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    pendingDeleteFiles?.let { files ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFiles = null },
            title = { Text(if (isEs) "Eliminar (${files.size})" else "Delete (${files.size})") },
            text = {
                Text(
                    if (files.size == 1) {
                        if (isEs) "¿Eliminar permanentemente «${files.first().name}»?"
                        else "Permanently delete \"${files.first().name}\"?"
                    } else {
                        if (isEs) "¿Eliminar permanentemente los ${files.size} archivos seleccionados?"
                        else "Permanently delete ${files.size} selected files?"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = files
                    pendingDeleteFiles = null
                    scope.launch(Dispatchers.IO) {
                        var deleted = 0
                        toDelete.forEach { if (it.delete()) deleted++ }
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                if (isEs) "Eliminados $deleted archivos" else "Deleted $deleted files",
                                Toast.LENGTH_SHORT
                            ).show()
                            tick++
                        }
                    }
                }) { Text(if (isEs) "Eliminar" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFiles = null }) {
                    Text(if (isEs) "Cancelar" else "Cancel")
                }
            }
        )
    }
}
