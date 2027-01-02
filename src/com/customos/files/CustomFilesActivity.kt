/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.customos.files.data.FileEngine
import com.customos.files.data.ViewerType
import com.customos.files.server.WifiFileServerService
import com.customos.files.ui.AnalyzerScreen
import com.customos.files.ui.CustomFilesTheme
import com.customos.files.ui.ExplorerScreen
import com.customos.files.ui.QuickWifiShareDialog
import com.customos.files.ui.VaultScreen
import com.customos.files.ui.WifiServerScreen
import com.customos.files.viewers.IntegratedFileViewer
import java.io.File
import java.util.Locale

class CustomFilesActivity : ComponentActivity() {

    private var externalFileToOpen by mutableStateOf<Pair<File, ViewerType>?>(null)
    private var quickShareFileName by mutableStateOf<String?>(null)
    private var hasAllFilesAccess by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasAllFilesAccess = Environment.isExternalStorageManager()
        handleIncomingIntent(intent)

        setContent {
            CustomFilesTheme {
                CustomFilesRoot(
                    hasPermission = hasAllFilesAccess,
                    externalViewer = externalFileToOpen,
                    quickShareFileName = quickShareFileName,
                    onDismissQuickShare = { quickShareFileName = null },
                    onStopQuickShare = {
                        WifiFileServerService.stopFileShare(this@CustomFilesActivity)
                        quickShareFileName = null
                    },
                    onClearExternalViewer = {
                        val f = externalFileToOpen?.first
                        if (f != null && f.absolutePath.startsWith(cacheDir.absolutePath)) {
                            f.delete()
                        }
                        externalFileToOpen = null
                    },
                    onRequestAllFilesAccess = {
                        runCatching {
                            startActivity(
                                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                    data = Uri.parse("package:$packageName")
                                }
                            )
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAllFilesAccess = Environment.isExternalStorageManager()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_VIEW -> handleViewIntent(intent)
            Intent.ACTION_SEND -> handleSendIntent(intent)
        }
    }

    private fun handleViewIntent(intent: Intent) {
        val uri = intent.data ?: return
        if (uri.scheme == "file" && uri.path != null) {
            val f = File(uri.path!!)
            if (f.exists()) {
                externalFileToOpen = f to FileEngine.detectViewer(f)
                return
            }
        }
        // Copy content:// URI into cache for safe integrated viewing
        runCatching {
            val name = queryDisplayName(uri) ?: "document"
            val tmp = File(cacheDir, "view_${System.currentTimeMillis()}_$name")
            contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output, 65536) }
            }
            if (tmp.exists()) {
                externalFileToOpen = tmp to FileEngine.detectViewer(tmp)
            }
        }
    }

    private fun handleSendIntent(intent: Intent) {
        val mime = intent.type ?: "application/octet-stream"
        val streamUri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

        if (streamUri != null) {
            if (streamUri.scheme == "file" && streamUri.path != null) {
                val f = File(streamUri.path!!)
                if (f.exists() && f.isFile) {
                    quickShareFileName = f.name
                    WifiFileServerService.startFileShare(
                        context = this,
                        name = f.name,
                        mimeType = FileEngine.getMimeType(f).let { if (it == "*/*") mime else it },
                        filePath = f.absolutePath,
                        sizeBytes = f.length(),
                    )
                    return
                }
            }
            val meta = queryDisplayMeta(streamUri)
            val resolvedMime = contentResolver.getType(streamUri) ?: mime
            val displayName = meta.first?.takeIf { it.isNotBlank() }
                ?: streamUri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "shared_file"
            val cachedShare = if (meta.second in 0L..(32L * 1024L * 1024L)) {
                copyStreamToShareCache(streamUri, displayName)
            } else {
                null
            }
            quickShareFileName = displayName
            if (cachedShare != null) {
                WifiFileServerService.startFileShare(
                    context = this,
                    name = displayName,
                    mimeType = resolvedMime,
                    filePath = cachedShare.absolutePath,
                    sizeBytes = cachedShare.length(),
                )
            } else {
                WifiFileServerService.startFileShare(
                    context = this,
                    name = displayName,
                    mimeType = resolvedMime,
                    uri = streamUri,
                    sizeBytes = meta.second,
                )
            }
            return
        }

        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (!sharedText.isNullOrEmpty()) {
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val txtName = if (subject != null) "$subject.txt" else "shared_text.txt"
            quickShareFileName = txtName
            WifiFileServerService.startFileShare(
                context = this,
                name = txtName,
                mimeType = "text/plain; charset=utf-8",
                textContent = sharedText,
            )
        }
    }

    private fun copyStreamToShareCache(uri: Uri, name: String): File? = runCatching {
        val shareDir = File(cacheDir, "wifi_share").apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }
        val safeName = File(name).name.replace(Regex("""[\r\n\t/\\:*?"<>|]"""), "_").ifBlank { "shared_file" }
        val dst = File(shareDir, safeName)
        contentResolver.openInputStream(uri)?.use { input ->
            dst.outputStream().use { output -> input.copyTo(output, 65536) }
        }
        dst.takeIf { it.exists() && it.length() > 0L }
    }.getOrNull()

    private fun queryDisplayName(uri: Uri): String? = queryDisplayMeta(uri).first

    private fun queryDisplayMeta(uri: Uri): Pair<String?, Long> = runCatching {
        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameIdx >= 0 && !c.isNull(nameIdx)) c.getString(nameIdx) else null
                val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else -1L
                name to size
            } else {
                null to -1L
            }
        } ?: (null to -1L)
    }.getOrDefault(null to -1L)
}

