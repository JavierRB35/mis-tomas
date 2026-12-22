package es.jrb.mistomas.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Lo que hay que saber para deshacer una respuesta: cómo estaba cada toma antes. */
data class Deshacer(val pacienteId: Long, val hora: LocalDateTime, val estado: Estado, val medicamentos: List<Long>)

/** Medicamento con lo necesario para enseñarlo en la lista del cuidador. */
data class Ficha(val medicamento: Medicamento, val pauta: Pauta?, val proxima: Pauta?, val pausa: Pausa?, val diasDeStock: Int?)

/** Única puerta a los datos. Todas las operaciones piden el paciente: nunca se mezclan. */
class Repositorio(
    private val db: BaseDatos,
    private val reloj: () -> Instant = Instant::now,
    /** Se llama tras cualquier cambio que afecte a los avisos, para reprogramarlos. */
    private val alCambiar: () -> Unit = {},
) {
    private val dao = db.dao()

    fun ahoraDe(p: Paciente): LocalDateTime = LocalDateTime.ofInstant(reloj(), p.zonaId()).truncatedTo(ChronoUnit.MINUTES)
    private suspend fun ahoraDe(id: Long): LocalDateTime? = dao.paciente(id)?.let(::ahoraDe)

    val pacientes: Flow<List<Paciente>> = dao.pacientesFlow()
    suspend fun listaPacientes() = dao.pacientes()
    suspend fun paciente(id: Long) = dao.paciente(id)
    suspend fun medicamentos(paciente: Long) = dao.medicamentos(paciente)
    suspend fun medicamento(paciente: Long, id: Long) = dao.medicamento(paciente, id)

    suspend fun guardarPaciente(p: Paciente): Long =
        (if (p.id == 0L) dao.insertar(p.copy(orden = (dao.pacientes().maxOfOrNull { it.orden } ?: 0) + 1)) else p.id.also { dao.actualizar(p) })
            .also { alCambiar() }

    suspend fun borrarPaciente(id: Long) { dao.borrarPaciente(id); alCambiar() }

    /** Viaje: fijar la hora de casa ([zona] con valor) o seguir la hora del lugar (null). */
    suspend fun fijarZona(paciente: Long, zona: String?) {
        dao.paciente(paciente)?.let { dao.actualizar(it.copy(zona = zona)); alCambiar() }
    }

    // ---- Agenda ----

    private suspend fun tomasEntre(p: Paciente, desde: LocalDateTime, hasta: LocalDateTime): List<Toma> = Agenda.tomas(
        dao.medicamentos(p.id), dao.pautas(p.id), dao.pausas(p.id), dao.registros(p.id, desde.clave()), desde, hasta, ahoraDe(p),
    )

    suspend fun tomasCercanas(p: Paciente): List<Toma> = ahoraDe(p).let { tomasEntre(p, it.minusDays(2), it.plusDays(DIAS_FUTURO)) }

    /** Se recalcula al cambiar los datos y con cada pulso de [tic] (el paso de los minutos). */
    fun agenda(paciente: Long, tic: Flow<Unit>): Flow<EstadoAgenda?> = combine(cambios(), tic) { _, _ -> }.map {
        dao.paciente(paciente)?.let { p -> Agenda.estado(tomasCercanas(p), ahoraDe(p)) }
    }

    /** Emite al empezar y cada vez que cambia algún dato. */
    private fun cambios(): Flow<Unit> =
        db.invalidationTracker.createFlow("pacientes", "medicamentos", "pautas", "pausas", "registro_tomas").map { }

    /** Bloques que están sonando ahora, de cualquier persona: los que enseña la pantalla de aviso. */
    fun sonando(tic: Flow<Unit>): Flow<List<Pair<Paciente, Bloque>>> = combine(cambios(), tic) { _, _ -> }.map {
        dao.pacientes().flatMap { p ->
            tomasCercanas(p).filter { Agenda.debeSonar(it, p.zonaId(), reloj().toEpochMilli()) }
                .groupBy { it.prevista }.map { (h, t) -> p to Bloque(h, t) }
        }
    }

    fun fichas(paciente: Long): Flow<List<Ficha>> = cambios().map {
        val ahora = ahoraDe(paciente) ?: return@map emptyList()
        val pautas = dao.pautas(paciente)
        val pausas = dao.pausas(paciente)
        dao.medicamentos(paciente).map { m -> ficha(m, pautas, pausas, ahora) }
    }

    private fun ficha(m: Medicamento, pautas: List<Pauta>, pausas: List<Pausa>, ahora: LocalDateTime): Ficha {
        val suyas = pautas.filter { it.medicamentoId == m.id }
        return Ficha(
            m,
            pauta = suyas.lastOrNull { it.desde.hora() <= ahora && (it.hasta == null || it.hasta.hora() > ahora) },
            proxima = suyas.firstOrNull { it.desde.hora() > ahora },
            pausa = pausas.firstOrNull { it.medicamentoId == m.id && (it.hasta == null || it.hasta.hora() > ahora) },
            diasDeStock = Agenda.diasDeStock(m, pautas, pausas, ahora),
        )
    }

    suspend fun ficha(paciente: Long, med: Long): Ficha? {
        val m = dao.medicamento(paciente, med) ?: return null
        return ficha(m, dao.pautas(paciente), dao.pausas(paciente), ahoraDe(paciente) ?: return null)
    }

    /** Medicinas activas que se están acabando. */
    suspend fun stockBajo(paciente: Long): List<Ficha> = dao.medicamentos(paciente).filter { !it.archivado && it.stock != null }
        .mapNotNull { ficha(paciente, it.id) }.filter { f -> f.diasDeStock != null && f.diasDeStock <= f.medicamento.avisoStockDias }

    fun historial(paciente: Long, desde: LocalDate, hasta: LocalDate, tic: Flow<Unit>): Flow<List<Toma>> =
        combine(cambios(), tic) { _, _ -> }.map { historialUna(paciente, desde, hasta) }

    /** Tomas de [desde] a [hasta] (ambos incluidos), sin las que aún no han llegado salvo que ya se marcaran. */
    suspend fun historialUna(paciente: Long, desde: LocalDate, hasta: LocalDate): List<Toma> {
        val p = dao.paciente(paciente) ?: return emptyList()
        val ahora = ahoraDe(p)
        return tomasEntre(p, desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay())
            .filter { it.prevista <= ahora || it.estado != Estado.PENDIENTE }
    }

    // ---- Respuestas ----

    /**
     * Marca como tomadas u omitidas. Lo ya contestado no se toca, así que pulsar dos veces no
     * resta dos comprimidos ni apunta dos tomas. Devuelve lo que cambió de verdad (o null).
     */
    suspend fun contestar(paciente: Long, hora: LocalDateTime, medicamentos: Collection<Long>, estado: Estado): Deshacer? {
        require(estado != Estado.PENDIENTE)
        val hechas = db.withTransaction {
            val ahora = ahoraDe(paciente) ?: return@withTransaction emptyList()
            medicamentos.distinct().filter { med ->
                val r = registroOPrevista(paciente, med, hora)
                if (r == null || r.estado != Estado.PENDIENTE) false
                else { guardarRespuesta(r, estado, ahora); true }
            }
        }
        if (hechas.isEmpty()) return null
        alCambiar()
        return Deshacer(paciente, hora, estado, hechas)
    }

    suspend fun deshacer(d: Deshacer) {
        db.withTransaction {
            for (med in d.medicamentos) dao.registro(d.pacienteId, med, d.hora.clave())
                ?.takeIf { it.estado == d.estado }?.let { guardarRespuesta(it, Estado.PENDIENTE, null) }
        }
        alCambiar()
    }

    /** Corrección desde el historial, hecha por el cuidador. */
    suspend fun corregir(paciente: Long, med: Long, hora: LocalDateTime, estado: Estado) {
        db.withTransaction {
            registroOPrevista(paciente, med, hora)?.takeIf { it.estado != estado }
                ?.let { guardarRespuesta(it, estado, if (estado == Estado.PENDIENTE) null else hora) }
        }
        alCambiar()
    }

    suspend fun posponer(paciente: Long, hora: LocalDateTime, medicamentos: Collection<Long>, minutos: Int) {
        val hasta = reloj().toEpochMilli() + minutos * 60_000L
        db.withTransaction {
            for (med in medicamentos.distinct()) registroOPrevista(paciente, med, hora)?.takeIf { it.estado == Estado.PENDIENTE }
                ?.let { dao.actualizar(it.copy(pospuestaHasta = hasta, vecesPospuesta = it.vecesPospuesta + 1)) }
        }
        alCambiar()
    }

    private suspend fun guardarRespuesta(r: RegistroToma, estado: Estado, cuando: LocalDateTime?) {
        if (r.stockRestado != 0.0) dao.moverStock(r.pacienteId, r.medicamentoId, r.stockRestado)
        // Se apunta lo que se resta de verdad: si quedaba medio y se toma uno, deshacer devuelve medio.
        val quedaba = dao.medicamento(r.pacienteId, r.medicamentoId)?.stock ?: 0.0
        val resta = if (estado == Estado.TOMADA) minOf(quedaba, r.cantidad) else 0.0
        if (resta != 0.0) dao.moverStock(r.pacienteId, r.medicamentoId, -resta)
        dao.actualizar(r.copy(estado = estado, real = cuando?.clave(), pospuestaHasta = null, stockRestado = resta))
    }

    /** La fila de la toma; si aún no existe pero está en la pauta, la crea. Si no estaba prevista, null. */
    private suspend fun registroOPrevista(paciente: Long, med: Long, hora: LocalDateTime): RegistroToma? {
        dao.registro(paciente, med, hora.clave())?.let { return it }
        val cantidad = Agenda.previstas(
            dao.pautas(paciente).filter { it.medicamentoId == med }, dao.pausas(paciente).filter { it.medicamentoId == med },
            hora, hora.plusMinutes(1),
        ).firstOrNull()?.second ?: return null
        dao.insertarSiFalta(listOf(RegistroToma(pacienteId = paciente, medicamentoId = med, prevista = hora.clave(), cantidad = cantidad)))
        return dao.registro(paciente, med, hora.clave())
    }

    /** Deja escritas las tomas pasadas, para que cambiar la pauta mañana no reescriba el historial de ayer. */
    suspend fun apuntarPasadas(paciente: Long) = db.withTransaction {
        val ahora = ahoraDe(paciente) ?: return@withTransaction
        val desde = ahora.minusDays(DIAS_APUNTAR)
        val pautas = dao.pautas(paciente).groupBy { it.medicamentoId }
        val pausas = dao.pausas(paciente).groupBy { it.medicamentoId }
        val ya = dao.registros(paciente, desde.clave()).mapTo(HashSet()) { it.medicamentoId to it.prevista }
        val faltan = pautas.flatMap { (med, suyas) ->
            Agenda.previstas(suyas, pausas[med].orEmpty(), desde, ahora.plusMinutes(1))
                .filter { (med to it.first.clave()) !in ya }
                .map { RegistroToma(pacienteId = paciente, medicamentoId = med, prevista = it.first.clave(), cantidad = it.second) }
        }
        if (faltan.isNotEmpty()) dao.insertarSiFalta(faltan)
    }

    // ---- Fichas y pautas ----

    /** Guarda la ficha y, si [pauta] cambia, crea una versión nueva vigente desde hoy mismo o desde mañana. */
    suspend fun guardarMedicamento(m: Medicamento, pauta: Pauta, desdeManana: Boolean, stockTocado: Boolean = true): Long {
        val id = db.withTransaction {
            apuntarPasadas(m.pacienteId)
            val ahora = checkNotNull(ahoraDe(m.pacienteId)) { "Paciente inexistente" }
            val med = if (m.id == 0L) dao.insertar(m) else {
                // Quien edita no ve las tomas que se marcan mientras tanto: si no tocó las unidades, no se pisan.
                val stock = if (stockTocado) m.stock else dao.medicamento(m.pacienteId, m.id)?.stock
                m.id.also { dao.actualizar(m.copy(stock = stock)) }
            }
            val suyas = dao.pautas(m.pacienteId).filter { it.medicamentoId == med }
            val ultima = suyas.lastOrNull { it.hasta == null }
            val nueva = pauta.copy(id = 0, pacienteId = m.pacienteId, medicamentoId = med)
            if (ultima == null || !ultima.mismaQue(nueva)) {
                val corte = if (desdeManana) ahora.toLocalDate().plusDays(1).atStartOfDay() else ahora
                cortarPautas(suyas, corte)
                dao.insertar(nueva.copy(desde = corte.clave(), hasta = null))
            }
            med
        }
        alCambiar()
        return id
    }

    private fun Pauta.mismaQue(o: Pauta) = horas == o.horas && cadaHoras == o.cadaHoras && dias == o.dias && when (dias) {
        Dias.TODOS -> true
        Dias.SEMANA -> diasSemana == o.diasSemana
        Dias.CADA_N -> cadaDias == o.cadaDias && ancla == o.ancla
    }

    private suspend fun cortarPautas(pautas: List<Pauta>, corte: LocalDateTime) {
        for (p in pautas) when {
            p.desde.hora() >= corte -> dao.borrarPauta(p.pacienteId, p.id)
            p.hasta == null || p.hasta.hora() > corte -> dao.actualizar(p.copy(hasta = corte.clave()))
        }
    }

    /** Deja de avisar pero conserva el historial. */
    suspend fun retirar(paciente: Long, med: Long) {
        db.withTransaction {
            apuntarPasadas(paciente)
            val ahora = ahoraDe(paciente) ?: return@withTransaction
            cortarPautas(dao.pautas(paciente).filter { it.medicamentoId == med }, ahora)
            dao.medicamento(paciente, med)?.let { dao.actualizar(it.copy(archivado = true)) }
        }
        alCambiar()
    }

    /** Pausa desde ahora; [hasta] es el primer día en que se vuelve a tomar, o null si no se sabe. */
    suspend fun pausar(paciente: Long, med: Long, hasta: LocalDate?) {
        db.withTransaction {
            apuntarPasadas(paciente)
            val ahora = ahoraDe(paciente) ?: return@withTransaction
            quitarPausa(paciente, med, ahora)
            dao.insertar(Pausa(pacienteId = paciente, medicamentoId = med, desde = ahora.clave(), hasta = hasta?.atStartOfDay()?.clave()))
        }
        alCambiar()
    }

    suspend fun reanudar(paciente: Long, med: Long) {
        db.withTransaction { ahoraDe(paciente)?.let { quitarPausa(paciente, med, it) } }
        alCambiar()
    }

    private suspend fun quitarPausa(paciente: Long, med: Long, ahora: LocalDateTime) {
        for (p in dao.pausas(paciente).filter { it.medicamentoId == med && (it.hasta == null || it.hasta.hora() > ahora) }) {
            if (p.desde.hora() >= ahora) dao.borrarPausa(paciente, p.id) else dao.actualizar(p.copy(hasta = ahora.clave()))
        }
    }

    companion object {
        const val DIAS_APUNTAR = 35L
        const val DIAS_FUTURO = 8L
    }
}
