package es.jrb.mistomas.pantallas

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import es.jrb.mistomas.EstadoInicio
import es.jrb.mistomas.TomaViewModel
import es.jrb.mistomas.cuandoTexto
import es.jrb.mistomas.data.Agenda
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.EstadoAgenda
import es.jrb.mistomas.data.Ficha
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.dosisTexto
import es.jrb.mistomas.data.estadoTexto
import es.jrb.mistomas.mayuscula
import es.jrb.mistomas.ui.Avatar
import es.jrb.mistomas.ui.BotonGrande
import es.jrb.mistomas.ui.BotonMantener
import es.jrb.mistomas.ui.BotonSecundario
import es.jrb.mistomas.ui.Letra
import es.jrb.mistomas.ui.Opcion
import es.jrb.mistomas.ui.Pantalla
import es.jrb.mistomas.ui.Tarjeta
import es.jrb.mistomas.ui.Titulo
import es.jrb.mistomas.ui.colores
import androidx.compose.ui.unit.dp

@Composable
fun PantallaInicio(vm: TomaViewModel, e: EstadoInicio, onCambiar: () -> Unit, onYaLaTome: () -> Unit, onArreglar: () -> Unit, onCuidador: () -> Unit) {
    val p = e.paciente ?: return
    val agenda = e.agenda ?: return
    val ajustes by vm.ajustes.collectAsState()
    val hecho by vm.hecho.collectAsState()
    val vista = LocalView.current
    val cabecera = @Composable {
        CabeceraPersona(p, if (p.zona != null) "Con la hora de casa" else null, onCambiar.takeIf { e.pacientes.size > 1 })
    }
    val h = hecho
    if (h != null && h.deshacer.pacienteId == p.id) {
        PantallaHecho(h, cabecera, vm::deshacer, vm::cerrarHecho)
        return
    }
    val bloque = agenda.actual
    fun contestar(ids: List<Long>, estado: Estado) {
        val hora = (bloque ?: agenda.siguiente ?: return).hora
        sentir(vista, ajustes)
        vm.contestar(p, hora, ids, estado)
    }
    val otros: @Composable () -> Unit = {
        AvisoTelefono(onArreglar)
        BotonSecundario("¿Ya me la tomé?", onYaLaTome)
        BotonMantener("Configurar", "Mantenga el dedo apoyado aquí dos segundos", onCuidador)
    }
    if (bloque != null) PantallaToma(
        p.id, bloque, agenda.ahora, ajustes.posponerMin, cabecera,
        onTomar = { contestar(it, Estado.TOMADA) },
        onPosponer = { vm.posponer(p, bloque.hora, it) },
        onOmitir = { contestar(it, Estado.OMITIDA) },
        debajo = { otros() },
    ) else Pantalla(titulo = null, cabecera = cabecera) {
        AvisoTelefono(onArreglar)
        NadaAhora(p, agenda) { contestar(it, Estado.TOMADA) }
        BotonSecundario("¿Ya me la tomé?", onYaLaTome)
        BotonMantener("Configurar", "Mantenga el dedo apoyado aquí dos segundos", onCuidador)
    }
}

/** Si el teléfono no puede avisar, se dice donde se vea: un silencio parecería que no toca nada. */
@Composable
fun AvisoTelefono(onArreglar: () -> Unit) {
    val c = LocalContext.current
    var grave by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { grave = noPuedeAvisar(c) }
    if (grave) Tarjeta(par = colores.atencion) {
        Text("Este teléfono no puede avisarle", style = Letra.titulo)
        BotonGrande("Ver cómo arreglarlo", onArreglar)
    }
}

@Composable
private fun NadaAhora(p: Paciente, a: EstadoAgenda, onAdelantar: (List<Long>) -> Unit) {
    val siguiente = a.siguiente
    val sinMarcar = a.sinMarcarHoy
    if (sinMarcar.isNotEmpty()) Tarjeta(par = colores.atencion) {
        Text("Hoy hay algo sin marcar", style = Letra.titulo)
        for (t in sinMarcar) Text("${t.prevista.toLocalTime()} · ${t.medicamento.nombre}", style = Letra.destacado)
        Text("Si no recuerda haberla tomado, no tome doble. Pregunte a quien le ayuda o a su farmacéutico.", style = Letra.texto)
    } else if (siguiente != null || a.hoy.isNotEmpty()) Tarjeta(par = colores.bien) {
        Text("✓", Modifier.fillMaxWidth().clearAndSetSemantics {}, style = Letra.hora, textAlign = TextAlign.Center)
        Text("Ahora no toca nada", Modifier.fillMaxWidth(), style = Letra.gigante, textAlign = TextAlign.Center)
    }
    if (siguiente != null) {
        Tarjeta {
            Text("Lo siguiente", style = Letra.texto)
            Text(cuandoTexto(siguiente.hora, a.ahora).mayuscula(), style = Letra.titulo)
            for (t in siguiente.tomas) Text("${t.medicamento.nombre}: ${dosisTexto(t.cantidad, t.medicamento.unidad)}", style = Letra.destacado)
        }
        if (Agenda.puedeAdelantar(siguiente, a.ahora)) BotonSecundario(
            if (siguiente.tomas.size == 1) "Ya la he tomado" else "Ya he tomado las ${siguiente.tomas.size}",
            { onAdelantar(siguiente.tomas.map { it.medicamento.id }) },
        )
    } else if (a.hoy.isEmpty()) Tarjeta {
        Text("No hay medicinas apuntadas", style = Letra.titulo)
        Text("Para añadirlas, mantenga el dedo apoyado en «Configurar».", style = Letra.texto)
    }
    val app = app
    val seAcaban by produceState(emptyList<Ficha>(), p.id, a) { value = app.repo.stockBajo(p.id) }
    if (seAcaban.isNotEmpty()) Tarjeta(par = colores.atencion) {
        Text("Quedan pocas: " + seAcaban.joinToString(", ") { it.medicamento.nombre }, style = Letra.destacado)
    }
}

