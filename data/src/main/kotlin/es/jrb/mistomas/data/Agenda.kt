package es.jrb.mistomas.data

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val CLAVE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

/** Formato fijo: se compara como texto en SQL, así que siempre lleva los mismos caracteres. */
fun LocalDateTime.clave(): String = truncatedTo(ChronoUnit.MINUTES).format(CLAVE)
fun String.hora(): LocalDateTime = LocalDateTime.parse(this)
fun LocalDateTime.instante(zona: ZoneId): Long = atZone(zona).toInstant().toEpochMilli()
fun Paciente.zonaId(): ZoneId = zona?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()

/** Una toma de un medicamento, exista ya en el registro o sólo en la pauta. */
data class Toma(
    val medicamento: Medicamento,
    val prevista: LocalDateTime,
    val cantidad: Double,
    val estado: Estado,
    val real: LocalDateTime? = null,
    val pospuestaHasta: Long? = null,
    val vecesPospuesta: Int = 0,
    /** Hasta cuándo se puede contestar desde la pantalla principal. */
    val limite: LocalDateTime,
)

/** Si se atrasa el reloj, una pospuesta quedaría a horas de distancia: más allá del máximo posible, no cuenta. */
fun Toma.pospuestaVigente(ahora: Long): Long? = pospuestaHasta?.takeIf { it <= ahora + Agenda.MAX_POSPONER_MIN * 60_000L }

/** Todo lo que toca a la misma hora se presenta como un único bloque. */
data class Bloque(val hora: LocalDateTime, val tomas: List<Toma>)

data class EstadoAgenda(
    val ahora: LocalDateTime,
    /** Bloque que hay que contestar ya (el más antiguo aún contestable). */
    val actual: Bloque?,
    /** Siguiente bloque futuro sin contestar. */
    val siguiente: Bloque?,
    /** Todo lo de hoy, para «¿Ya me la tomé?». */
    val hoy: List<Toma>,
    val ultimaTomada: Toma?,
    /** Tomas de hoy que se quedaron sin marcar. */
    val sinMarcarHoy: List<Toma>,
)

/** Cálculos puros de qué toca y cuándo. Sin Android ni base de datos, para poder probarlos a fondo. */
object Agenda {
    /** Antes de la hora, cuánto se deja adelantar la confirmación. Más pronto, «todavía no toca». */
    val MARGEN_ANTES: Duration = Duration.ofMinutes(60)
    const val MAX_POSPONER_MIN = 20 // Se ofrecen 10 o 15; con algo de holgura.
    val MARGEN_DESPUES: Duration = Duration.ofHours(6)

    fun horasCada(cadaHoras: Int, primera: Int, cantidad: Double): List<HoraDosis> {
        require(cadaHoras in 1..24 && 24 % cadaHoras == 0)
        return (0 until 24 / cadaHoras).map { HoraDosis((primera + it * cadaHoras * 60) % 1440, cantidad) }.sortedBy { it.minuto }
    }

    fun tocaEl(p: Pauta, dia: LocalDate): Boolean = when (p.dias) {
        Dias.TODOS -> true
        Dias.SEMANA -> p.diasSemana and (1 shl (dia.dayOfWeek.value - DayOfWeek.MONDAY.value)) != 0
        Dias.CADA_N -> Math.floorMod(ChronoUnit.DAYS.between(LocalDate.parse(p.ancla), dia), p.cadaDias.coerceAtLeast(1).toLong()) == 0L
    }

