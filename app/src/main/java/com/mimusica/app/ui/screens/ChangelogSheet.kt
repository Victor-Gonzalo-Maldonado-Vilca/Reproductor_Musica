package com.mimusica.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mimusica.app.BuildConfig
import com.mimusica.app.ui.theme.Nocturne

/** Una versión de Nocturne: número, título corto y lo que cambió. */
private class Release(val version: String, val title: String, val changes: List<String>)

/**
 * Historial de actualizaciones, de la más nueva a la más antigua.
 * Al subir la versión en build.gradle.kts, agregar aquí su entrada arriba del todo.
 */
private val releases = listOf(
    Release("15.1", "Estadísticas de toda la nube", listOf(
        "Con el modo administrador: Ajustes → Cuenta → Estadísticas de la nube.",
        "Muestra, sumado entre todas las cuentas y sin nombres: cuentas y activas, tiempo escuchado, canciones y artistas más escuchados (7 días, 30 días o todo) y las canciones de tu Drive que nadie ha escuchado.",
        "Requiere que el administrador tenga permiso de lectura en las reglas de Firestore.",
    )),
    Release("15.0", "Tus datos, en tu cuenta", listOf(
        "Con tu cuenta de Nocturne conectada, tus Me gusta, playlists, escuchas y estadísticas por día se guardan en la nube y se actualizan solos.",
        "En un teléfono nuevo, al iniciar sesión se juntan con lo que ya tengas, sin perder nada. También puedes usar Ajustes → Cuenta → Sincronizar ahora.",
        "Si una canción de tus listas ya no está (la borraste o no existe en ese teléfono), aparece como \"Canción no encontrada\" con su título y artista. Si vuelve a aparecer, se reconecta sola.",
    )),
    Release("14.5", "Acceso nuevo si el viejo ya no vale", listOf(
        "Si Google entrega un acceso que ya no es válido (por ejemplo, tras cerrar sesión), la app lo descarta y pide uno nuevo sola.",
    )),
    Release("14.4", "Errores de cuenta más claros", listOf(
        "Si no se puede leer tu correo al iniciar sesión, la app muestra el motivo que da Google.",
    )),
    Release("14.3", "Cerrar sesión de verdad", listOf(
        "Cerrar sesión ahora también quita los permisos que Google tenía guardados para Nocturne, así al volver a entrar se pide un acceso nuevo.",
    )),
    Release("14.2", "Cuenta de Nocturne, automática", listOf(
        "Si ya tenías la sesión de Google iniciada, la app entra sola a tu cuenta de Nocturne al abrirse, sin tener que cerrar sesión.",
        "Ajustes → Cuenta muestra \"Conectando…\" mientras lo hace, y el motivo si falla.",
    )),
    Release("14.1", "Online no se queda cargando", listOf(
        "Arreglo: la pestaña Online podía quedarse en \"Leyendo tu carpeta de Drive…\" para siempre si la lectura se cortaba (por ejemplo, al cambiar de pestaña) o fallaba de forma inesperada.",
        "Ahora, si se corta vuelve a su estado normal, y si falla muestra el motivo con el botón de reintentar.",
    )),
    Release("14.0", "Cuentas de Nocturne", listOf(
        "Al iniciar sesión con Google, también se crea tu cuenta de Nocturne en la nube (Firebase), con tu propio perfil.",
        "Es la base para guardar tus Me gusta, playlists y estadísticas por persona. No hace falta cuenta para escuchar.",
        "Ajustes → Cuenta muestra si tu cuenta de Nocturne está conectada.",
    )),
    Release("13.2", "Canciones repetidas, unidas", listOf(
        "Si una canción de tu nube también está en el teléfono (por ejemplo, una que descargaste), Nocturne la reconoce por artista y título.",
        "Se marca con ✓ en Online y ya no se vuelve a descargar.",
        "Sus escuchas, el Top 50, las Estadísticas, los Me gusta y los recientes se cuentan como una sola canción.",
    )),
    Release("13.1", "Pendientes, donde corresponde", listOf(
        "Biblioteca: nueva pestaña \"Pendientes\" con las canciones del teléfono que no tienen artista. Solo aparece si hay alguna.",
        "Online: \"Pendientes\" ahora solo lo ve el administrador, que es quien puede completarlas en Drive.",
    )),
    Release("13.0", "Elige tu color", listOf(
        "Ajustes → Apariencia → Color de acento: 6 combinaciones (Nocturne, Atardecer, Océano, Bosque, Rubí y Lavanda).",
        "Cambia botones, barras de progreso, íconos y tarjetas destacadas, en modo claro y oscuro. Los colores del Top 50 no cambian.",
        "La burbuja de Drive es roja al eliminar.",
    )),
    Release("12.5", "Progreso en la burbuja", listOf(
        "La burbuja de la esquina ahora muestra el porcentaje real al subir canciones o guardar cambios en Drive.",
        "Al subir varias, debajo aparece cuál va (por ejemplo 2/5). Al eliminar, gira sin porcentaje.",
    )),
    Release("12.4", "Portadas más limpias", listOf(
        "\"Recién subidas\" en Online usa el logo de Nocturne en las portadas sin imagen, como el resto.",
        "Inicio: se quitó la nube pequeña debajo del logo; el sello ☁️ de la esquina ya distingue lo de tu nube.",
    )),
    Release("12.3", "Tu nube, a simple vista", listOf(
        "Toda portada de tu nube lleva el sello ☁️ en la esquina, en cualquier lista.",
        "Burbuja de carga en la esquina mientras se sube, edita o elimina algo en tu Drive.",
    )),
    Release("12.2", "Sube música a tu nube", listOf(
        "El administrador puede subir canciones: en Online, botón \"Agregar canciones a tu Drive\" (elige varias del teléfono).",
        "Se nombran \"Artista - Título\" si el archivo trae esas etiquetas, y no pisan a otra con el mismo nombre.",
        "Las portadas doradas del Top 20 brillan más: oro más vivo y sin oscurecer.",
    )),
    Release("12.1", "Edita tu nube desde la app", listOf(
        "Con el modo administrador, ⋮ → Editar información en una canción online guarda título, artista, álbum y portada DENTRO del archivo de tu Drive.",
        "El archivo también se renombra como \"Artista - Título\". Conserva su identidad: no se pierden estadísticas ni Me gusta.",
        "Si algo falla, no se cambia nada en Drive y la app te dice el motivo. Drive guarda las versiones anteriores un tiempo.",
        "El administrador también puede eliminar: ⋮ → Eliminar de tu Drive la manda a la papelera de Drive (se recupera 30 días), con confirmación.",
        "Sin modo administrador, editar sigue guardándose solo dentro de Nocturne.",
    )),
    Release("12.0", "Cuentas: oyente y administrador", listOf(
        "Nuevo Ajustes → Cuenta, justo debajo de tu perfil: inicia sesión con tu cuenta de Google. No hace falta para escuchar.",
        "Al iniciar sesión, tu nombre en la app pasa a ser el de tu cuenta de Google (puedes cambiarlo después).",
        "Los correos de administrador (ADMIN_EMAILS en drive.properties) pueden activar el modo administrador.",
        "El modo administrador pide permiso de Drive y comprueba que la cuenta puede editar la carpeta.",
        "Todavía no cambia nada en Drive: es la base para renombrar, subir y ordenar la música desde la app.",
    )),
    Release("11.1", "Tus descargas, en tu teléfono", listOf(
        "Lo que descargas de tu nube se guarda en Descargas/Nocturne, como \"Artista - Título\", con sus etiquetas y portada.",
        "Aparece solo en tu biblioteca del teléfono como una canción más, y la ves en cualquier app.",
        "Las descargas anteriores se mueven solas a esa carpeta.",
        "Ya no existe el filtro \"Descargadas\" en Online ni su tarjeta en Ajustes.",
    )),
    Release("11.0", "Tu historial por día", listOf(
        "Nuevo \"Tu historial\" en Inicio: qué canciones escuchaste cada día, con el tiempo y las veces de cada una.",
        "Toca una canción del día para seguir escuchando desde ahí; ⋮ abre sus opciones.",
        "Las portadas sin imagen usan ahora las barras del logo de Nocturne; en tu nube, con una nube debajo.",
        "El historial se llena desde que existen las estadísticas; lo anterior no se puede recuperar.",
    )),
    Release("10.2", "Nombres limpios en tu nube", listOf(
        "Tus canciones online muestran título y artista corregidos, sin \"(Letra)\" ni \"[Official Video]\".",
        "Nuevo filtro \"Pendientes\" en Online: las canciones a las que les falta el artista.",
        "⋮ → Editar información también en canciones online (título, artista, álbum y portada). Drive no se toca.",
        "Si renombras o mueves un archivo en Drive, Nocturne lo reconoce y conserva su portada y duración.",
    )),
    Release("10.1", "Tu nube en Inicio", listOf(
        "Inicio muestra \"Recién subidas a tu nube\" y \"Lo más escuchado en tu nube\", con un sello ☁️.",
        "Estadísticas: cuánto escuchas del teléfono y cuánto de tu nube.",
        "Los artistas online de las estadísticas abren su pantalla.",
    )),
    Release("10.0", "Online sin conexión", listOf(
        "Descarga canciones, álbumes o artistas online para escucharlos sin internet (⋮ o botón ⬇).",
        "Caché: lo que ya escuchaste se repite al instante, sin internet. Tamaño a elegir en Ajustes.",
        "La siguiente canción online se va precargando: sin silencios entre canciones.",
        "Ajustes → Música online: modo Solo con Wi-Fi y cuántos MB gastaste este mes.",
        "Filtro \"Descargadas\" en la pestaña Online, y \"Ir al álbum / artista\" en canciones online.",
    )),
    Release("9.1", "Online vuelve a sonar", listOf(
        "Si Google bloquea la descarga por un rato, Nocturne usa otra dirección de Drive y la canción suena igual.",
        "Los títulos y portadas se leen de a poco, sin saturar a Google, y se reintentan las que quedaron sin datos.",
    )),
    Release("9.0", "Pestaña Online", listOf(
        "La música de tu nube tiene su propia pestaña en la barra de abajo, con su buscador.",
        "Secciones Recién subidas, Artistas y Álbumes, y Todas las canciones con orden a elegir.",
        "Actualizar, cambiar carpeta y desconectar, en el menú ⋮.",
        "El buscador general también muestra resultados \"En tu nube\".",
    )),
    Release("8.1", "Online sin pegar el enlace", listOf(
        "La carpeta de Drive puede venir incluida en la app: se conecta sola al instalarla, en cualquier teléfono.",
        "La música online se actualiza sola al abrir Nocturne, sin entrar a la pestaña.",
    )),
    Release("8.0", "Música online", listOf(
        "Nueva pestaña Online en Biblioteca: escucha por internet la música de una carpeta de tu Google Drive.",
        "Subes las canciones a Drive desde la PC y aparecen en Nocturne, sin ocupar espacio en el teléfono.",
        "Título, artista y portada se leen de cada archivo (con Wi-Fi, para no gastar datos).",
        "Funcionan Me gusta, playlists, estadísticas, ecualizador y crossfade, igual que con tu música.",
    )),
    Release("7.1", "Portadas de tus favoritas", listOf(
        "Tus 20 canciones más escuchadas llevan portada dorada; de la 21 a la 50, celeste.",
        "Si la canción trae imagen, se marca con un borde fino de ese color.",
    )),
    Release("7.0", "Sonido", listOf(
        "Ecualizador de 5 bandas con 11 estilos (Rock, Pop, Más graves…) y uno personalizado.",
        "Crossfade: las canciones se funden entre sí, de 1 a 12 segundos.",
        "Normalizar volumen: todas las canciones suenan parejo, sin saltos bruscos.",
        "Todo en Ajustes → Sonido, y se aplica al instante.",
    )),
    Release("6.0", "Widget y seguir al reiniciar", listOf(
        "Nuevo widget para la pantalla de inicio: portada, canción, anterior, play y siguiente.",
        "Tras reiniciar el teléfono, Android muestra los controles de Nocturne listos para retomar.",
        "Play en el widget o en los audífonos sigue donde te quedaste, aunque la app esté cerrada.",
    )),
    Release("5.6", "Corrección: app bloqueada", listOf(
        "Al quitar Nocturne de recientes la música seguía, pero al volver los controles no respondían. Ya no pasa.",
    )),
    Release("5.5", "Nuevo diseño al nombrar", listOf(
        "Crear o renombrar una playlist y cambiar tu nombre usan un diálogo con el estilo de Nocturne.",
        "Ideas de nombre para tus playlists nuevas, con un toque.",
    )),
    Release("5.4", "Copia de seguridad", listOf(
        "Guarda en un archivo tus favoritos, playlists, estadísticas, letras importadas y ajustes.",
        "Restáuralos al reinstalar la app o en otro teléfono: las canciones se reconocen por nombre, artista y duración.",
    )),
    Release("5.3", "Ordenar la biblioteca", listOf(
        "Nueva pestaña Canciones con toda tu música.",
        "Ordena por fecha, nombre, artista, álbum, duración, más escuchadas o cantidad de canciones.",
        "Cada pestaña recuerda su orden; tocar el elegido otra vez lo invierte.",
        "Botones Reproducir y Aleatorio que siguen el orden elegido.",
    )),
    Release("5.2", "Seguir escuchando", listOf(
        "Tocar la canción que ya suena no la reinicia: abre el reproductor y sigue donde iba.",
    )),
    Release("5.1", "Detalles", listOf(
        "Ya no aparece un destello oscuro al abrir la app en modo claro.",
        "La velocidad solo se cambia desde la canción que está sonando.",
        "Nuevo historial de actualizaciones (este que estás leyendo).",
    )),
    Release("5.0", "Modo claro", listOf(
        "Nuevo tema claro.",
        "En Ajustes eliges Sistema, Claro u Oscuro, y el cambio es al instante.",
    )),
    Release("4.10", "Corrección", listOf("Estadísticas ya no se cierra al elegir \"Todo\".")),
    Release("4.9", "Nombres reparados", listOf("Los nombres con caracteres rotos (\"serÃ¡\") se muestran bien (\"será\").")),
    Release("4.8", "Más efectos de carátula", listOf(
        "Vinilo: nuevo efecto Brazo, la aguja baja al reproducir.",
        "Portada: Reflejo, Ecualizador, Luz ambiental y Borde de progreso.",
    )),
    Release("4.7", "Me gusta", listOf("Aviso al agregar o quitar una canción de Me gusta.")),
    Release("4.6", "Estadísticas", listOf(
        "Pantalla de estadísticas: tiempo escuchado, actividad, tu canción y tus artistas.",
        "Las canciones nuevas aparecen solas, sin volver a escanear.",
        "Transición suave: el volumen sube y baja al reproducir y pausar.",
    )),
    Release("4.5", "Carátula", listOf("La forma y los efectos de la carátula se eligen en una hoja con vista previa.")),
    Release("4.4", "Editar nombres", listOf("Los nombres con tildes o ñ se guardan bien al editar.")),
    Release("4.3", "Colores en los controles", listOf(
        "Las canciones sin portada usan la de Nocturne en el panel del sistema.",
        "Notificación morada en Android 12 o anterior.",
    )),
    Release("4.2", "Controles del sistema", listOf(
        "La portada se ve en el panel, la notificación y la pantalla de bloqueo.",
        "Botones de Me gusta y aleatorio en esos controles.",
    )),
    Release("4.1", "Calidad real", listOf("Las etiquetas HI-RES y LOSSLESS se basan en la calidad real del archivo.")),
    Release("4.0", "Letras", listOf("Letras sincronizadas: importa un .lrc o usa las del archivo.")),
    Release("3.2", "Cola editable", listOf("Arrastra para ordenar la cola y desliza para quitar canciones.")),
    Release("3.1", "Búsquedas recientes", listOf("El buscador recuerda tus últimas búsquedas.")),
    Release("3.0", "Tu música, a tu manera", listOf(
        "Edita título, artista, álbum, género, año y portada de tus canciones.",
        "Elimina canciones del teléfono.",
        "Top 50 de tus más escuchadas.",
        "La velocidad elegida se recuerda.",
        "Nuevo efecto Flotar para la portada.",
    )),
    Release("1.0 – 2.x", "Primeras versiones", listOf(
        "Reproductor con notificación y música en segundo plano.",
        "Biblioteca, favoritos, playlists y audios de WhatsApp.",
        "Novedades con la campana, temporizador para dormir y la última sesión al abrir.",
        "Carátula de portada o vinilo con efectos.",
    )),
)

/** Hoja "Novedades": qué cambió en cada versión. La versión instalada aparece marcada. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Nocturne.Surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Novedades", color = Nocturne.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Lo que cambió en cada versión", color = Nocturne.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
        }
        LazyColumn(Modifier.fillMaxHeight(0.85f).navigationBarsPadding()) {
            items(releases, key = { it.version }) { r ->
                ReleaseCard(r, current = r.version == BuildConfig.VERSION_NAME)
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ReleaseCard(r: Release, current: Boolean) {
    Column(
        Modifier
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (current) Nocturne.PurpleDim else Nocturne.SurfaceHigh)
            .then(if (current) Modifier.border(1.5.dp, Nocturne.Purple, RoundedCornerShape(18.dp)) else Modifier)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                r.version, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Nocturne.Accent).padding(horizontal = 9.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(r.title, color = Nocturne.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (current) Text("Actual", color = Nocturne.Purple, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        r.changes.forEach { line ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Box(
                    Modifier
                        .padding(top = 7.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(Nocturne.Cyan),
                )
                Spacer(Modifier.width(10.dp))
                Text(line, color = Nocturne.TextSecondary, fontSize = 14.sp, lineHeight = 19.sp)
            }
        }
    }
}
