package com.mimusica.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.data.AccountRole
import com.mimusica.app.data.AuthStep
import com.mimusica.app.data.CloudAccount
import com.mimusica.app.data.CloudSync
import com.mimusica.app.data.DriveAccount
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.launch

/** Resumen corto para la fila de Ajustes. */
fun accountSummary(): String = when {
    DriveAccount.email == null -> "Sin sesión"
    DriveAccount.adminMode -> "${DriveAccount.email}  •  Administrador activo"
    else -> "${DriveAccount.email}  •  ${DriveAccount.role.label}"
}

/** Cuenta de Google: iniciar sesión y, si el correo es de administrador, activar ese modo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingAdmin by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var returned by remember { mutableStateOf<Intent?>(null) }
    var returnedTick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        returned = res.data
        returnedTick++
    }

    suspend fun handle(step: AuthStep, admin: Boolean, retried: Boolean = false) {
        when (step) {
            is AuthStep.NeedsConsent -> {
                pendingAdmin = admin
                launcher.launch(IntentSenderRequest.Builder(step.intent).build())
                return
            }
            is AuthStep.Failed -> DriveAccount.message = step.message
            is AuthStep.Done -> if (admin) {
                DriveAccount.message =
                    if (DriveAccount.completeAdmin(step.token)) "Modo administrador activado"
                    else "No se pudo activar el modo administrador. ${DriveAccount.detail}"
            } else {
                val ok = DriveAccount.completeSignIn(step.token)
                if (!ok && DriveAccount.tokenRejected && !retried) {
                    // Google entregó un acceso viejo que ya no vale: se descarta y se pide uno nuevo.
                    DriveAccount.discardToken(context, step.token)
                    handle(DriveAccount.startSignIn(context), admin = false, retried = true)
                    return
                }
                DriveAccount.message = if (ok) "Sesión iniciada" else "No pudimos leer tu correo. ${DriveAccount.detail}"
            }
        }
        DriveAccount.busy = false
    }

    // Al abrir Cuenta con sesión iniciada: si la cuenta de Nocturne no está conectada, se conecta sola.
    LaunchedEffect(DriveAccount.email) { DriveAccount.reconnectCloud(context) }

    LaunchedEffect(returnedTick) {
        if (returnedTick > 0) handle(DriveAccount.fromIntent(context, returned), pendingAdmin)
    }

    fun start(admin: Boolean) {
        DriveAccount.busy = true
        DriveAccount.message = ""
        scope.launch {
            handle(if (admin) DriveAccount.startAdmin(context) else DriveAccount.startSignIn(context), admin)
        }
    }

    if (showStats) AdminStatsSheet(onDismiss = { showStats = false })

    ModalBottomSheet(
        onDismissRequest = { DriveAccount.message = ""; onDismiss() },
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
            Text("Cuenta", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Tu cuenta de Google para la música online", color = Nocturne.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            val email = DriveAccount.email
            Card {
                if (email == null) {
                    CardHeader(
                        Icons.Rounded.AccountCircle, "Sin sesión",
                        "Puedes escuchar sin iniciar sesión. La cuenta sirve para administrar la música.",
                    ) {}
                    Spacer(Modifier.height(14.dp))
                    AccountButton(if (DriveAccount.busy) "Conectando…" else "Iniciar sesión con Google", enabled = !DriveAccount.busy) { start(false) }
                } else {
                    CardHeader(Icons.Rounded.AccountCircle, email, "Rol: ${DriveAccount.role.label}") {}
                    if (CloudAccount.configured) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when {
                                CloudAccount.signedIn -> "Cuenta de Nocturne conectada"
                                CloudAccount.error.isNotEmpty() -> "Sin conexión con tu cuenta de Nocturne. ${CloudAccount.error}"
                                else -> "Conectando con tu cuenta de Nocturne…"
                            },
                            color = when {
                                CloudAccount.signedIn -> Nocturne.Cyan
                                CloudAccount.error.isNotEmpty() -> Nocturne.Danger
                                else -> Nocturne.TextSecondary
                            }, fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    AccountButton("Cerrar sesión", Nocturne.Danger) { DriveAccount.signOut(context); DriveAccount.message = "" }
                }
            }

            if (email != null && CloudAccount.signedIn) {
                Spacer(Modifier.height(12.dp))
                Card {
                    CardHeader(
                        Icons.Rounded.CloudSync, "Tus datos en la nube",
                        when {
                            CloudSync.busy -> "Sincronizando…"
                            CloudSync.error.isNotEmpty() -> "No se pudo sincronizar: ${CloudSync.error}"
                            CloudSync.lastSync > 0 -> "Me gusta, playlists y estadísticas. Última vez: " +
                                android.text.format.DateUtils.getRelativeTimeSpanString(CloudSync.lastSync, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS)
                            else -> "Me gusta, playlists y estadísticas se guardan en tu cuenta."
                        },
                    ) {}
                    Spacer(Modifier.height(14.dp))
                    AccountButton(if (CloudSync.busy) "Sincronizando…" else "Sincronizar ahora", enabled = !CloudSync.busy) {
                        scope.launch {
                            val err = CloudSync.syncNow(context)
                            DriveAccount.message = if (err == null) "Datos sincronizados" else ""
                        }
                    }
                }
            }

            if (email != null && DriveAccount.role == AccountRole.Admin) {
                Spacer(Modifier.height(12.dp))
                Card {
                    CardHeader(
                        Icons.Rounded.AdminPanelSettings, "Modo administrador",
                        if (DriveAccount.adminMode) "Activo: esta cuenta puede editar la carpeta de Drive"
                        else "Pide permiso de Drive para poder cambiar la carpeta",
                    ) {}
                    Spacer(Modifier.height(14.dp))
                    if (DriveAccount.adminMode && CloudAccount.signedIn) {
                        AccountButton("Estadísticas de la nube") { showStats = true }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (DriveAccount.adminMode) AccountButton("Desactivar", Nocturne.Danger) { DriveAccount.disableAdmin() }
                    else AccountButton(if (DriveAccount.busy) "Conectando…" else "Activar modo administrador", enabled = !DriveAccount.busy) { start(true) }
                }
            }

            if (DriveAccount.message.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(DriveAccount.message, color = Nocturne.TextSecondary, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun AccountButton(label: String, color: Color = Nocturne.Cyan, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = if (enabled) 0.14f else 0.06f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