    /** Horas previstas de un medicamento en [desde, hasta), según sus pautas y descontando pausas. */
    fun previstas(pautas: List<Pauta>, pausas: List<Pausa>, desde: LocalDateTime, hasta: LocalDateTime): List<Pair<LocalDateTime, Double>> {
        val salida = sortedMapOf<LocalDateTime, Double>()
        for (p in pautas) {
            val ini = maxOf(desde, p.desde.hora())
            val fin = p.hasta?.hora()?.let { minOf(it, hasta) } ?: hasta
            var dia = ini.toLocalDate()
            while (dia.atStartOfDay() < fin) {
                if (tocaEl(p, dia)) for (h in p.horas) {
                    val t = dia.atTime(h.minuto / 60, h.minuto % 60)
                    if (t >= ini && t < fin && pausas.none { t >= it.desde.hora() && (it.hasta == null || t < it.hasta.hora()) }) {
                        salida.putIfAbsent(t, h.cantidad)
                    }
                }
                dia = dia.plusDays(1)
            }
        }
        return salida.map { it.key to it.value }
    }

    /**
     * Une lo previsto con lo registrado. Lo registrado manda; una fila pendiente cuya toma ya no está
     * en la pauta sólo se conserva si es del pasado (era un olvido real), no si es futura.
     */
    fun tomas(
        meds: List<Medicamento>, pautas: List<Pauta>, pausas: List<Pausa>, registros: List<RegistroToma>,
        desde: LocalDateTime, hasta: LocalDateTime, ahora: LocalDateTime,
    ): List<Toma> {
        val pautasDe = pautas.groupBy { it.medicamentoId }
        val pausasDe = pausas.groupBy { it.medicamentoId }
        val registrosDe = registros.groupBy { it.medicamentoId }
        return meds.flatMap { m ->
            // Se mira más allá de «hasta» para saber dónde cae la dosis siguiente a la última.
            val prev = previstas(pautasDe[m.id].orEmpty(), pausasDe[m.id].orEmpty(), desde, hasta.plusDays(1)).toMap()
            val regs = registrosDe[m.id].orEmpty().associateBy { it.prevista.hora() }
                .filter { (t, r) -> t >= desde && t < hasta && (r.estado != Estado.PENDIENTE || t in prev || t <= ahora) }
            val horas = (prev.keys + regs.keys).sorted()
            horas.mapIndexedNotNull { i, t ->
                if (t >= hasta) return@mapIndexedNotNull null
                val r = regs[t]
                val pasada = r != null && (r.estado != Estado.PENDIENTE || r.cerrada || t.toLocalDate() < ahora.toLocalDate())
                Toma(
                    medicamento = if (!pasada) m else m.copy(
                        nombre = r?.nombre ?: m.nombre, principioActivo = r?.principioActivo ?: m.principioActivo, unidad = r?.unidad ?: m.unidad,
                    ),
                    prevista = t,
                    cantidad = r?.cantidad ?: prev.getValue(t),
                    estado = r?.estado ?: Estado.PENDIENTE,
                    real = r?.real?.hora(), pospuestaHasta = r?.pospuestaHasta, vecesPospuesta = r?.vecesPospuesta ?: 0,
                    limite = if (r?.cerrada == true) t else limite(t, horas.getOrNull(i + 1)),
                )
            }
        }.sortedWith(compareBy({ it.prevista }, { it.medicamento.nombre.lowercase() }))
    }

    /**
     * Una dosis olvidada deja de ofrecerse a mitad de camino hacia la siguiente (o a las 6 h):
     * ofrecerla más tarde invitaría a juntar dos dosis.
     */
    fun limite(t: LocalDateTime, siguiente: LocalDateTime?): LocalDateTime {
        val max = t.plus(MARGEN_DESPUES)
        return siguiente?.let { minOf(max, t.plus(Duration.between(t, it).dividedBy(2))) } ?: max
    }

    fun estado(tomas: List<Toma>, ahora: LocalDateTime): EstadoAgenda {
        val pendientes = tomas.filter { it.estado == Estado.PENDIENTE }
        fun bloque(l: List<Toma>) = l.firstOrNull()?.let { p -> Bloque(p.prevista, l.filter { it.prevista == p.prevista }) }
        val hoy = tomas.filter { it.prevista.toLocalDate() == ahora.toLocalDate() }
        return EstadoAgenda(
            ahora = ahora,
            actual = bloque(pendientes.filter { it.prevista <= ahora && ahora < it.limite }),
            siguiente = bloque(pendientes.filter { it.prevista > ahora }),
            hoy = hoy,
            ultimaTomada = tomas.filter { it.estado == Estado.TOMADA }.maxByOrNull { it.real ?: it.prevista },
            sinMarcarHoy = hoy.filter { it.estado == Estado.PENDIENTE && it.prevista <= ahora && ahora >= it.limite && !it.medicamento.archivado },
        )
    }

