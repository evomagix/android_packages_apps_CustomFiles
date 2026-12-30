/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.ui

import android.os.UserHandle
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Composable
fun CustomFilesTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val amoled = remember(dark) {
        dark && runCatching {
            Settings.Secure.getIntForUser(
                context.contentResolver, "custom_monet_amoled_black", 0, UserHandle.USER_CURRENT
            ) == 1
        }.getOrDefault(false)
    }

    val baseScheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val scheme = if (amoled) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF111114),
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
