package es.jrb.mistomas.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Barrera de publicación: crea una base de datos con cada esquema publicado, mete datos y la abre con
 * la versión actual. Si falta una migración, o una migración pierde filas, falla y no se publica.
 */
@RunWith(AndroidJUnit4::class)
class MigracionesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun `todas las versiones anteriores se abren sin perder datos`() {
        for (v in 1..BaseDatos.VERSION) {
            context.deleteDatabase(BaseDatos.NOMBRE)
            crear(v)
            val db = BaseDatos.abrir(context)
            val sql = db.openHelper.writableDatabase // aquí Room migra y comprueba el esquema
            for (tabla in TABLAS) sql.query("SELECT COUNT(*) FROM $tabla").use { c ->
                assertTrue(c.moveToFirst()); assertEquals("versión $v, $tabla", 1, c.getInt(0))
            }
            db.close()
        }
    }

    private fun crear(version: Int) {
        val esquema = JSONObject(File("schemas/${BaseDatos::class.java.name}/$version.json").readText()).getJSONObject("database")
        val archivo = context.getDatabasePath(BaseDatos.NOMBRE).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(archivo, null).use { db ->
            val entidades = esquema.getJSONArray("entities")
            for (i in 0 until entidades.length()) entidades.getJSONObject(i).let { e ->
                val tabla = e.getString("tableName")
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", tabla))
                e.optJSONArray("indices")?.let { ix -> for (j in 0 until ix.length()) db.execSQL(ix.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tabla)) }
            }
            val s = esquema.getJSONArray("setupQueries")
            for (i in 0 until s.length()) db.execSQL(s.getString(i))
            // Datos de la versión 1. Si una versión futura añade columnas obligatorias, se amplían aquí.
            db.execSQL("INSERT INTO pacientes(id,nombre,color,orden) VALUES(1,'Pilar',0,1)")
            db.execSQL("INSERT INTO medicamentos(id,patient_id,nombre,principio_activo,forma,color,unidad,comida,notas,aviso_stock_dias,archivado) VALUES(1,1,'Adiro','','REDONDA',0,'COMPRIMIDO','CON','',7,0)")
            db.execSQL("INSERT INTO pautas(id,patient_id,medicamento_id,horas,dias,dias_semana,cada_dias,ancla,desde) VALUES(1,1,1,'540x1.0','TODOS',127,1,'2026-12-01','2026-12-01T00:00')")
            db.execSQL("INSERT INTO pausas(id,patient_id,medicamento_id,desde) VALUES(1,1,1,'2026-12-05T00:00')")
            db.execSQL("INSERT INTO registro_tomas(id,patient_id,medicamento_id,prevista,cantidad,estado,veces_pospuesta,stock_restado,cerrada) VALUES(1,1,1,'2026-12-02T09:00',1.0,'TOMADA',0,1.0,0)")
            db.version = version
        }
    }

    private companion object { val TABLAS = listOf("pacientes", "medicamentos", "pautas", "pausas", "registro_tomas") }
}
