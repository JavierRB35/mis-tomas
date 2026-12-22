package es.jrb.mistomas.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InteraccionesTest {
    private fun m(id: Long, n: String, a: String = "") = Medicamento(id = id, pacienteId = 1, nombre = n, principioActivo = a)

    @Test fun `avisa de parejas conocidas sin importar tildes`() =
        assertTrue(Interacciones.revisar(m(0, "IBUPROFENO 600"), listOf(m(1, "Sintrom"))).single().contains("sangrado"))
    @Test fun `avisa de duplicados`() {
        assertTrue(Interacciones.revisar(m(0, "Gelocatil"), listOf(m(1, "Paracetamol Cinfa"))).single().contains("mismo tipo"))
        assertTrue(Interacciones.revisar(m(0, "Genérico", "Bisoprolol"), listOf(m(1, "Emconcor", "bisoprolol"))).single().contains("la misma"))
    }
    @Test fun `no avisa consigo misma ni con retiradas`() =
        assertEquals(emptyList<String>(), Interacciones.revisar(m(1, "Sintrom"), listOf(m(1, "Sintrom"), m(2, "Ibuprofeno").copy(archivado = true))))
}
