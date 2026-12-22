package es.jrb.mistomas.updater

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

internal interface HttpClient {
    /** Abre [url] y entrega el contenido y su longitud (-1 si se desconoce). Lanza IOException. */
    fun <T> get(url: String, read: (InputStream, Long) -> T): T
}

/** El servidor contesta que ahí no hay nada: no es un fallo de conexión. */
internal class NotPublishedException : IOException("No publicado")

private const val MAX_REDIRECTS = 5
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 30_000

internal class UrlConnectionClient(private val allowLocalHttp: Boolean) : HttpClient {

    override fun <T> get(url: String, read: (InputStream, Long) -> T): T {
        var current = url
        // GitHub reenvía a otro servidor. Se sigue a mano para comprobar cada salto.
        repeat(MAX_REDIRECTS + 1) {
            if (!isAllowedUrl(current, allowLocalHttp)) throw IOException("Dirección no permitida")
            val connection = URI(current).toURL().openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                // Sin compresión: si no, Android oculta la longitud real.
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (val code = connection.responseCode) {
                    200 -> return connection.inputStream.use { read(it, connection.contentLengthLong) }
                    301, 302, 303, 307, 308 -> current = resolve(current, connection.getHeaderField("Location"))
                    404 -> throw NotPublishedException()
                    else -> throw IOException("Respuesta $code")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Demasiadas redirecciones")
    }

    private fun resolve(from: String, location: String?): String = try {
        URI(from).resolve(location ?: throw IOException("Redirección sin destino")).toString()
    } catch (e: IllegalArgumentException) {
        throw IOException("Redirección no válida", e)
    }
}
