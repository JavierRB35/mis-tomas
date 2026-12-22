package es.jrb.mistomas.updater

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Servidor web mínimo en este equipo. No usa com.sun.net.httpserver porque los tests de Android
 * se compilan contra android.jar, que no trae esa clase.
 */
internal class LocalServer : AutoCloseable {
    private class Reply(val head: String, val body: ByteArray)

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val replies = ConcurrentHashMap<String, Reply>()
    val base = "http://127.0.0.1:${socket.localPort}"
    val requests = CopyOnWriteArrayList<String>()

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { client.use(::answer) } }
            }
        }
    }

    /** [announced] permite prometer más bytes de los que se envían (descarga cortada). */
    fun serve(path: String, body: ByteArray, announced: Int = body.size, status: Int = 200) {
        replies[path] = Reply("HTTP/1.1 $status X\r\nContent-Length: $announced\r\n", body)
    }

    fun redirect(path: String, to: String) {
        replies[path] = Reply("HTTP/1.1 302 X\r\nLocation: $to\r\nContent-Length: 0\r\n", ByteArray(0))
    }

    private fun answer(client: Socket) {
        val input = client.getInputStream().bufferedReader()
        val path = input.readLine().split(' ')[1]
        while (!input.readLine().isNullOrEmpty()) Unit
        requests += path
        val reply = replies[path] ?: Reply("HTTP/1.1 404 X\r\nContent-Length: 0\r\n", ByteArray(0))
        client.getOutputStream().run {
            write((reply.head + "Connection: close\r\n\r\n").toByteArray())
            write(reply.body)
            flush()
        }
    }

    override fun close() = socket.close()
}

internal fun sha256Of(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal class FakeApks(var archive: ApkIdentity?) : ApkReader {
    override fun installed() = ApkIdentity("es.jrb.mistomas", 1, setOf("firma"))
    override fun archive(file: File) = archive
}
