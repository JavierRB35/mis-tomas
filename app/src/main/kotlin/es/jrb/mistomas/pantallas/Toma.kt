package es.jrb.mistomas.pantallas

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.jrb.mistomas.App
import es.jrb.mistomas.Hecho
import es.jrb.mistomas.data.Bloque
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.Forma
import es.jrb.mistomas.data.Medicamento
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.Toma
import es.jrb.mistomas.data.ValoresAjustes
import es.jrb.mistomas.data.dosisTexto
import es.jrb.mistomas.data.pospuestaVigente
import es.jrb.mistomas.ui.Avatar
import es.jrb.mistomas.ui.BotonGrande
import es.jrb.mistomas.ui.BotonSecundario
import es.jrb.mistomas.ui.Dialogo
import es.jrb.mistomas.ui.DibujoMedicina
import es.jrb.mistomas.ui.Figura
import es.jrb.mistomas.ui.Letra
import es.jrb.mistomas.ui.Pantalla
import es.jrb.mistomas.ui.Tarjeta
import es.jrb.mistomas.ui.colorPerfil
import es.jrb.mistomas.ui.colores
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

val app: App @Composable get() = LocalContext.current.applicationContext as App

fun Forma.figura(): Figura = Figura.valueOf(name)

@Composable
fun DibujoDe(m: Medicamento) = DibujoMedicina(m.forma.figura(), m.color, app.foto(m.foto))

/** Franja del color de la persona, siempre arriba: a quién pertenece lo que se está viendo. */
@Composable
fun CabeceraPersona(p: Paciente, detalle: String? = null, onCambiar: (() -> Unit)? = null) {
    val contenido = @Composable {
        Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Avatar(p.nombre, p.color, app.foto(p.foto))
            Column(Modifier.weight(1f)) {
                Text(p.nombre, style = Letra.titulo)
                if (detalle != null) Text(detalle, style = Letra.texto)
            }
            if (onCambiar != null) Text("Cambiar", style = Letra.destacado)
        }
    }
    val m = Modifier.fillMaxWidth().heightIn(min = 88.dp)
    if (onCambiar == null) Surface(m, color = colorPerfil(p.color), contentColor = Color.White, content = contenido)
    else Surface(onCambiar, m, color = colorPerfil(p.color), contentColor = Color.White, content = contenido)
}

/**
 * Lo que toca ahora, como un único bloque. Todas las medicinas vienen marcadas: lo normal es un solo toque.
 * Si alguna no se ha tomado, se desmarca y sigue pendiente.
 */
@Composable
fun PantallaToma(
    paciente: Long, bloque: Bloque, ahora: LocalDateTime, posponerMin: Int, cabecera: @Composable () -> Unit,
    onTomar: (List<Long>) -> Unit, onPosponer: (List<Long>) -> Unit, onOmitir: (List<Long>) -> Unit,
    debajo: @Composable ColumnScope.() -> Unit = {},
) {
    val ids = bloque.tomas.map { it.medicamento.id }
    val clave = "$paciente ${bloque.hora}"
    val tarde = Duration.between(bloque.hora, ahora).toMinutes() >= 30
    // Al aparecer una toma, un segundo sin responder: el toque repetido que cerró la anterior no contesta esta.
    var listo by remember(clave) { mutableStateOf(false) }
    LaunchedEffect(clave) { delay(1000); listo = true }
    val instante = System.currentTimeMillis()
    val pospuesta = bloque.tomas.mapNotNull { it.pospuestaVigente(instante) }.filter { it > instante }.minOrNull()
    val cabe = bloque.tomas.all { ahora.plusMinutes(2) < it.limite }
    var quitadas by rememberSaveable(clave) { mutableStateOf(emptyList<Long>()) }
    var preguntarOmitir by rememberSaveable(clave) { mutableStateOf(false) }
    val elegidas = ids - quitadas.toSet()
    Pantalla(
        titulo = null, cabecera = cabecera,
        pie = {
            BotonGrande(
                when {
                    elegidas.isEmpty() -> "Marque lo que ha tomado"
                    ids.size == 1 -> "✓ Ya la he tomado"
                    elegidas.size == ids.size -> "✓ He tomado las ${ids.size}"
                    else -> "✓ He tomado ${elegidas.size} de ${ids.size}"
                },
                { onTomar(elegidas) }, Modifier.heightIn(min = 88.dp), activo = listo && elegidas.isNotEmpty(),
            )
        },
    ) {
        Column {
            Text(if (tarde) "Tocaba a las" else "Ahora toca", style = Letra.titulo)
            Text(bloque.hora.toLocalTime().toString(), style = Letra.hora)
        }
        for (t in bloque.tomas) FilaToma(
            t, marcada = t.medicamento.id !in quitadas,
            onMarcar = if (ids.size == 1) null else { si -> quitadas = if (si) quitadas - t.medicamento.id else quitadas + t.medicamento.id },
        )
        if (pospuesta != null) Tarjeta(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, colores.bien) {
            Text("Se lo recordaré a las ${Instant.ofEpochMilli(pospuesta).atZone(ZoneId.systemDefault()).toLocalTime().toString().take(5)}", style = Letra.destacado)
        } else if (cabe) BotonSecundario("Recordar en $posponerMin minutos", { onPosponer(ids) }, activo = listo)
        BotonSecundario(if (ids.size == 1) "No la voy a tomar" else "No voy a tomar lo marcado", { preguntarOmitir = true }, activo = listo && elegidas.isNotEmpty())
        debajo()
    }
    if (preguntarOmitir) Dialogo(
        "¿No la va a tomar?",
        "Se apuntará como no tomada:\n" + bloque.tomas.filter { it.medicamento.id in elegidas }.joinToString("\n") { "• ${it.medicamento.nombre}" },
        "No la tomo", { preguntarOmitir = false; onOmitir(elegidas) }, "Volver", { preguntarOmitir = false }, parSi = colores.peligro,
    )
}

