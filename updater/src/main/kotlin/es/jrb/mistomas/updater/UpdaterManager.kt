package es.jrb.mistomas.updater

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import es.jrb.mistomas.updater.UpdateState.Available
import es.jrb.mistomas.updater.UpdateState.Checking
import es.jrb.mistomas.updater.UpdateState.Downloading
import es.jrb.mistomas.updater.UpdateState.Error
import es.jrb.mistomas.updater.UpdateState.Ready
import es.jrb.mistomas.updater.UpdateState.UpToDate
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_MANIFEST_BYTES = 64 * 1024
private const val APK_MIME = "application/vnd.android.package-archive"

private const val CHECK_FAILED =
    "No se ha podido mirar si hay una versión nueva. Comprueba que tienes internet e inténtalo más tarde."
private const val BAD_MANIFEST =
    "Ahora mismo no se puede saber si hay una versión nueva. Inténtalo otro día."
private const val DOWNLOAD_FAILED =
    "No se ha podido descargar la versión nueva. Comprueba que tienes internet y espacio libre, e inténtalo otra vez."
private const val BAD_DOWNLOAD =
    "La versión descargada no es correcta y se ha borrado por seguridad. Puedes seguir usando la aplicación e intentarlo más tarde."
private const val INSTALLER_FAILED =
    "No se ha podido abrir el instalador del teléfono. Puedes seguir usando la aplicación e intentarlo más tarde."

/**
 * Busca, descarga, comprueba y ofrece instalar versiones nuevas.
 *
 * Debe haber uno solo por proceso (lo guarda la Application, ver [UpdaterProvider]).
 * Ninguna función lanza por fallos de red o archivos dañados: acaban en [UpdateState.Error].
 *
 * [VersionInfo.mandatory] sólo cambia el énfasis del aviso; ningún estado debe impedir usar la app.
 */
