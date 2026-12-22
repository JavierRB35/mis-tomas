package es.jrb.mistomas.pantallas

import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.jrb.mistomas.NOMBRES_DIAS
import es.jrb.mistomas.data.Agenda
import es.jrb.mistomas.data.Comida
import es.jrb.mistomas.data.Dias
import es.jrb.mistomas.data.Ficha
import es.jrb.mistomas.data.Forma
import es.jrb.mistomas.data.HoraDosis
import es.jrb.mistomas.data.Interacciones
import es.jrb.mistomas.data.Medicamento
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.Pauta
import es.jrb.mistomas.data.Unidad
import es.jrb.mistomas.data.dosisTexto
import es.jrb.mistomas.data.hora
import es.jrb.mistomas.data.minutoATexto
import es.jrb.mistomas.avisos.diasTexto
import es.jrb.mistomas.diaTexto
import es.jrb.mistomas.mayuscula
import es.jrb.mistomas.pautaTexto
import es.jrb.mistomas.ui.BotonGrande
import es.jrb.mistomas.ui.BotonSecundario
import es.jrb.mistomas.ui.ColoresPastilla
import es.jrb.mistomas.ui.Dialogo
import es.jrb.mistomas.ui.DibujoMedicina
import es.jrb.mistomas.ui.FilaMenu
import es.jrb.mistomas.ui.Letra
import es.jrb.mistomas.ui.Opcion
import es.jrb.mistomas.ui.Pantalla
import es.jrb.mistomas.ui.Tarjeta
import es.jrb.mistomas.ui.Titulo
import es.jrb.mistomas.ui.colores
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Punto de partida del cuidador: las medicinas de la persona y las demás opciones. */
@Composable
fun PantallaCuidador(p: Paciente, ir: (String) -> Unit, onSalir: () -> Unit) {
    val app = app
    val fichas by remember(p.id) { app.repo.fichas(p.id) }.collectAsState(null)
    // Al cambiar de persona se empieza por arriba, donde están sus medicinas.
    key(p.id) { Pantalla("Medicinas de ${p.nombre}", cabecera = { CabeceraPersona(p, "Modo cuidador", { ir("selector") }) }, pie = { BotonGrande("Terminar", onSalir) }) {
        val activas = fichas?.filter { !it.medicamento.archivado }.orEmpty()
        for (f in activas) FichaMedicina(p, f) { ir("medicina/${f.medicamento.id}") }
        AvisoTelefono { ir("fiabilidad") }
        BotonGrande("+ Añadir una medicina", { ir("editar/0") })
        Titulo("Más opciones")
        FilaMenu("Historial", "Ver, corregir y guardar para el médico") { ir("historial/cuidador") }
        FilaMenu("Personas", "Añadir o cambiar datos") { ir("personas") }
        FilaMenu("Que no falle ningún aviso", "Comprobar este teléfono") { ir("fiabilidad") }
        FilaMenu("Viajes y cambio de hora", null) { ir("viaje") }
        FilaMenu("Copia de seguridad", null) { ir("copia") }
        FilaMenu("Ajustes", "Sonido, recordatorios, clave y mejoras") { ir("ajustes") }
        val retiradas = fichas?.filter { it.medicamento.archivado }.orEmpty()
        if (retiradas.isNotEmpty()) Titulo("Medicinas retiradas")
        for (f in retiradas) FilaMenu(f.medicamento.nombre, "Volver a ponerla") { ir("editar/${f.medicamento.id}") }
    } }
}

@Composable
private fun FichaMedicina(p: Paciente, f: Ficha, onClick: () -> Unit) = FilaMenu(f.medicamento.nombre, detalleFicha(p, f), onClick)

@Composable
private fun detalleFicha(p: Paciente, f: Ficha): String {
    val hoy = app.repo.ahoraDe(p).toLocalDate()
    return listOfNotNull(
        f.pauta?.let { pautaTexto(it, f.medicamento.unidad) },
        f.proxima?.let { "Desde ${diaTexto(it.desde.hora().toLocalDate(), hoy)}: ${pautaTexto(it, f.medicamento.unidad)}" },
        f.pausa?.let { "En pausa" + (it.hasta?.let { h -> " hasta ${diaTexto(h.hora().toLocalDate(), hoy)}" } ?: "") },
        f.medicamento.stock?.let { "Quedan ${dosisTexto(it, f.medicamento.unidad)}" + (f.diasDeStock?.takeIf { d -> d < 90 }?.let { d -> " (para ${diasTexto(d)})" } ?: "") },
    ).joinToString("\n")
}

