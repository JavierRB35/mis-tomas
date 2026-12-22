package es.jrb.mistomas.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val HORA = DateTimeFormatter.ofPattern("HH:mm")

fun Toma.estadoTexto(): String = when (estado) {
    Estado.TOMADA -> "Tomada"
    Estado.OMITIDA -> "No tomada"
    // «Sin marcar», no «olvidada»: no sabemos si la tomó.
    Estado.PENDIENTE -> "Sin marcar"
}

data class Resumen(val medicamento: Medicamento, val previstas: Int, val tomadas: Int, val omitidas: Int, val sinMarcar: Int) {
    val porcentaje: Int get() = if (previstas == 0) 0 else tomadas * 100 / previstas
}

object Informe {
    fun resumen(tomas: List<Toma>): List<Resumen> = tomas.groupBy { it.medicamento.id to it.medicamento.nombre }.values.map { l ->
        Resumen(
            l.first().medicamento, l.size, l.count { it.estado == Estado.TOMADA },
            l.count { it.estado == Estado.OMITIDA }, l.count { it.estado == Estado.PENDIENTE },
        )
    }.sortedBy { it.medicamento.nombre.lowercase() }

    /** Punto y coma y marca UTF-8: así lo abre bien Excel en español. */
    fun csv(paciente: Paciente, tomas: List<Toma>): String = buildString {
        append('\uFEFF').append("Paciente;Día;Hora prevista;Medicina;Dosis;Estado;Hora real;Veces pospuesta\r\n")
        for (t in tomas) append(
            listOf(
                paciente.nombre, t.prevista.format(DIA), t.prevista.format(HORA), t.medicamento.nombre,
                dosisTexto(t.cantidad, t.medicamento.unidad), t.estadoTexto(),
                t.real?.let { if (it.toLocalDate() == t.prevista.toLocalDate()) it.format(HORA) else "${it.format(DIA)} ${it.format(HORA)}" }.orEmpty(),
                t.vecesPospuesta.toString(),
            ).joinToString(";", transform = ::celda),
        ).append("\r\n")
    }

    private fun celda(s: String): String {
        // Un nombre que empiece por «=» no debe ejecutarse como fórmula al abrir la hoja.
        val limpio = if (s.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$s" else s
        return if (limpio.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"${limpio.replace("\"", "\"\"")}\"" else limpio
    }

    fun periodo(desde: LocalDate, hasta: LocalDate): String = "Del ${desde.format(DIA)} al ${hasta.format(DIA)}"
}