@Composable
private fun CustomFilesRoot(
    hasPermission: Boolean,
    externalViewer: Pair<File, ViewerType>?,
    quickShareFileName: String?,
    onDismissQuickShare: () -> Unit,
    onStopQuickShare: () -> Unit,
    onClearExternalViewer: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
) {
    val isEs = remember { Locale.getDefault().language.equals("es", ignoreCase = true) }
    var tab by remember { mutableIntStateOf(0) }
    var activeViewer by remember { mutableStateOf<Pair<File, ViewerType>?>(null) }
    var pendingJumpDir by remember { mutableStateOf<String?>(null) }

    if (quickShareFileName != null) {
        QuickWifiShareDialog(
            fileName = quickShareFileName,
            onDismiss = onDismissQuickShare,
            onStopSharing = onStopQuickShare,
        )
    }

    val openViewer = externalViewer ?: activeViewer
    if (openViewer != null) {
        IntegratedFileViewer(
            file = openViewer.first,
            viewerType = openViewer.second,
            isEs = isEs,
            onClose = {
                if (externalViewer != null) {
                    onClearExternalViewer()
                } else {
                    val f = activeViewer?.first
                    if (f != null && f.name.startsWith("vault_preview_")) {
                        f.delete()
                    }
                    activeViewer = null
                }
            }
        )
        return
    }

    if (!hasPermission) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (isEs) "Acceso completo al almacenamiento" else "All files access required",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (isEs) "Concede permiso de gestión de archivos para explorar carpetas, Android/data, USB OTG y analizar duplicados."
                else "Grant all files access to browse folders, Android/data, USB OTG, and analyze duplicates.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onRequestAllFilesAccess) {
                Text(if (isEs) "Conceder permiso" else "Grant permission")
            }
        }
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                    label = { Text(if (isEs) "Archivos" else "Files") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Rounded.PieChart, contentDescription = null) },
                    label = { Text(if (isEs) "Analizar" else "Analyze") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                    label = { Text(if (isEs) "Bóveda" else "Vault") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Rounded.Wifi, contentDescription = null) },
                    label = { Text("Wi-Fi") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            when (tab) {
                0 -> ExplorerScreen(
                    isEs = isEs,
                    initialDirPath = pendingJumpDir,
                    onConsumedInitialDir = { pendingJumpDir = null },
                    onOpenFile = { f, vt -> activeViewer = f to vt }
                )
                1 -> AnalyzerScreen(
                    isEs = isEs,
                    onJumpToFolder = { path ->
                        pendingJumpDir = path
                        tab = 0
                    }
                )
                2 -> VaultScreen(
                    isEs = isEs,
                    onViewDecryptedFile = { f, vt -> activeViewer = f to vt }
                )
                3 -> WifiServerScreen(isEs = isEs)
            }
        }
    }
}
