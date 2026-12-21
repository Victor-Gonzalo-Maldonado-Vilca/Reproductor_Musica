package com.mimusica.app.data

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.resume

/**
 * Tus datos en tu cuenta de Nocturne: Me gusta, playlists, escuchas y estadísticas por día (no las letras ni los
 * ajustes). Se guardan en Firestore como una copia comprimida en `users/{uid}/sync/backup`.
 *
 * - Subir: cada cambio se sube solo, unos segundos después, y la copia de la nube se reemplaza por la de este teléfono.
 * - Bajar: la primera vez que esta cuenta se conecta en un teléfono, y al pulsar "Sincronizar ahora", se JUNTA lo de la
 *   nube con lo de aquí sin perder nada (Me gusta y playlists se suman, de las escuchas manda el mayor valor).
 */
object CloudSync {
    private const val MAX_BYTES = 900_000 // el límite de un documento de Firestore es 1 MiB

    var busy by mutableStateOf(false)
        private set
    /** Cuándo se subió o juntó por última vez (ms), o 0. */
    var lastSync by mutableLongStateOf(0L)
        private set
    var error by mutableStateOf("")
        private set

    private lateinit var prefs: android.content.SharedPreferences

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("cloud_sync", Context.MODE_PRIVATE)
        lastSync = prefs.getLong("last_sync", 0L)
    }

    private fun doc() = FirebaseFirestore.getInstance()
        .collection("users").document(CloudAccount.uid!!).collection("sync").document("backup")

    /** Sube la copia de este teléfono. Devuelve null si salió bien, o el motivo. */
    suspend fun push(context: Context): String? {
        if (!CloudAccount.signedIn) return null
        if (busy) return null
        busy = true
        try {
            val payload = withContext(Dispatchers.Default) {
                val json = Backup.build(context, forCloud = true).toString()
                val out = ByteArrayOutputStream()
                GZIPOutputStream(out).use { it.write(json.toByteArray()) }
                out.toByteArray()
            }
            if (payload.size > MAX_BYTES) { error = "Tus datos son demasiado grandes para sincronizar (${payload.size / 1024} KB)"; return error }
            doc().set(
                mapOf(
                    "gz" to Base64.encodeToString(payload, Base64.NO_WRAP),
                    "updatedAt" to Timestamp.now(),
                    "app" to com.mimusica.app.BuildConfig.VERSION_NAME,
                ),
            ).await()
            markSynced()
            return null
        } catch (e: Exception) {
            error = e.message ?: "No se pudo subir"
            return error
        } finally {
            busy = false
        }
    }

    /** Baja la copia de la nube y la junta con la de este teléfono. Devuelve null si salió bien, o el motivo. */
    suspend fun pullMerge(context: Context): String? {
        if (!CloudAccount.signedIn) return null
        try {
            val snap = doc().get().await()
            val gz = snap.getString("gz") ?: return null // todavía no hay nada en la nube
            val json = withContext(Dispatchers.Default) {
                GZIPInputStream(ByteArrayInputStream(Base64.decode(gz, Base64.NO_WRAP))).use { it.readBytes().decodeToString() }
            }
            Backup.mergeCloud(JSONObject(json))
            return null
        } catch (e: Exception) {
            error = e.message ?: "No se pudo bajar"
            return error
        }
    }

    /** Sincronizar ahora: junta lo de la nube y sube el resultado. */
    suspend fun syncNow(context: Context): String? {
        error = ""
        pullMerge(context)?.let { return it }
        return push(context)
    }

    /** La primera vez que esta cuenta se conecta en este teléfono: junta lo de la nube y luego sube. */
    suspend fun firstSync(context: Context) {
        val uid = CloudAccount.uid ?: return
        if (prefs.getBoolean("first_$uid", false)) return
        if (pullMerge(context) == null) {
            prefs.edit().putBoolean("first_$uid", true).apply()
            push(context)
        }
    }

    private fun markSynced() {
        lastSync = System.currentTimeMillis()
        error = ""
        prefs.edit().putLong("last_sync", lastSync).apply()
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { e -> cont.resumeWith(Result.failure(e)) }
}
