package app.filmcatalog

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

object Gallery {
    fun recent(ctx: Context, screenshotsOnly: Boolean, skip: Set<String>, limit: Int, album: String = ""): List<Pair<String, Uri>> {
        val out = ArrayList<Pair<String, Uri>>()
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        var sel: String? = null
        var args: Array<String>? = null
        if (screenshotsOnly) {
            val col = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
            sel = "$col LIKE ?"
            args = arrayOf("%Screenshot%")
        }
        ctx.contentResolver.query(
            uri, arrayOf(MediaStore.Images.Media._ID, "bucket_display_name"), sel, args,
            MediaStore.Images.Media.DATE_ADDED + " DESC"
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val id = c.getLong(0)
                if (skip.contains(id.toString())) continue
                // сравниваем здесь, чтобы регистр русских букв не мешал
                if (album.isNotEmpty() && !c.getString(1).orEmpty().equals(album, ignoreCase = true)) continue
                out.add(id.toString() to ContentUris.withAppendedId(uri, id))
            }
        }
        return out
    }

    // Названия альбомов на телефоне, самые свежие первыми
    fun albums(ctx: Context): List<String> {
        val out = LinkedHashSet<String>()
        try {
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("bucket_display_name"), null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC"
            )?.use { c -> while (c.moveToNext() && out.size < 30) c.getString(0)?.let { out.add(it) } }
        } catch (e: Exception) {
        }
        return out.toList()
    }

    fun jpeg(ctx: Context, uri: Uri, maxSide: Int = 1280): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val sc = min(1f, maxSide.toFloat() / max(bmp.width, bmp.height))
        val scaled = if (sc < 1f)
            Bitmap.createScaledBitmap(bmp, (bmp.width * sc).toInt(), (bmp.height * sc).toInt(), true) else bmp
        val bos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, bos)
        return bos.toByteArray()
    }
}
