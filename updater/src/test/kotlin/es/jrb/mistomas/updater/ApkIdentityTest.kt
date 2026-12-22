package es.jrb.mistomas.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkIdentityTest {
    private val info = VersionInfo(2, "2", "a".repeat(64), "https://example.com/a.apk")
    private val installed = ApkIdentity("es.jrb.mistomas", 1, setOf("firma"))
    private val good = installed.copy(versionCode = 2)

    @Test fun `acepta la misma app con version mayor y misma firma`() = assertTrue(isSafeUpdate(installed, good, info))

    @Test fun `rechaza cualquier diferencia`() {
        assertFalse(isSafeUpdate(installed, null, info))
        assertFalse(isSafeUpdate(null, good, info))
        assertFalse(isSafeUpdate(installed, good.copy(packageName = "otra"), info))
        assertFalse(isSafeUpdate(installed, good.copy(versionCode = 3), info))
        assertFalse(isSafeUpdate(installed, good.copy(signers = setOf("otra")), info))
        assertFalse(isSafeUpdate(installed, good.copy(signers = setOf("firma", "otra")), info))
        assertFalse(isSafeUpdate(installed.copy(versionCode = 2), good, info))
    }

    @Test fun `rechaza si no se pudo leer la firma`() =
        assertFalse(isSafeUpdate(installed.copy(signers = emptySet()), good.copy(signers = emptySet()), info))
}
