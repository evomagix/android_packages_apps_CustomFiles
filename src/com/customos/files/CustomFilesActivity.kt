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
import com.customos.files.ui.AnalyzerScreen
import com.customos.files.ui.CustomFilesTheme
import com.customos.files.ui.ExplorerScreen
import com.customos.files.ui.VaultScreen
import com.customos.files.ui.WifiServerScreen
import com.customos.files.viewers.IntegratedFileViewer
import java.io.File
import java.util.Locale

class CustomFilesActivity : ComponentActivity() {

    private var externalFileToOpen by mutableStateOf<Pair<File, ViewerType>?>(null)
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
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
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

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

@Composable
private fun CustomFilesRoot(
    hasPermission: Boolean,
    externalViewer: Pair<File, ViewerType>?,
    onClearExternalViewer: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
) {
    val isEs = remember { Locale.getDefault().language.equals("es", ignoreCase = true) }
    var tab by remember { mutableIntStateOf(0) }
    var activeViewer by remember { mutableStateOf<Pair<File, ViewerType>?>(null) }
    var pendingJumpDir by remember { mutableStateOf<String?>(null) }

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