@Composable
fun PantallaMedicina(p: Paciente, id: Long, onEditar: () -> Unit, onVolver: () -> Unit) {
    val app = app
    val alcance = rememberCoroutineScope()
    val fichas by remember(p.id) { app.repo.fichas(p.id) }.collectAsState(null)
    val f = fichas?.find { it.medicamento.id == id }
    var pausar by rememberSaveable { mutableStateOf(false) }
    var retirar by rememberSaveable { mutableStateOf(false) }
    BackHandler(pausar) { pausar = false }
    if (pausar) {
        val hoy = app.repo.ahoraDe(p).toLocalDate()
        fun hacer(hasta: LocalDate?) { pausar = false; app.alcance.launch { app.repo.pausar(p.id, id, hasta) } }
        Pantalla("¿Hasta cuándo se para?", { pausar = false }) {
            Text("No habrá avisos ni contará como olvido. La ficha no se borra.", style = Letra.texto)
            for ((t, d) in listOf("Sólo hoy" to 1L, "3 días" to 3L, "Una semana" to 7L, "Dos semanas" to 14L)) BotonSecundario(t, { hacer(hoy.plusDays(d)) })
            BotonSecundario("Hasta que yo lo diga", { hacer(null) })
        }
        return
    }
    Pantalla(f?.medicamento?.nombre ?: "", onVolver, { CabeceraPersona(p, "Modo cuidador") }) {
        if (f == null) return@Pantalla
        DibujoMedicina(f.medicamento.forma.figura(), f.medicamento.color, app.foto(f.medicamento.foto), 140.dp)
        Tarjeta {
            Text(detalleFicha(p, f), style = Letra.destacado)
            if (f.medicamento.comida != Comida.INDIFERENTE) Text(f.medicamento.comida.texto, style = Letra.texto)
            if (f.medicamento.notas.isNotBlank()) Text(f.medicamento.notas, style = Letra.texto)
        }
        BotonGrande("Cambiar", onEditar)
        if (f.pausa == null) BotonSecundario("Parar unos días", { pausar = true })
        else BotonSecundario("Volver a tomarla ya", { app.alcance.launch { app.repo.reanudar(p.id, id) } })
        BotonSecundario("Ya no la toma", { retirar = true })
    }
    if (retirar) Dialogo(
        "¿Ya no toma ${f?.medicamento?.nombre}?", "Dejará de avisar. Lo que ya está en el historial se conserva.",
        "Retirarla", { retirar = false; alcance.launch { app.alcance.launch { app.repo.retirar(p.id, id) }.join(); onVolver() } }, "No, seguir", { retirar = false }, colores.peligro,
    )
}

private val UNIDADES = mapOf(
    Forma.REDONDA to Unidad.COMPRIMIDO, Forma.OVALADA to Unidad.COMPRIMIDO, Forma.CAPSULA to Unidad.CAPSULA, Forma.GOTAS to Unidad.GOTA,
    Forma.JARABE to Unidad.ML, Forma.SOBRE to Unidad.SOBRE, Forma.INHALADOR to Unidad.INHALACION, Forma.INYECCION to Unidad.INYECCION,
    Forma.CREMA to Unidad.APLICACION, Forma.PARCHE to Unidad.PARCHE,
)
private val NOMBRES_FORMA = mapOf(
    Forma.REDONDA to "Pastilla redonda", Forma.OVALADA to "Pastilla alargada", Forma.CAPSULA to "Cápsula", Forma.GOTAS to "Gotas",
    Forma.JARABE to "Jarabe", Forma.SOBRE to "Sobre", Forma.INHALADOR to "Inhalador", Forma.INYECCION to "Inyección", Forma.CREMA to "Crema", Forma.PARCHE to "Parche",
)
private val FRANJAS = listOf("Desayuno" to 9 * 60, "Comida" to 14 * 60, "Cena" to 21 * 60, "Al acostarse" to 23 * 60)
private val guardaHoras = listSaver<androidx.compose.runtime.MutableState<List<HoraDosis>>, Double>(
    { s -> s.value.flatMap { listOf(it.minuto.toDouble(), it.cantidad) } },
    { l -> mutableStateOf(l.chunked(2).map { HoraDosis(it[0].toInt(), it[1]) }) },
)

