package com.example.longintervalcamera.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import com.example.longintervalcamera.storage.StoredFile
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max

/** Loads scaled, upright photos off the main thread. Call [close] when the screen goes away. */
class ImageLoader(private val context: Context) {
    private val executor = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun cached(file: StoredFile): Bitmap? = cache.get(file.file.path)

    /** [wanted] is checked just before loading, so requests that were scrolled past cost nothing. */
    fun thumbnail(
        file: StoredFile,
        sizePx: Int,
        wanted: () -> Boolean = { true },
        onLoaded: (Bitmap?) -> Unit
    ) = run(
        work = {
            val uri = file.uri
            val bitmap = if (!wanted()) {
                null
            } else if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null) }.getOrNull()
            } else {
                decode(file.file, sizePx)
            }
            bitmap?.also { cache.put(file.file.path, it) }
        },
        onDone = onLoaded
    )

    /** Runs [work] in the background. [onDone] is dropped once the loader is closed. */
    fun <T> run(work: () -> T, onDone: (T) -> Unit) {
        if (executor.isShutdown) return
        executor.execute {
            val result = work()
            main.post { if (!executor.isShutdown) onDone(result) }
        }
    }

    fun close() {
        executor.shutdown()
    }

    companion object {
        private const val CACHE_KB = 24 * 1024

        fun decode(file: File, maxPx: Int): Bitmap? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // ImageDecoder already applies the EXIF orientation.
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height, maxPx))
                }
            } else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, options)
                options.inSampleSize = sampleSize(options.outWidth, options.outHeight, maxPx)
                options.inJustDecodeBounds = false
                BitmapFactory.decodeFile(file.path, options)?.let { upright(it, file) }
            }
        }.getOrNull()

        private fun sampleSize(width: Int, height: Int, maxPx: Int): Int {
            var sample = 1
            while (max(width, height) / (sample * 2) >= maxPx) sample *= 2
            return sample
        }

        private fun upright(bitmap: Bitmap, file: File): Bitmap {
            val orientation = ExifInterface(file.path)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> return bitmap
            }
            val matrix = Matrix().apply { postRotate(degrees) }
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
    }
}