@Composable
private fun FilaToma(t: Toma, marcada: Boolean, onMarcar: ((Boolean) -> Unit)?) {
    Surface(Modifier.fillMaxWidth(), MaterialShape, colores.tarjeta.fondo, colores.tarjeta.texto) {
        Row(
            (if (onMarcar == null) Modifier else Modifier.toggleable(marcada, role = Role.Checkbox, onValueChange = onMarcar)).padding(16.dp),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            DibujoDe(t.medicamento)
            Column(Modifier.weight(1f)) {
                Text(t.medicamento.nombre, style = Letra.titulo)
                Text(dosisTexto(t.cantidad, t.medicamento.unidad), style = Letra.destacado)
                if (t.medicamento.comida.texto.isNotEmpty()) Text(t.medicamento.comida.texto, style = Letra.texto)
                if (t.medicamento.notas.isNotBlank()) Text(t.medicamento.notas, style = Letra.texto)
            }
            if (onMarcar != null) Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (marcada) colores.accion.fondo else colores.tarjeta.fondo)
                    .border(3.dp, if (marcada) colores.accion.fondo else colores.borde, CircleShape).clearAndSetSemantics {},
                Alignment.Center,
            ) { if (marcada) Text("✓", style = Letra.titulo, color = colores.accion.texto) }
        }
    }
}

private val MaterialShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)

/**
 * Confirmación a pantalla completa. «Deshacer» no cae donde estaba el botón de tomar y tarda un segundo en
 * responder: un doble toque por temblor no deshace ni repite nada.
 */
@Composable
fun PantallaHecho(h: Hecho, cabecera: @Composable () -> Unit, onDeshacer: () -> Unit, onCerrar: () -> Unit) {
    var listo by remember(h) { mutableStateOf(false) }
    LaunchedEffect(h) { delay(1000); listo = true }
    BackHandler { if (listo) onCerrar() }
    val tomada = h.deshacer.estado == Estado.TOMADA
    Pantalla(titulo = null, cabecera = cabecera, pie = { BotonSecundario("Cerrar", onCerrar, activo = listo) }) {
        Tarjeta(Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, if (tomada) colores.bien else colores.atencion) {
            if (tomada) Text("✓", Modifier.fillMaxWidth().clearAndSetSemantics {}, style = Letra.hora, textAlign = TextAlign.Center)
            Text(
                if (tomada) "Apuntado: tomada" + (if (h.cuantas > 1) "s las ${h.cuantas}" else "") else "Apuntado: no tomada",
                Modifier.fillMaxWidth(), style = Letra.gigante, textAlign = TextAlign.Center,
            )
        }
        BotonSecundario("Me he equivocado: deshacer", onDeshacer, activo = listo)
    }
}

/** Vibración corta y pitido suave al confirmar. */
fun sentir(vista: View, a: ValoresAjustes) {
    if (a.vibrarAlConfirmar) vista.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
    )
    val audio = vista.context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (a.sonidoAlConfirmar && audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) runCatching {
        val tono = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
        tono.startTone(ToneGenerator.TONE_PROP_ACK, 200)
        vista.postDelayed({ tono.release() }, 400)
    }
}
