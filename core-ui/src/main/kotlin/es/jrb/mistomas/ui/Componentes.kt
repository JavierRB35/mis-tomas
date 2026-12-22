package es.jrb.mistomas.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val Redondeo = RoundedCornerShape(20.dp)

/** Botón principal: mínimo 72 dp de alto y crece con la letra; nunca recorta el texto. */
@Composable
fun BotonGrande(texto: String, onClick: () -> Unit, modifier: Modifier = Modifier, par: Par = colores.accion, activo: Boolean = true) {
    Button(
        onClick, modifier.fillMaxWidth().heightIn(min = 72.dp), enabled = activo, shape = Redondeo,
        colors = ButtonDefaults.buttonColors(
            par.fondo, par.texto, disabledContainerColor = colores.pantalla.fondo, disabledContentColor = colores.pantalla.texto,
        ),
        border = if (activo) null else BorderStroke(2.dp, colores.borde),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) { Text(texto, style = Letra.boton, textAlign = TextAlign.Center) }
}

@Composable
fun BotonSecundario(texto: String, onClick: () -> Unit, modifier: Modifier = Modifier, activo: Boolean = true) {
    OutlinedButton(
        onClick, modifier.fillMaxWidth().heightIn(min = 64.dp), enabled = activo, shape = Redondeo,
        border = BorderStroke(2.dp, colores.borde),
        colors = ButtonDefaults.outlinedButtonColors(colores.secundario.fondo, colores.secundario.texto),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) { Text(texto, style = Letra.boton, textAlign = TextAlign.Center) }
}

/**
 * Sólo responde a una pulsación mantenida de 1,5 s. Un toque normal explica qué hacer, para que no sea un
 * gesto oculto. Con lector de pantalla funciona la acción estándar de «pulsación larga».
 */
@Composable
fun BotonMantener(texto: String, ayuda: String, onLargo: () -> Unit, modifier: Modifier = Modifier) {
    var pista by rememberSaveable { mutableStateOf(false) }
    val normal = LocalViewConfiguration.current
    CompositionLocalProvider(LocalViewConfiguration provides object : ViewConfiguration by normal {
        override val longPressTimeoutMillis get() = 1500L
    }) {
        Column(
            modifier.fillMaxWidth().heightIn(min = 64.dp).clip(Redondeo).border(2.dp, colores.borde, Redondeo)
                .combinedClickable(role = Role.Button, onLongClickLabel = texto, onLongClick = onLargo, onClickLabel = "Ver cómo se abre") { pista = true }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text(texto, style = Letra.destacado, color = colores.pantalla.texto, textAlign = TextAlign.Center)
            if (pista) Text(ayuda, style = Letra.texto, color = colores.pantalla.texto, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun Tarjeta(modifier: Modifier = Modifier, par: Par = colores.tarjeta, contenido: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), Redondeo, par.fondo, par.texto) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(10.dp), content = contenido)
    }
}

/** Fila pulsable de menú, con título y una línea de apoyo opcional. */
@Composable
fun FilaMenu(titulo: String, detalle: String? = null, onClick: () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth().heightIn(min = 72.dp), shape = Redondeo, color = colores.tarjeta.fondo, contentColor = colores.tarjeta.texto) {
        Row(Modifier.padding(20.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(titulo, style = Letra.destacado)
                if (!detalle.isNullOrEmpty()) Text(detalle, style = Letra.texto)
            }
            Text("›", Modifier.padding(start = 12.dp).clearAndSetSemantics {}, style = Letra.titulo)
        }
    }
}

@Composable
fun FilaInterruptor(titulo: String, puesto: Boolean, onCambio: (Boolean) -> Unit) {
    Surface(Modifier.fillMaxWidth().heightIn(min = 72.dp), Redondeo, colores.tarjeta.fondo, colores.tarjeta.texto) {
        Row(
            Modifier.toggleable(puesto, role = Role.Switch, onValueChange = onCambio).padding(20.dp, 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(titulo, Modifier.weight(1f).padding(end = 12.dp), style = Letra.destacado)
            Switch(puesto, null)
        }
    }
}

/** Una opción entre varias, a todo el ancho: fácil de acertar y se lee entera con letra grande. */
@Composable
fun Opcion(texto: String, elegida: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, delante: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp).clip(Redondeo)
            .background(if (elegida) colores.bien.fondo else colores.tarjeta.fondo)
            .border(if (elegida) 4.dp else 2.dp, if (elegida) colores.bien.texto else colores.borde, Redondeo)
            .selectable(elegida, role = Role.RadioButton, onClick = onClick).padding(16.dp, 12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        delante?.invoke()
        Text(texto, Modifier.weight(1f), style = Letra.destacado, color = if (elegida) colores.bien.texto else colores.tarjeta.texto)
        if (elegida) Text("✓", Modifier.clearAndSetSemantics {}, style = Letra.titulo, color = colores.bien.texto)
    }
}

