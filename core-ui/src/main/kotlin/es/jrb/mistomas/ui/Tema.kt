package es.jrb.mistomas.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Pareja fondo + texto. ContrasteTest exige al menos 7:1 (AAA) en todas. */
@Immutable
data class Par(val fondo: Color, val texto: Color)

@Immutable
data class Colores(
    val pantalla: Par,
    val tarjeta: Par,
    /** Acción principal: «ya la he tomado». */
    val accion: Par,
    val secundario: Par,
    val bien: Par,
    val atencion: Par,
    val peligro: Par,
    val borde: Color,
) {
    val pares get() = listOf(pantalla, tarjeta, accion, secundario, bien, atencion, peligro)
}

val Claros = Colores(
    pantalla = Par(Color(0xFFEFF3F6), Color(0xFF0E1B24)),
    tarjeta = Par(Color(0xFFFFFFFF), Color(0xFF0E1B24)),
    accion = Par(Color(0xFF14532D), Color(0xFFFFFFFF)),
    secundario = Par(Color(0xFFFFFFFF), Color(0xFF0B3A5B)),
    bien = Par(Color(0xFFCDEFD6), Color(0xFF07331A)),
    atencion = Par(Color(0xFFFFD978), Color(0xFF332100)),
    peligro = Par(Color(0xFF8C1D18), Color(0xFFFFFFFF)),
    borde = Color(0xFF4A5B67),
)

val Oscuros = Colores(
    pantalla = Par(Color(0xFF0B1319), Color(0xFFF2F6F8)),
    tarjeta = Par(Color(0xFF17232C), Color(0xFFF2F6F8)),
    accion = Par(Color(0xFF8FE3A9), Color(0xFF05260F)),
    secundario = Par(Color(0xFF17232C), Color(0xFFBFE0F7)),
    bien = Par(Color(0xFF0E3B20), Color(0xFFD9F7E1)),
    atencion = Par(Color(0xFFFFD978), Color(0xFF332100)),
    peligro = Par(Color(0xFFFFB4AB), Color(0xFF410002)),
    borde = Color(0xFF9FB2BF),
)

/** Color de cada persona. Siempre con texto blanco encima. */
val ColoresPerfil = listOf(
    "Azul" to Color(0xFF0D3F8A), "Granate" to Color(0xFF7F1437), "Verde" to Color(0xFF1B5E20), "Morado" to Color(0xFF4A148C),
    "Marrón" to Color(0xFF5D2F0C), "Turquesa" to Color(0xFF004D4F), "Gris" to Color(0xFF37474F), "Rosa" to Color(0xFF8A1457),
)
fun colorPerfil(i: Int): Color = ColoresPerfil[Math.floorMod(i, ColoresPerfil.size)].second

val ColoresPastilla = listOf(
    "Blanca" to Color(0xFFFFFFFF), "Amarilla" to Color(0xFFFFD54F), "Naranja" to Color(0xFFFB8C00), "Rosa" to Color(0xFFF48FB1),
    "Roja" to Color(0xFFD32F2F), "Azul" to Color(0xFF42A5F5), "Verde" to Color(0xFF66BB6A), "Marrón" to Color(0xFF8D6E63),
)
fun colorPastilla(i: Int): Color = ColoresPastilla[Math.floorMod(i, ColoresPastilla.size)].second

val LocalColores = staticCompositionLocalOf { Claros }
val colores: Colores @Composable get() = LocalColores.current

/** Nada por debajo de 20 sp. Las medidas son sp: respetan el tamaño de letra del sistema. */
object Letra {
    val hora = TextStyle(fontSize = 56.sp, lineHeight = 62.sp, fontWeight = FontWeight.Bold)
    val gigante = TextStyle(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold)
    val titulo = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val boton = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
    val destacado = TextStyle(fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold)
    val texto = TextStyle(fontSize = 20.sp, lineHeight = 28.sp)
}

@Composable
fun TemaMisTomas(oscuro: Boolean = isSystemInDarkTheme(), contenido: @Composable () -> Unit) {
    val c = if (oscuro) Oscuros else Claros
    val base = if (oscuro) darkColorScheme() else lightColorScheme()
    val esquema = base.copy(
        primary = c.accion.fondo, onPrimary = c.accion.texto,
        background = c.pantalla.fondo, onBackground = c.pantalla.texto,
        surface = c.tarjeta.fondo, onSurface = c.tarjeta.texto, onSurfaceVariant = c.tarjeta.texto,
        surfaceContainerHigh = c.tarjeta.fondo, surfaceContainerHighest = c.tarjeta.fondo,
        outline = c.borde, error = c.peligro.fondo, onError = c.peligro.texto,
    )
    CompositionLocalProvider(LocalColores provides c) {
        MaterialTheme(
            esquema,
            typography = Typography(
                bodyLarge = Letra.texto, bodyMedium = Letra.texto, bodySmall = Letra.texto,
                titleLarge = Letra.titulo, titleMedium = Letra.destacado, headlineSmall = Letra.titulo,
                labelLarge = Letra.boton, labelMedium = Letra.texto, labelSmall = Letra.texto,
            ),
            content = contenido,
        )
    }
}
