/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.ui

import android.graphics.Bitmap
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.customos.files.data.ClipboardOp
import com.customos.files.data.FileCategory
import com.customos.files.data.FileClipboard
import com.customos.files.data.FileEngine
import com.customos.files.data.FileItem
import com.customos.files.data.SortMode
import com.customos.files.data.StorageRoot
import com.customos.files.data.ThumbnailCache
import com.customos.files.data.TrashBatch
import com.customos.files.data.ViewerType
import com.customos.files.data.ZipEngine
import com.customos.files.vault.PrivateVault
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class FileOpProgress(
    val title: String,
    val currentItem: String = "",
    val done: Int = 0,
    val total: Int = 0,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ExplorerScreen(
    isEs: Boolean,
    initialDirPath: String?,
    onConsumedInitialDir: () -> Unit,
    onOpenFile: (File, ViewerType) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentDir by remember { mutableStateOf<File?>(null) }
    var activeCategory by remember { mutableStateOf<FileCategory?>(null) }
    var storageRoots by remember { mutableStateOf<List<StorageRoot>>(emptyList()) }
    var items by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var gridView by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(SortMode.NAME_ASC) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboard by remember { mutableStateOf<FileClipboard?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var detailTarget by remember { mutableStateOf<FileItem?>(null) }
    var confirmDelete by remember { mutableStateOf<List<File>?>(null) }

    var activeOp by remember { mutableStateOf<FileOpProgress?>(null) }
    var activeOpCancel by remember { mutableStateOf<AtomicBoolean?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingTrashBatch by remember { mutableStateOf<TrashBatch?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { FileEngine.purgeAllStaleTrash(context) }
    }

    LaunchedEffect(initialDirPath) {
        if (!initialDirPath.isNullOrBlank()) {
            val f = File(initialDirPath)
            if (f.exists() && f.isDirectory) {
                activeCategory = null
                currentDir = f
            }
            onConsumedInitialDir()
        }
    }

    LaunchedEffect(currentDir, activeCategory, showHidden, sortMode, searchQuery, searchActive, refreshTick) {
        loading = true
        withContext(Dispatchers.IO) {
            storageRoots = FileEngine.getStorageRoots(context, isEs)
            items = when {
                searchActive && searchQuery.isNotBlank() -> {
                    val base = currentDir ?: Environment.getExternalStorageDirectory()
                    FileEngine.searchRecursive(base, searchQuery, showHidden)
                }
                activeCategory != null -> FileEngine.queryCategory(activeCategory!!)
                currentDir != null -> FileEngine.listDirectory(currentDir!!, showHidden, sortMode)
                else -> emptyList()
            }
        }
        loading = false
    }

    val inSelection = selectedPaths.isNotEmpty()
    val inListing = currentDir != null || activeCategory != null || (searchActive && searchQuery.isNotBlank())

    fun navigateUp() {
        when {
            inSelection -> selectedPaths = emptySet()
            searchActive -> {
                searchActive = false
                searchQuery = ""
            }
            activeCategory != null -> activeCategory = null
            currentDir != null -> {
                val parent = currentDir?.parentFile
                val isRoot = storageRoots.any { it.path == currentDir?.absolutePath }
                currentDir = if (isRoot || parent == null || !parent.canRead()) null else parent
            }
        }
    }

    BackHandler(enabled = inSelection || inListing || searchActive) {
        navigateUp()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (inSelection) {
                TopAppBar(
                    title = { Text("${selectedPaths.size}") },
                    navigationIcon = {
                        IconButton(onClick = { selectedPaths = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            clipboard = FileClipboard(selectedPaths.toList(), ClipboardOp.COPY)
                            selectedPaths = emptySet()
                            Toast.makeText(context, if (isEs) "Copiado al portapapeles" else "Copied", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Rounded.ContentCopy, contentDescription = null) }
                        IconButton(onClick = {
                            clipboard = FileClipboard(selectedPaths.toList(), ClipboardOp.MOVE)
                            selectedPaths = emptySet()
                            Toast.makeText(context, if (isEs) "Cortado para mover" else "Cut to move", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Rounded.ContentCut, contentDescription = null) }
                        IconButton(onClick = {
                            val srcs = selectedPaths.map { File(it) }
                            val destDir = currentDir ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                            val cancelFlag = AtomicBoolean(false)
                            val finishedFlag = AtomicBoolean(false)
                            val opTitle = if (isEs) "Comprimiendo ZIP…" else "Creating ZIP…"
                            activeOpCancel = cancelFlag
                            activeOp = FileOpProgress(title = opTitle, total = srcs.size)
                            selectedPaths = emptySet()
                            scope.launch(Dispatchers.IO) {
                                val outZip = FileEngine.uniqueTarget(destDir, "archivo.zip")
                                val n = try {
                                    runCatching {
                                        ZipEngine.createZip(
                                            sources = srcs,
                                            outputZip = outZip,
                                            isCancelled = { cancelFlag.get() },
                                            onProgress = { done, total, name ->
                                                if (!finishedFlag.get()) {
                                                    scope.launch(Dispatchers.Main) {
                                                        if (!finishedFlag.get()) {
                                                            activeOp = FileOpProgress(opTitle, name, done, total)
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }.getOrDefault(-1)
                                } finally {
                                    finishedFlag.set(true)
                                }
                                withContext(NonCancellable + Dispatchers.Main) {
                                    activeOp = null
                                    activeOpCancel = null
                                    refreshTick++
                                    val msg = when {
                                        n == -2 || cancelFlag.get() -> if (isEs) "Compresión cancelada" else "Compression cancelled"
                                        n >= 0 -> if (isEs) "ZIP creado: ${outZip.name}" else "ZIP created: ${outZip.name}"
                                        else -> if (isEs) "Error al comprimir" else "Compression failed"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }) { Icon(Icons.Rounded.FolderZip, contentDescription = null) }
                        IconButton(onClick = {
                            val files = selectedPaths.map { File(it) }.filter { it.isFile }
                            scope.launch(Dispatchers.IO) {
                                var locked = 0
                                for (f in files) {
                                    runCatching { PrivateVault.lockFile(context, f, deleteOriginal = true); locked++ }
                                }
                                withContext(Dispatchers.Main) {
                                    selectedPaths = emptySet()
                                    refreshTick++
                                    Toast.makeText(
                                        context,
                                        if (isEs) "$locked archivos movidos a la bóveda" else "$locked files moved to vault",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }) { Icon(Icons.Rounded.Lock, contentDescription = null) }
                        IconButton(onClick = {
                            FileEngine.shareFiles(context, selectedPaths.map { File(it) })
                            selectedPaths = emptySet()
                        }) { Icon(Icons.Rounded.Share, contentDescription = null) }
                        IconButton(onClick = {
                            confirmDelete = selectedPaths.map { File(it) }
                        }) { Icon(Icons.Rounded.Delete, contentDescription = null) }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = when {
                                activeCategory != null -> if (isEs) activeCategory!!.labelEs else activeCategory!!.labelEn
                                currentDir != null -> currentDir!!.name.ifBlank { "/" }
                                else -> if (isEs) "Archivos CustomOS" else "CustomFiles"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    navigationIcon = {
                        if (inListing || searchActive) {
                            IconButton(onClick = { navigateUp() }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            searchActive = !searchActive
                            if (!searchActive) searchQuery = ""
                        }) { Icon(Icons.Rounded.Search, contentDescription = null) }
                        if (inListing) {
                            IconButton(onClick = { gridView = !gridView }) {
                                Icon(
                                    if (gridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                    contentDescription = null
                                )
                            }
                        }
                        if (currentDir != null) {
                            IconButton(onClick = { showHidden = !showHidden }) {
                                Icon(
                                    if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    contentDescription = null
                                )
                            }
                            Box {
                                IconButton(onClick = { sortMenuOpen = true }) {
                                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null)
                                }
                                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                    SortMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = { Text(if (isEs) mode.labelEs else mode.labelEn) },
                                            onClick = { sortMode = mode; sortMenuOpen = false }
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (currentDir != null && !inSelection) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    if (clipboard != null) {
                        FloatingActionButton(
                            onClick = {
                                val clip = clipboard ?: return@FloatingActionButton
                                val dst = currentDir ?: return@FloatingActionButton
                                val isMove = clip.operation == ClipboardOp.MOVE
                                val cancelFlag = AtomicBoolean(false)
                                val finishedFlag = AtomicBoolean(false)
                                val opTitle = if (isMove) {
                                    if (isEs) "Moviendo archivos…" else "Moving files…"
                                } else {
                                    if (isEs) "Copiando archivos…" else "Copying files…"
                                }
                                activeOpCancel = cancelFlag
                                activeOp = FileOpProgress(title = opTitle, total = clip.paths.size)
                                scope.launch(Dispatchers.IO) {
                                    val count = try {
                                        FileEngine.copyOrMove(
                                            sources = clip.paths.map { File(it) },
                                            targetDir = dst,
                                            move = isMove,
                                            isCancelled = { cancelFlag.get() },
                                            onProgress = { done, total, name ->
                                                if (!finishedFlag.get()) {
                                                    scope.launch(Dispatchers.Main) {
                                                        if (!finishedFlag.get()) {
                                                            activeOp = FileOpProgress(opTitle, name, done, total)
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    } finally {
                                        finishedFlag.set(true)
                                    }
                                    withContext(NonCancellable + Dispatchers.Main) {
                                        val wasCancelled = cancelFlag.get()
                                        activeOp = null
                                        activeOpCancel = null
                                        if (!wasCancelled) {
                                            clipboard = null
                                        }
                                        refreshTick++
                                        Toast.makeText(
                                            context,
                                            if (wasCancelled) (if (isEs) "Operación cancelada" else "Operation cancelled")
                                            else (if (isEs) "$count elementos pegados" else "$count items pasted"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null)
                        }
                    }
                    FloatingActionButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (searchActive) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text(if (isEs) "Buscar archivos o carpetas…" else "Search files or folders…") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (currentDir != null && !searchActive) {
                BreadcrumbBar(currentDir!!, onNavigate = { currentDir = it })
            }

            if (!inListing) {
                ExplorerHomeDashboard(
                    isEs = isEs,
                    roots = storageRoots,
                    onOpenDir = { currentDir = it },
                    onSelectCategory = { activeCategory = it }
                )
            } else if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isEs) "Carpeta vacía" else "Folder is empty",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (gridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 116.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 92.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    gridItems(items, key = { it.path }) { item ->
                        val selected = item.path in selectedPaths
                        FileGridItem(
                            item = item,
                            selected = selected,
                            isEs = isEs,
                            onClick = {
                                if (inSelection) {
                                    selectedPaths = if (selected) selectedPaths - item.path else selectedPaths + item.path
                                } else if (item.isDirectory) {
                                    activeCategory = null
                                    currentDir = item.file
                                } else {
                                    onOpenFile(item.file, FileEngine.detectViewer(item.file))
                                }
                            },
                            onLongClick = {
                                selectedPaths = if (selected) selectedPaths - item.path else selectedPaths + item.path
                            },
                            onRename = { renameTarget = item },
                            onDetails = { detailTarget = item },
                            onVault = {
                                if (item.file.isFile) {
                                    scope.launch(Dispatchers.IO) {
                                        val ok = runCatching { PrivateVault.lockFile(context, item.file, true); true }.getOrDefault(false)
                                        withContext(Dispatchers.Main) {
                                            refreshTick++
                                            Toast.makeText(
                                                context,
                                                if (ok) (if (isEs) "Movido a la bóveda privada" else "Moved to private vault")
                                                else (if (isEs) "Error al cifrar" else "Encryption failed"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            },
                            onShare = { FileEngine.shareFiles(context, listOf(item.file)) },
                            onDelete = { confirmDelete = listOf(item.file) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 92.dp)
                ) {
                    items(items, key = { it.path }) { item ->
                        val selected = item.path in selectedPaths
                        FileRowItem(
                            item = item,
                            selected = selected,
                            isEs = isEs,
                            onClick = {
                                if (inSelection) {
                                    selectedPaths = if (selected) selectedPaths - item.path else selectedPaths + item.path
                                } else if (item.isDirectory) {
                                    activeCategory = null
                                    currentDir = item.file
                                } else {
                                    onOpenFile(item.file, FileEngine.detectViewer(item.file))
                                }
                            },
                            onLongClick = {
                                selectedPaths = if (selected) selectedPaths - item.path else selectedPaths + item.path
                            },
                            onRename = { renameTarget = item },
                            onDetails = { detailTarget = item },
                            onVault = {
                                if (item.file.isFile) {
                                    scope.launch(Dispatchers.IO) {
                                        val ok = runCatching { PrivateVault.lockFile(context, item.file, true); true }.getOrDefault(false)
                                        withContext(Dispatchers.Main) {
                                            refreshTick++
                                            Toast.makeText(
                                                context,
                                                if (ok) (if (isEs) "Movido a la bóveda privada" else "Moved to private vault")
                                                else (if (isEs) "Error al cifrar" else "Encryption failed"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            },
                            onShare = { FileEngine.shareFiles(context, listOf(item.file)) },
                            onDelete = { confirmDelete = listOf(item.file) }
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 68.dp))
                    }
                }
            }
        }
    }

    if (showCreateDialog && currentDir != null) {
        var name by remember { mutableStateOf("") }
        var isFolder by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(if (isEs) "Crear nuevo" else "Create new") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = { isFolder = true },
                            label = { Text(if (isEs) "Carpeta" else "Folder") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(18.dp)) }
                        )
                        AssistChip(
                            onClick = { isFolder = false },
                            label = { Text(if (isEs) "Archivo .txt" else "Text file") },
                            leadingIcon = { Icon(Icons.Rounded.Description, null, Modifier.size(18.dp)) }
                        )
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        placeholder = { Text(if (isFolder) (if (isEs) "Nombre de carpeta" else "Folder name") else "nota.txt") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = name.trim()
                    if (clean.isNotEmpty()) {
                        val target = File(currentDir!!, clean)
                        runCatching { if (isFolder) target.mkdirs() else target.createNewFile() }
                        refreshTick++
                    }
                    showCreateDialog = false
                }) { Text(if (isEs) "Crear" else "Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text(if (isEs) "Cancelar" else "Cancel") }
            }
        )
    }

    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(if (isEs) "Renombrar" else "Rename") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newName.trim()
                    if (clean.isNotEmpty() && clean != target.name) {
                        target.file.renameTo(File(target.file.parentFile, clean))
                        refreshTick++
                    }
                    renameTarget = null
                }) { Text(if (isEs) "Guardar" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(if (isEs) "Cancelar" else "Cancel") }
            }
        )
    }

    detailTarget?.let { item ->
        var sha256 by remember(item) { mutableStateOf<String?>(null) }
        var folderCount by remember(item) { mutableStateOf<Int?>(null) }
        LaunchedEffect(item) {
            if (item.isDirectory) {
                folderCount = withContext(Dispatchers.IO) { item.file.list()?.size ?: 0 }
            } else if (item.file.isFile && item.sizeBytes <= 250L * 1024L * 1024L) {
                sha256 = withContext(Dispatchers.IO) { FileEngine.computeSha256(item.file) }
            }
        }
        AlertDialog(
            onDismissRequest = { detailTarget = null },
            title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${if (isEs) "Ruta" else "Path"}: ${item.path}", style = MaterialTheme.typography.bodySmall)
                    if (item.isDirectory) {
                        val countText = folderCount?.toString() ?: "…"
                        Text(
                            "${if (isEs) "Elementos" else "Items"}: $countText",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text("${if (isEs) "Tamaño" else "Size"}: ${FileEngine.formatSize(item.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("${if (isEs) "Modificado" else "Modified"}: ${FileEngine.formatDate(item.lastModified)}", style = MaterialTheme.typography.bodySmall)
                    if (sha256 != null) {
                        Text("SHA-256:\n$sha256", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailTarget = null }) { Text("OK") }
            }
        )
    }

    confirmDelete?.let { files ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(if (isEs) "Eliminar (${files.size})" else "Delete (${files.size})") },
            text = {
                Text(
                    if (isEs) "¿Mover los elementos seleccionados a la papelera? Podrás deshacerlo inmediatamente."
                    else "Move selected items to trash? You can undo immediately."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val toTrash = files
                    confirmDelete = null
                    selectedPaths = emptySet()
                    scope.launch {
                        val prev = pendingTrashBatch
                        pendingTrashBatch = null
                        val batch = withContext(Dispatchers.IO) {
                            if (prev != null) FileEngine.purgeTrash(prev)
                            FileEngine.moveToTrash(context, toTrash)
                        }
                        if (batch.entries.isEmpty()) {
                            refreshTick++
                            return@launch
                        }
                        pendingTrashBatch = batch
                        refreshTick++
                        val result = snackbarHostState.showSnackbar(
                            message = if (isEs) "${batch.entries.size} elementos eliminados"
                            else "${batch.entries.size} items deleted",
                            actionLabel = if (isEs) "Deshacer" else "Undo",
                            duration = SnackbarDuration.Long
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            val restored = withContext(Dispatchers.IO) { FileEngine.restoreTrash(batch) }
                            if (pendingTrashBatch == batch) pendingTrashBatch = null
                            refreshTick++
                            Toast.makeText(
                                context,
                                if (isEs) "Restaurados $restored elementos" else "Restored $restored items",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            withContext(Dispatchers.IO) { FileEngine.purgeTrash(batch) }
                            if (pendingTrashBatch == batch) pendingTrashBatch = null
                        }
                    }
                }) { Text(if (isEs) "Eliminar" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(if (isEs) "Cancelar" else "Cancel") }
            }
        )
    }

    activeOp?.let { op ->
        AlertDialog(
            onDismissRequest = { /* Keep modal while running; use Cancel button */ },
            title = { Text(op.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (op.total > 0) {
                        LinearProgressIndicator(
                            progress = { (op.done.toFloat() / op.total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "${op.done} / ${op.total}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (op.currentItem.isNotBlank()) {
                        Text(
                            text = op.currentItem,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    activeOpCancel?.set(true)
                }) { Text(if (isEs) "Cancelar" else "Cancel") }
            }
        )
    }
}

@Composable
private fun BreadcrumbBar(dir: File, onNavigate: (File) -> Unit) {
    val segments = remember(dir) {
        val list = mutableListOf<File>()
        var cur: File? = dir
        while (cur != null && cur.absolutePath != "/") {
            list.add(cur)
            if (cur.absolutePath == "/storage/emulated/0") break
            cur = cur.parentFile
        }
        list.reversed()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, seg ->
            val label = if (seg.absolutePath == "/storage/emulated/0") "Interno" else seg.name
            AssistChip(
                onClick = { onNavigate(seg) },
                label = { Text(label, maxLines = 1) }
            )
            if (idx < segments.lastIndex) {
                Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ExplorerHomeDashboard(
    isEs: Boolean,
    roots: List<StorageRoot>,
    onOpenDir: (File) -> Unit,
    onSelectCategory: (FileCategory) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = if (isEs) "Almacenamiento" else "Storage",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        items(roots, key = { it.id }) { root ->
            Card(
                onClick = { onOpenDir(File(root.path)) },
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (root.isRemovable) Icons.Rounded.Usb else Icons.Rounded.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(root.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = "${FileEngine.formatSize(root.usedBytes)} / ${FileEngine.formatSize(root.totalBytes)} • " +
                                    "${FileEngine.formatSize(root.freeBytes)} " + (if (isEs) "libres" else "free"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { root.usedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                }
            }
        }

        item {
            Text(
                text = if (isEs) "Accesos rápidos" else "Quick access",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            val extRoot = Environment.getExternalStorageDirectory()
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    (if (isEs) "Descargas" else "Downloads") to File(extRoot, Environment.DIRECTORY_DOWNLOADS),
                    "DCIM" to File(extRoot, Environment.DIRECTORY_DCIM),
                    "Android/data" to File(extRoot, "Android/data"),
                    "Android/obb" to File(extRoot, "Android/obb"),
                ).forEach { (lbl, f) ->
                    AssistChip(
                        onClick = { if (f.exists()) onOpenDir(f) },
                        label = { Text(lbl) },
                        leadingIcon = { Icon(Icons.Rounded.Folder, null, Modifier.size(18.dp)) }
                    )
                }
            }
        }

        item {
            Text(
                text = if (isEs) "Categorías" else "Categories",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        items(FileCategory.entries.chunked(2)) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { cat ->
                    Card(
                        onClick = { onSelectCategory(cat) },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(categoryIcon(cat), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (isEs) cat.labelEs else cat.labelEn,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun categoryIcon(cat: FileCategory): ImageVector = when (cat) {
    FileCategory.IMAGES -> Icons.Rounded.Image
    FileCategory.VIDEOS -> Icons.Rounded.VideoFile
    FileCategory.AUDIO -> Icons.Rounded.AudioFile
    FileCategory.DOCUMENTS -> Icons.Rounded.Description
    FileCategory.ARCHIVES -> Icons.Rounded.FolderZip
    FileCategory.APKS -> Icons.Rounded.Android
    FileCategory.DOWNLOADS -> Icons.Rounded.Download
}

private fun fileIcon(item: FileItem): ImageVector = when {
    item.isDirectory -> Icons.Rounded.Folder
    item.extension == "pdf" -> Icons.Rounded.PictureAsPdf
    item.extension in setOf("zip", "jar", "tar", "gz", "7z", "rar") -> Icons.Rounded.FolderZip
    item.extension == "apk" -> Icons.Rounded.Android
    item.extension in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "dng") -> Icons.Rounded.Image
    item.extension in setOf("mp4", "mkv", "webm", "mov", "avi") -> Icons.Rounded.VideoFile
    item.extension in setOf("mp3", "flac", "wav", "ogg", "opus", "m4a") -> Icons.Rounded.AudioFile
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

@Composable
private fun FileThumbnail(
    item: FileItem,
    selected: Boolean,
    size: Dp,
    decodePx: Int,
    modifier: Modifier = Modifier,
) {
    val supportsThumb = remember(item.path, item.isDirectory) { FileEngine.supportsThumbnail(item.file) }
    var bitmap by remember(item.path, item.lastModified, decodePx) {
        mutableStateOf<Bitmap?>(if (supportsThumb) ThumbnailCache.getCached(item.file, decodePx) else null)
    }

    LaunchedEffect(item.path, item.lastModified, decodePx, supportsThumb) {
        if (supportsThumb && bitmap == null) {
            bitmap = ThumbnailCache.loadThumbnail(item.file, decodePx)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (FileEngine.isVideo(item.file)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size((size.value * 0.42f).dp.coerceIn(18.dp, 36.dp))
                    )
                }
            }
        } else {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else fileIcon(item),
                contentDescription = null,
                tint = if (item.isDirectory || selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size((size.value * 0.72f).dp.coerceIn(28.dp, 48.dp))
            )
        }
        if (selected && bmp != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridItem(
    item: FileItem,
    selected: Boolean,
    isEs: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onVault: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.surfaceContainerLow

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                FileThumbnail(
                    item = item,
                    selected = selected,
                    size = 96.dp,
                    decodePx = 256,
                    modifier = Modifier.fillMaxSize()
                )
                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (isEs) "Renombrar" else "Rename") },
                            onClick = { menuOpen = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isEs) "Detalles y SHA-256" else "Details & SHA-256") },
                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                            onClick = { menuOpen = false; onDetails() }
                        )
                        if (!item.isDirectory) {
                            DropdownMenuItem(
                                text = { Text(if (isEs) "Mover a Bóveda Privada" else "Move to Private Vault") },
                                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                                onClick = { menuOpen = false; onVault() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isEs) "Compartir" else "Share") },
                                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                onClick = { menuOpen = false; onShare() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(if (isEs) "Eliminar" else "Delete") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (item.isDirectory) FontWeight.Medium else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (item.isDirectory) (if (isEs) "Carpeta" else "Folder")
                else FileEngine.formatSize(item.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRowItem(
    item: FileItem,
    selected: Boolean,
    isEs: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onVault: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    else MaterialTheme.colorScheme.surface

    Surface(color = bg) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileThumbnail(
                item = item,
                selected = selected,
                size = 42.dp,
                decodePx = 128
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (item.isDirectory) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = if (item.isDirectory) {
                    if (isEs) "Carpeta • ${FileEngine.formatDate(item.lastModified)}"
                    else "Folder • ${FileEngine.formatDate(item.lastModified)}"
                } else {
                    "${FileEngine.formatSize(item.sizeBytes)} • ${FileEngine.formatDate(item.lastModified)}"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = null)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (isEs) "Renombrar" else "Rename") },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isEs) "Detalles y SHA-256" else "Details & SHA-256") },
                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                        onClick = { menuOpen = false; onDetails() }
                    )
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text(if (isEs) "Mover a Bóveda Privada" else "Move to Private Vault") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                            onClick = { menuOpen = false; onVault() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isEs) "Compartir" else "Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, null) },
                            onClick = { menuOpen = false; onShare() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (isEs) "Eliminar" else "Delete") },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}