/** Marco de pantalla: contenido que se desplaza y, si hace falta, un único botón fijo abajo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Pantalla(
    titulo: String?, onVolver: (() -> Unit)? = null, cabecera: (@Composable () -> Unit)? = null,
    pie: (@Composable ColumnScope.() -> Unit)? = null, contenido: @Composable ColumnScope.() -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = colores.pantalla.fondo, contentColor = colores.pantalla.texto) {
        Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Con el teclado abierto y letra grande no cabe todo: manda el campo que se está escribiendo.
            val escribiendo = WindowInsets.isImeVisible
            if (!escribiendo) cabecera?.invoke()
            Column(
                Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                Arrangement.spacedBy(16.dp),
            ) {
                if (onVolver != null) Box(
                    Modifier.heightIn(min = 64.dp).clip(Redondeo).clickable(role = Role.Button, onClick = onVolver).padding(8.dp, 14.dp),
                ) { Text("‹ Volver", style = Letra.destacado) }
                if (titulo != null) Titulo(titulo)
                contenido()
            }
            if (pie != null && !escribiendo) Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), content = pie,
            )
        }
    }
}

@Composable
fun Titulo(texto: String, modifier: Modifier = Modifier) = Text(texto, modifier.semantics { heading() }, style = Letra.titulo)

@Composable
fun Dialogo(titulo: String, texto: String, si: String, onSi: () -> Unit, no: String?, onNo: () -> Unit, parSi: Par = colores.accion) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(titulo, style = Letra.titulo) },
        text = { Text(texto, Modifier.verticalScroll(rememberScrollState()), style = Letra.texto) },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BotonGrande(si, onSi, par = parSi)
                if (no != null) BotonSecundario(no, onNo)
            }
        },
    )
}

// ---- Fotos, avatares y pastillas ----

/** Carga reducida: una foto de cámara entera no cabe en memoria en móviles modestos. */
@Composable
fun rememberFoto(archivo: File?): ImageBitmap? {
    val foto by produceState<ImageBitmap?>(null, archivo) {
        value = if (archivo == null) null else withContext(Dispatchers.IO) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(archivo.path, o)
            o.inSampleSize = (minOf(o.outWidth, o.outHeight) / 512).coerceAtLeast(1)
            o.inJustDecodeBounds = false
            BitmapFactory.decodeFile(archivo.path, o)?.asImageBitmap()
        }
    }
    return foto
}

