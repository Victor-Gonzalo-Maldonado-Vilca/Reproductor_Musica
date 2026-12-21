package com.mimusica.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.CACHE_SIZES_MB
import com.mimusica.app.data.OnlineStorage
import com.mimusica.app.data.formatBytes
import com.mimusica.app.ui.theme.Nocturne

/** Resumen corto para la fila de Ajustes. */
fun onlineSummary(): String = buildList {
    add(if (OnlineStorage.wifiOnly) "Solo Wi-Fi" else "Wi-Fi y datos")
    if (OnlineStorage.downloaded.isNotEmpty()) add("${OnlineStorage.downloaded.size} descargadas")
    add("Caché ${sizeLabel(OnlineStorage.cacheLimitMb)}")
}.joinToString("  •  ")

private fun sizeLabel(mb: Int) = if (mb >= 1024) "${mb / 1024} GB" else "$mb MB"

/**
 * Hoja "Música online": solo con Wi-Fi, datos gastados este mes, caché de lo escuchado
 * y canciones descargadas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineSettingsSheet(onDismiss: () -> Unit) {
    // Los tamaños en disco no son estado de Compose: se vuelven a medir al vaciar o borrar.
    var refresh by remember { mutableIntStateOf(0) }
    var confirmDownloads by remember { mutableStateOf(false) }
    val cacheUsed = remember(refresh, OnlineStorage.cacheLimitMb) { OnlineStorage.cacheBytes }
    val downloadsUsed = remember(refresh, OnlineStorage.downloaded) { OnlineStorage.downloadsBytes }

    if (confirmDownloads) {
        ConfirmDialog(
            title = "¿Borrar las descargas?",
            message = "Se borran del teléfono (de Descargas/Nocturne) las ${OnlineStorage.downloaded.size} canciones descargadas. " +
                "Siguen en tu Drive y las puedes volver a descargar.",
            confirm = "Borrar",
            onDismiss = { confirmDownloads = false },
        ) {
            confirmDownloads = false
            OnlineStorage.removeAllDownloads()
            refresh++
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Nocturne.Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text("Música online", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Datos, caché y descargas de tu música de Drive", color = Nocturne.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            // ---------- Ahorro de datos ----------
            Card {
                CardHeader(
                    Icons.Rounded.Wifi, "Solo con Wi-Fi",
                    "Con datos móviles solo suena lo descargado o lo que ya escuchaste",
                ) {
                    NocturneSwitch(OnlineStorage.wifiOnly) { OnlineStorage.changeWifiOnly(it) }
                }
            }
            Spacer(Modifier.height(12.dp))

            // ---------- Datos usados ----------
            Card {
                CardHeader(Icons.Rounded.DataUsage, "Datos usados este mes", "Lo que bajó Nocturne para la música online") {
                    SmallButton("Reiniciar") { OnlineStorage.resetUsage() }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    UsageBox("Wi-Fi", formatBytes(OnlineStorage.wifiBytes), Nocturne.Cyan, Modifier.weight(1f))
                    UsageBox("Datos móviles", formatBytes(OnlineStorage.mobileBytes), Nocturne.Lavender, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))

            // ---------- Caché ----------
            Card {
                CardHeader(
                    Icons.Rounded.SdStorage, "Caché de lo escuchado",
                    "Usando ${formatBytes(cacheUsed)} de ${sizeLabel(OnlineStorage.cacheLimitMb)}. Lo repetido suena sin internet.",
                ) {
                    SmallButton("Vaciar") { OnlineStorage.clearCache(); refresh++ }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CACHE_SIZES_MB.forEach { mb ->
                        val on = mb == OnlineStorage.cacheLimitMb
                        Text(
                            sizeLabel(mb),
                            color = if (on) Color.White else Nocturne.TextSecondary,
                            fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (on) Nocturne.Purple else Nocturne.SurfaceHigher)
                                .clickable { OnlineStorage.changeCacheLimit(mb); refresh++ }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // ---------- Descargas ----------
            Card {
                val n = OnlineStorage.downloaded.size
                CardHeader(
                    Icons.Rounded.DownloadDone, "Descargadas",
                    when {
                        OnlineStorage.queue.isNotEmpty() -> "Descargando… faltan ${OnlineStorage.queue.size}"
                        n == 0 -> "Toca ⋮ en una canción online, o el botón ⬇ de un artista o álbum"
                        else -> "${if (n == 1) "1 canción" else "$n canciones"}  •  ${formatBytes(downloadsUsed)}"
                    },
                ) {
                    if (n > 0) SmallButton("Borrar", Nocturne.Danger) { confirmDownloads = true }
                }
            }
        }
    }
}

@Composable
private fun UsageBox(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Nocturne.Surface)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.padding(end = 6.dp).clip(CircleShape).background(color).padding(4.dp))
            Text(label, color = Nocturne.TextSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, color = Nocturne.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SmallButton(label: String, color: Color = Nocturne.Cyan, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(CircleShape)
            .background(Nocturne.SurfaceHigher)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
