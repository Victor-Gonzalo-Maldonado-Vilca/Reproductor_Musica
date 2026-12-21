package com.mimusica.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.Song
import com.mimusica.app.data.SongCover
import com.mimusica.app.data.SongFiles
import com.mimusica.app.data.UNKNOWN_ARTIST
import com.mimusica.app.data.isOnline
import com.mimusica.app.data.SongTags
import com.mimusica.app.ui.components.Artwork
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.launch

/**
 * Editar la información de una canción: portada, título, artista, álbum, género y año.
 * Todo se guarda dentro del archivo (ver SongFiles.writeTags).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSongSheet(song: Song, onDismiss: () -> Unit, onSave: (SongTags, SongCover?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var cover by remember { mutableStateOf<SongCover?>(null) }
    var coverError by remember { mutableStateOf(false) }

    // Se rellenan con lo que de verdad tiene el archivo (tarda unos milisegundos).
    LaunchedEffect(song.id) {
        // Online: no hay archivo en el teléfono; se parte de lo que muestra la app.
        if (song.isOnline) {
            artist = song.artist.takeUnless { it == UNKNOWN_ARTIST }.orEmpty()
            album = song.album
            return@LaunchedEffect
        }
        val tags = SongFiles.readTags(context, song)
        title = tags.title
        artist = tags.artist
        album = tags.album
        genre = tags.genre
        year = tags.year
    }

    // Selector de fotos del sistema: no necesita permisos.
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val prepared = SongFiles.prepareCover(context, uri)
            coverError = prepared == null
            if (prepared != null) cover = prepared
        }
    }
    fun chooseCover() = pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Nocturne.Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp),
        ) {
            // ---------- Encabezado ----------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Editar información", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("${song.format}  •  ${song.path.substringAfterLast('/')}", color = Nocturne.TextMuted, fontSize = 13.sp, maxLines = 1)
                }
                Icon(
                    Icons.Rounded.Close, "Cerrar", tint = Nocturne.TextSecondary,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onDismiss).padding(8.dp).size(22.dp),
                )
            }
            Spacer(Modifier.height(20.dp))

            // ---------- Portada ----------
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(176.dp)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .shadow(24.dp, RoundedCornerShape(22.dp), ambientColor = Nocturne.Purple, spotColor = Nocturne.Cyan)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { chooseCover() },
                    ) {
                        val picked = cover
                        if (picked != null) {
                            Image(picked.preview.asImageBitmap(), "Portada nueva", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Artwork(song, 176.dp, corner = 22.dp, rankColors = true)
                        }
                    }
                    // Botón de cámara en la esquina, como en los perfiles.
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Nocturne.Purple, Nocturne.Cyan)))
                            .border(3.dp, Nocturne.Surface, CircleShape)
                            .clickable { chooseCover() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, "Cambiar portada", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        coverError -> "No se pudo abrir esa imagen"
                        cover != null -> "Portada nueva lista para guardar"
                        else -> "Toca la portada para cambiarla"
                    },
                    color = if (coverError) Nocturne.Danger else Nocturne.TextSecondary,
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(20.dp))

            // ---------- Datos ----------
            SectionLabel("CANCIÓN")
            EditField("Título", title, Icons.Rounded.MusicNote) { title = it }
            EditField("Artista", artist, Icons.Rounded.Person) { artist = it }
            Spacer(Modifier.height(14.dp))
            SectionLabel("ÁLBUM")
            EditField("Álbum", album, Icons.Rounded.Album) { album = it }
            if (!song.isOnline) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EditField("Género", genre, Icons.Rounded.Category, Modifier.weight(1f)) { genre = it }
                EditField(
                    "Año", year, Icons.Rounded.CalendarMonth, Modifier.width(128.dp),
                    keyboard = KeyboardType.Number,
                ) { v -> year = v.filter { it.isDigit() }.take(4) }
            }
            Spacer(Modifier.height(14.dp))

            // ---------- Aviso ----------
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Nocturne.SurfaceHigh)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Info, null, tint = Nocturne.Cyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (song.isOnline && com.mimusica.app.data.DriveAccount.adminMode)
                        "Como administrador, los cambios se escriben dentro del archivo de tu Drive y en su nombre. Tarda unos segundos."
                    else if (song.isOnline) "Los cambios se guardan en Nocturne. El archivo de tu Drive no se modifica."
                    else "Los cambios se guardan dentro del archivo: también se verán en otras apps y en tu computadora.",
                    color = Nocturne.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
            Spacer(Modifier.height(20.dp))

            // ---------- Botones ----------
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Nocturne.SurfaceHigher, RoundedCornerShape(14.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Text("Cancelar", color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium) }
                val canSave = title.isNotBlank()
                Box(
                    Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (canSave) Brush.linearGradient(listOf(Nocturne.Purple, Nocturne.Cyan))
                            else Brush.linearGradient(listOf(Nocturne.SurfaceHigher, Nocturne.SurfaceHigher)),
                        )
                        .clickable(enabled = canSave) { onSave(SongTags(title, artist, album, genre, year), cover) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Guardar", color = if (canSave) Color.White else Nocturne.TextMuted,
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text, color = Nocturne.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun EditField(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(120)) },
        label = { Text(label) },
        leadingIcon = { Icon(icon, null, modifier = Modifier.size(20.dp)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Nocturne.Purple,
            unfocusedBorderColor = Nocturne.SurfaceHigher,
            focusedTextColor = Nocturne.TextPrimary,
            unfocusedTextColor = Nocturne.TextPrimary,
            focusedLabelColor = Nocturne.Cyan,
            unfocusedLabelColor = Nocturne.TextSecondary,
            focusedLeadingIconColor = Nocturne.Cyan,
            unfocusedLeadingIconColor = Nocturne.TextMuted,
            cursorColor = Nocturne.Cyan,
        ),
        modifier = modifier.padding(bottom = 10.dp),
    )
}
