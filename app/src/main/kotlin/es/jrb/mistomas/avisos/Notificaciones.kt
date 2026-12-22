package es.jrb.mistomas.avisos

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import es.jrb.mistomas.App
import es.jrb.mistomas.MainActivity
import es.jrb.mistomas.R
import es.jrb.mistomas.data.Deshacer
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.Ficha
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.Toma
import es.jrb.mistomas.data.clave
import es.jrb.mistomas.data.dosisTexto
import es.jrb.mistomas.data.hora
import es.jrb.mistomas.ui.colorPerfil
import androidx.compose.ui.graphics.toArgb
import java.time.LocalDateTime

object Notificaciones {
    const val CANAL_TOMAS = "tomas"
    private const val CANAL_INFO = "informacion"
    private const val ID = 1
    private const val SIN_DESBLOQUEAR = "sin_desbloquear"
    const val PACIENTE = "paciente"
    const val HORA = "hora"
    private const val MEDS = "meds"
    private const val MINUTOS = "minutos"

    private fun gestor(c: Context) = c.getSystemService(NotificationManager::class.java)
    fun etiqueta(paciente: Long, hora: LocalDateTime) = "toma:$paciente:${hora.clave()}"

    fun crearCanales(c: Context) {
        val tomas = NotificationChannel(CANAL_TOMAS, "Hora de la medicación", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisa cuando toca tomar una medicina"
            // Como una alarma: suena por el volumen de alarma, también con el teléfono en silencio.
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val info = NotificationChannel(CANAL_INFO, "Confirmaciones y medicinas que se acaban", NotificationManager.IMPORTANCE_LOW)
        gestor(c).createNotificationChannels(listOf(tomas, info))
    }

    private fun base(c: Context, canal: String) = NotificationCompat.Builder(c, canal).setSmallIcon(R.drawable.ic_aviso)

    @SuppressLint("FullScreenIntentPolicy") // Es una alarma que pone la propia persona: el caso para el que existe.
    fun avisarToma(c: Context, p: Paciente, hora: LocalDateTime, tomas: List<Toma>, posponerMin: Int, fin: Long, callado: Boolean = false) {
        val tag = etiqueta(p.id, hora)
        val pantalla = PendingIntent.getActivity(
            c, tag.hashCode(),
            Intent(c, AvisoActivity::class.java).setAction(tag).putExtra(PACIENTE, p.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val meds = tomas.map { it.medicamento.id }.toLongArray()
        val lineas = lineas(tomas)
        val n = base(c, CANAL_TOMAS)
            .setContentTitle("${p.nombre}: medicinas de las ${hora.toLocalTime()}")
            .setContentText(lineas.replace("\n", " · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(lineas))
            .setColor(colorPerfil(p.color).toArgb())
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pantalla).setSilent(callado)
            .apply { if (!callado) setFullScreenIntent(pantalla, true) }
            .setTimeoutAfter((fin - System.currentTimeMillis()).coerceAtLeast(1))
            .setOngoing(true).setAutoCancel(false)
            .addAction(0, if (tomas.size == 1) "Ya la he tomado" else "He tomado las ${tomas.size}", accion(c, "tomada", tag, p.id, hora, meds))
            .addAction(0, "En $posponerMin minutos", accion(c, "posponer", tag, p.id, hora, meds, posponerMin))
            .build()
        // Quitarla antes hace que vuelva a sonar y a encender la pantalla en cada repetición.
        if (!callado) gestor(c).cancel(tag, ID)
        gestor(c).notify(tag, ID, n)
    }

    fun lineas(tomas: List<Toma>) = tomas.joinToString("\n") { "${it.medicamento.nombre}: ${dosisTexto(it.cantidad, it.medicamento.unidad)}" }

    /** Avisos de toma a la vista, con el texto que enseñan. */
    fun visibles(c: Context): Map<String, String> = gestor(c).activeNotifications.filter { it.tag?.startsWith("toma:") == true }
        .associate { it.tag to it.notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString() }

    private fun accion(c: Context, que: String, tag: String, paciente: Long, hora: LocalDateTime, meds: LongArray, minutos: Int = 0) =
        PendingIntent.getBroadcast(
            c, 0,
            // La acción incluye la etiqueta: sin ella, el botón de una persona podría contestar por otra.
            Intent(c, AccionReceiver::class.java).setAction("$que/$tag").putExtra(PACIENTE, paciente).putExtra(HORA, hora.clave())
                .putExtra(MEDS, meds).putExtra(MINUTOS, minutos),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    suspend fun contestar(app: App, i: Intent) {
        val paciente = i.getLongExtra(PACIENTE, 0)
        val hora = i.getStringExtra(HORA)?.hora() ?: return
        val meds = i.getLongArrayExtra(MEDS)?.toList() ?: return
        when (i.action?.substringBefore('/')) {
            "tomada" -> {
                val hecho = app.repo.contestar(paciente, hora, meds, Estado.TOMADA)
                if (hecho != null) confirmar(app, hecho) else if (app.repo.sinContestar(paciente, hora, meds)) avisarTarde(app)
            }
            "posponer" -> app.repo.posponer(paciente, hora, meds, i.getIntExtra(MINUTOS, 10))
            "deshacer" -> {
                gestor(app).cancel("hecho:" + etiqueta(paciente, hora), ID)
                app.repo.deshacer(Deshacer(paciente, hora, Estado.TOMADA, meds), app.ajustes.leer().posponerMin)
            }
        }
        app.avisos.procesar()
    }

    private suspend fun confirmar(app: App, d: Deshacer) {
        val p = app.repo.paciente(d.pacienteId) ?: return
        val tag = "hecho:" + etiqueta(d.pacienteId, d.hora)
        gestor(app).notify(
            tag, ID,
            base(app, CANAL_INFO).setContentTitle("${p.nombre}: apuntado como tomado").setContentText("Medicinas de las ${d.hora.toLocalTime()}")
                .setTimeoutAfter(30_000)
                .addAction(0, "Deshacer", accion(app, "deshacer", tag, d.pacienteId, d.hora, d.medicamentos.toLongArray())).build(),
        )
    }

    private fun avisarTarde(c: Context) = gestor(c).notify(
        "tarde", ID,
        base(c, CANAL_INFO).setContentTitle("No se ha apuntado: esa toma es de hace rato").setContentText("Si tiene dudas, no tome doble. Pregunte antes.")
            .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build(),
    )

    fun retirarContestadas(c: Context, vigentes: Set<String>) {
        gestor(c).activeNotifications.mapNotNull { it.tag }.filter { it.startsWith("toma:") && it !in vigentes }.forEach { gestor(c).cancel(it, ID) }
    }

    fun avisarSinDesbloquear(c: Context) = gestor(c).notify(
        SIN_DESBLOQUEAR, ID,
        base(c, CANAL_TOMAS).setContentTitle("Es la hora de una medicina").setContentText("Desbloquee el teléfono para ver cuál es")
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build(),
    )

    fun quitarSinDesbloquear(c: Context) = gestor(c).cancel(SIN_DESBLOQUEAR, ID)

    fun avisarStock(c: Context, p: Paciente, f: Ficha) = gestor(c).notify(
        "stock:${f.medicamento.id}", ID,
        base(c, CANAL_INFO).setContentTitle("Quedan pocas: ${f.medicamento.nombre}")
            .setContentText("${p.nombre} tiene para ${diasTexto(f.diasDeStock ?: 0)}").setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build(),
    )
}

fun diasTexto(d: Int) = when (d) { 0 -> "hoy y no más"; 1 -> "1 día"; else -> "$d días" }
