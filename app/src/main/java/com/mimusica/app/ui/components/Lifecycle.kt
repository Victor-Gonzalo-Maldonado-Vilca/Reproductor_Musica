package com.mimusica.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope

/**
 * Como LaunchedEffect, pero [block] solo corre mientras la app está en pantalla.
 * Al salir (otra app, un juego, pantalla apagada) se cancela, y al volver empieza de nuevo.
 * Sirve para bucles con delay() o animaciones infinitas, que si no seguirían gastando CPU
 * en segundo plano aunque nadie los vea.
 */
@Composable
fun WhileVisibleEffect(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, *keys) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED, block)
    }
}
