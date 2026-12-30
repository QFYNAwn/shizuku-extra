package moe.shizuku.manager.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.media.ExifInterface
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import androidx.core.graphics.ColorUtils
import rikka.core.util.ResourceUtils
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ThemeBackground {

    private const val FILE_NAME = "theme_background.jpg"
    private const val MAX_TARGET_DIMENSION = 3200

    private val cacheLock = Any()

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    private var cachedSignature: String? = null

    fun hasBackground(context: Context): Boolean {
        val file = getFile(context)
        return file.isFile && file.length() > 0L
    }

    fun getFile(context: Context): File {
        return File(context.filesDir, FILE_NAME)
    }

    fun signature(context: Context): String {
        val file = getFile(context)
        return if (file.isFile) "${file.length()}:${file.lastModified()}" else "none"
    }

    @Synchronized
    fun getBitmap(context: Context): Bitmap? {
        val file = getFile(context)
        if (!file.isFile) return null

        val signature = "${file.length()}:${file.lastModified()}"
        synchronized(cacheLock) {
            if (cachedSignature == signature) {
                return cachedBitmap
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            cachedSignature = signature
            cachedBitmap = decoded
            return decoded
        }
    }

    fun clearCache() {
        synchronized(cacheLock) {
            cachedSignature = null
            cachedBitmap = null
        }
    }

    fun delete(context: Context): Boolean {
        val file = getFile(context)
        val temp = File(file.parentFile, "${file.name}.tmp")
        val deleted = !file.exists() || file.delete()
        temp.delete()
        clearCache()
        return deleted
    }

    fun applyWindowBackground(activity: Activity) {
        val bitmap = getBitmap(activity) ?: return
        val image = BitmapDrawable(activity.resources, bitmap).apply {
            gravity = Gravity.CENTER_CROP
            setFilterBitmap(true)
        }
        val night = ResourceUtils.isNightMode(activity.resources.configuration)
        val scrim = ColorDrawable(windowScrimColor(activity, night))
        activity.window?.setBackgroundDrawable(LayerDrawable(arrayOf<Drawable>(image, scrim)))
    }

    private fun windowScrimColor(context: Context, night: Boolean): Int {
        val base = themeBackgroundColor(context, night)
        val alpha = if (night) 0.72f else 0.60f
        return ColorUtils.setAlphaComponent(base, (alpha * 255f).roundToInt())
    }

    private fun themeBackgroundColor(context: Context, night: Boolean): Int {
        val value = TypedValue()
        val resolved = context.theme.resolveAttribute(
            android.R.attr.colorBackground,
            value,
            true
        )
        if (resolved
            && value.type >= TypedValue.TYPE_FIRST_COLOR_INT
            && value.type <= TypedValue.TYPE_LAST_COLOR_INT
        ) {
            return value.data
        }
        return if (night) Color.BLACK else Color.WHITE
    }

    /**
     * Copies and downscales a picked image into private app storage as JPEG.
     */
    fun importImage(context: Context, uri: Uri): Boolean {
        return try {
            val targetMax = targetMaxDimension(context)
            val bounds = readBounds(context, uri) ?: return false
            val orientation = readOrientation(context, uri)

            val maxSource = max(bounds.first, bounds.second)
            var sample = 1
            while (maxSource / sample > targetMax * 2) {
                sample *= 2
            }

            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return false

            var working = decoded
            try {
                val oriented = applyOrientation(decoded, orientation)
                if (oriented !== decoded) {
                    decoded.recycle()
                    working = oriented
                }

                val maxWorking = max(working.width, working.height)
                if (maxWorking > targetMax) {
                    val scale = targetMax.toFloat() / maxWorking
                    val targetWidth = max(1, (working.width * scale).roundToInt())
                    val targetHeight = max(1, (working.height * scale).roundToInt())
                    val scaled = Bitmap.createScaledBitmap(
                        working,
                        targetWidth,
                        targetHeight,
                        true
                    )
                    if (scaled !== working) {
                        working.recycle()
                        working = scaled
                    }
                }

                val dest = getFile(context)
                val temp = File(dest.parentFile, "${dest.name}.tmp")
                val saved = temp.outputStream().use { out ->
                    working.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                if (!saved) {
                    temp.delete()
                    return false
                }

                var moved = temp.renameTo(dest)
                if (!moved) {
                    if (dest.exists()) {
                        dest.delete()
                    }
                    moved = temp.renameTo(dest)
                }
                if (!moved) {
                    temp.delete()
                    return false
                }

                clearCache()
                true
            } finally {
                if (!working.isRecycled) {
                    working.recycle()
                }
            }
        } catch (_: OutOfMemoryError) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun targetMaxDimension(context: Context): Int {
        val metrics = context.resources.displayMetrics
        val screenMax = max(metrics.widthPixels, metrics.heightPixels)
        return min(max(screenMax, 1080), MAX_TARGET_DIMENSION)
    }

    private fun readBounds(context: Context, uri: Uri): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
            if (options.outWidth > 0 && options.outHeight > 0) {
                options.outWidth to options.outHeight
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true
        )
    }
}
