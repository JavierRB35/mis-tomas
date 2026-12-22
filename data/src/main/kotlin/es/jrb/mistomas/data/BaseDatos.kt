package es.jrb.mistomas.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import kotlinx.coroutines.flow.Flow

class Conversores {
    // «540x1.0;1260x0.5»: legible al inspeccionar la base de datos.
    @TypeConverter fun deHoras(h: List<HoraDosis>): String = h.joinToString(";") { "${it.minuto}x${it.cantidad}" }

    @TypeConverter fun aHoras(s: String): List<HoraDosis> =
        s.split(";").filter { it.isNotEmpty() }.map { it.split("x").let { (m, c) -> HoraDosis(m.toInt(), c.toDouble()) } }
}

@Dao
interface TomasDao {
    @Query("SELECT * FROM pacientes ORDER BY orden, id") fun pacientesFlow(): Flow<List<Paciente>>
    @Query("SELECT * FROM pacientes ORDER BY orden, id") suspend fun pacientes(): List<Paciente>
    @Query("SELECT * FROM pacientes WHERE id = :id") suspend fun paciente(id: Long): Paciente?
    @Insert suspend fun insertar(p: Paciente): Long
    @Update suspend fun actualizar(p: Paciente)
    @Query("DELETE FROM pacientes WHERE id = :id") suspend fun borrarPaciente(id: Long)
    @Query("DELETE FROM pacientes") suspend fun borrarTodo()

    @Query("SELECT * FROM medicamentos WHERE patient_id = :paciente ORDER BY nombre COLLATE NOCASE")
    suspend fun medicamentos(paciente: Long): List<Medicamento>
    @Query("SELECT * FROM medicamentos WHERE id = :id AND patient_id = :paciente")
    suspend fun medicamento(paciente: Long, id: Long): Medicamento?
    @Insert suspend fun insertar(m: Medicamento): Long
    @Update suspend fun actualizar(m: Medicamento)
    @Query("UPDATE medicamentos SET stock = MAX(0, stock + :delta) WHERE id = :id AND patient_id = :paciente AND stock IS NOT NULL")
    suspend fun moverStock(paciente: Long, id: Long, delta: Double)

    @Query("SELECT * FROM pautas WHERE patient_id = :paciente ORDER BY desde") suspend fun pautas(paciente: Long): List<Pauta>
    @Insert suspend fun insertar(p: Pauta): Long
    @Update suspend fun actualizar(p: Pauta)
    @Query("DELETE FROM pautas WHERE id = :id AND patient_id = :paciente") suspend fun borrarPauta(paciente: Long, id: Long)

    @Query("SELECT * FROM pausas WHERE patient_id = :paciente") suspend fun pausas(paciente: Long): List<Pausa>
    @Insert suspend fun insertar(p: Pausa): Long
    @Update suspend fun actualizar(p: Pausa)
    @Query("DELETE FROM pausas WHERE id = :id AND patient_id = :paciente") suspend fun borrarPausa(paciente: Long, id: Long)

    @Query("SELECT * FROM registro_tomas WHERE patient_id = :paciente AND prevista >= :desde ORDER BY prevista")
    suspend fun registros(paciente: Long, desde: String): List<RegistroToma>
    @Query("SELECT * FROM registro_tomas WHERE patient_id = :paciente AND medicamento_id = :med AND prevista = :prevista")
    suspend fun registro(paciente: Long, med: Long, prevista: String): RegistroToma?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertarSiFalta(r: List<RegistroToma>)
    @Insert suspend fun insertar(r: RegistroToma): Long
    @Update suspend fun actualizar(r: RegistroToma)
    @Query("DELETE FROM registro_tomas WHERE id = :id") suspend fun borrarRegistro(id: Long)
    @Query("DELETE FROM registro_tomas WHERE patient_id = :paciente AND medicamento_id = :med AND estado = 'PENDIENTE' AND prevista > :ahora")
    suspend fun borrarPendientesFuturas(paciente: Long, med: Long, ahora: String)
    @Query("UPDATE registro_tomas SET cerrada = 1, pospuesta_hasta = NULL WHERE patient_id = :paciente AND medicamento_id = :med AND estado = 'PENDIENTE' AND prevista <= :ahora")
    suspend fun cerrarPendientes(paciente: Long, med: Long, ahora: String)
}

@Database(
    entities = [Paciente::class, Medicamento::class, Pauta::class, Pausa::class, RegistroToma::class],
    version = BaseDatos.VERSION,
    exportSchema = true,
)
@TypeConverters(Conversores::class)
abstract class BaseDatos : RoomDatabase() {
    abstract fun dao(): TomasDao

    companion object {
        const val VERSION = 1
        const val NOMBRE = "mistomas.db"

        /** Cada subida de [VERSION] añade aquí su migración. MigracionesTest las recorre todas. */
        val MIGRACIONES: Array<Migration> = arrayOf()

        // Sin fallbackToDestructiveMigration: antes fallar que borrar los datos de alguien.
        fun abrir(context: Context): BaseDatos =
            Room.databaseBuilder(context, BaseDatos::class.java, NOMBRE).addMigrations(*MIGRACIONES).build()
    }
}
