package com.mimusica.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.data.OnlineState
import com.mimusica.app.ui.AppActions
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.launch

/** Cada cuánto se vuelve a leer la carpeta sola al abrir la pestaña. */
private const val AUTO_REFRESH_MS = 10 * 60_000L

/**
 * Cabecera de la pestaña Online: conectar la carpeta de Drive, su estado (cuántas canciones,
 * cuándo se actualizó, errores) y los botones Actualizar / Cambiar carpeta.
 */
@Composable
fun OnlineHeader(actions: AppActions) {
    val scope = rememberCoroutineScope()
    var askLink by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    val state = OnlineMusic.state

    // Al abrir la pestaña, si hace rato que no se lee la carpeta, se actualiza sola.
    LaunchedEffect(OnlineMusic.folderId) {
        if (OnlineMusic.folderId != null && System.currentTimeMillis() - OnlineMusic.lastSync > AUTO_REFRESH_MS) {
            OnlineMusic.refresh()
        }
    }

    if (askLink) {
        NameDialog(
            "Carpeta de Google Drive", "", onDismiss = { askLink = false },
            icon = Icons.Rounded.Link,
            subtitle = "Pega el enlace de la carpeta compartida (\"Cualquier persona con el enlace\")",
            placeholder = "https://drive.google.com/drive/folders/…",
            confirmLabel = "Conectar", maxLength = 300,
        ) { text ->
            val id = OnlineMusic.parseFolderId(text)
            if (id == null) {
                actions.notify("Ese no parece un enlace de carpeta de Drive", Icons.Rounded.LinkOff)
            } else {
                askLink = false
                OnlineMusic.setFolder(id)
                scope.launch {
                    OnlineMusic.refresh()
                    if (OnlineMusic.state == OnlineState.Idle) {
                        actions.notify("Carpeta conectada · ${OnlineMusic.songs.size} canciones", Icons.Rounded.Cloud)
                    }
                }
            }
        }
    }
    if (confirmForget) {
        ConfirmDialog(
            title = "¿Desconectar la carpeta?",
            message = "Nocturne dejará de mostrar la música online. Tus archivos en Drive no se tocan.",
            confirm = "Desconectar",
            onDismiss = { confirmForget = false },
        ) {
            confirmForget = false
            OnlineMusic.forgetFolder()
        }
    }

    when (state) {
        OnlineState.NoKey -> SetupCard(
            Icons.Rounded.Key, "Falta la clave de Google Drive",
            "Crea el archivo drive.properties con tu clave (DRIVE_API_KEY) en la carpeta del proyecto y vuelve a instalar la app.",
        )
        OnlineState.NoFolder -> SetupCard(
            Icons.Rounded.Cloud, "Tu música, por internet",
            "Sube canciones a una carpeta de tu Google Drive, compártela con el enlace y pégalo aquí. " +
                "Se escuchan sin ocupar espacio en el teléfono.",
            button = "Pegar enlace de la carpeta",
        ) { askLink = true }
        else -> StatusCard(
            state = state,
            onRefresh = { scope.launch { OnlineMusic.refresh() } },
            onChange = { askLink = true },
            onForget = { confirmForget = true },
        )
    }
}

@Composable
private fun SetupCard(
    icon: ImageVector,
    title: String,
    text: String,
    button: String? = null,
    onClick: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Nocturne.Surface)
            .padding(20.dp),
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Nocturne.Accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = Nocturne.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(text, color = Nocturne.TextSecondary, fontSize = 14.sp)
        if (button != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                button, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Nocturne.Accent)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun StatusCard(state: OnlineState, onRefresh: () -> Unit, onChange: () -> Unit, onForget: () -> Unit) {
    val loading = state == OnlineState.Loading
    val error = (state as? OnlineState.Error)?.message
    val spin = rememberInfiniteTransition(label = "sync")
    val angle by spin.animateFloat(
        0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "syncAngle",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Nocturne.Surface)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (error != null) Nocturne.DangerDim else Nocturne.PurpleDim),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when {
                        error != null -> Icons.Rounded.CloudOff
                        loading -> Icons.Rounded.CloudSync
                        else -> Icons.Rounded.Cloud
                    },
                    null,
                    tint = if (error != null) Nocturne.Danger else Nocturne.Lavender,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Google Drive", color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        loading -> "Leyendo tu carpeta…"
                        error != null -> error
                        else -> "${OnlineMusic.songs.size} canciones  •  ${syncLabel(OnlineMusic.lastSync)}"
                    },
                    color = if (error != null) Nocturne.Danger else Nocturne.TextSecondary, fontSize = 13.sp,
                )
            }
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Nocturne.SurfaceHigh)
                    .clickable(enabled = !loading, onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Refresh, "Actualizar", tint = Nocturne.Cyan,
                    modifier = Modifier.size(22.dp).then(if (loading) Modifier.rotate(angle) else Modifier),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallPill(Icons.Rounded.Link, "Cambiar carpeta", onChange)
            SmallPill(Icons.Rounded.LinkOff, "Desconectar", onForget)
        }
    }
}

@Composable
private fun SmallPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(Nocturne.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Nocturne.TextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Nocturne.TextSecondary, fontSize = 13.sp)
    }
}

private fun syncLabel(at: Long): String {
    if (at == 0L) return "sin actualizar"
    val min = (System.currentTimeMillis() - at) / 60_000
    return when {
        min < 1 -> "actualizado recién"
        min < 60 -> "actualizado hace $min min"
        min < 24 * 60 -> "actualizado hace ${min / 60} h"
        else -> "actualizado hace ${min / (24 * 60)} días"
    }
}
