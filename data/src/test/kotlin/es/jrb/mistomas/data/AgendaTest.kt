package es.jrb.mistomas.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AgendaTest {
    private val med = Medicamento(id = 1, pacienteId = 1, nombre = "Enalapril")
    private val otra = med.copy(id = 2, nombre = "Adiro")
    private fun t(s: String) = LocalDateTime.parse("2026-12-$s")
    private fun pauta(vararg min: Int, medId: Long = 1, desde: String = "2026-12-01T00:00", hasta: String? = null) =
        Pauta(id = medId, pacienteId = 1, medicamentoId = medId, horas = min.map { HoraDosis(it, 1.0) }, ancla = "2026-12-01", desde = desde, hasta = hasta)
    private fun tomas(p: List<Pauta>, r: List<RegistroToma> = emptyList(), ahora: LocalDateTime, pausas: List<Pausa> = emptyList()) =
        Agenda.tomas(listOf(med, otra), p, pausas, r, ahora.minusDays(2), ahora.plusDays(8), ahora)

    @Test fun `cada 8 horas reparte el dia`() =
        assertEquals(listOf(0, 480, 960), Agenda.horasCada(8, 960, 1.0).map { it.minuto })

    @Test fun `junta en un bloque lo de la misma hora`() {
        val e = Agenda.estado(tomas(listOf(pauta(540), pauta(540, medId = 2)), ahora = t("22T09:05")), t("22T09:05"))
        assertEquals(listOf("Adiro", "Enalapril"), e.actual!!.tomas.map { it.medicamento.nombre })
        assertEquals(t("23T09:00"), e.siguiente!!.hora)
    }

    @Test fun `una dosis vieja deja de ofrecerse antes de la siguiente`() {
        val p = listOf(pauta(480, 960, 1439))
        assertEquals(t("22T08:00"), Agenda.estado(tomas(p, ahora = t("22T11:59")), t("22T11:59")).actual!!.hora)
        val tarde = Agenda.estado(tomas(p, ahora = t("22T12:00")), t("22T12:00"))
        assertNull(tarde.actual)
        assertEquals(1, tarde.sinMarcarHoy.size)
    }

    @Test fun `dias de la semana y dias alternos`() {
        val martes = pauta(540).copy(dias = Dias.SEMANA, diasSemana = 0b10)
        assertEquals(listOf(t("22T09:00"), t("29T09:00")), Agenda.previstas(listOf(martes), emptyList(), t("21T00:00"), t("30T00:00")).map { it.first })
        val alterno = pauta(540).copy(dias = Dias.CADA_N, cadaDias = 2, ancla = "2026-12-21")
        assertEquals(listOf(21, 23, 25), Agenda.previstas(listOf(alterno), emptyList(), t("20T00:00"), t("26T00:00")).map { it.first.dayOfMonth })
    }

    @Test fun `la pausa y el cambio de version quitan tomas`() {
        val pausa = Pausa(pacienteId = 1, medicamentoId = 1, desde = "2026-12-22T10:00", hasta = "2026-12-24T00:00")
        val v1 = pauta(540, hasta = "2026-12-25T00:00"); val v2 = pauta(600, desde = "2026-12-25T00:00")
        assertEquals(listOf(t("22T09:00"), t("24T09:00"), t("25T10:00")),
            Agenda.previstas(listOf(v1, v2), listOf(pausa), t("22T00:00"), t("26T00:00")).map { it.first })
    }

    @Test fun `avisos repetidos, pospuestos y contestados`() {
        val z = ZoneId.of("Europe/Madrid"); val ahora = t("22T09:00"); val ms = ahora.instante(z)
        fun avisos(r: List<RegistroToma>) = Agenda.avisos(1, tomas(listOf(pauta(540)), r, ahora), z, ms, 10, 2)
            .filter { it.hora == ahora }.map { (it.instante - ms) / 60_000 }
        assertEquals(listOf(10L, 20L), avisos(emptyList()))
        val fila = RegistroToma(1, 1, 1, "2026-12-22T09:00", 1.0)
        assertEquals(listOf(15L, 25L, 35L), avisos(listOf(fila.copy(pospuestaHasta = ms + 15 * 60_000))))
        assertEquals(emptyList<Long>(), avisos(listOf(fila.copy(estado = Estado.TOMADA))))
    }

    @Test fun `el cambio de hora no pierde ni duplica avisos`() {
        val z = ZoneId.of("Europe/Madrid")
        // 28/03/2027 a las 02:00 pasan a ser las 03:00: la toma de las 02:30 suena a las 03:30.
        val ahora = LocalDateTime.parse("2027-03-27T12:00")
        val a = Agenda.avisos(1, tomas(listOf(pauta(150)), ahora = ahora), z, ahora.instante(z), 10, 0)
        assertEquals("2027-03-28T03:30", LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(a.first().instante), z).toString())
        assertEquals(a.size, a.map { it.hora }.distinct().size)
    }

    @Test fun `viajar no repite la toma ya hecha`() {
        val fila = RegistroToma(1, 1, 1, "2026-12-22T09:00", 1.0, Estado.TOMADA, "2026-12-22T09:01")
        // En Nueva York vuelven a ser las 09:00 del mismo día.
        val e = Agenda.estado(tomas(listOf(pauta(540)), listOf(fila), t("22T09:00")), t("22T09:00"))
        assertNull(e.actual)
        assertEquals(t("23T09:00"), e.siguiente!!.hora)
    }

    @Test fun `adelantar solo cerca de la hora`() {
        val b = Bloque(t("22T21:00"), emptyList())
        assertTrue(Agenda.puedeAdelantar(b, t("22T20:00")))
        assertFalse(Agenda.puedeAdelantar(b, t("22T19:59")))
    }

    @Test fun `dias que dura lo que queda`() {
        assertEquals(3, Agenda.diasDeStock(med.copy(stock = 3.0), listOf(pauta(540)), emptyList(), t("22T08:00")))
        assertEquals(1, Agenda.diasDeStock(med.copy(stock = 0.0), listOf(pauta(540)), emptyList(), t("22T10:00")))
        assertNull(Agenda.diasDeStock(med, listOf(pauta(540)), emptyList(), t("22T08:00")))
    }

    @Test fun `dosis legible`() {
        assertEquals("1 comprimido", dosisTexto(1.0, Unidad.COMPRIMIDO))
        assertEquals("½ comprimido", dosisTexto(0.5, Unidad.COMPRIMIDO))
        assertEquals("1 y ½ comprimidos", dosisTexto(1.5, Unidad.COMPRIMIDO))
        assertEquals("2 gotas", dosisTexto(2.0, Unidad.GOTA))
        assertEquals("2,3 ml", dosisTexto(2.3, Unidad.ML))
    }
}