@Composable
fun Avatar(nombre: String, color: Int, foto: File?, tamano: Dp = 64.dp) {
    val imagen = rememberFoto(foto)
    Box(
        Modifier.size(tamano).clip(CircleShape).background(colorPerfil(color)).border(3.dp, Color.White, CircleShape).clearAndSetSemantics {},
        Alignment.Center,
    ) {
        if (imagen != null) Image(imagen, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        // La inicial se mide en dp: es un dibujo, y si creciera con la letra se saldría del círculo.
        else Text(nombre.trim().take(1).uppercase(), color = Color.White, style = Letra.titulo.copy(fontSize = with(LocalDensity.current) { (tamano * 0.5f).toSp() }))
    }
}

enum class Figura { REDONDA, OVALADA, CAPSULA, GOTAS, JARABE, SOBRE, INHALADOR, INYECCION, CREMA, PARCHE }

/** Dibujo esquemático de la medicina: forma y color. Decorativo: el nombre siempre va escrito al lado. */
@Composable
fun DibujoMedicina(figura: Figura, color: Int, foto: File? = null, tamano: Dp = 72.dp) {
    val imagen = rememberFoto(foto)
    if (imagen != null) {
        Image(imagen, null, Modifier.size(tamano).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
        return
    }
    val relleno = colorPastilla(color)
    Box(Modifier.size(tamano).clip(RoundedCornerShape(14.dp)).background(Color(0xFFDCE5EB)).clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize().padding(tamano / 8)) { dibujar(figura, relleno) }
    }
}

private fun DrawScope.dibujar(f: Figura, relleno: Color) {
    val w = size.width; val h = size.height
    val tinta = Color(0xFF0E1B24); val linea = Stroke(w * 0.055f)
    fun caja(x: Float, y: Float, an: Float, al: Float, r: Float, c: Color = relleno) {
        drawRoundRect(c, Offset(w * x, h * y), Size(w * an, h * al), CornerRadius(w * r))
        drawRoundRect(tinta, Offset(w * x, h * y), Size(w * an, h * al), CornerRadius(w * r), style = linea)
    }
    fun gota(cx: Float, cy: Float, r: Float) {
        val p = Path().apply {
            moveTo(w * cx, h * (cy - 1.9f * r))
            cubicTo(w * (cx + 0.3f * r), h * (cy - r), w * (cx + r), h * (cy - 0.5f * r), w * (cx + r), h * cy)
            cubicTo(w * (cx + r), h * (cy + 1.33f * r), w * (cx - r), h * (cy + 1.33f * r), w * (cx - r), h * cy)
            cubicTo(w * (cx - r), h * (cy - 0.5f * r), w * (cx - 0.3f * r), h * (cy - r), w * cx, h * (cy - 1.9f * r))
            close()
        }
        drawPath(p, relleno); drawPath(p, tinta, style = linea)
    }
    when (f) {
        Figura.REDONDA -> {
            drawCircle(relleno, w * 0.44f); drawCircle(tinta, w * 0.44f, style = linea)
            drawLine(tinta, Offset(w * 0.22f, h / 2), Offset(w * 0.78f, h / 2), linea.width)
        }
        Figura.OVALADA -> rotate(-35f) { caja(0.03f, 0.27f, 0.94f, 0.46f, 0.23f) }
        Figura.CAPSULA -> rotate(-35f) {
            caja(0.03f, 0.3f, 0.94f, 0.4f, 0.2f, Color.White)
            drawRoundRect(relleno, Offset(w * 0.03f, h * 0.3f), Size(w * 0.47f, h * 0.4f), CornerRadius(w * 0.2f))
            drawRect(relleno, Offset(w * 0.3f, h * 0.3f), Size(w * 0.2f, h * 0.4f))
            drawRoundRect(tinta, Offset(w * 0.03f, h * 0.3f), Size(w * 0.94f, h * 0.4f), CornerRadius(w * 0.2f), style = linea)
            drawLine(tinta, Offset(w / 2, h * 0.3f), Offset(w / 2, h * 0.7f), linea.width)
        }
        Figura.GOTAS -> { gota(0.34f, 0.5f, 0.2f); gota(0.7f, 0.76f, 0.17f) }
        Figura.JARABE -> { caja(0.36f, 0.04f, 0.28f, 0.16f, 0.03f, Color.White); caja(0.2f, 0.2f, 0.6f, 0.76f, 0.1f); caja(0.3f, 0.45f, 0.4f, 0.28f, 0.02f, Color.White) }
        Figura.SOBRE -> { caja(0.16f, 0.06f, 0.68f, 0.88f, 0.03f); drawLine(tinta, Offset(w * 0.16f, h * 0.24f), Offset(w * 0.84f, h * 0.24f), linea.width) }
        Figura.INHALADOR -> { caja(0.24f, 0.04f, 0.32f, 0.36f, 0.06f, Color.White); caja(0.18f, 0.34f, 0.44f, 0.6f, 0.06f); caja(0.62f, 0.68f, 0.32f, 0.26f, 0.04f) }
        Figura.INYECCION -> rotate(45f) {
            drawLine(tinta, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h * 0.26f), linea.width)
            caja(0.36f, 0.24f, 0.28f, 0.5f, 0.03f)
            drawLine(tinta, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.94f), linea.width)
            drawLine(tinta, Offset(w * 0.34f, h * 0.95f), Offset(w * 0.66f, h * 0.95f), linea.width)
        }
        Figura.CREMA -> { caja(0.24f, 0.05f, 0.52f, 0.68f, 0.05f); caja(0.36f, 0.73f, 0.28f, 0.2f, 0.03f, Color.White) }
        Figura.PARCHE -> { caja(0.1f, 0.1f, 0.8f, 0.8f, 0.16f); caja(0.3f, 0.3f, 0.4f, 0.4f, 0.06f, Color.White) }
    }
}
