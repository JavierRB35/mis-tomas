package es.jrb.mistomas.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * La lectura de una APK firmada de verdad no se puede probar aquí (Robolectric no llega a
 * comprobar firmas): hay que verla en un teléfono. Esto cubre cómo se interpreta lo leído.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 28, 34])
class PackageManagerApkReaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val packages = shadowOf(context.packageManager)
    private val reader = PackageManagerApkReader(context)
    private val certificate = byteArrayOf(1, 2, 3)

    @Suppress("DEPRECATION")
    private fun signed(name: String, code: Int) = PackageInfo().apply {
        packageName = name
        versionCode = code
        val signature = Signature(certificate)
        // Desde Android 9 la firma va en otro sitio; dejar el viejo vacío prueba que se mira el nuevo.
        if (Build.VERSION.SDK_INT >= 28) {
            signingInfo = SigningInfo().also { shadowOf(it).setSignatures(arrayOf(signature)) }
        } else {
            signatures = arrayOf(signature)
        }
    }

    @Test fun `lee nombre version y firma de lo descargado`() {
        val file = File(context.cacheDir, "a.apk")
        packages.setPackageArchiveInfo(file.path, signed("es.jrb.mistomas", 2))
        assertEquals(ApkIdentity("es.jrb.mistomas", 2, setOf(sha256Of(certificate))), reader.archive(file))
    }

    @Test fun `lee nombre version y firma de la app instalada`() {
        packages.installPackage(signed(context.packageName, 7))
        assertEquals(ApkIdentity(context.packageName, 7, setOf(sha256Of(certificate))), reader.installed())
    }

    @Test fun `un archivo que no es una app no se reconoce`() {
        val file = File(context.cacheDir, "b.apk").apply { writeText("hola") }
        assertNull(reader.archive(file))
    }
}
