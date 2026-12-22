package es.jrb.mistomas.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class RepositorioTest {
    private lateinit var db: BaseDatos
    private lateinit var repo: Repositorio
    private val z = ZoneId.of("Europe/Madrid")
    private var ahora = LocalDateTime.parse("2026-12-22T08:00")
    private var pilar = 0L
    private var jose = 0L

    @Before fun abrir(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), BaseDatos::class.java).allowMainThreadQueries().build()
        repo = Repositorio(db, { ahora.atZone(z).toInstant() })
        pilar = repo.guardarPaciente(Paciente(nombre = "Pilar", zona = z.id))
        jose = repo.guardarPaciente(Paciente(nombre = "José", zona = z.id))
    }
    @After fun cerrar() = db.close()

    private suspend fun alta(p: Long, nombre: String, vararg min: Int, stock: Double? = null) = repo.guardarMedicamento(
        Medicamento(pacienteId = p, nombre = nombre, stock = stock), pauta(*min), desdeManana = false)
    private fun pauta(vararg min: Int) = Pauta(pacienteId = 0, medicamentoId = 0, horas = min.map { HoraDosis(it, 1.0) }, ancla = "2026-12-22", desde = "")
    private suspend fun agenda(p: Long) = repo.agenda(p, flowOf(Unit)).first()!!
    private fun a(s: String) { ahora = LocalDateTime.parse("2026-12-$s") }

    @Test fun `pulsar dos veces apunta y resta una sola vez, y deshacer lo devuelve`() = runBlocking {
        val m = alta(pilar, "Adiro", 540, stock = 10.0); a("22T09:02")
        val h = agenda(pilar).actual!!.hora
        val d = repo.contestar(pilar, h, listOf(m), Estado.TOMADA)!!
        assertNull(repo.contestar(pilar, h, listOf(m), Estado.TOMADA))
        assertEquals(9.0, repo.medicamento(pilar, m)!!.stock!!, 0.0)
        assertNull(agenda(pilar).actual)
        repo.deshacer(d); repo.deshacer(d)
        assertEquals(10.0, repo.medicamento(pilar, m)!!.stock!!, 0.0)
        assertEquals(h, agenda(pilar).actual!!.hora)
    }

    @Test fun `deshacer no inventa pastillas si quedaba menos de una dosis`() = runBlocking {
        val m = alta(pilar, "Adiro", 540, stock = 0.5); a("22T09:02")
        val d = repo.contestar(pilar, agenda(pilar).actual!!.hora, listOf(m), Estado.TOMADA)!!
        assertEquals(0.0, repo.medicamento(pilar, m)!!.stock!!, 0.0)
        repo.deshacer(d)
        assertEquals(0.5, repo.medicamento(pilar, m)!!.stock!!, 0.0)
    }

    @Test fun `los pacientes no se mezclan`() = runBlocking {
        val m = alta(pilar, "Adiro", 540); alta(jose, "Metformina", 540); a("22T09:00")
        assertEquals(listOf("Adiro"), agenda(pilar).actual!!.tomas.map { it.medicamento.nombre })
        assertEquals(listOf("Metformina"), agenda(jose).actual!!.tomas.map { it.medicamento.nombre })
        // Contestar la medicina de Pilar en nombre de José no hace nada.
        assertNull(repo.contestar(jose, agenda(pilar).actual!!.hora, listOf(m), Estado.TOMADA))
        // Y la base de datos rechaza una fila cruzada.
        val cruzada = runCatching { db.dao().insertar(RegistroToma(pacienteId = jose, medicamentoId = m, prevista = "2026-12-22T09:00", cantidad = 1.0)) }
        assertTrue(cruzada.isFailure)
        repo.borrarPaciente(jose)
        assertEquals(1, agenda(pilar).actual!!.tomas.size)
    }

    @Test fun `cambiar la pauta no reescribe el pasado`() = runBlocking {
        val m = alta(pilar, "Adiro", 540); a("24T12:00")
        repo.guardarMedicamento(repo.medicamento(pilar, m)!!, pauta(1200), desdeManana = true)
        val h = repo.historialUna(pilar, LocalDate.parse("2026-12-20"), LocalDate.parse("2026-12-24"))
        assertEquals(listOf(22, 23, 24), h.map { it.prevista.dayOfMonth })
        assertTrue(h.all { it.prevista.hour == 9 })
        assertEquals(LocalDateTime.parse("2026-12-25T20:00"), agenda(pilar).siguiente!!.hora)
        // Un segundo cambio antes de mañana sustituye al primero, no se suma.
        repo.guardarMedicamento(repo.medicamento(pilar, m)!!, pauta(600), desdeManana = true)
        assertEquals(LocalDateTime.parse("2026-12-25T10:00"), agenda(pilar).siguiente!!.hora)
    }

    @Test fun `guardar sin tocar la pauta no la reinicia ni pisa las unidades`() = runBlocking {
        val m = alta(pilar, "Adiro", 540, stock = 10.0); val vieja = repo.medicamento(pilar, m)!!; a("22T09:00")
        repo.contestar(pilar, ahora, listOf(m), Estado.TOMADA)
        repo.guardarMedicamento(vieja.copy(notas = "x"), pauta(540), desdeManana = false, stockTocado = false)
        assertEquals(9.0, repo.medicamento(pilar, m)!!.stock!!, 0.0)
        assertEquals(1, db.dao().pautas(pilar).size)
    }

    @Test fun `pausar y reanudar no cuenta como olvido`() = runBlocking {
        val m = alta(pilar, "Adiro", 540); a("22T10:00"); repo.pausar(pilar, m, null)
        a("25T10:00"); assertNull(agenda(pilar).siguiente); repo.reanudar(pilar, m); repo.apuntarPasadas(pilar)
        assertEquals(listOf(22), repo.historialUna(pilar, LocalDate.parse("2026-12-20"), LocalDate.parse("2026-12-25")).map { it.prevista.dayOfMonth })
        assertEquals(26, agenda(pilar).siguiente!!.hora.dayOfMonth)
    }

    @Test fun `retirar conserva el historial`() = runBlocking {
        val m = alta(pilar, "Adiro", 540); a("23T10:00"); repo.retirar(pilar, m); a("26T10:00")
        assertNull(agenda(pilar).siguiente)
        assertEquals(2, repo.historialUna(pilar, LocalDate.parse("2026-12-20"), LocalDate.parse("2026-12-26")).size)
    }

    @Test fun `la copia recupera todo y rechaza una contrasena mala`() = runBlocking {
        val m = alta(pilar, "Adiro", 540, stock = 5.0); a("22T09:00"); repo.contestar(pilar, ahora, listOf(m), Estado.TOMADA)
        val fotos = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "f").apply { mkdirs() }
        File(fotos, "a-1.jpg").writeBytes(byteArrayOf(1, 2, 3))
        db.dao().actualizar(repo.medicamento(pilar, m)!!.copy(foto = "a-1.jpg"))
        val copias = Copias(db, fotos)
        val texto = copias.crear("secreto1")
        assertFalse(texto.contains("Pilar") || texto.contains("Adiro"))
        assertThrows(CopiaException::class.java) { CifradoCopia.descifrar(texto, "otra-cosa") }
        assertThrows(CopiaException::class.java) { CifradoCopia.descifrar("hola", "secreto1") }
        db.dao().borrarTodo(); File(fotos, "a-1.jpg").delete()
        copias.restaurar(CifradoCopia.descifrar(texto, "secreto1"))
        assertEquals(listOf("Pilar", "José"), repo.listaPacientes().map { it.nombre })
        assertEquals(4.0, repo.medicamento(pilar, m)!!.stock!!, 0.0)
        assertEquals(Estado.TOMADA, agenda(pilar).hoy.single().estado)
        assertEquals(3, File(fotos, "a-1.jpg").length().toInt())
    }

    @Test fun `una copia incoherente no borra lo que hay`() = runBlocking {
        alta(pilar, "Adiro", 540)
        val mala = ContenidoCopia(listOf(Paciente(id = 9, nombre = "X")), listOf(Medicamento(id = 1, pacienteId = 77, nombre = "Y")), emptyList(), emptyList(), emptyList())
        assertTrue(runCatching { Copias(db, File("build/tmp/f")).restaurar(mala) }.exceptionOrNull() is CopiaException)
        assertEquals(2, repo.listaPacientes().size)
        assertNotNull(agenda(pilar).siguiente)
    }

    @Test fun `csv protegido y resumen`() = runBlocking {
        alta(pilar, "=Raro;\"x\"", 540); a("23T10:00")
        val t = repo.historialUna(pilar, LocalDate.parse("2026-12-22"), LocalDate.parse("2026-12-23"))
        val csv = Informe.csv(repo.paciente(pilar)!!, t)
        assertTrue(csv.contains("\"'=Raro;\"\"x\"\"\""))
        assertEquals(2, Informe.resumen(t).single().sinMarcar)
    }
}