    fun puedeAdelantar(b: Bloque, ahora: LocalDateTime): Boolean = ahora >= b.hora.minus(MARGEN_ANTES)

    data class Aviso(val instante: Long, val pacienteId: Long, val hora: LocalDateTime)

    /**
     * Próximos avisos de un paciente, estrictamente después de [ahora]: a su hora (o a la pospuesta) y
     * repetidos cada [repetirMin] mientras nadie conteste, hasta [repeticiones] veces.
     */
    fun avisos(pacienteId: Long, tomas: List<Toma>, zona: ZoneId, ahora: Long, repetirMin: Int, repeticiones: Int): List<Aviso> =
        tomas.filter { it.estado == Estado.PENDIENTE }.flatMap { t ->
            val base = t.pospuestaVigente(ahora) ?: t.prevista.instante(zona)
            val fin = t.limite.instante(zona)
            (0..repeticiones).map { base + it * repetirMin * 60_000L }
                .filter { it > ahora && it < fin }
                .map { Aviso(it, pacienteId, t.prevista) }
        }.distinct().sortedBy { it.instante }

    /** ¿Este bloque tiene que sonar ahora? Falso si está contestado, pospuesto a más tarde o caducado. */
    fun debeSonar(t: Toma, zona: ZoneId, ahora: Long): Boolean =
        t.estado == Estado.PENDIENTE && ahora < t.limite.instante(zona) &&
            ahora >= maxOf(t.pospuestaVigente(ahora) ?: 0, t.prevista.instante(zona))

    /** Cuánto se puede posponer sin que el recordatorio caiga cuando la toma ya no se ofrece. Null si ya no cabe. */
    fun posponerHasta(limite: LocalDateTime, zona: ZoneId, ahora: Long, minutos: Int): Long? =
        minOf(ahora + minutos * 60_000L, limite.instante(zona) - 60_000).takeIf { it >= ahora + 60_000 }

    /** Días que durará lo que queda en casa, según la pauta vigente. Null si no se cuenta. */
    fun diasDeStock(m: Medicamento, pautas: List<Pauta>, pausas: List<Pausa>, ahora: LocalDateTime): Int? {
        var queda = m.stock ?: return null
        val prev = previstas(pautas.filter { it.medicamentoId == m.id }, pausas.filter { it.medicamentoId == m.id }, ahora, ahora.plusDays(90))
        for ((t, c) in prev) {
            queda -= c
            if (queda < -1e-6) return ChronoUnit.DAYS.between(ahora.toLocalDate(), t.toLocalDate()).toInt()
        }
        return if (prev.isEmpty()) null else 90
    }
}

fun minutoATexto(minuto: Int): String = LocalTime.of(minuto / 60, minuto % 60).toString()

/** «1 comprimido», «½ comprimido», «1 y ½ comprimidos», «2 gotas». */
fun dosisTexto(cantidad: Double, unidad: Unidad): String {
    val entero = cantidad.toInt()
    val fraccion = when (Math.round((cantidad - entero) * 100).toInt()) { 0 -> ""; 25 -> "¼"; 50 -> "½"; 75 -> "¾"; else -> null }
    val numero = when {
        fraccion == null -> cantidad.toString().replace('.', ',')
        fraccion.isEmpty() -> "$entero"
        entero == 0 -> fraccion
        else -> "$entero y $fraccion"
    }
    return "$numero ${if (cantidad <= 1.0) unidad.singular else unidad.plural}"
}
