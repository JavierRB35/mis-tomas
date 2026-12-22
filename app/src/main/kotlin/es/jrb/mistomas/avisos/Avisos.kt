package es.jrb.mistomas.avisos

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.jrb.mistomas.App
import es.jrb.mistomas.MainActivity
import es.jrb.mistomas.data.Agenda
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.instante
import es.jrb.mistomas.data.zonaId
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * Motor de avisos. Una sola operación, [procesar], hace siempre lo mismo: suena lo que haya vencido desde la
 * última vez, retira lo ya contestado y programa lo siguiente. Se la llama desde una alarma, al encender el
 * teléfono, al cambiar la hora o los datos, y cada pocas horas por si acaso. Repetirla no tiene efectos.
 */
class Avisos(private val app: App) {
    private val turno = Mutex()

    /** [reponer]: tras reiniciar o actualizar, Android ha borrado las notificaciones y hay que volver a ponerlas. */
    suspend fun procesar(reponer: Boolean = false): Unit = turno.withLock {
        val ahora = System.currentTimeMillis()
        val a = app.ajustes.leer()
        val m = memoria(app)
        // Si han atrasado el reloj, «la última vez» quedaría en el futuro y nada sonaría.
        val ultimo = m.getLong(ULTIMO, ahora).coerceAtMost(ahora)
        val yaSonaron = m.getStringSet(SONARON, emptySet()).orEmpty()
        val visibles = Notificaciones.visibles(app)
        val siguientes = mutableListOf<Long>()
        val limites = mutableListOf<Long>()
        val porContestar = mutableSetOf<String>()
        val vigentes = mutableSetOf<String>()

        for (p in app.repo.listaPacientes()) {
            app.repo.apuntarPasadas(p.id)
            val zona = p.zonaId()
            val tomas = app.repo.tomasCercanas(p)
            val avisos = Agenda.avisos(p.id, tomas, zona, ultimo, a.repetirMin, a.repeticiones)
            avisos.filter { it.instante > ahora }.mapTo(siguientes) { it.instante }
            val vencidos = avisos.filter { it.instante <= ahora }.mapTo(HashSet()) { it.hora }
            tomas.filter { it.estado == Estado.PENDIENTE && it.prevista.instante(zona) <= ahora && ahora < it.limite.instante(zona) }
                .forEach { porContestar += Notificaciones.etiqueta(p.id, it.prevista); limites += it.limite.instante(zona) }
            tomas.filter { Agenda.debeSonar(it, zona, ahora) }.groupBy { it.prevista }.forEach { (hora, bloque) ->
                val tag = Notificaciones.etiqueta(p.id, hora)
                vigentes += tag
                val fin = bloque.maxOf { it.limite.instante(zona) }
                // «No ha sonado nunca» cubre los viajes hacia el este: la hora nueva puede haber pasado sin alarma.
                if (hora in vencidos || tag !in yaSonaron || (reponer && tag !in visibles)) Notificaciones.avisarToma(app, p, hora, bloque, a.posponerMin, fin)
                // Si ya se contestó una parte, el aviso no puede seguir pidiendo lo que ya está tomado.
                else if (visibles[tag]?.let { it != Notificaciones.lineas(bloque) } == true) Notificaciones.avisarToma(app, p, hora, bloque, a.posponerMin, fin, callado = true)
            }
        }
        Notificaciones.retirarContestadas(app, vigentes)
        programar(app, siguientes.distinct().sorted().take(MAX), limites.minOrNull())
        m.edit(commit = true) { putLong(ULTIMO, ahora); putStringSet(SONARON, yaSonaron.intersect(porContestar) + vigentes) }
        avisarStock()
    }

    private suspend fun avisarStock() {
        val hoy = java.time.LocalDate.now().toEpochDay()
        if (java.time.LocalTime.now().hour !in 9..20) return
        for (p in app.repo.listaPacientes()) for (f in app.repo.stockBajo(p.id)) {
            val clave = "stock_${f.medicamento.id}"
            if (hoy - memoria(app).getLong(clave, 0) < 3) continue
            Notificaciones.avisarStock(app, p, f)
            memoria(app).edit { putLong(clave, hoy) }
        }
    }

