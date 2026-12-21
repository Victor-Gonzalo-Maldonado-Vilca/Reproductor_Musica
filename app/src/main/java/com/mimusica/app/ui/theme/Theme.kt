package com.mimusica.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Tema elegido en Ajustes. */
enum class ThemeMode(val label: String) {
    System("Sistema"),
    Light("Claro"),
    Dark("Oscuro"),
}

/** Combinación de colores de la app (Ajustes → Apariencia → Color de acento). */
enum class AccentTheme(val label: String, val primary: Color, val secondary: Color) {
    Nocturne("Nocturne", Color(0xFF8B7CF6), Color(0xFF4FD8EE)),
    Atardecer("Atardecer", Color(0xFFF472B6), Color(0xFFFB923C)),
    Oceano("Océano", Color(0xFF5B9CF8), Color(0xFF2DD4BF)),
    Bosque("Bosque", Color(0xFF34D399), Color(0xFFA3E635)),
    Rubi("Rubí", Color(0xFFF43F5E), Color(0xFFFFB347)),
    Lavanda("Lavanda", Color(0xFFA78BFA), Color(0xFFF0ABFC)),
}

/** Todos los colores que cambian entre modo claro y oscuro. */
class Palette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val surfaceHigher: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val lavender: Color,
    val purple: Color,
    val cyan: Color,
    val cyanDim: Color,
    val purpleDim: Color,
    val danger: Color,
    val dangerDim: Color,
    /** Tarjetas destacadas (Mezcla nocturna, tiempo escuchado). */
    val hero: List<Color>,
    /** Parte de arriba del reproductor y de los permisos (se funde con el fondo). */
    val topGlow: Color,
    val topGlow2: Color,
    /** Degradado de los botones principales. */
    val accent: List<Color>,
)

private val DarkPalette = Palette(
    isDark = true,
    background = Color(0xFF13141B),
    surface = Color(0xFF1C1D26),
    surfaceHigh = Color(0xFF262733),
    surfaceHigher = Color(0xFF30313E),
    textPrimary = Color(0xFFF2F2F7),
    textSecondary = Color(0xFFA9AABA),
    textMuted = Color(0xFF6E7082),
    lavender = Color(0xFFC6A9FF),
    purple = Color(0xFF8B7CF6),
    cyan = Color(0xFF4FD8EE),
    cyanDim = Color(0xFF1C3A44),
    purpleDim = Color(0xFF332B55),
    danger = Color(0xFFFF8A9A),
    dangerDim = Color(0xFF5A1E2A),
    hero = listOf(Color(0xFF2A2350), Color(0xFF16303C)),
    topGlow = Color(0xFF231C45),
    topGlow2 = Color(0xFF141A26),
    accent = listOf(Color(0xFF9A7BFA), Color(0xFF55C8F2)),
)

/** Claro: fondo gris muy suave, tarjetas blancas y el morado/cian algo más intensos para leerse bien. */
private val LightPalette = Palette(
    isDark = false,
    background = Color(0xFFF3F3F8),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFEAEAF2),
    surfaceHigher = Color(0xFFDADAE5),
    textPrimary = Color(0xFF16171F),
    textSecondary = Color(0xFF5B5D6E),
    textMuted = Color(0xFF8A8C9C),
    lavender = Color(0xFF7652D9),
    purple = Color(0xFF7363E8),
    cyan = Color(0xFF0A93AD),
    cyanDim = Color(0xFFD5F1F6),
    purpleDim = Color(0xFFE7E2FC),
    danger = Color(0xFFD63A55),
    dangerDim = Color(0xFFFFE0E5),
    hero = listOf(Color(0xFFE6DFFF), Color(0xFFD8F1F6)),
    topGlow = Color(0xFFE4DDFF),
    topGlow2 = Color(0xFFEDF1F8),
    accent = listOf(Color(0xFF9A7BFA), Color(0xFF55C8F2)),
)