class UpdaterManager internal constructor(
    context: Context,
    private val manifestUrl: String,
    private val installedVersionCode: Long,
    private val allowLocalHttp: Boolean,
    private val http: HttpClient,
    private val apks: ApkReader,
    private val shareUri: (Context, File) -> Uri = ::shareWithInstaller,
) {
    constructor(context: Context, manifestUrl: String, installedVersionCode: Long) :
        this(context, manifestUrl, installedVersionCode, context.isDebuggable())

    private constructor(context: Context, manifestUrl: String, installedVersionCode: Long, debuggable: Boolean) :
        this(
            context, manifestUrl, installedVersionCode, debuggable,
            UrlConnectionClient(debuggable), PackageManagerApkReader(context.applicationContext),
        )

    private val context = context.applicationContext

    // En la caché: no entra en las copias de seguridad y Android la vacía si falta espacio.
    private val folder = File(this.context.cacheDir, "updates")

    // Una sola comprobación o descarga a la vez; quien llega después aprovecha el resultado.
    private val mutex = Mutex()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    suspend fun check(): UpdateState = exclusive(quiet = false) {
        _state.value = Checking
        findUpdate()
    }

    /** Descarga [info], o devuelve lo ya descargado si sigue siendo correcto. */
    suspend fun download(info: VersionInfo): UpdateState = exclusive(quiet = false) { fetch(info) }

    /** Como [check], pero un fallo se devuelve sin enseñarlo en [state]. */
    internal suspend fun checkQuietly(): UpdateState = exclusive(quiet = true) { findUpdate() }

    internal suspend fun downloadQuietly(info: VersionInfo): UpdateState = exclusive(quiet = true) { fetch(info) }

    private suspend fun exclusive(quiet: Boolean, action: suspend () -> UpdateState): UpdateState = mutex.withLock {
        val previous = _state.value
        try {
            val result = withContext(Dispatchers.IO) { action() }
            _state.value = if (quiet && result is Error) previous else result
            result
        } catch (e: CancellationException) {
            _state.value = previous // Que la pantalla no se quede en «descargando» para siempre.
            throw e
        }
    }

    private fun findUpdate(): UpdateState {
        val text = try {
            http.get(manifestUrl) { input, _ -> readManifest(input) }
        } catch (_: NotPublishedException) {
            // Aún no hay ninguna versión, o la única se ha retirado: lo descargado tampoco vale ya.
            deleteAllExcept(null)
            return UpToDate(System.currentTimeMillis())
        } catch (_: IOException) {
            return Error(CHECK_FAILED)
        }
        val info = parseVersionInfo(text, allowLocalHttp) ?: return Error(BAD_MANIFEST)
        if (info.versionCode <= installedVersionCode) {
            deleteAllExcept(null)
            return UpToDate(System.currentTimeMillis())
        }
        val file = fileFor(info)
        deleteAllExcept(file)
        return if (isGood(file, info)) {
            Ready(info, file)
        } else {
            file.delete()
            Available(info)
        }
    }

    private fun readManifest(input: InputStream): String {
        val bytes = input.readUpTo(MAX_MANIFEST_BYTES + 1)
        if (bytes.size > MAX_MANIFEST_BYTES) throw IOException("Archivo de versión demasiado grande")
        return bytes.decodeToString()
    }

    private suspend fun fetch(info: VersionInfo): UpdateState {
        if (!info.isValid(allowLocalHttp)) return Error(BAD_MANIFEST)
        if (info.versionCode <= installedVersionCode) return UpToDate(System.currentTimeMillis())
        val file = fileFor(info)
        if (isGood(file, info)) return Ready(info, file)

        deleteAllExcept(null)
        folder.mkdirs()
        _state.value = Downloading(info, if (info.size == null) null else 0f)
        // Se baja con otro nombre: si se corta, nunca parece un archivo terminado.
        val part = File(folder, file.name + ".part")
        val coroutine = currentCoroutineContext()
        return try {
            http.get(info.apkUrl) { input, length -> save(input, length, part, info, coroutine) }
            when {
                !isGood(part, info) -> Error(BAD_DOWNLOAD)
                !part.renameTo(file) -> Error(DOWNLOAD_FAILED)
                else -> Ready(info, file)
            }
        } catch (_: IOException) {
            Error(DOWNLOAD_FAILED)
        } finally {
            part.delete()
        }
    }

    private fun save(input: InputStream, length: Long, part: File, info: VersionInfo, coroutine: CoroutineContext) {
        val limit = info.size ?: MAX_APK_BYTES
        val total = info.size ?: length.takeIf { it > 0 }
        var done = 0L
        var shownPercent = -1L
        part.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                coroutine.ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                done += count
                if (done > limit) throw IOException("Ocupa más de lo anunciado")
                output.write(buffer, 0, count)
                // Sólo al cambiar el porcentaje, para no redibujar la pantalla sin parar.
                val percent = total?.let { (done * 100 / it).coerceAtMost(100) } ?: continue
                if (percent != shownPercent) {
                    shownPercent = percent
                    _state.value = Downloading(info, percent / 100f)
                }
            }
        }
        if (length >= 0 && done != length) throw IOException("Descarga cortada")
    }

    /** Tamaño, contenido, y que sea esta misma app, más nueva y con la misma firma. */
    private fun isGood(file: File, info: VersionInfo): Boolean = try {
        file.isFile &&
            (info.size == null || file.length() == info.size) &&
            sha256(file).equals(info.sha256, ignoreCase = true) &&
            isSafeUpdate(apks.installed(), apks.archive(file), info)
    } catch (_: IOException) {
        false
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().toHex()
    }

    // El nombre lleva parte del contenido esperado: si se republica la versión, no se confunden.
    private fun fileFor(info: VersionInfo) =
        File(folder, "mistomas-${info.versionCode}-${info.sha256.take(12).lowercase()}.apk")

    private fun deleteAllExcept(keep: File?) {
        folder.listFiles()?.filter { it != keep }?.forEach { it.delete() }
    }

    /** Si es false, hay que enviar antes a la persona a [permissionIntent]. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    /**
     * Vuelve a comprobar el archivo y abre el instalador de Android, donde la persona confirma.
     * Devuelve false (y deja [UpdateState.Error] en [state]) si no se ha podido.
     *
     * No espera al Mutex: es un toque en un botón y no puede quedarse parado por una consulta
     * en segundo plano. Si esa consulta borra el archivo, aquí simplemente se rechaza.
     */
    fun install(activity: Context, info: VersionInfo): Boolean {
        val file = fileFor(info)
        if (info.versionCode <= installedVersionCode || !isGood(file, info)) {
            file.delete()
            _state.value = Error(BAD_DOWNLOAD)
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(shareUri(context, file), APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (activity !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            activity.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            _state.value = Error(INSTALLER_FAILED)
            false
        } catch (_: SecurityException) {
            _state.value = Error(INSTALLER_FAILED)
            false
        }
    }

    /** Igual que la anterior, para llamar directamente con lo que trae [UpdateState.Ready]. */
    fun install(activity: Context, ready: Ready): Boolean = install(activity, ready.info)
}

internal fun shareWithInstaller(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.updates", file)

private fun Context.isDebuggable() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

// InputStream.readNBytes no existe en Android 8.
private fun InputStream.readUpTo(max: Int): ByteArray {
    val buffer = ByteArray(max)
    var filled = 0
    while (filled < max) {
        val count = read(buffer, filled, max - filled)
        if (count < 0) break
        filled += count
    }
    return buffer.copyOf(filled)
}