    companion object {
        private const val ULTIMO = "ultimo"
        private const val HORAS = "horas"
        private const val SONARON = "sonaron"
        /** Alarma muda al caducar una toma: retira el aviso, para que nadie lo conteste cuando ya casi toca otra. */
        const val LIMITE = "limite"
        /** Segunda alarma sin permiso especial: en Android 12, quitar el permiso borra todas las exactas. */
        const val RESPALDO = "respaldo"
        private const val MAX = 40

        /**
         * Sólo instantes, nada personal, en el almacenamiento accesible antes de desbloquear: así, si el
         * teléfono se reinicia de madrugada, el aviso de las 9 suena aunque nadie haya puesto el PIN.
         */
        private fun memoria(c: Context) = c.createDeviceProtectedStorageContext().getSharedPreferences("avisos", Context.MODE_PRIVATE)

        /** [encendido]: el teléfono acaba de arrancar; si se pasó una hora estando apagado, se avisa ahora. */
        fun reprogramarSinDesbloquear(c: Context, encendido: Boolean) {
            val ahora = System.currentTimeMillis()
            val horas = memoria(c).getString(HORAS, "").orEmpty().split(",").mapNotNull { it.toLongOrNull() }
            val ultimo = memoria(c).getLong(ULTIMO, ahora)
            if (encendido && horas.any { it > ultimo && it <= ahora && it > ahora - Agenda.MARGEN_DESPUES.toMillis() }) Notificaciones.avisarSinDesbloquear(c)
            programar(c, horas.filter { it > ahora }, null)
        }

        private fun programar(c: Context, instantes: List<Long>, limite: Long?) {
            memoria(c).edit(commit = true) { putString(HORAS, instantes.joinToString(",")) }
            val am = c.getSystemService(AlarmManager::class.java)
            fun ajustar(i: Int, accion: String?, t: Long?, poner: (Long, PendingIntent) -> Unit) {
                if (t == null) pendiente(c, i, accion, PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
                else poner(t, pendiente(c, i, accion, PendingIntent.FLAG_UPDATE_CURRENT)!!)
            }
            for (i in 0 until MAX) ajustar(i, null, instantes.getOrNull(i)) { t, pi -> poner(c, am, t, pi) }
            ajustar(MAX, LIMITE, limite) { t, pi -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi) }
            ajustar(MAX + 1, RESPALDO, instantes.firstOrNull()) { t, pi -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi) }
        }

        private fun poner(c: Context, am: AlarmManager, t: Long, pi: PendingIntent) {
            val exacta = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            try {
                // setAlarmClock es la única que el ahorro de batería no retrasa ni siquiera con el móvil dormido.
                if (exacta) am.setAlarmClock(AlarmManager.AlarmClockInfo(t, abrirApp(c)), pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            } catch (e: SecurityException) {
                Log.w("Avisos", "Sin permiso de alarma exacta", e)
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            }
        }

        private fun pendiente(c: Context, i: Int, accion: String?, modo: Int): PendingIntent? =
            PendingIntent.getBroadcast(c, i, Intent(c, AvisoReceiver::class.java).setAction(accion), modo or PendingIntent.FLAG_IMMUTABLE)

        private fun abrirApp(c: Context) =
            PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    }
}

/** Ejecuta trabajo corto desde un receptor sin que Android mate el proceso a medias. */
private fun BroadcastReceiver.enSegundoPlano(c: Context, trabajo: suspend (App) -> Unit) {
    val app = c.applicationContext as App
    val fin = goAsync()
    app.alcance.launch { try { trabajo(app) } catch (e: Exception) { Log.e("Avisos", "Fallo al avisar", e) } finally { fin.finish() } }
}

class AvisoReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.applicationContext as App
        if (app.desbloqueado) enSegundoPlano(c) { it.avisos.procesar() }
        else if (i.action == null) Notificaciones.avisarSinDesbloquear(c)
    }
}

/** Reinicio, actualización de la app, cambio de hora o de zona, y permiso de alarmas recuperado. */
class SistemaReceiver : BroadcastReceiver() {
    private val esperadas = setOf(
        Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
    )

    override fun onReceive(c: Context, i: Intent) {
        if (i.action !in esperadas) return
        if (!(c.applicationContext as App).desbloqueado) Avisos.reprogramarSinDesbloquear(c, i.action == Intent.ACTION_LOCKED_BOOT_COMPLETED)
        else enSegundoPlano(c) {
            Notificaciones.quitarSinDesbloquear(c)
            it.ponerEnMarcha(reponer = i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED)
        }
    }
}

/** Botones de la notificación. */
class AccionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = enSegundoPlano(c) { Notificaciones.contestar(it, i) }
}

/** Red de seguridad: si el fabricante borra las alarmas, se reponen en unas horas. */
class VigilanteWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { (applicationContext as App).avisos.procesar(); return Result.success() }

    companion object {
        fun programar(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(
            "vigilante", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<VigilanteWorker>(4, TimeUnit.HOURS).build(),
        )
    }
}
