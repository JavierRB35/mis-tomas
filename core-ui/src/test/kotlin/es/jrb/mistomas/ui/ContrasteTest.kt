package es.jrb.mistomas.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrasteTest {
    private fun contraste(a: Color, b: Color): Float {
        val (x, y) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (x + 0.05f) / (y + 0.05f)
    }
    private fun exige(que: String, a: Color, b: Color, min: Float) =
        contraste(a, b).let { assertTrue("$que: ${"%.2f".format(it)} < $min", it >= min) }

    @Test fun `todos los textos cumplen AAA`() {
        for ((n, c) in listOf("claro" to Claros, "oscuro" to Oscuros)) c.pares.forEachIndexed { i, p -> exige("$n $i", p.fondo, p.texto, 7f) }
        for ((n, c) in ColoresPerfil) exige("perfil $n", c, Color.White, 7f)
    }

    @Test fun `los bordes de los botones se distinguen`() {
        for (c in listOf(Claros, Oscuros)) { exige("borde", c.borde, c.pantalla.fondo, 3f); exige("borde", c.borde, c.tarjeta.fondo, 3f) }
    }
}
