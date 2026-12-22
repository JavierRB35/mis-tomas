package es.jrb.mistomas.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionInfoTest {
    private val sha = "a".repeat(64)
    private fun text(code: Int = 2, hash: String = sha, url: String = "https://example.com/a.apk", extra: String = "") =
        """{"versionCode":$code,"versionName":"0.2.0","sha256":"$hash","apkUrl":"$url"$extra}"""

    @Test fun `lee todos los campos e ignora los desconocidos`() {
        val info = parseVersionInfo(
            text(extra = ""","mandatory":true,"changelog_es":"Letras más grandes","size":10,"futuro":[1]"""), false,
        )
        assertEquals(
            VersionInfo(2, "0.2.0", sha, "https://example.com/a.apk", true, "Letras más grandes", 10), info,
        )
    }

    @Test fun `los campos opcionales pueden faltar`() = assertNotNull(parseVersionInfo(text(), false)).let { }

    @Test fun `rechaza datos no validos`() {
        assertNull(parseVersionInfo("<html>", false))
        assertNull(parseVersionInfo("{}", false))
        assertNull(parseVersionInfo(text(code = 0), false))
        assertNull(parseVersionInfo(text(hash = "abc"), false))
        assertNull(parseVersionInfo(text(hash = "g".repeat(64)), false))
        assertNull(parseVersionInfo(text(url = "http://example.com/a.apk"), false))
        assertNull(parseVersionInfo(text(extra = ""","size":0"""), false))
        assertNull(parseVersionInfo(text(extra = ""","size":${MAX_APK_BYTES + 1}"""), false))
    }

    @Test fun `http solo hacia el propio equipo y solo en pruebas`() {
        for (host in listOf("localhost", "127.0.0.1", "10.0.2.2")) {
            assertTrue(isAllowedUrl("http://$host:8080/a", true))
            assertFalse(isAllowedUrl("http://$host:8080/a", false))
        }
        assertFalse(isAllowedUrl("http://example.com/a", true))
        assertFalse(isAllowedUrl("http://localhost@example.com/a", true))
        assertFalse(isAllowedUrl("file:///sdcard/a.apk", true))
        assertFalse(isAllowedUrl("https:///a.apk", true))
        assertFalse(isAllowedUrl("no es una dirección", true))
    }
}
