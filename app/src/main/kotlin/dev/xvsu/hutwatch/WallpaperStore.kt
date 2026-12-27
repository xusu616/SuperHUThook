package dev.xvsu.hutwatch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal const val WALLPAPER = "hut_wallpaper"
internal const val WALLPAPER_OPACITY = "hut_wallpaper_opacity"
internal const val DEFAULT_OPACITY = 70
internal const val WALLPAPER_NIGHT_SCRIM = "hut_wallpaper_night_scrim"
internal const val DEFAULT_NIGHT_SCRIM = 35

internal fun Context.notifySettingsChanged() =
    contentResolver.notifyChange(stateUri.buildUpon().appendPath("settings").build(), null)

internal fun wallpaperUri(name: String): Uri = stateUri.buildUpon().appendPath("wallpaper").appendPath(name).build()
internal fun Context.wallpaperDirectory() = File(filesDir, "wallpapers")

internal object WallpaperStore {
    private val worker = Executors.newSingleThreadExecutor()

    fun replace(context: Context, source: Uri?) {
        val app = context.applicationContext
        worker.execute {
            val prefs = app.modulePreferences()
            val previous = prefs.getString(WALLPAPER, null)
            val dir = app.wallpaperDirectory()
            var pending: File? = null
            try {
                if (source != null) {
                    val input = ImageDecoder.createSource(app.contentResolver, source)
                    val bitmap = ImageDecoder.decodeBitmap(input) { decoder, info, _ ->
                        val size = info.size
                        val scale = 2048.0 / maxOf(size.width, size.height)
                        if (scale < 1) decoder.setTargetSize((size.width * scale).roundToInt().coerceAtLeast(1),
                            (size.height * scale).roundToInt().coerceAtLeast(1))
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    try {
                        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("wallpaper directory")
                        val file = File.createTempFile("image-", ".png", dir)
                        pending = file
                        file.outputStream().use {
                            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("image write")
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
                if (!prefs.edit().putString(WALLPAPER, pending?.name).commit()) throw IOException("preferences")
                pending = null
                app.notifySettingsChanged()
                if (previous != null) File(dir, previous).delete()
            } catch (_: IOException) {
                showImportError(app)
            } catch (_: SecurityException) {
                showImportError(app)
            } finally {
                pending?.delete()
            }
        }
    }

    private fun showImportError(context: Context) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, "背景图片未能保存，请重新选择可读取的图片", Toast.LENGTH_LONG).show()
        }
    }
}
