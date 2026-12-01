package com.br.cheatoverlay

import android.content.Context
import android.graphics.PointF
import java.io.File

object CalibStore {
    private const val P = "calib"
    private fun sp(c: Context) = c.getSharedPreferences(P, Context.MODE_PRIVATE)

    fun saveCorners(ctx: Context, corners: List<PointF>) {
        val s = sp(ctx).edit()
        corners.forEachIndexed { i, p -> s.putFloat("x$i", p.x).putFloat("y$i", p.y) }
        s.putBoolean("ready", true).apply()
    }

    fun loadCorners(ctx: Context): List<PointF>? {
        val s = sp(ctx)
        if (!s.getBoolean("ready", false)) return null
        return (0..3).map { PointF(s.getFloat("x$it", 0f), s.getFloat("y$it", 0f)) }
    }

    fun saveFlipped(ctx: Context, flipped: Boolean) = sp(ctx).edit().putBoolean("flipped", flipped).apply()
    fun isFlipped(ctx: Context) = sp(ctx).getBoolean("flipped", false)
    fun templateDir(ctx: Context): File = ctx.filesDir.apply { mkdirs() }
}
