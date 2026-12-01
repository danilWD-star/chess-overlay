package com.br.cheatoverlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.sqrt

class PieceRecognizer(ctx: Context) {

    companion object { const val GRID = 16 }

    private val templates = mutableMapOf<String, MutableList<FloatArray>>()
    private var emptyTpl: FloatArray? = null

    init {
        val dir = File(CalibStore.templateDir(ctx), "templates")
        dir.listFiles()?.forEach { f ->
            val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return@forEach
            val arr = bitmapToFloatGrid(bmp, GRID)
            when {
                f.name == "empty.png" -> emptyTpl = arr
                else -> {
                    val key = f.name.substringBefore("_")
                    templates.getOrPut(key) { mutableListOf() }.add(arr)
                }
            }
        }
    }

    fun readBoard(warped: Bitmap, cell: Int): Array<Array<String>> {
        val result = Array(8) { Array(8) { "empty" } }
        for (r in 0..7) for (c in 0..7) {
            val sq = Bitmap.createBitmap(warped, c * cell, r * cell, cell, cell)
            result[r][c] = classify(sq)
        }
        return result
    }

    private fun classify(sq: Bitmap): String {
        val probe = bitmapToFloatGrid(sq, GRID)
        var bestName = "empty"
        var bestScore = 0.55f
        for ((name, tpls) in templates) {
            for (tpl in tpls) {
                val s = ncc(probe, tpl)
                if (s > bestScore) { bestScore = s; bestName = name }
            }
        }
        emptyTpl?.let {
            val s = ncc(probe, it)
            if (s > bestScore) return "empty"
        }
        return bestName
    }

    private fun bitmapToFloatGrid(bmp: Bitmap, size: Int): FloatArray {
        val scaled = Bitmap.createScaledBitmap(bmp, size, size, true)
        val px = IntArray(size * size)
        scaled.getPixels(px, 0, size, 0, 0, size, size)
        return FloatArray(size * size) { i ->
            val p = px[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            0.299f * r + 0.587f * g + 0.114f * b
        }
    }

    private fun ncc(a: FloatArray, b: FloatArray): Float {
        val n = a.size
        var sumA = 0f; var sumB = 0f
        for (i in 0 until n) { sumA += a[i]; sumB += b[i] }
        val meanA = sumA / n; val meanB = sumB / n
        var num = 0f; var da = 0f; var db = 0f
        for (i in 0 until n) {
            val x = a[i] - meanA; val y = b[i] - meanB
            num += x * y; da += x * x; db += y * y
        }
        return if (da > 0f && db > 0f) num / sqrt(da * db) else 0f
    }
}
