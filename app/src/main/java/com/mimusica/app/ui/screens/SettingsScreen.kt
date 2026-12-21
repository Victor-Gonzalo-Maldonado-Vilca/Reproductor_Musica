package com.mimusica.app.ui.screens

import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Backup
import com.mimusica.app.data.BackupInfo
import com.mimusica.app.data.Backup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Contrast
import com.mimusica.app.ui.theme.ThemeMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import com.mimusica.app.data.ArtworkBase
import com.mimusica.app.data.ArtworkEffect
import com.mimusica.app.ui.AppActions
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.data.formatSize
import com.mimusica.app.ui.components.UserAvatar
import com.mimusica.app.ui.theme.Nocturne
import androidx.compose.foundation.lazy.items

@Composable
fun SettingsScreen(actions: AppActions, contentPadding: PaddingValues, onRescan: (onDone: () -> Unit) -> Unit) {
    var editingName by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    val songs = MusicRepository.songs
    var showArtwork by remember { mutableStateOf(false) }
    var showChangelog by remember { mutableStateOf(false) }
    var showSound by remember { mutableStateOf(false) }
    var showOnline by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }

    // ---------- Copia de seguridad ----------
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupBusy by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<BackupInfo?>(null) }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupBusy = true
        scope.launch {
            val ok = runCatching { Backup.write(context, uri) }.isSuccess
            backupBusy = false
            if (ok) actions.notify("Copia de seguridad guardada", Icons.Rounded.CloudDone)
            else actions.notify("No se pudo guardar la copia", Icons.Rounded.ErrorOutline)
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val info = Backup.read(context, uri)
            if (info == null) actions.notify("Ese archivo no es una copia de Nocturne", Icons.Rounded.ErrorOutline)
            else pendingRestore = info
        }
    }
    pendingRestore?.let { info ->
        val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(info.createdAt))
        ConfirmDialog(
            title = "¿Restaurar esta copia?",
            message = "Copia del $date (Nocturne ${info.appVersion}): ${info.favorites} en Me gusta y " +
                "${info.playlists} playlist${if (info.playlists == 1) "" else "s"}.\n\n" +
                "Reemplaza tus favoritos, playlists, estadísticas y ajustes actuales.",
            confirm = "Restaurar",
            onDismiss = { pendingRestore = null },
        ) {
            pendingRestore = null
            backupBusy = true
            scope.launch {
                val result = runCatching { Backup.restore(context, info) }.getOrNull()
                backupBusy = false
                when {
                    result == null -> actions.notify("No se pudo restaurar la copia", Icons.Rounded.ErrorOutline)
                    result.missing == 0 -> actions.notify("Copia restaurada", Icons.Rounded.Restore)
                    else -> actions.notify(
                        "Copia restaurada · ${result.missing} canci${if (result.missing == 1) "ón no está" else "ones no están"} en este teléfono",
                        Icons.Rounded.Restore,
                    )
                }
            }
        }
    }
    if (showChangelog) ChangelogSheet(onDismiss = { showChangelog = false })
    if (showArtwork) ArtworkStyleSheet(onDismiss = { showArtwork = false })
    if (showSound) SoundSheet(onDismiss = { showSound = false })
    if (showOnline) OnlineSettingsSheet(onDismiss = { showOnline = false })
    if (showAccount) AccountSheet(onDismiss = { showAccount = false })

    LazyColumn(contentPadding = contentPadding) {
        item {
            Text(
                "Ajustes", color = Nocturne.TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 14.dp),
            )
        }
        // ---------- Perfil ----------
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Nocturne.Surface)
                    .clickable { editingName = true }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatar(LibraryStore.userName, size = 48.dp) { editingName = true }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        LibraryStore.userName.ifBlank { "Tu nombre" },
                        color = Nocturne.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${songs.size} canciones  •  ${LibraryStore.playlists.size} playlists  •  ${LibraryStore.favorites.size} me gusta",
                        color = Nocturne.TextSecondary, fontSize = 13.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Rounded.Edit, "Editar nombre", tint = Nocturne.Cyan, modifier = Modifier.size(20.dp))
            }
        }

        // Cuenta de Google: sesión y, si es de administrador, modo administrador de la nube.
        item {
            Spacer(Modifier.height(10.dp))
            SettingRow(Icons.Rounded.AccountCircle, "Cuenta", accountSummary(), onClick = { showAccount = true })
        }

        item { Group("APARIENCIA") }
        item { ThemePicker() }
        item { AccentPicker() }
        item {
            // Todo lo de la carátula vive en su propia hoja: Ajustes no crece al sumar efectos.
            val base = LibraryStore.artworkBase
            val active = LibraryStore.artworkEffects.count { base in it.shapes }
            SettingRow(
                Icons.Rounded.Album, "Carátula",
                "${base.label} • " + when (active) {
                    0 -> "sin efectos"
                    1 -> "1 efecto"
                    else -> "$active efectos"
                },
                onClick = { showArtwork = true },
            )
        }

        item { Group("REPRODUCCIÓN") }
        item {
            // Ecualizador, crossfade y normalizar viven en su propia hoja.
            SettingRow(Icons.Rounded.Equalizer, "Sonido", soundSummary(), onClick = { showSound = true })
        }
        item {
            // Solo con Wi-Fi, datos usados, caché y descargas de la música de Drive.
            SettingRow(Icons.Rounded.Cloud, "Música online", onlineSummary(), onClick = { showOnline = true })
        }
        item {
            SettingRow(
                Icons.Rounded.GraphicEq, "Transición suave",
                "El volumen sube al reproducir y baja al pausar, sin cortes secos",
            ) {
                Switch(
                    checked = LibraryStore.smoothFade,
                    onCheckedChange = { LibraryStore.changeSmoothFade(it) },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = Nocturne.Purple,
                        checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                        uncheckedTrackColor = Nocturne.SurfaceHigher,
                    ),
                )
            }
        }
        item {
            SettingRow(
                Icons.Rounded.Timer, "Ocultar audios cortos",
                "No muestra archivos de menos de 30 segundos (notas de voz, tonos)",
            ) {
                Switch(
                    checked = LibraryStore.skipShortTracks,
                    onCheckedChange = { hide ->
                        LibraryStore.setSkipShort(hide)
                        onRescan { if (!hide) MusicRepository.markShortTracksSeen() }
                    },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = Nocturne.Purple,
                        checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                        uncheckedTrackColor = Nocturne.SurfaceHigher,
                    ),
                )
            }
        }

        item { Group("BIBLIOTECA") }
        item {
            SettingRow(
                Icons.Rounded.Refresh, "Volver a escanear",
                if (scanning) "Buscando música en tu teléfono…"
                else "${songs.size} canciones  •  ${formatSize(songs.sumOf { it.sizeBytes })}",
                onClick = {
                    if (!scanning) {
                        scanning = true
                        onRescan {
                            scanning = false
                            actions.notify("Biblioteca actualizada · ${MusicRepository.songs.size} canciones", Icons.Rounded.Refresh)
                        }
                    }
                },
            )
        }

        item { Group("COPIA DE SEGURIDAD") }
        item {
            SettingRow(
                Icons.Rounded.Backup, "Crear copia",
                if (backupBusy) "Un momento…" else "Guarda favoritos, playlists, estadísticas y ajustes en un archivo",
                onClick = { if (!backupBusy) createBackup.launch(Backup.suggestedName()) },
            )
        }
        item {
            SettingRow(
                Icons.Rounded.Restore, "Restaurar copia",
                "Recupera tus datos desde un archivo de copia (la música debe estar en el teléfono)",
                onClick = { if (!backupBusy) openBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
            )
        }

        item { Group("ACERCA DE") }
        item { SettingRow(Icons.Rounded.Shield, "Política de privacidad", "Nocturne no recopila tus datos", onClick = { showPrivacy = true }) }
        // Se lee de build.gradle.kts (versionName): así lo que ve el usuario nunca se desfasa.
        item {
            SettingRow(
                Icons.Rounded.NewReleases, "Novedades", "Qué cambió en cada actualización",
                onClick = { showChangelog = true },
            )
        }
        item {
            SettingRow(
                Icons.Rounded.Info, "Versión", "Nocturne ${com.mimusica.app.BuildConfig.VERSION_NAME}",
                onClick = { showChangelog = true },
            )
        }
    }

    if (editingName) {
        NameDialog(
            "Tu nombre", LibraryStore.userName, onDismiss = { editingName = false },
            icon = Icons.Rounded.Person, subtitle = "Así te saludará Nocturne en Inicio",
            placeholder = "¿Cómo te llamas?", maxLength = 30,
        ) {
            LibraryStore.saveUserName(it)
            editingName = false
        }
    }
    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            containerColor = Nocturne.Surface,
            title = { Text("Política de privacidad", color = Nocturne.TextPrimary) },
            text = {
                Text(
                    PRIVACY_TEXT, color = Nocturne.TextSecondary,
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("Entendido", color = Nocturne.Cyan) } },
        )
    }
}

