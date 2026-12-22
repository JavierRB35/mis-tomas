package es.jrb.mistomas.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/*
 * Todas las horas de las pautas son «hora de pared» (LocalDateTime sin zona): una toma de las 09:00
 * es a las 09:00 donde esté el paciente. Así, tras un viaje o un cambio de hora, la toma de hoy a las
 * 09:00 sigue siendo la misma toma y no se puede marcar dos veces.
 */

@Serializable
@Entity(tableName = "pacientes")
data class Paciente(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nombre: String,
    /** Posición en la paleta de colores de perfil. */
    val color: Int = 0,
    val foto: String? = null,
    /** Zona horaria fija («seguir con la hora de casa» en un viaje). Null = la del teléfono. */
    val zona: String? = null,
    val orden: Int = 0,
)

enum class Forma { REDONDA, OVALADA, CAPSULA, GOTAS, JARABE, SOBRE, INHALADOR, INYECCION, CREMA, PARCHE }

enum class Unidad(val singular: String, val plural: String) {
    COMPRIMIDO("comprimido", "comprimidos"),
    CAPSULA("cápsula", "cápsulas"),
    GOTA("gota", "gotas"),
    ML("ml", "ml"),
    CUCHARADA("cucharada", "cucharadas"),
    SOBRE("sobre", "sobres"),
    INHALACION("inhalación", "inhalaciones"),
    INYECCION("inyección", "inyecciones"),
    UNIDAD("unidad", "unidades"),
    APLICACION("aplicación", "aplicaciones"),
    PARCHE("parche", "parches"),
}

enum class Comida(val texto: String) {
    INDIFERENTE(""),
    ANTES("Antes de comer"),
    CON("Con comida"),
    DESPUES("Después de comer"),
    AYUNAS("En ayunas"),
    AL_DORMIR("Antes de dormir"),
}

@Serializable
@Entity(
    tableName = "medicamentos",
    foreignKeys = [ForeignKey(Paciente::class, ["id"], ["patient_id"], onDelete = ForeignKey.CASCADE)],
    // El par (id, patient_id) es la diana de las claves ajenas de pautas y tomas:
    // la propia base de datos impide mezclar datos de dos pacientes.
    indices = [Index("patient_id"), Index("id", "patient_id", unique = true)],
)
data class Medicamento(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo("patient_id") val pacienteId: Long,
    val nombre: String,
    @ColumnInfo("principio_activo") val principioActivo: String = "",
    val forma: Forma = Forma.REDONDA,
    val color: Int = 0,
    val unidad: Unidad = Unidad.COMPRIMIDO,
    val comida: Comida = Comida.INDIFERENTE,
    val notas: String = "",
    val foto: String? = null,
    /** Unidades que quedan en casa. Null = no se cuenta. */
    val stock: Double? = null,
    @ColumnInfo("aviso_stock_dias") val avisoStockDias: Int = 7,
    /** Retirado: deja de avisar, pero su historial se conserva. */
    val archivado: Boolean = false,
)

enum class Dias { TODOS, SEMANA, CADA_N }

@Serializable
data class HoraDosis(val minuto: Int, val cantidad: Double)

/**
 * Una versión de la pauta de un medicamento, vigente en [desde, hasta). Cambiar la pauta no edita la
 * fila: cierra la versión vigente y crea otra, para que el historial siga contando lo que tocaba entonces.
 */
@Serializable
@Entity(
    tableName = "pautas",
    foreignKeys = [ForeignKey(Medicamento::class, ["id", "patient_id"], ["medicamento_id", "patient_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("medicamento_id", "patient_id"), Index("patient_id")],
)
data class Pauta(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo("patient_id") val pacienteId: Long,
    @ColumnInfo("medicamento_id") val medicamentoId: Long,
    val horas: List<HoraDosis>,
    /** Si se creó como «cada N horas», para volver a mostrarla igual. Las horas ya están calculadas. */
    @ColumnInfo("cada_horas") val cadaHoras: Int? = null,
    val dias: Dias = Dias.TODOS,
    /** Con [Dias.SEMANA]: bit 0 = lunes … bit 6 = domingo. */
    @ColumnInfo("dias_semana") val diasSemana: Int = 127,
    /** Con [Dias.CADA_N]: cada cuántos días, contando desde [ancla]. */
    @ColumnInfo("cada_dias") val cadaDias: Int = 1,
    /** Fecha ISO desde la que se cuentan los días alternos. */
    val ancla: String,
    val desde: String,
    val hasta: String? = null,
)

/** Pausa temporal: las tomas dentro de [desde, hasta) no existen, ni avisan ni cuentan como olvidos. */
@Serializable
@Entity(
    tableName = "pausas",
    foreignKeys = [ForeignKey(Medicamento::class, ["id", "patient_id"], ["medicamento_id", "patient_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("medicamento_id", "patient_id"), Index("patient_id")],
)
data class Pausa(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo("patient_id") val pacienteId: Long,
    @ColumnInfo("medicamento_id") val medicamentoId: Long,
    val desde: String,
    val hasta: String? = null,
)

enum class Estado { PENDIENTE, TOMADA, OMITIDA }

/**
 * Una toma concreta. La clave (medicamento, hora prevista) es única: por muchas veces que se pulse,
 * se posponga o se reprograme, cada toma existe una sola vez.
 */
@Serializable
@Entity(
    tableName = "registro_tomas",
    foreignKeys = [ForeignKey(Medicamento::class, ["id", "patient_id"], ["medicamento_id", "patient_id"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index("medicamento_id", "prevista", unique = true),
        Index("medicamento_id", "patient_id"),
        Index("patient_id", "prevista"),
    ],
)
data class RegistroToma(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo("patient_id") val pacienteId: Long,
    @ColumnInfo("medicamento_id") val medicamentoId: Long,
    /** «2026-12-22T09:00», hora de pared del paciente. */
    val prevista: String,
    val cantidad: Double,
    val estado: Estado = Estado.PENDIENTE,
    /** Cuándo se contestó de verdad, en hora de pared del paciente. */
    val real: String? = null,
    @ColumnInfo("pospuesta_hasta") val pospuestaHasta: Long? = null,
    @ColumnInfo("veces_pospuesta") val vecesPospuesta: Int = 0,
    /** Unidades restadas de las que quedan en casa, para devolver justo esas al deshacer. */
    @ColumnInfo("stock_restado") val stockRestado: Double = 0.0,
    /**
     * Sigue sin contestar, pero ya no se ofrece ni suena: se retiró, se pausó o cambió la pauta mientras estaba
     * pendiente, o viene de una copia y no sabemos si se tomó. En el historial queda «sin marcar».
     */
    val cerrada: Boolean = false,
    // Cómo era la medicina entonces: corregir hoy la ficha no debe cambiar lo que pone el historial.
    val nombre: String? = null,
    @ColumnInfo("principio_activo") val principioActivo: String? = null,
    val unidad: Unidad? = null,
)
