package es.jrb.mistomas

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import es.jrb.mistomas.avisos.Avisos
import es.jrb.mistomas.avisos.Notificaciones
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.HoraDosis
import es.jrb.mistomas.data.Medicamento
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.Pauta
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.LocalDateTime

/** El motor entero con base de datos, alarmas y notificaciones de verdad (simuladas por Robolectric). */
@RunWith(AndroidJUnit4::class)
class AvisosTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val nm = app.getSystemService(NotificationManager::class.java)
    private val am = app.getSystemService(AlarmManager::class.java)
    private val ahora = LocalDateTime.now()
    private val minuto = ahora.hour * 60 + ahora.minute
    private fun tomas() = nm.activeNotifications.filter { it.tag.startsWith("toma:") }

    private suspend fun alta(p: Long, n: String, min: Int) = app.repo.guardarMedicamento(
        Medicamento(pacienteId = p, nombre = n), Pauta(pacienteId = p, medicamentoId = 0, horas = listOf(HoraDosis(min, 1.0)), ancla = ahora.toLocalDate().toString(), desde = ""), false)

    @Test fun `sin desbloquear, la hora que el reloj se ha saltado se avisa una sola vez`() {
        val m = app.createDeviceProtectedStorageContext().getSharedPreferences("avisos", Context.MODE_PRIVATE)
        fun generico() = nm.activeNotifications.count { it.notification.extras.getString("android.title") == "Es la hora de una medicina" }
        val t = System.currentTimeMillis(); val futura = t + 3_600_000
        m.edit().putString("horas", "${t - 7 * 3_600_000},$futura").commit()
        Avisos.avanzarSinDesbloquear(app)
        assertEquals("de hace siete horas ya no se avisa", 0, generico())
        m.edit().putString("horas", "${t - 60_000},$futura").commit()
        Avisos.avanzarSinDesbloquear(app)
        assertEquals(1, generico())
        assertEquals("queda sólo lo que falta por sonar", "$futura", m.getString("horas", ""))
        nm.cancelAll(); Avisos.avanzarSinDesbloquear(app)
        assertEquals("no se repite con cada ajuste del reloj", 0, generico())
        assertTrue(shadowOf(am).scheduledAlarms.isNotEmpty())
    }

    @Test fun `suena una vez por persona y hora, y calla al contestar`() = runBlocking {
        val pilar = app.repo.guardarPaciente(Paciente(nombre = "Pilar")); val jose = app.repo.guardarPaciente(Paciente(nombre = "José"))
        app.avisos.procesar()
        val ids = listOf("Uno", "Dos", "Tres").map { alta(pilar, it, minuto) }
        alta(jose, "Cuatro", minuto)
        // Cada cambio lanza su propia revisión en segundo plano: se espera a que acaben.
        app.alcance.coroutineContext.job.children.forEach { it.join() }
        // Se hace como si la última revisión fuera de hace un minuto: así la toma de este minuto «acaba de llegar».
        app.createDeviceProtectedStorageContext().getSharedPreferences("avisos", Context.MODE_PRIVATE).edit().putLong("ultimo", System.currentTimeMillis() - 61_000).commit()
        app.avisos.procesar()
        assertEquals("un bloque por persona", 2, tomas().size)
        val n = tomas().first { it.notification.extras.getString("android.title")!!.startsWith("Pilar") }.notification
        assertNotNull(n.fullScreenIntent)
        assertTrue(n.extras.getString("android.text")!!.contains("Uno"))
        assertTrue("la siguiente alarma está puesta", shadowOf(am).scheduledAlarms.isNotEmpty())

        val hora = LocalDateTime.of(ahora.toLocalDate(), java.time.LocalTime.of(minuto / 60, minuto % 60))
        app.repo.posponer(jose, hora, app.repo.medicamentos(jose).map { it.id }, 10)
        app.avisos.procesar()
        assertEquals("lo pospuesto deja de verse", 1, tomas().size)

        // Contestar una parte cambia el aviso: no puede seguir pidiendo la que ya está tomada.
        app.repo.contestar(pilar, hora, listOf(ids[0]), Estado.TOMADA)
        app.avisos.procesar()
        assertEquals("Dos: 1 comprimido · Tres: 1 comprimido", tomas().single().notification.extras.getString("android.text"))

        // Botón de la notificación.
        val accion = shadowOf(n.actions[0].actionIntent).savedIntent
        Notificaciones.contestar(app, Intent(accion)); Notificaciones.contestar(app, Intent(accion))
        assertEquals(0, tomas().size)
        val hechas = app.repo.historialUna(pilar, ahora.toLocalDate(), ahora.toLocalDate())
        assertEquals(ids.size, hechas.count { it.estado == Estado.TOMADA })
    }
}
