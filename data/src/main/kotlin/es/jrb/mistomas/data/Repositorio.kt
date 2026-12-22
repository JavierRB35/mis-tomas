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

data class PorContestar(val paciente: Paciente, val bloque: Bloque, val suena: Boolean)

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

    /** Bloques por contestar de cualquier persona, y si están sonando o pospuestos: para la pantalla de aviso. */
    fun porContestar(tic: Flow<Unit>): Flow<List<PorContestar>> = combine(cambios(), tic) { _, _ -> }.map {
        dao.pacientes().flatMap { p ->
            val ahora = ahoraDe(p)
            tomasCercanas(p).filter { it.estado == Estado.PENDIENTE && it.prevista <= ahora && ahora < it.limite }
                .groupBy { it.prevista }
                .map { (h, t) -> PorContestar(p, Bloque(h, t), t.any { Agenda.debeSonar(it, p.zonaId(), reloj().toEpochMilli()) }) }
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
            val caducadas = caducadas(paciente, hora, ahora)
            medicamentos.distinct().filter { med ->
                // Un aviso viejo que siga a la vista no puede apuntar una dosis cuando ya casi toca la siguiente.
                if (med in caducadas) return@filter false
                val r = registroOPrevista(paciente, med, hora)
                if (r == null || r.estado != Estado.PENDIENTE) false
                else { guardarRespuesta(r, estado, ahora); true }
            }
        }
        if (hechas.isEmpty()) return null
        alCambiar()
        return Deshacer(paciente, hora, estado, hechas)
    }

    /** Vuelve a dejarla pendiente y, si ya era su hora, se lo recuerda en [minutos]: las repeticiones pudieron acabar. */
    suspend fun deshacer(d: Deshacer, minutos: Int = 10) {
        db.withTransaction {
            val p = dao.paciente(d.pacienteId) ?: return@withTransaction
            for (med in d.medicamentos) dao.registro(d.pacienteId, med, d.hora.clave())?.takeIf { it.estado == d.estado }?.let { r ->
                guardarRespuesta(r, Estado.PENDIENTE, null)
                if (d.hora > ahoraDe(p)) dao.borrarRegistro(r.id) // Se había adelantado: ya sonará a su hora.
                else limiteDe(p, med, d.hora)?.let { Agenda.posponerHasta(it, p.zonaId(), reloj().toEpochMilli(), minutos) }
                    ?.let { hasta -> dao.registro(d.pacienteId, med, d.hora.clave())?.let { dao.actualizar(it.copy(pospuestaHasta = hasta)) } }
            }
        }
        alCambiar()
    }

    /** ¿Hay alguna toma, de cualquiera, por contestar o a menos de [minutos]? */
    suspend fun tomaCerca(minutos: Long): Boolean = dao.pacientes().any { p ->
        val ahora = ahoraDe(p)
        tomasCercanas(p).any { it.estado == Estado.PENDIENTE && it.prevista <= ahora.plusMinutes(minutos) && ahora < it.limite }
    }

    suspend fun sinContestar(paciente: Long, hora: LocalDateTime, meds: List<Long>) =
        meds.any { dao.registro(paciente, it, hora.clave())?.estado == Estado.PENDIENTE }

    /** Corrección desde el historial, hecha por el cuidador. */
    suspend fun corregir(paciente: Long, med: Long, hora: LocalDateTime, estado: Estado) {
        db.withTransaction {
            registroOPrevista(paciente, med, hora)?.takeIf { it.estado != estado }
                ?.let { guardarRespuesta(it, estado, if (estado == Estado.PENDIENTE) null else hora) }
        }
        alCambiar()
    }

    /** Devuelve false si ya no se puede retrasar más; entonces el aviso debe seguir a la vista. */
    suspend fun posponer(paciente: Long, hora: LocalDateTime, medicamentos: Collection<Long>, minutos: Int): Boolean {
        val hecho = db.withTransaction {
            val p = dao.paciente(paciente) ?: return@withTransaction false
            val ahora = reloj().toEpochMilli()
            medicamentos.distinct().map { med ->
                val r = registroOPrevista(paciente, med, hora)?.takeIf { it.estado == Estado.PENDIENTE && !it.cerrada } ?: return@map true
                // Pulsar varias veces no retrasa más el recordatorio ni ensucia el historial.
                if (r.pospuestaHasta != null && r.pospuestaHasta > ahora) return@map true
                val hasta = limiteDe(p, med, hora)?.let { Agenda.posponerHasta(it, p.zonaId(), ahora, minutos) } ?: return@map false
                dao.actualizar(r.copy(pospuestaHasta = hasta, vecesPospuesta = r.vecesPospuesta + 1))
                true
            }.all { it }
        }
        alCambiar()
        return hecho
    }

    private suspend fun limiteDe(p: Paciente, med: Long, hora: LocalDateTime) =
        tomasCercanas(p).find { it.medicamento.id == med && it.prevista == hora }?.limite

    private suspend fun caducadas(paciente: Long, hora: LocalDateTime, ahora: LocalDateTime): Set<Long> {
        val p = dao.paciente(paciente) ?: return emptySet()
        return tomasCercanas(p).filter { it.prevista == hora && ahora >= it.limite }.mapTo(HashSet()) { it.medicamento.id }
    }

    private suspend fun guardarRespuesta(r: RegistroToma, estado: Estado, cuando: LocalDateTime?) {
        if (r.stockRestado != 0.0) dao.moverStock(r.pacienteId, r.medicamentoId, r.stockRestado)
        // Se apunta lo que se resta de verdad: si quedaba medio y se toma uno, deshacer devuelve medio.
        val quedaba = dao.medicamento(r.pacienteId, r.medicamentoId)?.stock ?: 0.0
        val resta = if (estado == Estado.TOMADA) minOf(quedaba, r.cantidad) else 0.0
        if (resta != 0.0) dao.moverStock(r.pacienteId, r.medicamentoId, -resta)
        val m = dao.medicamento(r.pacienteId, r.medicamentoId)
        dao.actualizar(r.copy(estado = estado, real = cuando?.clave(), pospuestaHasta = null, stockRestado = resta, nombre = m?.nombre, principioActivo = m?.principioActivo, unidad = m?.unidad))
    }

    /** La fila de la toma; si aún no existe pero está en la pauta, la crea. Si no estaba prevista, null. */
    private suspend fun registroOPrevista(paciente: Long, med: Long, hora: LocalDateTime): RegistroToma? {
        dao.registro(paciente, med, hora.clave())?.let { return it }
        val cantidad = Agenda.previstas(
            dao.pautas(paciente).filter { it.medicamentoId == med }, dao.pausas(paciente).filter { it.medicamentoId == med },
            hora, hora.plusMinutes(1),
        ).firstOrNull()?.second ?: return null
        dao.insertarSiFalta(listOf(nueva(dao.medicamento(paciente, med) ?: return null, hora, cantidad)))
        return dao.registro(paciente, med, hora.clave())
    }

    private fun nueva(m: Medicamento, hora: LocalDateTime, cantidad: Double) = RegistroToma(
        pacienteId = m.pacienteId, medicamentoId = m.id, prevista = hora.clave(), cantidad = cantidad,
        nombre = m.nombre, principioActivo = m.principioActivo, unidad = m.unidad,
    )

    /** Tras recuperar una copia: lo que tocó desde que se hizo quizá se tomó. No se ofrece, para no repetirlo. */
    suspend fun cerrarTrasRestaurar() {
        for (p in dao.pacientes()) db.withTransaction {
            apuntarPasadas(p.id)
            for (m in dao.medicamentos(p.id)) dao.cerrarPendientes(p.id, m.id, ahoraDe(p).clave())
        }
        alCambiar()
    }

    /** Deja escritas las tomas pasadas, para que cambiar la pauta mañana no reescriba el historial de ayer. */
    suspend fun apuntarPasadas(paciente: Long) = db.withTransaction {
        val ahora = ahoraDe(paciente) ?: return@withTransaction
        val desde = ahora.minusDays(DIAS_APUNTAR)
        val pautas = dao.pautas(paciente).groupBy { it.medicamentoId }
        val pausas = dao.pausas(paciente).groupBy { it.medicamentoId }
        val ya = dao.registros(paciente, desde.clave()).mapTo(HashSet()) { it.medicamentoId to it.prevista }
        val meds = dao.medicamentos(paciente).associateBy { it.id }
        val faltan = pautas.flatMap { (med, suyas) ->
            Agenda.previstas(suyas, pausas[med].orEmpty(), desde, ahora.plusMinutes(1))
                .filter { (med to it.first.clave()) !in ya }
                .map { nueva(meds.getValue(med), it.first, it.second) }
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
                val antes = dao.medicamento(m.pacienteId, m.id)
                val stock = if (stockTocado) m.stock else antes?.stock
                // Una medicina repuesta no debe heredar la pausa que tenía cuando se retiró.
                if (antes?.archivado == true) quitarPausa(m.pacienteId, m.id, ahora)
                m.id.also { dao.actualizar(m.copy(stock = stock)) }
            }
            val suyas = dao.pautas(m.pacienteId).filter { it.medicamentoId == med }
            val ultima = suyas.lastOrNull { it.hasta == null }
            val nueva = pauta.copy(id = 0, pacienteId = m.pacienteId, medicamentoId = med)
            if (ultima == null || !ultima.mismaQue(nueva)) {
                val corte = if (desdeManana) ahora.toLocalDate().plusDays(1).atStartOfDay() else ahora
                if (!desdeManana && m.id != 0L) ajustarPendientes(m.pacienteId, med, nueva, ahora)
                cortarPautas(suyas, corte)
                dao.insertar(nueva.copy(desde = corte.clave(), hasta = null))
            }
            med
        }
        alCambiar()
        return id
    }

    /**
     * Cambio «desde ahora mismo» con una toma por contestar: si la pauta nueva también la tiene, pasa a la cantidad
     * nueva; si no, deja de ofrecerse. Así no se piden a la vez la dosis antigua y la nueva.
     */
    private suspend fun ajustarPendientes(paciente: Long, med: Long, nueva: Pauta, ahora: LocalDateTime) {
        dao.borrarPendientesFuturas(paciente, med, ahora.clave())
        for (r in dao.registros(paciente, ahora.minus(Agenda.MARGEN_DESPUES).clave()).filter { it.medicamentoId == med && it.estado == Estado.PENDIENTE && !it.cerrada }) {
            val t = r.prevista.hora()
            val misma = nueva.horas.find { it.minuto == t.hour * 60 + t.minute }?.takeIf { Agenda.tocaEl(nueva, t.toLocalDate()) }
            dao.actualizar(if (misma != null) r.copy(cantidad = misma.cantidad) else r.copy(cerrada = true, pospuestaHasta = null))
        }
    }

    /** Al retirar o pausar, lo que estuviera por contestar deja de sonar y de ofrecerse en el acto. */
    private suspend fun cerrarPendientes(paciente: Long, med: Long, ahora: LocalDateTime) {
        dao.borrarPendientesFuturas(paciente, med, ahora.clave())
        dao.cerrarPendientes(paciente, med, ahora.clave())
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
            cerrarPendientes(paciente, med, ahora)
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
            cerrarPendientes(paciente, med, ahora)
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
