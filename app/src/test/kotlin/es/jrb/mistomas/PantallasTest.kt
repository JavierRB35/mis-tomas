package es.jrb.mistomas

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import es.jrb.mistomas.data.Bloque
import es.jrb.mistomas.data.Deshacer
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.Medicamento
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.Toma
import es.jrb.mistomas.pantallas.CabeceraPersona
import es.jrb.mistomas.pantallas.PantallaHecho
import es.jrb.mistomas.pantallas.PantallaToma
import es.jrb.mistomas.ui.TemaMisTomas
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class PantallasTest {
    @get:Rule val regla = createComposeRule()
    private val hora = LocalDateTime.parse("2026-12-22T09:00")
    private val pilar = Paciente(1, "Pilar")
    private fun bloque(vararg n: String) = Bloque(hora, n.mapIndexed { i, s ->
        Toma(Medicamento(i + 1L, 1, s), hora, 1.0, Estado.PENDIENTE, limite = hora.plusHours(6))
    })

    private fun toma(letra: Float, b: Bloque, onTomar: (List<Long>) -> Unit = {}) = regla.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, letra)) {
            TemaMisTomas { PantallaToma(1, b, hora.plusMinutes(1), 10, { CabeceraPersona(pilar) }, onTomar, {}, {}) }
        }
    }

    @Test fun `con la letra al 200 por cien el boton principal se ve sin buscarlo`() {
        toma(2f, bloque("Enalapril", "Adiro", "Omeprazol"))
        regla.onNodeWithText("✓ He tomado las 3").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        regla.onNodeWithText("Recordar en 10 minutos").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(64.dp)
    }

    @Test fun `se puede dejar una sin marcar`() {
        var tomadas = emptyList<Long>()
        toma(1f, bloque("Enalapril", "Adiro")) { tomadas = it }
        regla.mainClock.advanceTimeBy(1200)
        regla.onNodeWithText("Adiro").performScrollTo().performClick()
        regla.onNodeWithText("✓ He tomado 1 de 2").performClick()
        assertEquals(listOf(1L), tomadas)
    }

    @Test fun `una toma recien aparecida no responde a un toque repetido`() {
        var veces = 0
        regla.mainClock.autoAdvance = false
        toma(1f, bloque("Enalapril")) { veces++ }
        regla.onNodeWithText("✓ Ya la he tomado").performClick()
        assertEquals(0, veces)
        regla.mainClock.advanceTimeBy(1200)
        regla.onNodeWithText("✓ Ya la he tomado").performClick()
        assertEquals(1, veces)
    }

    @Test fun `un doble toque no deshace`() {
        var deshechas = 0
        regla.mainClock.autoAdvance = false
        regla.setContent { TemaMisTomas { PantallaHecho(Hecho(Deshacer(1, hora, Estado.TOMADA, listOf(1)), 1, pilar), {}, { deshechas++ }, {}) } }
        regla.onNodeWithText("Me he equivocado: deshacer").assertIsNotEnabled().performClick()
        assertEquals(0, deshechas)
        regla.mainClock.advanceTimeBy(1200)
        regla.onNodeWithText("Me he equivocado: deshacer").performClick()
        assertEquals(1, deshechas)
    }
}
