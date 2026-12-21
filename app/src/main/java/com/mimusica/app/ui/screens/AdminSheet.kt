package com.mimusica.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.DriveAdmin
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.launch

private const val PREVIEW_MAX = 40

/** Herramientas de administrador sobre la carpeta de Drive. Por ahora: renombrar con vista previa. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val plan = remember(refresh, OnlineMusic.songs, DriveAdmin.running) { DriveAdmin.plan() }
    var confirm by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }

    if (confirm) {
        ConfirmDialog(
            title = "¿Renombrar ${plan.size} archivos en Drive?",
            message = "Se cambian los nombres en tu Drive (no el contenido). Los archivos conservan su identidad, " +
                "así que no se pierden estadísticas ni Me gusta. Después puedes deshacerlo desde aquí.",
            confirm = "Renombrar",
            onDismiss = { confirm = false },
        ) {
            confirm = false
            scope.launch { DriveAdmin.applyRenames(context, plan); refresh++ }
        }
    }
    if (confirmUndo) {
        ConfirmDialog(
            title = "¿Deshacer el último renombrado?",
            message = "Los ${DriveAdmin.undoCount} archivos vuelven al nombre que tenían antes.",
            confirm = "Deshacer",
            onDismiss = { confirmUndo = false },
        ) {
            confirmUndo = false
            scope.launch { DriveAdmin.undoLast(context); refresh++ }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { DriveAdmin.message = ""; onDismiss() },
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
            Text("Administrar la nube", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Cambios reales en tu carpeta de Drive", color = Nocturne.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            Card {
                CardHeader(
                    Icons.Rounded.DriveFileRenameOutline, "Renombrar como \"Artista - Título\"",
                    when {
                        DriveAdmin.running -> "Renombrando… ${DriveAdmin.done} de ${DriveAdmin.total}"
                        plan.isEmpty() -> "Todos los archivos ya tienen su nombre correcto"
                        else -> "${plan.size} archivos cambiarían. Revisa la lista antes de aplicar."
                    },
                ) {}
                if (plan.isNotEmpty() && !DriveAdmin.running) {
                    Spacer(Modifier.height(12.dp))
                    plan.take(PREVIEW_MAX).forEach { item ->
                        Text(item.oldName, color = Nocturne.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("→ ${item.newName}", color = Nocturne.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                    }
                    if (plan.size > PREVIEW_MAX) {
                        Text("…y ${plan.size - PREVIEW_MAX} más", color = Nocturne.TextSecondary, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    AdminButton("Renombrar ${plan.size} archivos") { confirm = true }
                }
            }

            if (DriveAdmin.undoCount > 0 && !DriveAdmin.running) {
                Spacer(Modifier.height(12.dp))
                AdminButton("Deshacer el último renombrado (${DriveAdmin.undoCount})", Nocturne.Danger) { confirmUndo = true }
            }
            if (DriveAdmin.message.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(DriveAdmin.message, color = Nocturne.TextSecondary, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun AdminButton(label: String, color: Color = Nocturne.Cyan, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
