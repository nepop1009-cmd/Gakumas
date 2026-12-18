package com.gakumas.hifoverlay

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * Safe, OS-standard screen frame grabber using Android MediaProjection + VirtualDisplay + ImageReader.
 * Performs ZERO game-client hooking or memory modification.
 */
class ScreenCaptureManager(private val context: Context) {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var width: Int = 720
    private var height: Int = 1280
    private var densityDpi: Int = DisplayMetrics.DENSITY_HIGH

    val isReady: Boolean
        get() = mediaProjection != null && imageReader != null

    fun initialize(resultCode: Int, data: Intent): Boolean {
        release()
        return try {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(resultCode, data) ?: return false

            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            // Scale down to keep OCR fast & low-memory
            val scale = 0.5f
            width = (metrics.widthPixels * scale).toInt().coerceAtLeast(360)
            height = (metrics.heightPixels * scale).toInt().coerceAtLeast(640)
            densityDpi = metrics.densityDpi

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            val display = projection.createVirtualDisplay(
                "GakumasHifOcrDisplay",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )

            mediaProjection = projection
            imageReader = reader
            virtualDisplay = display
            true
        } catch (e: Exception) {
            release()
            false
        }
    }

    /**
     * Captures the latest screen frame on demand (or low-frequency interval).
     */
    fun captureFrame(callback: (Bitmap?) -> Unit) {
        val reader = imageReader
        if (reader == null) {
            callback(null)
            return
        }

        mainHandler.post {
            var image = try {
                reader.acquireLatestImage()
            } catch (e: Exception) {
                null
            }

            if (image == null) {
                callback(null)
                return@post
            }

            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * image.width

                val paddedBitmap = Bitmap.createBitmap(
                    image.width + rowPadding / pixelStride,
                    image.height,
                    Bitmap.Config.ARGB_8888
                )
                paddedBitmap.copyPixelsFromBuffer(buffer)

                val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, image.width, image.height)
                if (cropped != paddedBitmap) {
                    paddedBitmap.recycle()
                }
                callback(cropped)
            } catch (e: Exception) {
                callback(null)
            } finally {
                image.close()
                image = null
            }
        }
    }

    fun release() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null

        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }
}
