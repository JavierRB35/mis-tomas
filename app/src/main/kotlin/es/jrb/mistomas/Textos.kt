package es.jrb.mistomas

import es.jrb.mistomas.data.Dias
import es.jrb.mistomas.data.Pauta
import es.jrb.mistomas.data.Unidad
import es.jrb.mistomas.data.dosisTexto
import es.jrb.mistomas.data.minutoATexto
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

val ES: Locale = Locale.forLanguageTag("es-ES")
private val DIA_LARGO = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)

fun diaTexto(d: LocalDate, hoy: LocalDate): String = when (ChronoUnit.DAYS.between(hoy, d)) {
    0L -> "hoy"; 1L -> "mañana"; -1L -> "ayer"; else -> "el " + d.format(DIA_LARGO)
}
fun cuandoTexto(t: LocalDateTime, ahora: LocalDateTime) =
    "${diaTexto(t.toLocalDate(), ahora.toLocalDate())} a ${if (t.hour == 1) "la" else "las"} ${t.toLocalTime()}"
fun String.mayuscula() = replaceFirstChar { it.titlecase(ES) }

val NOMBRES_DIAS = DayOfWeek.entries.map { it.getDisplayName(TextStyle.FULL, ES) }

fun pautaTexto(p: Pauta, unidad: Unidad): String {
    val dias = when (p.dias) {
        Dias.TODOS -> "Todos los días"
        Dias.SEMANA -> NOMBRES_DIAS.filterIndexed { i, _ -> p.diasSemana and (1 shl i) != 0 }.joinToString(", ").mayuscula()
        Dias.CADA_N -> if (p.cadaDias == 2) "Un día sí y otro no" else "Cada ${p.cadaDias} días"
    }
    val iguales = p.horas.map { it.cantidad }.distinct().singleOrNull()
    val horas = when {
        p.cadaHoras != null && iguales != null -> "${dosisTexto(iguales, unidad)} cada ${p.cadaHoras} horas (${p.horas.joinToString(", ") { minutoATexto(it.minuto) }})"
        iguales != null -> "${dosisTexto(iguales, unidad)} a las ${p.horas.joinToString(", ") { minutoATexto(it.minuto) }}"
        else -> p.horas.joinToString(", ") { "${minutoATexto(it.minuto)}: ${dosisTexto(it.cantidad, unidad)}" }
    }
    return "$dias. ${horas.mayuscula()}"
}
