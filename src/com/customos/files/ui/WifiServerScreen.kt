/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.customos.files.server.WifiFileServerService
import kotlin.random.Random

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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = if (state.running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(56.dp)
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = state.url,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(onClick = {
                                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                                    ClipData.newPlainText("URL", state.url)
                                )
                                Toast.makeText(context, if (isEs) "URL copiada" else "URL copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                            }
                        }
                        if (state.pin.isNotEmpty()) {
                            Text(
                                text = "PIN: ${state.pin}",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (isEs) "Abre esta dirección en el navegador del PC para explorar, descargar y subir archivos."
                            else "Open this URL in your PC browser to browse, download, and upload files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
