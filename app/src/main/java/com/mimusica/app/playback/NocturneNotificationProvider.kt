package com.mimusica.app.playback

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList

/**
 * La notificación de siempre de Media3, pero teñida con el morado de Nocturne.
 * Solo se nota en Android 12 o anterior: desde Android 13 el sistema ignora este color y usa
 * los de la portada (por eso las canciones sin portada llevan la de la marca, ver AudioArtBitmapLoader).
 */
@UnstableApi
class NocturneNotificationProvider(context: Context) : DefaultMediaNotificationProvider(context) {
    override fun addNotificationActions(
        mediaSession: MediaSession,
        mediaButtons: ImmutableList<CommandButton>,
        builder: NotificationCompat.Builder,
        actionFactory: MediaNotification.ActionFactory,
    ): IntArray {
        builder.setColor(AudioArtBitmapLoader.PURPLE).setColorized(true)
        return super.addNotificationActions(mediaSession, mediaButtons, builder, actionFactory)
    }
}
