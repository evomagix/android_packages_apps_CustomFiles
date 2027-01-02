/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.customos.files.R
import com.customos.files.server.QrCodeGenerator
import com.customos.files.server.WifiFileServerService
import kotlin.random.Random

@Composable
fun QrCodeBox(
    content: String,
    size: Dp = 200.dp,
) {
    val qrBitmap = remember(content) {
        QrCodeGenerator.generate(content, sizePx = 512, margin = 1)
    }
    if (qrBitmap != null) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = content,
                filterQuality = FilterQuality.None,
                modifier = Modifier.size(size)
            )
        }
    }
}

@Composable
fun QuickWifiShareDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onStopSharing: () -> Unit,
) {
    val context = LocalContext.current
    val state by WifiFileServerService.state.collectAsState()
    val shareUrl = state.shareUrl
    val copiedMsg = stringResource(R.string.quick_wifi_share_copied)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Rounded.QrCode2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.quick_wifi_share_title),
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = state.sharedFileName.ifBlank { fileName },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )

                if (state.running && shareUrl.isNotBlank()) {
                    QrCodeBox(content = shareUrl, size = 200.dp)

                    Text(
                        text = shareUrl,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )

                    FilledTonalButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                                ClipData.newPlainText("Share URL", shareUrl)
                            )
                            Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.quick_wifi_share_copy))
                    }

                    Text(
                        text = stringResource(R.string.quick_wifi_share_scan_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.quick_wifi_share_starting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        },
        confirmButton = {
            Button(onClick = onStopSharing) {
                Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.quick_wifi_share_stop))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.quick_wifi_share_close))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiServerScreen(isEs: Boolean) {
    val context = LocalContext.current
    val state by WifiFileServerService.state.collectAsState()
    var usePin by remember { mutableStateOf(true) }
    var pin by remember { mutableStateOf("%04d".format(Random.nextInt(1000, 9999))) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEs) "Servidor Wi-Fi (PC sin cable)" else "Wi-Fi File Server", fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = if (state.running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (state.running) {
                            if (isEs) "Servidor activo en tu red Wi-Fi" else "Server running on your Wi-Fi"
                        } else {
                            if (isEs) "Servidor detenido" else "Server stopped"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (state.running) {
                        val qrTarget = if (state.shareOnly && state.shareUrl.isNotBlank()) {
                            state.shareUrl
                        } else {
                            state.url
                        }
                        if (qrTarget.isNotBlank()) {
                            QrCodeBox(content = qrTarget, size = 188.dp)
                            Text(
                                text = stringResource(R.string.wifi_server_qr_hint),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = qrTarget,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            IconButton(onClick = {
                                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                                    ClipData.newPlainText("URL", qrTarget)
                                )
                                Toast.makeText(context, if (isEs) "URL copiada" else "URL copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                            }
                        }
                        if (state.sharedFileName.isNotBlank() && state.shareUrl.isNotBlank()) {
                            Text(
                                text = "${stringResource(R.string.quick_wifi_share_title)}: ${state.sharedFileName}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.secondary,
                                textAlign = TextAlign.Center
                            )
                            if (!state.shareOnly) {
                                Text(
                                    text = state.shareUrl,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        if (state.pin.isNotEmpty() && !state.shareOnly) {
                            Text(
                                text = "PIN: ${state.pin}",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (state.shareOnly) {
                                stringResource(R.string.quick_wifi_share_scan_hint)
                            } else if (isEs) {
                                "Abre esta dirección en el navegador del PC para explorar, descargar y subir archivos."
                            } else {
                                "Open this URL in your PC browser to browse, download, and upload files."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (!state.running) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isEs) "Proteger con PIN de sesión" else "Protect with session PIN", fontWeight = FontWeight.Medium)
                        Text(
                            if (usePin) "PIN: $pin" else (if (isEs) "Acceso abierto en la red local" else "Open access on local LAN"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = usePin, onCheckedChange = { usePin = it })
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (state.running) {
                OutlinedButton(
                    onClick = { WifiFileServerService.stop(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isEs) "Detener servidor" else "Stop server")
                }
            } else {
                Button(
                    onClick = {
                        val nextPin = if (usePin) pin else ""
                        WifiFileServerService.start(
                            context = context,
                            rootPath = Environment.getExternalStorageDirectory().absolutePath,
                            pin = nextPin,
                            port = 8080
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isEs) "Iniciar servidor Wi-Fi" else "Start Wi-Fi server")
                }
            }
        }
    }
}