/** Respuesta de un vistazo: verde si la última que tocaba está tomada, ámbar si no consta. */
@Composable
fun PantallaYaLaTome(e: EstadoInicio, onVolver: () -> Unit, onHistorial: () -> Unit) {
    val p = e.paciente ?: return
    val a = e.agenda ?: return
    Pantalla("¿Ya me la tomé?", onVolver, { CabeceraPersona(p) }) {
        val ultima = a.ultimaTomada
        val pendientes = a.actual
        val dudosas = a.sinMarcarHoy
        when {
            pendientes != null -> Tarjeta(par = colores.atencion) {
                Text("No está marcada", style = Letra.gigante)
                Text("Falta marcar la de las ${pendientes.hora.toLocalTime()}:", style = Letra.destacado)
                for (t in pendientes.tomas) Text("• ${t.medicamento.nombre}", style = Letra.destacado)
                Text("Si no recuerda haberla tomado, no tome doble. Pregunte a quien le ayuda o a su farmacéutico.", style = Letra.texto)
            }
            dudosas.isNotEmpty() -> Tarjeta(par = colores.atencion) {
                Text("No está marcada", style = Letra.gigante)
                for (t in dudosas) Text("${t.prevista.toLocalTime()} · ${t.medicamento.nombre}", style = Letra.destacado)
                Text("Si no lo recuerda, no tome doble. Pregunte a quien le ayuda o a su farmacéutico.", style = Letra.texto)
            }
            ultima != null && ultima.real?.toLocalDate() == a.ahora.toLocalDate() -> Tarjeta(par = colores.bien) {
                Text("✓ Sí, tomada", style = Letra.gigante)
                Text("La última, ${cuandoTexto(ultima.real ?: ultima.prevista, a.ahora)}: ${ultima.medicamento.nombre}", style = Letra.destacado)
            }
            else -> Tarjeta(par = colores.bien) {
                Text("Hoy aún no ha tocado ninguna", style = Letra.gigante)
                if (ultima != null) Text("La última fue ${cuandoTexto(ultima.real ?: ultima.prevista, a.ahora)}", style = Letra.destacado)
            }
        }
        Tarjeta {
            Text("La próxima", style = Letra.texto)
            Text(a.siguiente?.let { cuandoTexto(it.hora, a.ahora).mayuscula() } ?: "No hay ninguna apuntada", style = Letra.titulo)
        }
        if (a.hoy.isNotEmpty()) Titulo("Hoy")
        for (t in a.hoy) Tarjeta(par = when { t.estado == Estado.TOMADA -> colores.bien; t.prevista <= a.ahora -> colores.atencion; else -> colores.tarjeta }) {
            Text("${t.prevista.toLocalTime()} · ${t.medicamento.nombre}", style = Letra.destacado)
            Text(
                when {
                    t.estado == Estado.TOMADA -> "✓ Tomada a las ${(t.real ?: t.prevista).toLocalTime()}"
                    t.estado == Estado.PENDIENTE && t.prevista > a.ahora -> "Más tarde"
                    else -> t.estadoTexto()
                },
                style = Letra.texto,
            )
        }
        BotonSecundario("Ver otros días", onHistorial)
    }
}

@Composable
fun PantallaSelector(pacientes: List<Paciente>, actual: Long?, onElegir: (Paciente) -> Unit, onVolver: () -> Unit) {
    val app = app
    Pantalla("¿Quién es usted?", onVolver) {
        for (p in pacientes) Opcion(p.nombre, p.id == actual, { onElegir(p) }) { Avatar(p.nombre, p.color, app.foto(p.foto), 80.dp) }
    }
}