const val PRIVACY_TEXT = """Nocturne reproduce los archivos de música guardados en tu teléfono.

• Acceso a audio: la app lee tus archivos de música solo para mostrarlos y reproducirlos. Nunca salen de tu dispositivo.
• Notificaciones: se usan únicamente para mostrar los controles de reproducción.
• Datos guardados: tus playlists, favoritos, historial y nombre se guardan solo en tu teléfono.
• Música online (opcional): si conectas una carpeta de Google Drive, la app se conecta a Google solo para leer esa carpeta y reproducir sus canciones.
• No usamos publicidad ni analíticas, y no compartimos datos con terceros.

Si desinstalas la app, toda esta información se borra."""

/** Tema: Sistema / Claro / Oscuro. El cambio se ve al instante. */
/** Color de acento: unas pocas combinaciones ya preparadas. */
@Composable
private fun AccentPicker() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Nocturne.Surface)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Palette, null, tint = Nocturne.Lavender, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Color de acento", color = Nocturne.TextPrimary, fontSize = 16.sp)
                Text(LibraryStore.accentTheme.label, color = Nocturne.TextSecondary, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            com.mimusica.app.ui.theme.AccentTheme.entries.forEach { a ->
                val selected = a == LibraryStore.accentTheme
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .then(if (selected) Modifier.border(2.5.dp, Nocturne.TextPrimary, androidx.compose.foundation.shape.CircleShape) else Modifier)
                        .padding(4.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(a.primary, a.secondary)))
                        .clickable { LibraryStore.changeAccentTheme(a) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(Icons.Rounded.Check, a.label, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ThemePicker() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Nocturne.Surface)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Contrast, null, tint = Nocturne.Lavender, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Tema", color = Nocturne.TextPrimary, fontSize = 16.sp)
                Text(
                    if (LibraryStore.themeMode == ThemeMode.System) "Igual que el teléfono (ahora ${if (Nocturne.isDark) "oscuro" else "claro"})"
                    else "Siempre ${LibraryStore.themeMode.label.lowercase()}",
                    color = Nocturne.TextSecondary, fontSize = 13.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Nocturne.SurfaceHigh)
                .padding(4.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                val selected = mode == LibraryStore.themeMode
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Nocturne.Surface else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { LibraryStore.changeThemeMode(mode) }
                        .padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when (mode) {
                            ThemeMode.System -> Icons.Rounded.PhoneAndroid
                            ThemeMode.Light -> Icons.Rounded.LightMode
                            ThemeMode.Dark -> Icons.Rounded.DarkMode
                        },
                        null, modifier = Modifier.size(16.dp),
                        tint = if (selected) Nocturne.Purple else Nocturne.TextSecondary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        mode.label, fontSize = 14.sp,
                        color = if (selected) Nocturne.TextPrimary else Nocturne.TextSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun Group(title: String) {
    Text(
        title, color = Nocturne.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Nocturne.Surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Nocturne.Lavender, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Nocturne.TextPrimary, fontSize = 16.sp)
            Text(subtitle, color = Nocturne.TextSecondary, fontSize = 13.sp)
        }
        when {
            trailing != null -> {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
            onClick != null -> Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Nocturne.TextSecondary)
        }
    }
}
