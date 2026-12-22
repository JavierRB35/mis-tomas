package es.jrb.mistomas.updater

import android.Manifest
import android.app.Application
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkManager
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class BackgroundUpdateTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val server = LocalServer()
    private val apk = "apk".toByteArray()
    private val updater = UpdaterManager(
        context, "${server.base}/version.json", 1, true, UrlConnectionClient(true),
        FakeApks(ApkIdentity("es.jrb.mistomas", 2, setOf("firma"))),
    )

    @Before fun prepare() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // La biblioteca no tiene pantalla principal; se simula la de la app.
        val main = ComponentName(context, Activity::class.java)
        shadowOf(context.packageManager).addActivityIfNotPresent(main)
        shadowOf(context.packageManager).addIntentFilterForActivity(
            main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }

    @After fun close() {
        server.close()
        File(context.cacheDir, "updates").deleteRecursively()
    }

    private fun publish(code: Int = 2) {
        server.serve(
            "/version.json",
            """{"versionCode":$code,"versionName":"2","sha256":"${sha256Of(apk)}","apkUrl":"${server.base}/app.apk"}""".toByteArray(),
        )
        server.serve("/app.apk", apk)
    }

    private fun run(metered: Boolean) = runBlocking { runBackgroundUpdate(updater, { metered }, UpdateNotifier(context)) }
    private fun shown() = shadowOf(notifications).allNotifications
    private fun title() = shown().single().extras.getCharSequence("android.title").toString()

    @Test fun `con wifi descarga y avisa de que esta lista`() {
        publish()
        assertTrue(run(metered = false))
        assertTrue(updater.state.value is UpdateState.Ready)
        assertEquals(context.getString(R.string.updater_ready_title), title())
    }

    @Test fun `con datos de pago avisa sin descargar`() {
        publish()
        assertTrue(run(metered = true))
        assertFalse("/app.apk" in server.requests)
        assertEquals(context.getString(R.string.updater_available_title), title())
    }

    @Test fun `si ya esta al dia retira el aviso`() {
        publish()
        run(metered = true)
        publish(code = 1)
        assertTrue(run(metered = true))
        assertTrue(shown().isEmpty())
    }

    @Test fun `un fallo de red es silencioso y pide repetir`() {
        server.serve("/version.json", ByteArray(0), status = 500)
        assertFalse(run(metered = false))
        assertTrue(shown().isEmpty())
        assertEquals(UpdateState.Idle, updater.state.value)
    }

    @Test fun `el aviso es discreto y abre la pantalla de actualizacion`() {
        UpdateNotifier(context).show(ready = true)
        val channel = notifications.getNotificationChannel(shown().single().channelId)
        assertEquals("Mejoras de la aplicación", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        val intent = shadowOf(shown().single().contentIntent).savedIntent
        assertEquals("actualizacion", intent.getStringExtra("abrir"))
        assertEquals(Activity::class.java.name, intent.component!!.className)
    }

    @Test fun `sin permiso de avisos no pasa nada`() {
        shadowOf(notifications).setNotificationsEnabled(false)
        UpdateNotifier(context).show(ready = true)
        assertTrue(shown().isEmpty())
    }

    @Test fun `se programa una sola vez al dia con red y bateria`() {
        runCatching { WorkManager.initialize(context, Configuration.Builder().build()) }
        UpdateScheduler.schedule(context)
        UpdateScheduler.schedule(context)
        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork(UpdateScheduler.WORK_NAME)
            .get(10, TimeUnit.SECONDS).single()
        assertEquals(TimeUnit.HOURS.toMillis(24), work.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(NetworkType.CONNECTED, work.constraints.requiredNetworkType)
        assertTrue(work.constraints.requiresBatteryNotLow())
    }
}
