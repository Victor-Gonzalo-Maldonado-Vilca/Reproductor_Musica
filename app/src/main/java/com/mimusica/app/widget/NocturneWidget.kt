package com.mimusica.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.core.content.edit
import com.mimusica.app.MainActivity
import com.mimusica.app.R
import com.mimusica.app.data.OnlineMusic
import com.mimusica.app.playback.AudioArtBitmapLoader
import com.mimusica.app.playback.PlaybackService
import java.util.concurrent.Executors

/**
 * Widget de la pantalla de inicio: portada, canción, artista y anterior / play / siguiente.
 *
 * El servicio de reproducción le avisa cada vez que cambia algo ([update]); lo último que se
 * mostró queda guardado, así el widget sigue mostrando la última canción aunque la app esté
 * cerrada o el teléfono se haya reiniciado. Tocar play en ese caso retoma donde se quedó.
 */
class NocturneWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        render(context.applicationContext) { pending.finish() }
    }

    companion object {
        private const val PREFS = "widget"
        private const val ART_PX = 240

        /** Un solo hilo: las portadas se leen en orden y sin trabar la música ni la pantalla. */
        private val worker = Executors.newSingleThreadExecutor()

        /** Última portada dibujada, para no volver a leerla en cada play/pausa. */
        @Volatile private var cachedArt: Pair<Long, Bitmap>? = null

        /** Lo llama el servicio cuando cambia la canción o se pausa/reanuda. */
        fun update(context: Context, songId: Long?, title: String?, artist: String?, playing: Boolean) {
            val app = context.applicationContext
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                if (songId != null) {
                    putLong("song", songId)
                    putString("title", title)
                    putString("artist", artist)
                }
                putBoolean("playing", playing)
                putBoolean("active", true)
            }
            render(app)
        }

        /** El servicio se detuvo: se muestra en pausa y los botones lo vuelven a arrancar. */
        fun stopped(context: Context) {
            val app = context.applicationContext
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                putBoolean("playing", false)
                putBoolean("active", false)
            }
            render(app)
        }

        private fun render(context: Context, done: () -> Unit = {}) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NocturneWidget::class.java))
            if (ids.isEmpty()) return done() // nadie tiene el widget puesto: no hay nada que dibujar
            worker.execute {
                try {
                    manager.updateAppWidget(ids, buildViews(context))
                } finally {
                    done()
                }
            }
        }

        private fun buildViews(context: Context): RemoteViews {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val songId = prefs.getLong("song", -1L).takeIf { it >= 0 }
            val playing = prefs.getBoolean("playing", false)
            val active = prefs.getBoolean("active", false)
            val views = RemoteViews(context.packageName, R.layout.widget_player)

            views.setTextViewText(
                R.id.widget_title,
                prefs.getString("title", null).takeIf { songId != null }
                    ?: context.getString(R.string.widget_empty_title),
            )
            views.setTextViewText(
                R.id.widget_artist,
                prefs.getString("artist", null).takeIf { songId != null }
                    ?: context.getString(R.string.widget_empty_subtitle),
            )
            views.setImageViewBitmap(R.id.widget_art, cover(context, songId))
            views.setImageViewResource(
                R.id.widget_play,
                if (playing) R.drawable.widget_ic_pause else R.drawable.widget_ic_play,
            )
            views.setContentDescription(
                R.id.widget_play,
                context.getString(if (playing) R.string.widget_pause else R.string.widget_play),
            )

            val openApp = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_root, openApp)
            views.setOnClickPendingIntent(R.id.widget_art, openApp)

            when {
                // Nunca sonó nada: no hay qué retomar, así que se abre la app para elegir.
                songId == null -> {
                    views.setOnClickPendingIntent(R.id.widget_play, openApp)
                    views.setOnClickPendingIntent(R.id.widget_prev, openApp)
                    views.setOnClickPendingIntent(R.id.widget_next, openApp)
                }
                // El reproductor está vivo: los tres botones le hablan directo.
                active -> {
                    views.setOnClickPendingIntent(
                        R.id.widget_play,
                        mediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, foreground = !playing),
                    )
                    views.setOnClickPendingIntent(R.id.widget_prev, mediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                    views.setOnClickPendingIntent(R.id.widget_next, mediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT))
                }
                // Reproductor apagado (app cerrada o teléfono reiniciado): play lo arranca y retoma la
                // última canción. Anterior/siguiente sin música cargada no tienen sentido: abren la app.
                else -> {
                    views.setOnClickPendingIntent(
                        R.id.widget_play,
                        mediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY, foreground = true),
                    )
                    views.setOnClickPendingIntent(R.id.widget_prev, openApp)
                    views.setOnClickPendingIntent(R.id.widget_next, openApp)
                }
            }
            return views
        }

        /**
         * Botón multimedia dirigido al servicio de Nocturne (el mismo camino que usan los
         * audífonos Bluetooth). Para empezar a sonar el servicio debe arrancar "en primer plano".
         */
        private fun mediaKey(context: Context, keyCode: Int, foreground: Boolean = false): PendingIntent {
            val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
                .setComponent(ComponentName(context, PlaybackService::class.java))
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            // requestCode distinto por botón: si no, Android los trataría como el mismo PendingIntent.
            val request = keyCode * 2 + if (foreground) 1 else 0
            return if (foreground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(context, request, intent, flags)
            } else {
                PendingIntent.getService(context, request, intent, flags)
            }
        }

        private fun cover(context: Context, songId: Long?): Bitmap {
            if (songId == null) return rounded(AudioArtBitmapLoader.brandedCover(ART_PX))
            cachedArt?.let { (id, bmp) -> if (id == songId) return bmp }
            // Canción online: la portada que se guardó al leer sus etiquetas.
            if (songId < 0) {
                OnlineMusic.init(context)
                val raw = OnlineMusic.art(songId)?.let { BitmapFactory.decodeFile(it.path) }
                    ?: AudioArtBitmapLoader.brandedCover(ART_PX)
                return rounded(raw).also { cachedArt = songId to it }
            }
            val uri: Uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId.toString())
            val raw = AudioArtBitmapLoader.coverFromAudio(context, uri, ART_PX)
                ?: AudioArtBitmapLoader.brandedCover(ART_PX)
            return rounded(raw).also { cachedArt = songId to it }
        }

        /** Recorta la portada cuadrada y con esquinas redondeadas (los widgets no recortan solos). */
        private fun rounded(src: Bitmap): Bitmap {
            val side = minOf(src.width, src.height)
            val out = Bitmap.createBitmap(ART_PX, ART_PX, Bitmap.Config.ARGB_8888)
            val scale = ART_PX.toFloat() / side
            val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(android.graphics.Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(-(src.width - side) / 2f * scale, -(src.height - side) / 2f * scale)
                })
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
            val r = ART_PX * 0.2f
            Canvas(out).drawRoundRect(RectF(0f, 0f, ART_PX.toFloat(), ART_PX.toFloat()), r, r, paint)
            return out
        }
    }
}