private fun numero(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
private fun paso(u: Unidad) = when (u) { Unidad.COMPRIMIDO -> 0.25; Unidad.ML, Unidad.CUCHARADA -> 0.5; else -> 1.0 }

/** Alta y cambio de una medicina y su pauta, en una sola página que se lee de arriba abajo. */
@Composable
fun PantallaEditar(p: Paciente, id: Long, onHecho: () -> Unit, onVolver: () -> Unit) {
    val app = app
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    var original by remember { mutableStateOf<Ficha?>(null) }
    var otras by remember { mutableStateOf(emptyList<Medicamento>()) }
    var cargado by rememberSaveable { mutableStateOf(false) }
    var listo by remember { mutableStateOf(false) }

    var nombre by rememberSaveable { mutableStateOf("") }
    var activo by rememberSaveable { mutableStateOf("") }
    var foto by rememberSaveable { mutableStateOf<String?>(null) }
    var forma by rememberSaveable { mutableStateOf(Forma.REDONDA) }
    var color by rememberSaveable { mutableIntStateOf(0) }
    var unidad by rememberSaveable { mutableStateOf(Unidad.COMPRIMIDO) }
    var comida by rememberSaveable { mutableStateOf(Comida.INDIFERENTE) }
    var notas by rememberSaveable { mutableStateOf("") }
    var horas by rememberSaveable(saver = guardaHoras) { mutableStateOf(emptyList()) }
    var cada by rememberSaveable { mutableStateOf<Int?>(null) }
    var dias by rememberSaveable { mutableStateOf(Dias.TODOS) }
    var semana by rememberSaveable { mutableIntStateOf(0) }
    var cadaDias by rememberSaveable { mutableIntStateOf(2) }
    var ancla by rememberSaveable { mutableStateOf("") }
    var contar by rememberSaveable { mutableStateOf(false) }
    var stock by rememberSaveable { mutableStateOf("") }
    var stockInicial by rememberSaveable { mutableStateOf("") }
    var avisoDias by rememberSaveable { mutableStateOf("7") }
    var elegirForma by rememberSaveable { mutableStateOf(false) }
    var preguntarCuando by rememberSaveable { mutableStateOf(false) }
    var guardando by rememberSaveable { mutableStateOf(false) }
    var salir by rememberSaveable { mutableStateOf(false) }
    // Si la pantalla se recreó mientras se guardaba (al girar el teléfono), ya está guardada: no repetirla.
    LaunchedEffect(Unit) { if (guardando) onHecho() }

    LaunchedEffect(id) {
        otras = app.repo.medicamentos(p.id)
        val f = if (id == 0L) null else app.repo.ficha(p.id, id)
        original = f
        if (!cargado) {
            ancla = app.repo.ahoraDe(p).toLocalDate().toString()
            f?.medicamento?.let { m ->
                nombre = m.nombre; activo = m.principioActivo; foto = m.foto; forma = m.forma; color = m.color; unidad = m.unidad
                comida = m.comida; notas = m.notas; contar = m.stock != null; avisoDias = "${m.avisoStockDias}"
                stock = m.stock?.let { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it".replace('.', ',') }.orEmpty()
                stockInicial = stock
            }
            (f?.proxima ?: f?.pauta)?.let { v ->
                horas = v.horas; cada = v.cadaHoras; dias = v.dias; cadaDias = v.cadaDias
                if (v.dias == Dias.SEMANA) semana = v.diasSemana
                if (v.dias == Dias.CADA_N) ancla = v.ancla
            }
            cargado = true
        }
        listo = true
    }

    val avisos = remember(nombre, activo, otras) {
        if (nombre.length < 4 && activo.length < 4) emptyList()
        else Interacciones.revisar(Medicamento(id = id, pacienteId = p.id, nombre = nombre, principioActivo = activo), otras)
    }
    val unidadesCasa = if (contar) numero(stock) else null
    val diasAviso = avisoDias.trim().toIntOrNull()
    val falta = when {
        nombre.isBlank() -> "Falta el nombre de la medicina"
        horas.isEmpty() -> "Falta decir a qué hora se toma"
        dias == Dias.SEMANA && semana == 0 -> "Falta elegir los días"
        contar && unidadesCasa == null -> "Escriba cuántas quedan, sólo con números"
        contar && (diasAviso == null || diasAviso !in 0..60) -> "Los días de aviso deben ser un número entre 0 y 60"
        else -> null
    }
    fun guardar(manana: Boolean) {
        if (guardando) return
        guardando = true
        val m = (original?.medicamento ?: Medicamento(pacienteId = p.id, nombre = "")).copy(
            nombre = nombre.trim(), principioActivo = activo.trim(), foto = foto, forma = forma, color = color, unidad = unidad, comida = comida,
            notas = notas.trim(), stock = unidadesCasa, avisoStockDias = diasAviso ?: 7, archivado = false,
        )
        val pauta = Pauta(
            pacienteId = p.id, medicamentoId = id, horas = horas.sortedBy { it.minuto }, cadaHoras = cada, dias = dias,
            diasSemana = if (dias == Dias.SEMANA) semana else 127, cadaDias = if (dias == Dias.CADA_N) cadaDias else 1, ancla = ancla, desde = "",
        )
        val tocado = id == 0L || contar != (original?.medicamento?.stock != null) || stock != stockInicial
        alcance.launch {
            app.alcance.launch { app.repo.guardarMedicamento(m, pauta, manana, tocado) }.join()
            onHecho()
        }
    }
    fun pautaCambiada(): Boolean {
        val v = original?.let { it.proxima ?: it.pauta } ?: return false
        return v.horas != horas.sortedBy { it.minuto } || v.dias != dias || (dias == Dias.SEMANA && v.diasSemana != semana) ||
            (dias == Dias.CADA_N && (v.cadaDias != cadaDias || v.ancla != ancla))
    }
    fun pedirHora(inicial: Int, onHora: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> onHora(h * 60 + m) }, inicial / 60, inicial % 60, true).show()
    fun ponerHora(min: Int) { cada = null; if (horas.none { it.minuto == min }) horas = (horas + HoraDosis(min, horas.lastOrNull()?.cantidad ?: 1.0)).sortedBy { it.minuto } }

    val ficha = listOf(nombre, activo, foto, forma, color, unidad, comida, notas, horas, cada, dias, semana, cadaDias, contar, stock, avisoDias).toString()
    var fichaInicial by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(cargado) { if (cargado && fichaInicial.isEmpty()) fichaInicial = ficha }
    val intentarSalir = { if (ficha == fichaInicial || fichaInicial.isEmpty()) onVolver() else salir = true }
    BackHandler { if (elegirForma) elegirForma = false else intentarSalir() }

    if (elegirForma) {
        Pantalla("¿Cómo es?", { elegirForma = false }, pie = { BotonGrande("Listo", { elegirForma = false }) }) {
            for ((f, n) in NOMBRES_FORMA) Opcion(n, f == forma, { if (f != forma) { forma = f; unidad = UNIDADES.getValue(f) } }) { DibujoMedicina(f.figura(), color, tamano = 56.dp) }
            Titulo("Color")
            ColoresPastilla.forEachIndexed { i, (n, _) -> Opcion(n, i == color, { color = i }) { DibujoMedicina(forma.figura(), i, tamano = 56.dp) } }
        }
        return
    }

    Pantalla(
        if (id == 0L) "Añadir una medicina" else "Cambiar la medicina", intentarSalir, { CabeceraPersona(p, "Modo cuidador") },
        pie = { BotonGrande(falta ?: "Guardar", { if (pautaCambiada()) preguntarCuando = true else guardar(false) }, activo = falta == null && listo && !guardando) },
    ) {
        Campo("Nombre, como viene en la caja", nombre, { nombre = it })
        Campo("Principio activo (si lo sabe)", activo, { activo = it })
        if (avisos.isNotEmpty()) Tarjeta(par = colores.atencion) {
            Text("Conviene consultarlo", style = Letra.titulo)
            for (a in avisos) Text("• $a", style = Letra.texto)
            Text("Pregunte a su médico o farmacéutico antes de cambiar nada. Puede guardarla igualmente.", style = Letra.texto)
        }
        Text("Esta aplicación sólo conoce unas pocas combinaciones. Que no avise no significa que no haya riesgo.", style = Letra.texto)

        Titulo("Aspecto")
        DibujoMedicina(forma.figura(), color, app.foto(foto), 120.dp)
        BotonSecundario("${NOMBRES_FORMA[forma]}: cambiar forma o color", { elegirForma = true })
        ElegirFoto(foto != null) { foto = it }

        Titulo("¿A qué hora?")
        for (h in horas) Tarjeta {
            BotonSecundario(minutoATexto(h.minuto), {
                pedirHora(h.minuto) { n -> if (horas.none { it.minuto == n }) { cada = null; horas = (horas - h + h.copy(minuto = n)).sortedBy { it.minuto } } }
            }, Modifier.semantics { contentDescription = "Hora: ${minutoATexto(h.minuto)}. Tocar para cambiar" })
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                val s = paso(unidad)
                fun cantidad(c: Double) { horas = horas.map { if (it == h) it.copy(cantidad = c) else it } }
                BotonSecundario("−", { cantidad(h.cantidad - s) }, Modifier.size(72.dp).semantics { contentDescription = "Menos" }, activo = h.cantidad - s > 0)
                Text(dosisTexto(h.cantidad, unidad), Modifier.weight(1f), style = Letra.destacado, textAlign = TextAlign.Center)
                BotonSecundario("+", { cantidad(h.cantidad + s) }, Modifier.size(72.dp).semantics { contentDescription = "Más" })
            }
            if (cada == null) BotonSecundario("Quitar esta hora", { horas = horas - h })
        }
        for ((n, min) in FRANJAS) if (horas.none { it.minuto == min }) BotonSecundario("+ $n (${minutoATexto(min)})", { ponerHora(min) })
        BotonSecundario("+ Otra hora", { pedirHora(12 * 60, ::ponerHora) })
        Text("O repartida todo el día:", style = Letra.texto)
        for (n in listOf(4, 6, 8, 12)) Opcion("Cada $n horas", cada == n, {
            pedirHora(horas.firstOrNull()?.minuto ?: (8 * 60)) { primera -> cada = n; horas = Agenda.horasCada(n, primera, horas.firstOrNull()?.cantidad ?: 1.0) }
        })

        Titulo("¿Qué días?")
        Opcion("Todos los días", dias == Dias.TODOS, { dias = Dias.TODOS })
        Opcion("Algunos días de la semana", dias == Dias.SEMANA, { dias = Dias.SEMANA })
        if (dias == Dias.SEMANA) NOMBRES_DIAS.forEachIndexed { i, n -> es.jrb.mistomas.ui.FilaInterruptor(n.mayuscula(), semana and (1 shl i) != 0) { semana = semana xor (1 shl i) } }
        Opcion("Cada varios días", dias == Dias.CADA_N, { dias = Dias.CADA_N })
        if (dias == Dias.CADA_N) Tarjeta {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                BotonSecundario("−", { cadaDias-- }, Modifier.size(72.dp).semantics { contentDescription = "Menos días" }, activo = cadaDias > 2)
                Text("Cada $cadaDias días", Modifier.weight(1f), style = Letra.destacado, textAlign = TextAlign.Center)
                BotonSecundario("+", { cadaDias++ }, Modifier.size(72.dp).semantics { contentDescription = "Más días" }, activo = cadaDias < 90)
            }
            val hoy = app.repo.ahoraDe(p).toLocalDate()
            Text("Le toca:", style = Letra.texto)
            for (d in 0L until minOf(cadaDias, 7)) {
                val dia = hoy.plusDays(d)
                val toca = Math.floorMod(java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(ancla), dia), cadaDias.toLong()) == 0L
                Opcion(diaTexto(dia, hoy).mayuscula(), toca, { ancla = dia.toString() })
            }
        }

        Titulo("Con las comidas")
        for (c in Comida.entries) Opcion(c.texto.ifEmpty { "Da igual" }, c == comida, { comida = c })
        Campo("Nota (si hace falta)", notas, { notas = it }, unaLinea = false)

        Titulo("Las que quedan en casa")
        es.jrb.mistomas.ui.FilaInterruptor("Contarlas y avisar si se acaban", contar) { contar = it }
        if (contar) {
            Campo("¿Cuántas quedan? (${unidad.plural})", stock, { stock = it }, teclado = KeyboardType.Decimal)
            Campo("Avisar cuando queden para estos días", avisoDias, { avisoDias = it }, teclado = KeyboardType.Number)
        }
    }
    if (salir) Dialogo("¿Salir sin guardar?", "Se perderá lo que ha escrito.", "Seguir aquí", { salir = false }, "Salir sin guardar", { salir = false; onVolver() })
    if (preguntarCuando) Dialogo(
        "¿Desde cuándo?", "Si hoy ya ha tomado alguna, lo más seguro es empezar mañana con el cambio: así no se repite ninguna toma.",
        "Desde mañana", { preguntarCuando = false; guardar(true) }, "Desde ahora mismo", { preguntarCuando = false; guardar(false) },
    )
}
