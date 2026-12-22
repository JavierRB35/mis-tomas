package es.jrb.mistomas.pantallas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max

object Imagenes {
    /** Lee una foto reducida a [lado] píxeles y ya girada como se hizo. */
    fun leer(c: Context, uri: Uri, lado: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = max(info.size.width, info.size.height).toFloat() / lado
            if (k > 1) d.setTargetSize((info.size.width / k).toInt().coerceAtLeast(1), (info.size.height / k).toInt().coerceAtLeast(1))
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = (max(o.outWidth, o.outHeight) / lado).coerceAtLeast(1)
        o.inJustDecodeBounds = false
        val mapa = c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }!!
        val giro = c.contentResolver.openInputStream(uri)!!.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
        }
        return if (giro == 0f) mapa else Bitmap.createBitmap(mapa, 0, 0, mapa.width, mapa.height, Matrix().apply { postRotate(giro) }, true)
    }
}
