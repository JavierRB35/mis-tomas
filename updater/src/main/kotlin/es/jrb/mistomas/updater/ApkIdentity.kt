package es.jrb.mistomas.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

/** Lo que identifica a una app: quién es, qué versión y quién la firmó. */
internal data class ApkIdentity(val packageName: String, val versionCode: Long, val signers: Set<String>)

internal interface ApkReader {
    fun installed(): ApkIdentity?
    fun archive(file: File): ApkIdentity?
}

/** Si alguna firma no se ha podido leer (conjunto vacío) se rechaza: ante la duda, no se instala. */
internal fun isSafeUpdate(installed: ApkIdentity?, downloaded: ApkIdentity?, info: VersionInfo): Boolean =
    installed != null && downloaded != null &&
        downloaded.packageName == installed.packageName &&
        downloaded.versionCode == info.versionCode.toLong() &&
        downloaded.versionCode > installed.versionCode &&
        installed.signers.isNotEmpty() &&
        downloaded.signers == installed.signers

@Suppress("DEPRECATION") // GET_SIGNATURES es lo único que hay en Android 8 (API 26-27).
internal class PackageManagerApkReader(private val context: Context) : ApkReader {

    // En API 28 un archivo sin instalar sólo trae las firmas si además se pide GET_SIGNATURES.
    private val flags = PackageManager.GET_SIGNATURES or
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0

    override fun installed(): ApkIdentity? = try {
        context.packageManager.getPackageInfo(context.packageName, flags).toIdentity()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    override fun archive(file: File): ApkIdentity? =
        context.packageManager.getPackageArchiveInfo(file.path, flags)?.toIdentity()

    private fun PackageInfo.toIdentity(): ApkIdentity {
        val signers = (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else null) ?: signatures
        return ApkIdentity(
            packageName,
            PackageInfoCompat.getLongVersionCode(this),
            signers.orEmpty().mapTo(mutableSetOf(), ::fingerprint),
        )
    }

    private fun fingerprint(signature: Signature) =
        MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).toHex()
}

internal fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
