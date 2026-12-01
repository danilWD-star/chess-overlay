package com.br.cheatoverlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF

class BoardReader(private val ctx: Context) {

    private val recognizer = PieceRecognizer(ctx)
    private val SIZE = 512

    fun analyze(screen: Bitmap, flipped: Boolean): String? {
        val corners = CalibStore.loadCorners(ctx) ?: return null
        val warped = warp(screen, corners, SIZE)
        val raw = recognizer.readBoard(warped, SIZE / 8)
        val board = if (!flipped) raw else Array(8) { r -> Array(8) { c -> raw[7 - r][7 - c] } }
        val sb = StringBuilder()
        for (r in 0..7) {
            var empty = 0
            for (c in 0..7) {
                val p = board[r][c]
                if (p == "empty") empty++
                else {
                    if (empty > 0) { sb.append(empty); empty = 0 }
                    sb.append(fenChar(p))
                }
            }
            if (empty > 0) sb.append(empty)
            if (r < 7) sb.append('/')
        }
        return sb.toString()
    }

    private fun fenChar(p: String): Char {
        val type = p[1]
        return if (p[0] == 'w') type else type.lowercaseChar()
    }

    private fun warp(src: Bitmap, corners: List<PointF>, size: Int): Bitmap {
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
}
