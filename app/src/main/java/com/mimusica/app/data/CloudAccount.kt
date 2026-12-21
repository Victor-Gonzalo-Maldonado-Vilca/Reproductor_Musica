package com.mimusica.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.mimusica.app.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Cuenta de Nocturne en la nube (Firebase). Cada persona que inicia sesión con Google tiene su propio perfil
 * en `users/{uid}`; ahí irán después sus Me gusta, playlists y estadísticas. La música sigue saliendo de Drive:
 * esta cuenta no hace falta para escuchar.
 *
 * Si no hay firebase.properties (tools/firebase_config.py), todo esto queda apagado y la app funciona igual.
 */
object CloudAccount {
    val configured: Boolean get() = BuildConfig.FIREBASE_PROJECT_ID.isNotBlank() && BuildConfig.FIREBASE_APP_ID.isNotBlank()

    /** Identificador de la persona en la nube, o null si no hay sesión. */
    var uid by mutableStateOf<String?>(null)
        private set
    /** Último error al conectar con la nube (para mostrarlo en Cuenta). */
    var error by mutableStateOf("")
        private set

    val signedIn get() = uid != null

    /** Se está conectando ahora mismo. */
    var connecting by mutableStateOf(false)
        private set

    fun init(context: Context) {
        if (!configured) return
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .build(),
            )
        }
        // Firebase recuerda la sesión por sí solo.
        uid = FirebaseAuth.getInstance().currentUser?.uid
    }

    /** Con el permiso de correo y perfil de Google ya dado: entra a Firebase y crea o actualiza el perfil. */
    suspend fun link(googleAccessToken: String, email: String, name: String?) {
        if (!configured) return
        error = ""
        connecting = true
        try {
            val auth = FirebaseAuth.getInstance()
            val user = auth.signInWithCredential(GoogleAuthProvider.getCredential(null, googleAccessToken)).await().user
                ?: throw IllegalStateException("Firebase no devolvió usuario")
            val doc = FirebaseFirestore.getInstance().collection("users").document(user.uid)
            val now = Timestamp.now()
            if (doc.get().await().exists()) {
                doc.update(mapOf("email" to email, "name" to (name ?: ""), "lastSeen" to now)).await()
            } else {
                doc.set(mapOf("email" to email, "name" to (name ?: ""), "createdAt" to now, "lastSeen" to now)).await()
            }
            uid = user.uid
        } catch (e: Exception) {
            error = e.message ?: "No se pudo conectar con la nube"
        } finally {
            connecting = false
        }
    }

    fun signOut() {
        if (configured) runCatching { FirebaseAuth.getInstance().signOut() }
        uid = null
        error = ""
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { e -> cont.resumeWith(Result.failure(e)) }
}
