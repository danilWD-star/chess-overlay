package com.br.cheatoverlay

import android.content.*
import android.graphics.*
import android.os.Bundle
import android.os.IBinder
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream

class CalibrationActivity : AppCompatActivity() {

    private var service: ScreenCaptureService? = null
    private var bound = false
    private val binding = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, s: IBinder?) {
            service = (s as ScreenCaptureService.LocalBinder).getService(); bound = true
        }
        override fun onServiceDisconnected(name: ComponentName?) { bound = false }
    }

    private lateinit var preview: PreviewView
    private lateinit var hint: TextView
    private val corners = mutableListOf<PointF>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        preview = PreviewView(this)
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))

        hint = TextView(this).apply {
            text = "Открой шахматное приложение, выставь стартовую позицию. Жми 'Снять экран' и отметь 4 угла по часовой: ЛВ → ПВ → ПН → ЛН."
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC000000.toInt())
            setPadding(24, 24, 24, 24)
        }
        root.addView(hint, FrameLayout.LayoutParams(-1, -2).apply { gravity = Gravity.TOP })

        val btn = Button(this).apply { text = "Снять экран" }
        root.addView(btn, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = 60
        })
        btn.setOnClickListener { captureAndShow() }
        setContentView(root)

        bindService(Intent(this, ScreenCaptureService::class.java), binding, Context.BIND_AUTO_CREATE)
    }

    override fun onDestroy() { if (bound) unbindService(binding); super.onDestroy() }

    private fun captureAndShow() {
        val s = service ?: return
        s.captureOnce { bmp ->
            runOnUiThread {
                if (bmp == null) { hint.text = "Не удалось захватить"; return@runOnUiThread }
                preview.setImage(bmp)
                corners.clear()
                hint.text = "Отметь 4 угла: ЛВ → ПВ → ПН → ЛН"
            }
        }
    }

    private fun processCorners(bmp: Bitmap) {
        val SIZE = 512
        val warped = warpBitmap(bmp, corners, SIZE)
        val cell = SIZE / 8

        val bl = Bitmap.createBitmap(warped, 0, SIZE - cell, cell, cell)
        val px = IntArray(cell * cell)
        bl.getPixels(px, 0, cell, 0, 0, cell, cell)
        val mean = px.map {
            (((it shr 16) and 0xFF) + ((it shr 8) and 0xFF) + (it and 0xFF)) / 3
        }.average()
        val isFlipped = mean < 100.0

        val dir = File(CalibStore.templateDir(this), "templates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }

        val startMap = startPositionMap()
        for (r in 0..7) for (c in 0..7) {
            val piece = startMap[r][c]
            if (piece == "empty") continue
            val sq = Bitmap.createBitmap(warped, c * cell, r * cell, cell, cell)
            FileOutputStream(File(dir, "${piece}_${r}_${c}.png")).use {
                sq.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        val emptySq = Bitmap.createBitmap(warped, 3 * cell, 3 * cell, cell, cell)
        FileOutputStream(File(dir, "empty.png")).use {
            emptySq.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        CalibStore.saveCorners(this, corners.toList())
        CalibStore.saveFlipped(this, isFlipped)

        runOnUiThread {
            hint.text = "Готово. Ориентация: ${if (isFlipped) "за чёрных" else "за белых"}"
        }
    }

    private fun startPositionMap(): Array<Array<String>> = arrayOf(
        arrayOf("bR","bN","bB","bQ","bK","bB","bN","bR"),
        Array(8) { "bP" },
        Array(8) { "empty" }, Array(8) { "empty" },
        Array(8) { "empty" }, Array(8) { "empty" },
        Array(8) { "wP" },
        arrayOf("wR","wN","wB","wQ","wK","wB","wN","wR")
    )

    private fun warpBitmap(src: Bitmap, corners: List<PointF>, size: Int): Bitmap {
        val dst = arrayOf(
            PointF(0f, 0f), PointF(size.toFloat(), 0f),
            PointF(size.toFloat(), size.toFloat()), PointF(0f, size.toFloat())
        )
        val h = computeHomography(dst, corners.toTypedArray())
        val srcW = src.width; val srcH = src.height
        val srcPixels = IntArray(srcW * srcH)
        src.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
        val outPixels = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) {
            val denom = h[6] * x + h[7] * y + 1f
            val sx = ((h[0] * x + h[1] * y + h[2]) / denom).toInt().coerceIn(0, srcW - 1)
            val sy = ((h[3] * x + h[4] * y + h[5]) / denom).toInt().coerceIn(0, srcH - 1)
            outPixels[y * size + x] = srcPixels[sy * srcW + sx]
        }
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, size, 0, 0, size, size)
        return out
    }

    private fun computeHomography(src: Array<PointF>, dst: Array<PointF>): FloatArray {
        val A = Array(8) { DoubleArray(8) }
        val b = DoubleArray(8)
        for (i in 0..3) {
            val x = src[i].x.toDouble(); val y = src[i].y.toDouble()
            val xp = dst[i].x.toDouble(); val yp = dst[i].y.toDouble()
            A[i * 2] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -x * xp, -y * xp)
            b[i * 2] = xp
            A[i * 2 + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -x * yp, -y * yp)
            b[i * 2 + 1] = yp
        }
        val sol = solveLinear(A, b)
        return FloatArray(8) { sol[it].toFloat() }
    }

    private fun solveLinear(A: Array<DoubleArray>, b: DoubleArray): DoubleArray {
        val n = b.size
        val M = Array(n) { i -> A[i].copyOf() + b[i] }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n)
                if (kotlin.math.abs(M[r][col]) > kotlin.math.abs(M[pivot][col])) pivot = r
            val tmp = M[col]; M[col] = M[pivot]; M[pivot] = tmp
            val pv = M[col][col]
            if (kotlin.math.abs(pv) < 1e-10) continue
            for (r in 0 until n) {
                if (r == col) continue
                val f = M[r][col] / pv
                for (c in col..n) M[r][c] -= f * M[col][c]
            }
        }
        return DoubleArray(n) { if (M[it][it] == 0.0) 0.0 else M[it][n] / M[it][it] }
    }

    inner class PreviewView(ctx: Context) : View(ctx) {
        private var bmp: Bitmap? = null
        fun setImage(b: Bitmap) { bmp = b; invalidate() }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            bmp?.let {
                val scale = minOf(width.toFloat() / it.width, height.toFloat() / it.height)
                val dw = it.width * scale; val dh = it.height * scale
                val left = (width - dw) / 2f; val top = (height - dh) / 2f
                canvas.drawBitmap(it, null, RectF(left, top, left + dw, top + dh), null)
                val p = Paint().apply {
                    color = Color.GREEN; strokeWidth = 6f; style = Paint.Style.STROKE
                }
                for (c in corners) {
                    val x = left + c.x * scale; val y = top + c.y * scale
                    canvas.drawCircle(x, y, 18f, p)
                }
            }
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_DOWN) {
                val b = bmp ?: return true
                val scale = minOf(width.toFloat() / b.width, height.toFloat() / b.height)
                val left = (width - b.width * scale) / 2f
                val top = (height - b.height * scale) / 2f
                if (corners.size < 4) {
                    corners.add(PointF((e.x - left) / scale, (e.y - top) / scale))
                    if (corners.size == 4) processCorners(b)
                    invalidate()
                }
            }
            return true
        }
    }
}
