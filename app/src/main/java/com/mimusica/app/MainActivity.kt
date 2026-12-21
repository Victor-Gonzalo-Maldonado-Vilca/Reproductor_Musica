package com.mimusica.app

import com.mimusica.app.data.OnlineMusic

import com.mimusica.app.ui.theme.ThemeMode
import androidx.compose.ui.graphics.toArgb
import android.graphics.drawable.ColorDrawable
import android.app.UiModeManager
import com.mimusica.app.ui.theme.Nocturne
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import android.provider.MediaStore
import android.os.Looper
import android.os.Handler
import android.database.ContentObserver
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.mimusica.app.data.LibraryStore
import com.mimusica.app.data.MusicRepository
import com.mimusica.app.playback.PlayerController
import com.mimusica.app.ui.NocturneApp
import com.mimusica.app.ui.screens.PermissionScreen
import com.mimusica.app.ui.theme.NocturneTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val audioPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LibraryStore.init(this)
        com.mimusica.app.data.DriveAccount.init(this)
        com.mimusica.app.data.CloudAccount.init(this)
        com.mimusica.app.data.SongRefs.init(this)
        com.mimusica.app.data.CloudSync.init(this)

        setContent {
            NocturneTheme(LibraryStore.themeMode, LibraryStore.accentTheme) {
                // Íconos de la barra de estado y de navegación: claros sobre fondo oscuro y al revés.
                val dark = Nocturne.isDark
                LaunchedEffect(dark, LibraryStore.themeMode) {
                    applyWindowTheme(LibraryStore.themeMode, Nocturne.Background.toArgb())
                    val transparent = android.graphics.Color.TRANSPARENT
                    val style = if (dark) SystemBarStyle.dark(transparent)
                    else SystemBarStyle.light(transparent, transparent)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                val scope = rememberCoroutineScope()
                var granted by remember { mutableStateOf(hasAudioPermission()) }
                var denied by remember { mutableStateOf(false) }
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
                    granted = result[audioPermission] == true
                    denied = !granted
                }
                // Vuelve a leer la música; onDone se llama cuando la carga terminó de verdad.
                val rescan: (onDone: () -> Unit) -> Unit = { onDone ->
                    scope.launch {
                        MusicRepository.load(this@MainActivity, LibraryStore.skipShortTracks)
                        onDone()
                    }
                }

                if (granted) {
                    LaunchedEffect(Unit) {
                        PlayerController.connect(applicationContext)
                        rescan {
                            PlayerController.restoreLastSession()
                        }
                        // Música online: se pone al día sola, sin tener que abrir la pestaña.
                        launch { OnlineMusic.refreshIfStale() }
                        launch { com.mimusica.app.data.DriveAccount.reconnectCloud(applicationContext) }
                    }
                    WatchNewMusic(rescan)
                    NocturneApp(onRescan = rescan)
                } else {
                    PermissionScreen(denied) {
                        val perms = buildList {
                            add(audioPermission)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        launcher.launch(perms.toTypedArray())
                    }
                }
            }
        }
    }

    /**
     * Mientras la app está a la vista, avisa a MusicRepository cuando cambia la música del teléfono
     * (por ejemplo, una descarga terminada) y vuelve a leerla sola. Al volver a la app también
     * revisa, por si algo llegó mientras estaba en segundo plano. En segundo plano no vigila nada.
     */
    @Composable
    private fun WatchNewMusic(rescan: (onDone: () -> Unit) -> Unit) {
        val owner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        DisposableEffect(owner) {
            var pending: Job? = null
            // Una descarga avisa varias veces seguidas: se espera a que se calme y se lee una vez.
            fun scheduleRescan() {
                pending?.cancel()
                pending = scope.launch {
                    delay(1_500)
                    rescan {}
                }
            }
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = scheduleRescan()
            }
            var started = false
            val lifecycle = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        contentResolver.registerContentObserver(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer,
                        )
                        if (started) scheduleRescan() // la primera lectura ya la hace el arranque
                        started = true
                    }
                    Lifecycle.Event.ON_STOP -> {
                        contentResolver.unregisterContentObserver(observer)
                        pending?.cancel()
                    }
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(lifecycle)
            onDispose {
                owner.lifecycle.removeObserver(lifecycle)
                contentResolver.unregisterContentObserver(observer)
                pending?.cancel()
            }
        }
    }

    /**
     * Evita el destello al abrir: la ventana toma el fondo del tema elegido y, en Android 12+,
     * el sistema recuerda el tema de la app para pintar bien la pantalla de inicio la próxima vez
     * (si no, usaría el del teléfono aunque en Nocturne hayas elegido otro).
     */
    private fun applyWindowTheme(mode: ThemeMode, background: Int) {
        window.setBackgroundDrawable(ColorDrawable(background))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val ui = getSystemService(UiModeManager::class.java)
            val night = when (mode) {
                ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
            }
            ui.setApplicationNightMode(night)
        }
    }

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    /** Al volver a la app, si la conexión con el reproductor se perdió, se rehace. */
    override fun onStart() {
        super.onStart()
        if (hasAudioPermission()) PlayerController.connect(applicationContext)
    }

    override fun onDestroy() {
        if (isFinishing) PlayerController.release()
        super.onDestroy()
    }
}
