/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.customos.files.data.FileEngine
import com.customos.files.data.ViewerType
import com.customos.files.vault.PrivateVault
import com.customos.files.vault.VaultEntry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    isEs: Boolean,
    onViewDecryptedFile: (File, ViewerType) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var unlocked by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }

    // Automatically lock the vault whenever the Activity goes to background
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                unlocked = false
                entries = emptyList()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(unlocked, tick) {
        if (unlocked) {
            entries = withContext(Dispatchers.IO) { PrivateVault.listEntries(context) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEs) "Bóveda privada AES-256" else "Private Vault (AES-256)", fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (unlocked) {
                        IconButton(onClick = { unlocked = false; entries = emptyList() }) {
                            Icon(Icons.Rounded.Lock, contentDescription = null)
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (!unlocked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = if (isEs) "Bóveda cifrada con hardware Keystore" else "Hardware-backed AES-256-GCM Vault",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isEs) "Los archivos se cifran localmente con AES-256-GCM. Mantén pulsado cualquier archivo en el explorador para moverlo aquí."
                    else "Files are encrypted locally with AES-256-GCM. Long-press any file in Explorer to move it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = {
                        PrivateVault.authenticate(
                            context = context,
                            title = if (isEs) "Desbloquear Bóveda" else "Unlock Private Vault",
                            subtitle = if (isEs) "Usa tu huella, rostro o PIN" else "Verify with biometrics or device PIN",
                            onSuccess = { unlocked = true },
                            onError = { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(if (isEs) "Desbloquear bóveda" else "Unlock vault")
                }
            }
        } else if (entries.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isEs) "La bóveda está vacía. Desde el Explorador usa el menú ⋮ → «Mover a Bóveda Privada»."
                    else "Vault is empty. In Explorer tap ⋮ → \"Move to Private Vault\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch(Dispatchers.IO) {
                                    val temp = File(context.cacheDir, "vault_preview_${entry.originalName}")
                                    val ok = runCatching { PrivateVault.decryptToFile(context, entry, temp); true }.getOrDefault(false)
                                    withContext(Dispatchers.Main) {
                                        if (ok) {
                                            onViewDecryptedFile(temp, FileEngine.detectViewer(temp))
                                        }
                                    }
                                }
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.originalName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FileEngine.formatSize(entry.sizeBytes)} • ${FileEngine.formatDate(entry.addedAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            scope.launch(Dispatchers.IO) {
                                val restored = runCatching { PrivateVault.restoreEntry(context, entry, removeFromVault = true) }.getOrNull()
                                withContext(Dispatchers.Main) {
                                    tick++
                                    Toast.makeText(
                                        context,
                                        if (restored != null) (if (isEs) "Restaurado: ${restored.name}" else "Restored: ${restored.name}")
                                        else (if (isEs) "Error al restaurar" else "Restore failed"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }) { Icon(Icons.Rounded.Restore, contentDescription = null) }
                        IconButton(onClick = {
                            scope.launch(Dispatchers.IO) {
                                PrivateVault.deleteEntry(context, entry)
                                withContext(Dispatchers.Main) { tick++ }
                            }
                        }) { Icon(Icons.Rounded.Delete, contentDescription = null) }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
