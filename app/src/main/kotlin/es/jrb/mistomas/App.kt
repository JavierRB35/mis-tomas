package es.jrb.mistomas

import android.app.Application
import android.os.UserManager
import androidx.work.Configuration
import es.jrb.mistomas.avisos.Avisos
import es.jrb.mistomas.avisos.Notificaciones
import es.jrb.mistomas.avisos.VigilanteWorker
import es.jrb.mistomas.data.Ajustes
import es.jrb.mistomas.data.BaseDatos
import es.jrb.mistomas.data.Copias
import es.jrb.mistomas.data.Repositorio
import es.jrb.mistomas.updater.UpdateScheduler
import es.jrb.mistomas.updater.UpdaterManager
import es.jrb.mistomas.updater.UpdaterProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Las piezas de la app, creadas a mano y sólo cuando se usan. La pereza es necesaria: tras un reinicio, antes
 * de desbloquear el teléfono, Android nos arranca para avisar pero los datos personales aún están cifrados.
 */
class App : Application(), UpdaterProvider, Configuration.Provider {
    /** Lo que se apunta no puede perderse porque se cierre una pantalla. */
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db by lazy { BaseDatos.abrir(this) }
    val repo by lazy { Repositorio(db, alCambiar = { alcance.launch { avisos.procesar() } }) }
    val ajustes by lazy { Ajustes(this) }
    val fotos by lazy { File(filesDir, "fotos").apply { mkdirs() } }
    val copias by lazy { Copias(db, fotos) }
    val avisos by lazy { Avisos(this) }
    override val updater by lazy { UpdaterManager(this, BuildConfig.UPDATE_URL, BuildConfig.VERSION_CODE.toLong()) }

    // WorkManager se inicia bajo demanda: su arranque automático no ocurre antes del primer desbloqueo.
    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    val desbloqueado: Boolean get() = getSystemService(UserManager::class.java).isUserUnlocked

    override fun onCreate() {
        super.onCreate()
        Notificaciones.crearCanales(this)
        if (desbloqueado) alcance.launch { ponerEnMarcha() }
    }

    suspend fun ponerEnMarcha(reponer: Boolean = false) {
        avisos.procesar(reponer)
        VigilanteWorker.programar(this)
        UpdateScheduler.schedule(this)
    }

    fun foto(nombre: String?): File? = nombre?.let { File(fotos, it) }
}
