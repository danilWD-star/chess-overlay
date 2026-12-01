package com.br.cheatoverlay

import android.app.Service
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.*
import android.widget.FrameLayout

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private var bubbleView: View? = null
    private var highlightView: HighlightView? = null
    private var capture: ScreenCaptureService? = null
    private var bound = false

    private val binding = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) {
            capture = (b as ScreenCaptureService.LocalBinder).getService(); bound = true
        }
        override fun onServiceDisconnected(n: ComponentName?) { bound = false }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        bindService(Intent(this, ScreenCaptureService::class.java), binding, Context.BIND_AUTO_CREATE)
        addBubble()
        addHighlightLayer()
    }

    override fun onDestroy() {
        if (bound) unbindService(binding)
        bubbleView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        highlightView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }

    private fun addBubble() {
        val v = FrameLayout(this).apply {
            val g = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFFFC107.toInt())
            }
            background = g
            setOnTouchListener(DragListener())
            setOnClickListener { runAnalysis() }
        }
        val lp = WindowManager.LayoutParams(
            140, 140,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 40; y = 400 }
        wm.addView(v, lp)
        bubbleView = v
    }

    private fun addHighlightLayer() {
        val v = HighlightView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(v, lp)
        highlightView = v
    }

    private fun runAnalysis() {
        val cap = capture ?: return
        cap.captureOnce { bmp ->
            if (bmp == null) return@captureOnce
            Thread {
                try {
                    val flipped = CalibStore.isFlipped(this@OverlayService)
                    val boardReader = BoardReader(this@OverlayService)
                    val placement = boardReader.analyze(bmp, flipped) ?: return@Thread
                    val tracker = FenTracker(this@OverlayService)
                    val fen = tracker.next(placement)
                    val engine = StockfishEngine(this@OverlayService)
                    val move = engine.bestMove(fen, 1200)
                    engine.shutdown()
                    if (move.isNotBlank() && move.length >= 4) {
                        val from = move.substring(0, 2)
                        val to = move.substring(2, 4)
                        Handler(Looper.getMainLooper()).post {
                            highlightView?.show(from, to, flipped)
                        }
                    }
                } catch (e: Exception) { e.printStackTrace() }
            }.start()
        }
    }

    private inner class DragListener : View.OnTouchListener {
        private var x = 0; private var y = 0
        private var tx = 0f; private var ty = 0f
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    x = v.x.toInt(); y = v.y.toInt(); tx = e.rawX; ty = e.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    val lp = v.layoutParams as WindowManager.LayoutParams
                    lp.x = x + (e.rawX - tx).toInt()
                    lp.y = y + (e.rawY - ty).toInt()
                    wm.updateViewLayout(v, lp)
                }
            }
            return false
        }
    }

    inner class HighlightView(ctx: Context) : View(ctx) {
        private var fromSquare: String? = null
        private var toSquare: String? = null
        private var flipped = false

        fun show(from: String, to: String, flip: Boolean) {
            fromSquare = from; toSquare = to; flipped = flip; invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val corners = CalibStore.loadCorners(context) ?: return
            val f = fromSquare ?: return
            val t = toSquare ?: return
            val paint = Paint().apply {
                color = Color.argb(120, 0, 255, 0)
                style = Paint.Style.FILL
            }
            val border = Paint().apply {
                color = Color.GREEN
                style = Paint.Style.STROKE
                strokeWidth = 6f
            }
            drawSquare(canvas, f, corners, paint, border)
            drawSquare(canvas, t, corners, paint, border)
        }

        private fun drawSquare(canvas: Canvas, sq: String, c: List<PointF>, fill: Paint, stroke: Paint) {
            val file = sq[0] - 'a'
            val rank = sq[1] - '1'
            val col = if (flipped) 7 - file else file
            val row = if (flipped) rank else 7 - rank
            val f = col / 8f
            val r = row / 8f

            val top = lerp(c[0], c[1], f)
            val bottom = lerp(c[3], c[2], f)
            val left  = lerp(c[0], c[3], r)
            val right = lerp(c[1], c[2], r)

            val x1 = lerp(top, bottom, r).x
            val y1 = lerp(left, right, r).y
            val cellW = (lerp(c[1], c[2], r).x - lerp(c[0], c[3], r).x) / 8f
            val cellH = (lerp(c[3], c[2], f).y - lerp(c[0], c[1], f).y) / 8f

            val rect = RectF(x1, y1, x1 + cellW, y1 + cellH)
            canvas.drawRect(rect, fill)
            canvas.drawRect(rect, stroke)
        }

        private fun lerp(a: PointF, b: PointF, t: Float) =
            PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }
}
