package es.jrb.mistomas.data

import androidx.room.withTransaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** El mensaje se enseña tal cual a la persona. */
class CopiaException(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa)

@Serializable
data class ContenidoCopia(
    val pacientes: List<Paciente>,
    val medicamentos: List<Medicamento>,
    val pautas: List<Pauta>,
    val pausas: List<Pausa>,
    val tomas: List<RegistroToma>,
    /** Nombre de archivo → JPEG en base64. */
    val fotos: Map<String, String> = emptyMap(),
    /** Cuándo se hizo (hora local). Lo tomado después no consta en la copia. */
    val creada: String? = null,
)

/** JSON legible por fuera (formato, versión y parámetros) y cifrado por dentro (AES-256-GCM). */
@Serializable
private data class Sobre(val formato: String, val version: Int, val iteraciones: Int, val sal: String, val iv: String, val datos: String)

object CifradoCopia {
    private const val FORMATO = "mis-tomas-copia"
    private const val VERSION = 1
    private const val ITERACIONES = 210_000
    const val MIN_CLAVE = 6
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun clave(password: String, sal: ByteArray, iteraciones: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), sal, iteraciones, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    fun cifrar(c: ContenidoCopia, password: String): String {
        require(password.length >= MIN_CLAVE)
        val azar = SecureRandom()
        val sal = ByteArray(16).also(azar::nextBytes)
        val iv = ByteArray(12).also(azar::nextBytes)
        val cifrador = Cipher.getInstance("AES/GCM/NoPadding")
        cifrador.init(Cipher.ENCRYPT_MODE, clave(password, sal, ITERACIONES), GCMParameterSpec(128, iv))
        val b = Base64.getEncoder()
        val datos = cifrador.doFinal(json.encodeToString(c).toByteArray())
        return json.encodeToString(Sobre(FORMATO, VERSION, ITERACIONES, b.encodeToString(sal), b.encodeToString(iv), b.encodeToString(datos)))
    }

    fun descifrar(texto: String, password: String): ContenidoCopia {
        val sobre = try {
            json.decodeFromString<Sobre>(texto)
        } catch (e: SerializationException) {
            throw CopiaException("Este archivo no es una copia de Mis Tomas.", e)
        }
        if (sobre.formato != FORMATO || sobre.iteraciones !in 1..5_000_000) throw CopiaException("Este archivo no es una copia de Mis Tomas.")
        if (sobre.version > VERSION) throw CopiaException("La copia se hizo con una versión más nueva de la aplicación. Actualícela primero.")
        return try {
            val b = Base64.getDecoder()
            val cifrador = Cipher.getInstance("AES/GCM/NoPadding")
            cifrador.init(Cipher.DECRYPT_MODE, clave(password, b.decode(sobre.sal), sobre.iteraciones), GCMParameterSpec(128, b.decode(sobre.iv)))
            json.decodeFromString<ContenidoCopia>(String(cifrador.doFinal(b.decode(sobre.datos))))
        } catch (e: GeneralSecurityException) {
            throw CopiaException("La contraseña no es correcta, o el archivo está dañado.", e)
        } catch (e: IllegalArgumentException) {
            throw CopiaException("El archivo está dañado.", e)
        }
    }
}

class Copias(private val db: BaseDatos, private val carpetaFotos: File) {
    private val dao = db.dao()

    suspend fun crear(password: String): String {
        val c = db.withTransaction {
            val ps = dao.pacientes()
            ContenidoCopia(
                ps, ps.flatMap { dao.medicamentos(it.id) }, ps.flatMap { dao.pautas(it.id) },
                ps.flatMap { dao.pausas(it.id) }, ps.flatMap { dao.registros(it.id, "") },
            )
        }
        val fotos = (c.pacientes.mapNotNull { it.foto } + c.medicamentos.mapNotNull { it.foto }).distinct()
            .map { File(carpetaFotos, it) }.filter { it.isFile }
            .associate { it.name to Base64.getEncoder().encodeToString(it.readBytes()) }
        return CifradoCopia.cifrar(c.copy(fotos = fotos, creada = java.time.LocalDateTime.now().clave()), password)
    }

    /**
     * Sustituye todo por el contenido de la copia. O entra entera o no cambia nada.
     * Después hay que llamar a [Repositorio.cerrarTrasRestaurar].
     */
    suspend fun restaurar(c: ContenidoCopia) {
        if (c.pacientes.isEmpty()) throw CopiaException("La copia está vacía.")
        if (c.fotos.keys.any { !NOMBRE_FOTO.matches(it) }) throw CopiaException("El archivo está dañado.")
        // Las fotos llevan nombre único, así que escribirlas antes no pisa ninguna de las actuales.
        carpetaFotos.mkdirs()
        try {
            c.fotos.forEach { (n, b64) -> File(carpetaFotos, n).writeBytes(Base64.getDecoder().decode(b64)) }
            db.withTransaction {
                dao.borrarTodo()
                c.pacientes.forEach { dao.insertar(it) }
                c.medicamentos.forEach { dao.insertar(it) }
                c.pautas.forEach { dao.insertar(it) }
                c.pausas.forEach { dao.insertar(it) }
                dao.insertarSiFalta(c.tomas)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw CopiaException("No se ha podido recuperar la copia. Sus datos siguen como estaban.", e)
        }
    }

    companion object { val NOMBRE_FOTO = Regex("[A-Za-z0-9-]+\\.jpg") }
}
