package es.jrb.mistomas.updater

import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpClientTest {
    private val server = LocalServer()
    private val client = UrlConnectionClient(allowLocalHttp = true)
    private fun text(path: String) = client.get(server.base + path) { input, _ -> input.readBytes().decodeToString() }

    @After fun close() = server.close()

    @Test fun `sigue redirecciones absolutas y relativas`() {
        server.serve("/fin", "hola".toByteArray())
        server.redirect("/medio", "/fin")
        server.redirect("/inicio", server.base + "/medio")
        assertEquals("hola", text("/inicio"))
    }

    @Test fun `admite cinco redirecciones y no seis`() {
        server.serve("/r0", "ok".toByteArray())
        for (i in 1..6) server.redirect("/r$i", "/r${i - 1}")
        assertEquals("ok", text("/r5"))
        assertThrows(IOException::class.java) { text("/r6") }
    }

    @Test fun `rechaza la redireccion a http`() {
        server.redirect("/salto", "http://example.com/a.apk")
        val error = assertThrows(IOException::class.java) { text("/salto") }
        assertTrue(error.message!!.contains("no permitida"))
    }

    @Test fun `en la app publicada no se conecta por http ni a este equipo`() {
        server.serve("/a", "x".toByteArray())
        assertThrows(IOException::class.java) { UrlConnectionClient(false).get(server.base + "/a") { _, _ -> } }
        assertTrue(server.requests.isEmpty())
    }

    @Test fun `una respuesta de error no se toma por contenido`() {
        server.serve("/no", "x".toByteArray(), status = 404)
        assertThrows(IOException::class.java) { text("/no") }
    }
}
