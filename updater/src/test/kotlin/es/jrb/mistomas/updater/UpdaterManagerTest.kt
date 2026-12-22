package es.jrb.mistomas.updater

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import es.jrb.mistomas.updater.UpdateState.Available
import es.jrb.mistomas.updater.UpdateState.Error
import es.jrb.mistomas.updater.UpdateState.Ready
import es.jrb.mistomas.updater.UpdateState.UpToDate
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class UpdaterManagerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = File(context.cacheDir, "updates")
    private val server = LocalServer()
    private val apk = ByteArray(300_000) { (it % 251).toByte() }
    private val apks = FakeApks(ApkIdentity("es.jrb.mistomas", 2, setOf("firma")))

    @After fun close() {
        server.close()
        folder.deleteRecursively()
    }

    private fun manager(installed: Long = 1) = UpdaterManager(
        context, "${server.base}/version.json", installed, true, UrlConnectionClient(true), apks,
        shareUri = { _, file -> "content://prueba/${file.name}".toUri() },
    )

    private fun publish(code: Int = 2, sha: String = sha256Of(apk), size: Long? = apk.size.toLong()): VersionInfo {
        val url = "${server.base}/app.apk"
        server.serve(
            "/version.json",
            """{"versionCode":$code,"versionName":"v$code","sha256":"$sha","apkUrl":"$url","size":$size}""".toByteArray(),
        )
        server.serve("/app.apk", apk)
        return VersionInfo(code, "v$code", sha, url, size = size)
    }

    private fun files() = folder.list().orEmpty().toList()
    private fun apkRequests() = server.requests.count { it == "/app.apk" }

    @Test fun `avisa de una version mayor`() = runBlocking {
        val info = publish()
        val manager = manager()
        assertEquals(Available(info), manager.check())
        assertEquals(Available(info), manager.state.value)
    }

    @Test fun `una version igual o menor no es una mejora`() = runBlocking {
        publish(code = 2)
        assertTrue(manager(installed = 2).check() is UpToDate)
        assertTrue(manager(installed = 3).check() is UpToDate)
    }

    @Test fun `tampoco se puede descargar una version igual`() = runBlocking {
        val info = publish()
        assertTrue(manager(installed = 2).download(info) is UpToDate)
        assertEquals(0, apkRequests())
    }

    @Test fun `un manifiesto corrupto o enorme da error`() = runBlocking {
        server.serve("/version.json", "{roto".toByteArray())
        assertTrue(manager().check() is Error)
        server.serve("/version.json", ByteArray(1_000_000) { ' '.code.toByte() })
        assertTrue(manager().check() is Error)
    }

    @Test fun `una version retirada deja de ofrecerse y no es un error`() = runBlocking {
        val info = publish()
        val manager = manager()
        assertTrue(manager.download(info) is Ready)
        server.serve("/version.json", ByteArray(0), status = 404)
        assertTrue(manager.check() is UpToDate)
        assertEquals(emptyList<String>(), files())
    }

    @Test fun `descarga y comprueba`() = runBlocking {
        val info = publish()
        val result = manager().download(info) as Ready
        assertArrayEquals(apk, result.file.readBytes())
        assertEquals(listOf(result.file.name), files())
    }

    @Test fun `la descarga funciona sin conocer el tamano`() = runBlocking {
        assertTrue(manager().download(publish(size = null)) is Ready)
    }

    @Test fun `si el contenido no es el esperado se borra`() = runBlocking {
        assertTrue(manager().download(publish(sha = "a".repeat(64))) is Error)
        assertEquals(emptyList<String>(), files())
    }

    @Test fun `si el tamano no coincide se borra`() = runBlocking {
        for (size in listOf(apk.size - 1L, apk.size + 1L)) {
            assertTrue(manager().download(publish(size = size)) is Error)
            assertEquals(emptyList<String>(), files())
        }
    }

    @Test fun `una descarga cortada se borra`() = runBlocking {
        val info = publish(size = null)
        server.serve("/app.apk", apk.copyOf(1000), announced = apk.size)
        assertTrue(manager().download(info) is Error)
        assertEquals(emptyList<String>(), files())
    }

    @Test fun `si la app o la firma son otras se borra`() = runBlocking {
        apks.archive = ApkIdentity("es.jrb.mistomas", 2, setOf("otra"))
        assertTrue(manager().download(publish()) is Error)
        assertEquals(emptyList<String>(), files())
    }

    @Test fun `rechaza una direccion no segura aunque venga de fuera del manifiesto`() = runBlocking {
        assertTrue(manager().download(publish().copy(apkUrl = "http://example.com/a.apk")) is Error)
    }

    @Test fun `tras cerrarse la app reutiliza lo descargado`() = runBlocking {
        val first = manager().download(publish())
        assertEquals(first, manager().check())
        assertEquals(1, apkRequests())
    }

    @Test fun `no reutiliza un archivo estropeado`() = runBlocking {
        val info = publish()
        (manager().download(info) as Ready).file.writeText("roto")
        assertEquals(Available(info), manager().check())
        assertEquals(emptyList<String>(), files())
    }

    @Test fun `borra lo viejo`() = runBlocking {
        val info = publish()
        manager().download(info)
        File(folder, "resto.part").writeText("x")
        publish(code = 3)
        assertTrue(manager().check() is Available)
        assertEquals(emptyList<String>(), files())
        publish(code = 2)
        manager().download(info)
        assertTrue(manager(installed = 2).check() is UpToDate)
        assertEquals(emptyList<String>(), files())
    }

    @Test fun `sin conexion conserva lo descargado`() = runBlocking {
        manager().download(publish())
        server.serve("/version.json", ByteArray(0), status = 500)
        assertTrue(manager().check() is Error)
        assertEquals(1, files().size)
    }

    @Test fun `dos descargas a la vez solo descargan una`() = runBlocking {
        val info = publish()
        val manager = manager()
        val results = List(4) { async { manager.download(info) } }.awaitAll()
        assertEquals(1, results.toSet().size)
        assertTrue(results.first() is Ready)
        assertEquals(1, apkRequests())
    }

    @Test fun `en segundo plano los fallos no cambian lo que se ve`() = runBlocking {
        val info = publish()
        val manager = manager()
        manager.check()
        server.serve("/app.apk", ByteArray(0), status = 500)
        assertTrue(manager.downloadQuietly(info) is Error)
        assertEquals(Available(info), manager.state.value)
        server.serve("/version.json", ByteArray(0), status = 500)
        assertTrue(manager.checkQuietly() is Error)
        assertEquals(Available(info), manager.state.value)
    }

    // FileProvider compara rutas con «/» y en Windows no encuentra el archivo: se le da la ruta ya así.
    private fun fileIn(directory: File, name: String) = object : File(directory, name) {
        override fun getCanonicalPath() = "${directory.canonicalPath}/$name"
    }

    @Test fun `solo comparte la carpeta de actualizaciones`() {
        val uri = shareWithInstaller(context, fileIn(folder, "a.apk"))
        assertEquals("content://${context.packageName}.updates/updates/a.apk", uri.toString())
        assertThrows(IllegalArgumentException::class.java) {
            shareWithInstaller(context, fileIn(context.filesDir, "a.apk"))
        }
    }

    @Test fun `instalar abre el instalador con permiso de lectura`() = runBlocking {
        val info = publish()
        val manager = manager()
        manager.download(info)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertTrue(manager.install(activity, info))
        val intent = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertTrue(intent.data!!.path!!.endsWith(".apk"))
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test fun `no instala un archivo cambiado despues de descargarlo`() = runBlocking {
        val info = publish()
        val manager = manager()
        val ready = manager.download(info) as Ready
        ready.file.writeBytes(apk.copyOf().also { it[0] = 99 })
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertFalse(manager.install(activity, info))
        assertNull(shadowOf(activity).nextStartedActivity)
        assertTrue(manager.state.value is Error)
        assertFalse(ready.file.exists())
    }

    @Test fun `permiso para instalar`() {
        val manager = manager()
        shadowOf(context.packageManager).setCanRequestPackageInstalls(false)
        assertFalse(manager.canInstall())
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        assertTrue(manager.canInstall())
        val intent = manager.permissionIntent()
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, intent.action)
        assertEquals("package:${context.packageName}", intent.dataString)
    }
}
