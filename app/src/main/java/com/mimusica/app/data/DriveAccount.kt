package com.mimusica.app.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.mimusica.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/** Qué puede hacer la cuenta con la música online. */
enum class AccountRole(val label: String) {
    /** Sin sesión: solo escucha con el enlace público. */
    Guest("Sin sesión"),
    /** Con sesión de Google, pero sin poder cambiar nada. */
    Listener("Oyente"),
    /** Correo de administrador: puede activar el modo administrador. */
    Admin("Administrador"),
}

/** Resultado de pedir permiso a Google: listo, falta que la persona acepte en la ventana de Google, o error. */
sealed interface AuthStep {
    class Done(val token: String) : AuthStep
    class NeedsConsent(val intent: PendingIntent) : AuthStep
    class Failed(val message: String) : AuthStep
}

/**
 * Cuenta de Google de Nocturne. Hay dos niveles de permiso, para no asustar a nadie:
 * 1. Sesión (solo el correo): para todas las personas.
 * 2. Modo administrador (permiso de Drive): solo si el correo está en ADMIN_EMAILS **y** Drive confirma
 *    que esa cuenta puede editar la carpeta. La seguridad real es la de Drive: la lista de correos solo decide
 *    qué se muestra, Google rechaza cualquier cambio de quien no tenga permiso.
 */
object DriveAccount {
    private const val SCOPE_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
    private const val SCOPE_PROFILE = "https://www.googleapis.com/auth/userinfo.profile"
    private const val SCOPE_DRIVE = "https://www.googleapis.com/auth/drive"

    var email by mutableStateOf<String?>(null)
        private set
    /** El modo administrador está activo: hay permiso de Drive y la carpeta se puede editar. */
    var adminMode by mutableStateOf(false)
        private set
    /** Nombre de la cuenta de Google (el último que se leyó al iniciar sesión). */
    var displayName: String? = null
        private set
    /** El último acceso que entregó Google fue rechazado (401): hay que descartarlo y pedir uno nuevo. */
    var tokenRejected = false
        private set
    var busy by mutableStateOf(false)
    /** Por qué falló la última comprobación de administrador (para mostrarlo en pantalla). */
    var detail = ""
    var message by mutableStateOf("")

    private lateinit var prefs: android.content.SharedPreferences

    private val adminEmails: Set<String> =
        BuildConfig.ADMIN_EMAILS.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    val role: AccountRole
        get() = when {
            email == null -> AccountRole.Guest
            email!!.lowercase() in adminEmails -> AccountRole.Admin
            else -> AccountRole.Listener
        }

