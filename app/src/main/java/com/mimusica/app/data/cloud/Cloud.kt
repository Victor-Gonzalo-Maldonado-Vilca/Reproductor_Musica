package com.mimusica.app.data.cloud

import com.mimusica.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Canción guardada en la nube (una fila de la tabla `cloud_songs` en Supabase). */
@Serializable
data class CloudSong(
    val id: String? = null,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    /** Ruta del archivo dentro del bucket "music": "<id del usuario>/<archivo>". */
    @SerialName("storage_path") val storagePath: String,
)

/** Conexión con Supabase: la nube personal de Nocturne. */
object Cloud {
    const val TABLE = "cloud_songs"
    const val BUCKET = "music"

    /** false si todavía no se pusieron las claves en supabase.properties. */
    val isConfigured: Boolean = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_KEY.isNotBlank()

    /** Se crea la primera vez que se usa (no al abrir la app), así no gasta nada si no usas la nube. */
    val client: SupabaseClient by lazy {
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
            install(Auth)
            install(Postgrest)
            install(Storage)
        }
    }
}
