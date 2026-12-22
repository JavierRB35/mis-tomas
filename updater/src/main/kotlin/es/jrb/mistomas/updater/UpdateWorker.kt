package es.jrb.mistomas.updater

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** La implementa la Application, para que pantalla y segundo plano compartan el mismo gestor. */
interface UpdaterProvider {
    val updater: UpdaterManager
}

private const val MAX_RETRIES = 3

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val updater = (applicationContext as? UpdaterProvider)?.updater ?: return Result.failure()
        val connectivity = applicationContext.getSystemService(ConnectivityManager::class.java)
        val done = runBackgroundUpdate(
            updater, { connectivity.isActiveNetworkMetered }, UpdateNotifier(applicationContext),
        )
        // Los fallos no se enseñan a nadie: se repite un par de veces y, si no, mañana.
        return if (done || runAttemptCount >= MAX_RETRIES) Result.success() else Result.retry()
    }
}

/** Devuelve false si no se ha podido comprobar y conviene repetirlo. */
internal suspend fun runBackgroundUpdate(
    updater: UpdaterManager,
    isMetered: () -> Boolean,
    notifier: UpdateNotifier,
): Boolean {
    var state = updater.checkQuietly()
    if (state is UpdateState.Error) return false
    if (state is UpdateState.Available && !isMetered()) {
        // Si la descarga falla, queda el aviso de que hay versión nueva y la persona decide.
        val downloaded = updater.downloadQuietly(state.info)
        if (downloaded is UpdateState.Ready) state = downloaded
    }
    when (state) {
        is UpdateState.Ready -> notifier.show(ready = true)
        is UpdateState.Available -> notifier.show(ready = false)
        else -> notifier.cancel()
    }
    return true
}

object UpdateScheduler {
    internal const val WORK_NAME = "actualizaciones"

    /** Se puede llamar en cada arranque: no se duplica ni reinicia la espera. */
    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            // Basta cualquier red para comprobar; la descarga mira aparte que no sea de pago.
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
