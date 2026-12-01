package com.br.cheatoverlay

import android.content.Context

class FenTracker(ctx: Context) {
    private val sp = ctx.getSharedPreferences("fen", Context.MODE_PRIVATE)

    fun next(placement: String): String {
        val lastPlacement = sp.getString("last", null)
        var side = sp.getString("side", "w")!!
        if (lastPlacement != null && lastPlacement != placement) {
            side = if (side == "w") "b" else "w"
        }
        sp.edit().putString("last", placement).putString("side", side).apply()
        return "$placement $side ${castling(placement)} - 0 1"
    }

    fun reset() = sp.edit().clear().apply()

    private fun castling(placement: String): String {
        val board = parsePlacement(placement)
        fun at(r: Int, c: Int) = board.getOrNull(r)?.getOrNull(c) ?: ' '
        val rights = StringBuilder()
        if (at(7, 4) == 'K') {
            if (at(7, 7) == 'R') rights.append('K')
            if (at(7, 0) == 'R') rights.append('Q')
        }
        if (at(0, 4) == 'k') {
            if (at(0, 7) == 'r') rights.append('k')
            if (at(0, 0) == 'r') rights.append('q')
        }
        return if (rights.isEmpty()) "-" else rights.toString()
    }

    private fun parsePlacement(s: String): Array<CharArray> {
        val rows = s.split('/')
        return Array(8) { r ->
            val out = CharArray(8) { ' ' }
            var i = 0
            for (ch in rows[r]) {
                if (ch.isDigit()) i += ch.digitToInt() else out[i++] = ch
            }
            out
        }
    }
}
