package com.br.cheatoverlay

import android.content.Context
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File

class StockfishEngine(private val ctx: Context) {

    private var process: Process? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null
    private val lock = Any()

    fun ensure() {
        if (process?.isAlive == true) return
        val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        val name = when {
            abi.contains("arm64") -> "stockfish-arm64"
            abi.contains("armeabi") -> "stockfish-arm7"
            abi.contains("x86_64") -> "stockfish-x64"
            else -> "stockfish-arm64"
        }
        val bin = File(ctx.filesDir, "sf").apply {
            if (!exists()) ctx.assets.open(name).use { i -> outputStream().use { i.copyTo(it) } }
            setExecutable(true)
        }
        process = ProcessBuilder(bin.absolutePath).redirectErrorStream(true).start()
        reader = process!!.inputStream.bufferedReader()
        writer = process!!.outputStream.bufferedWriter()
        send("uci"); readUntil("uciok")
        send("setoption name Threads value 2")
        send("setoption name Hash value 64")
        send("isready"); readUntil("readyok")
    }

    fun bestMove(fen: String, movetimeMs: Int = 1200): String = synchronized(lock) {
        ensure()
        send("ucinewgame")
        send("isready"); readUntil("readyok")
        send("position fen $fen")
        send("go movetime $movetimeMs")
        while (true) {
            val line = reader!!.readLine() ?: return ""
            if (line.startsWith("bestmove")) return line.split(" ")[1]
        }
        @Suppress("UNREACHABLE_CODE") ""
    }

    private fun send(s: String) { writer!!.write("$s\n"); writer!!.flush() }
    private fun readUntil(token: String) {
        while (true) {
            val l = reader!!.readLine() ?: return
            if (l.startsWith(token)) return
        }
    }

    fun shutdown() {
        try { send("quit") } catch (_: Exception) {}
        process?.destroy(); process = null
    }
}