    /** Hay correos de administrador configurados en esta compilación. */
    val adminConfigured get() = adminEmails.isNotEmpty()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("account", Context.MODE_PRIVATE)
        email = prefs.getString("email", null)
        adminMode = prefs.getBoolean("admin", false) && role == AccountRole.Admin
    }

    // ---------------- Pedir permiso a Google ----------------

    private suspend fun authorize(context: Context, vararg scopes: String): AuthStep = suspendCancellableCoroutine { cont ->
        val request = AuthorizationRequest.builder().setRequestedScopes(scopes.map { Scope(it) }).build()
        Identity.getAuthorizationClient(context).authorize(request)
            .addOnSuccessListener { r -> cont.resume(step(r)) }
            .addOnFailureListener { e -> cont.resume(AuthStep.Failed(e.message ?: "No se pudo conectar con Google")) }
    }

    private fun step(r: AuthorizationResult): AuthStep = when {
        r.hasResolution() -> AuthStep.NeedsConsent(r.pendingIntent!!)
        r.accessToken != null -> AuthStep.Done(r.accessToken!!)
        else -> AuthStep.Failed("Google no devolvió acceso")
    }

    /** Lo que devuelve la ventana de Google al aceptar (o cancelar). */
    fun fromIntent(context: Context, data: Intent?): AuthStep = runCatching {
        step(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    }.getOrElse { AuthStep.Failed("Se canceló el inicio de sesión") }

    /** Quita del teléfono un acceso que Google ya no acepta, para que el próximo sea nuevo. */
    suspend fun discardToken(context: Context, token: String) {
        withContext(Dispatchers.IO) { runCatching { com.google.android.gms.auth.GoogleAuthUtil.clearToken(context, token) } }
    }

    suspend fun startSignIn(context: Context): AuthStep = authorize(context, SCOPE_EMAIL, SCOPE_PROFILE)
    suspend fun startAdmin(context: Context): AuthStep = authorize(context, SCOPE_DRIVE)

    /**
     * Si ya hay sesión de Google pero todavía no se entró a la cuenta de Nocturne (por ejemplo, tras instalar
     * una versión nueva), se conecta sola y sin preguntar nada. No cambia tu nombre.
     */
    suspend fun reconnectCloud(context: Context) {
        if (email == null || !CloudAccount.configured || CloudAccount.signedIn || CloudAccount.connecting) return
        (authorize(context, SCOPE_EMAIL, SCOPE_PROFILE) as? AuthStep.Done)?.let { completeSignIn(it.token, updateName = false) }
    }

    // ---------------- Con el permiso concedido ----------------

    /** Con el permiso de correo ya dado: averigua quién es y guarda la sesión. */
    suspend fun completeSignIn(token: String, updateName: Boolean = true): Boolean {
        detail = ""
        tokenRejected = false
        val info = withContext(Dispatchers.IO) {
            runCatching {
                val c = URL("https://www.googleapis.com/oauth2/v3/userinfo").openConnection() as HttpURLConnection
                c.setRequestProperty("Authorization", "Bearer $token")
                try {
                    if (c.responseCode == 200) JSONObject(c.inputStream.bufferedReader().readText())
                    else {
                        val body = c.errorStream?.bufferedReader()?.readText().orEmpty().replace(Regex("\\s+"), " ").take(160)
                        detail = "Google respondió ${c.responseCode}: $body"
                        if (c.responseCode == 401) tokenRejected = true
                        null
                    }
                } finally { c.disconnect() }
            }.getOrElse { e -> detail = "No se pudo consultar a Google: ${e.message}"; null }
        }
        val mail = info?.optString("email")?.takeIf { it.isNotBlank() }
        if (mail == null) {
            if (info != null && detail.isEmpty()) detail = "Google no devolvió el correo (permiso de correo no concedido)."
            return false
        }
        email = mail
        prefs.edit { putString("email", mail) }
        // El nombre de la cuenta pasa a ser tu nombre en la app (lo puedes cambiar después en Ajustes).
        val name = info.optString("name").trim().takeIf { it.isNotEmpty() }
        displayName = name
        if (updateName) name?.let { LibraryStore.saveUserName(it) }
        // Misma sesión de Google, ahora también en tu cuenta de Nocturne (nube).
        CloudAccount.link(token, mail, name)
        return true
    }

    /** Con el permiso de Drive ya dado: comprueba que esta cuenta puede editar la carpeta de música. */
    suspend fun completeAdmin(token: String): Boolean {
        val folder = OnlineMusic.folderId
        if (folder == null) {
            detail = "La app no tiene carpeta de música configurada."
            return false
        }
        val canEdit = withContext(Dispatchers.IO) {
            runCatching {
                val u = "https://www.googleapis.com/drive/v3/files/$folder?fields=name,capabilities(canEdit)&supportsAllDrives=true"
                val c = URL(u).openConnection() as HttpURLConnection
                c.setRequestProperty("Authorization", "Bearer $token")
                try {
                    if (c.responseCode == 200) {
                        val o = JSONObject(c.inputStream.bufferedReader().readText())
                        val ok = o.getJSONObject("capabilities").getBoolean("canEdit")
                        if (!ok) detail = "Drive ve la carpeta \"${o.optString("name")}\" con esta cuenta, pero solo en modo lectura."
                        ok
                    } else {
                        val body = c.errorStream?.bufferedReader()?.readText().orEmpty()
                        val reason = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault(body.take(120))
                        detail = "Drive respondió ${c.responseCode}: $reason"
                        false
                    }
                } finally { c.disconnect() }
            }.getOrElse { e -> detail = "No se pudo consultar Drive: ${e.message}"; false }
        }
        adminMode = canEdit
        prefs.edit { putBoolean("admin", canEdit) }
        if (canEdit) detail = ""
        return canEdit
    }

    /**
     * Token de Drive para una acción de administrador. Si ya diste el permiso, Google lo entrega sin
     * preguntar; si hace falta aceptar otra vez, devuelve null y hay que volver a activar el modo administrador.
     */
    suspend fun adminToken(context: Context): String? =
        if (!adminMode) null else (authorize(context, SCOPE_DRIVE) as? AuthStep.Done)?.token

    fun disableAdmin() {
        adminMode = false
        prefs.edit { putBoolean("admin", false) }
    }

    /**
     * Cierra la sesión y, con [context], también quita los permisos que Google tenía guardados para esta app.
     * Así, al iniciar de nuevo, Google entrega un acceso nuevo (por ejemplo, tras cambiar el cliente en Google Cloud).
     */
    fun signOut(context: Context? = null) {
        val mail = email
        if (context != null && mail != null) {
            runCatching {
                val request = com.google.android.gms.auth.api.identity.RevokeAccessRequest.builder()
                    .setAccount(android.accounts.Account(mail, "com.google"))
                    .setScopes(listOf(Scope(SCOPE_EMAIL), Scope(SCOPE_PROFILE), Scope(SCOPE_DRIVE)))
                    .build()
                Identity.getAuthorizationClient(context).revokeAccess(request)
            }
        }
        CloudAccount.signOut()
        email = null
        adminMode = false
        prefs.edit { clear() }
    }
}