/** La misma paleta (claro u oscuro) con los dos colores de acento de [a]; los fondos y textos no cambian. */
private fun Palette.tinted(a: AccentTheme): Palette {
    if (a == AccentTheme.Nocturne) return this
    val p = a.primary
    val s = a.secondary
    return if (isDark) Palette(
        isDark = true, background = background, surface = surface, surfaceHigh = surfaceHigh, surfaceHigher = surfaceHigher,
        textPrimary = textPrimary, textSecondary = textSecondary, textMuted = textMuted,
        lavender = lerp(p, Color.White, 0.35f), purple = p, cyan = s,
        cyanDim = lerp(background, s, 0.2f), purpleDim = lerp(background, p, 0.28f),
        danger = danger, dangerDim = dangerDim,
        hero = listOf(lerp(background, p, 0.3f), lerp(background, s, 0.2f)),
        topGlow = lerp(background, p, 0.24f), topGlow2 = lerp(background, s, 0.08f),
        accent = listOf(lerp(p, Color.White, 0.15f), lerp(s, Color.White, 0.1f)),
    ) else Palette(
        isDark = false, background = background, surface = surface, surfaceHigh = surfaceHigh, surfaceHigher = surfaceHigher,
        textPrimary = textPrimary, textSecondary = textSecondary, textMuted = textMuted,
        lavender = lerp(p, Color.Black, 0.3f), purple = lerp(p, Color.Black, 0.12f), cyan = lerp(s, Color.Black, 0.35f),
        cyanDim = lerp(Color.White, s, 0.18f), purpleDim = lerp(Color.White, p, 0.16f),
        danger = danger, dangerDim = dangerDim,
        hero = listOf(lerp(Color.White, p, 0.2f), lerp(Color.White, s, 0.2f)),
        topGlow = lerp(Color.White, p, 0.18f), topGlow2 = lerp(background, s, 0.08f),
        accent = listOf(lerp(p, Color.White, 0.1f), lerp(s, Color.White, 0.05f)),
    )
}

/**
 * Colores de la app. Leen la paleta activa, así que toda la interfaz cambia sola de claro a
 * oscuro (la paleta es un estado observable: Compose redibuja lo que la usa).
 */
object Nocturne {
    var palette by mutableStateOf(DarkPalette)
        internal set

    val isDark get() = palette.isDark
    val Background get() = palette.background
    val Surface get() = palette.surface
    val SurfaceHigh get() = palette.surfaceHigh
    val SurfaceHigher get() = palette.surfaceHigher
    val TextPrimary get() = palette.textPrimary
    val TextSecondary get() = palette.textSecondary
    val TextMuted get() = palette.textMuted
    val Lavender get() = palette.lavender
    val Purple get() = palette.purple
    val Cyan get() = palette.cyan
    val CyanDim get() = palette.cyanDim
    val PurpleDim get() = palette.purpleDim
    val Danger get() = palette.danger
    val DangerDim get() = palette.dangerDim
    val Hero get() = Brush.linearGradient(palette.hero)
    val TopGlow get() = palette.topGlow
    val TopGlow2 get() = palette.topGlow2

    /** Degradado morado → cian de los botones principales (igual en los dos modos). */
    val Accent get() = Brush.linearGradient(palette.accent)

    /** Portadas generadas cuando una canción no tiene carátula. */
    val CoverGradients = listOf(
        listOf(Color(0xFF7C3AED), Color(0xFF22D3EE)),
        listOf(Color(0xFF312E81), Color(0xFFDB2777)),
        listOf(Color(0xFF0F766E), Color(0xFF6366F1)),
        listOf(Color(0xFF581C87), Color(0xFF0EA5E9)),
        listOf(Color(0xFF1E3A8A), Color(0xFFA855F7)),
        listOf(Color(0xFF134E4A), Color(0xFF22D3EE)),
    )
}

private fun schemeOf(p: Palette) = if (p.isDark) {
    darkColorScheme(
        primary = p.purple, onPrimary = Color.White, secondary = p.cyan,
        background = p.background, onBackground = p.textPrimary,
        surface = p.surface, onSurface = p.textPrimary,
        surfaceVariant = p.surfaceHigh, onSurfaceVariant = p.textSecondary,
        surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceHigh, surfaceContainerLow = p.surface,
        outline = p.surfaceHigher,
    )
} else {
    lightColorScheme(
        primary = p.purple, onPrimary = Color.White, secondary = p.cyan,
        background = p.background, onBackground = p.textPrimary,
        surface = p.surface, onSurface = p.textPrimary,
        surfaceVariant = p.surfaceHigh, onSurfaceVariant = p.textSecondary,
        surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerLow = p.surface,
        outline = p.surfaceHigher,
    )
}

/** Aplica el tema: [mode] Sistema sigue al teléfono (y cambia en vivo si el teléfono cambia). */
@Composable
fun NocturneTheme(mode: ThemeMode = ThemeMode.System, accent: AccentTheme = AccentTheme.Nocturne, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val palette = androidx.compose.runtime.remember(dark, accent) { (if (dark) DarkPalette else LightPalette).tinted(accent) }
    // Se fija antes de dibujar el contenido, así todo lo de abajo ya lee la paleta correcta.
    if (Nocturne.palette !== palette) Nocturne.palette = palette
    MaterialTheme(colorScheme = schemeOf(palette), content = content)
}
