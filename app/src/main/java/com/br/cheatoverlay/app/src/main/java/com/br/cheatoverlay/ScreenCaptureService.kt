package com.br.cheatoverlay

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import androidx.core.app.NotificationCompat

class ScreenCaptureService : Service() {

    companion object {
        const val ACTION_START = "cap.start"
        const val ACTION_STOP  = "cap.stop"
        const val EXTRA_RESULT = "cap.result"
        const val EXTRA_DATA   = "cap.data"
        const val CHAN = "chess-overlay"
        const val NOTIF = 42
    }

    inner class LocalBinder : Binder() { fun getService() = this@ScreenCaptureService }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null

    override fun onBind(intent: Intent?): IBinder = LocalBinder()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val rc = intent.getIntExtra(EXTRA_RESULT, 0)
                val data = intent.getParcelableExtra<Intent>(EXTRA_DATA) ?: return START_NOT_STICKY
                startProjection(rc, data)
            }
            ACTION_STOP -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startProjection(rc: Int, data: Intent) {
        val mgr = getSystemService(NotificationManager::class.java)
        if (mgr.getNotificationChannel(CHAN) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(CHAN, "ChessOverlay", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = NotificationCompat.Builder(this, CHAN)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("ChessOverlay")
            .setContentText("Захват экрана активен")
            .build()

        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection = mpm.getMediaProjection(rc, data) ?: run { stopSelf(); return }

        startForeground(NOTIF, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { cleanup(); stopSelf() }
        }, Handler(Looper.getMainLooper()))

        val dm = resources.displayMetrics
        val w = dm.widthPixels; val h = dm.heightPixels; val dpi = dm.densityDpi
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        display = projection?.createVirtualDisplay(
            "chess-cap", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, null
        )
    }

    fun captureOnce(cb: (Bitmap?) -> Unit) {
        val r = reader ?: return cb(null)
        r.setOnImageAvailableListener({ rd ->
            val img = try { rd.acquireLatestImage() } catch (e: Exception) { null }
            if (img == null) return@setOnImageAvailableListener
            try {
                val plane = img.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * img.width
                val bmp = Bitmap.createBitmap(
                    img.width + rowPadding / pixelStride, img.height, Bitmap.Config.ARGB_8888
                )
                bmp.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(bmp, 0, 0, img.width, img.height)
                Handler(Looper.getMainLooper()).post { cb(cropped) }
            } finally { img.close() }
        }, Handler(Looper.getMainLooper()))
    }

    override fun onDestroy() { cleanup(); super.onDestroy() }
    private fun cleanup() {
        try { display?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        display = null; reader = null; projection = null
    }
}
