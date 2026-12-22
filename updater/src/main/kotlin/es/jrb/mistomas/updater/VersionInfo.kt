package es.jrb.mistomas.updater

import java.net.URI
import java.net.URISyntaxException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Lo que publica el archivo de versión. */
@Serializable
data class VersionInfo(
    val versionCode: Int,
    val versionName: String,
    val sha256: String,
    val apkUrl: String,
    /**
     * Sólo cambia el énfasis con que la app presenta la mejora. NUNCA debe impedir usarla:
     * quien depende de los recordatorios no puede quedarse sin ellos por no haber actualizado.
     */
    val mandatory: Boolean = false,
    @SerialName("changelog_es") val changelogEs: String = "",
    val size: Long? = null,
)

/** Tope para no llenar el teléfono si el archivo publicado estuviera mal. */
internal const val MAX_APK_BYTES = 200L * 1024 * 1024

private val json = Json { ignoreUnknownKeys = true }
private val SHA256 = Regex("[0-9a-fA-F]{64}")
private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

/** Devuelve null si el texto no se entiende o contiene datos no válidos. */
internal fun parseVersionInfo(text: String, allowLocalHttp: Boolean): VersionInfo? =
    try {
        json.decodeFromString<VersionInfo>(text).takeIf { it.isValid(allowLocalHttp) }
    } catch (_: SerializationException) {
        null
    }

internal fun VersionInfo.isValid(allowLocalHttp: Boolean): Boolean =
    versionCode > 0 &&
        SHA256.matches(sha256) &&
        isAllowedUrl(apkUrl, allowLocalHttp) &&
        (size == null || size in 1..MAX_APK_BYTES)

/** https siempre; http sólo hacia el propio equipo y sólo si [allowLocalHttp] (pruebas). */
internal fun isAllowedUrl(url: String, allowLocalHttp: Boolean): Boolean {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return false
    }
    val host = uri.host ?: return false
    return when (uri.scheme?.lowercase()) {
        "https" -> true
        "http" -> allowLocalHttp && host in LOCAL_HOSTS
        else -> false
    }
}
