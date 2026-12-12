package com.daffa.jarvis

import android.content.Context
import android.media.MediaPlayer
import java.io.File

class FishAudioEngine(context: Context) {
    private val appContext = context.applicationContext
    private var player: MediaPlayer? = null
    private var currentAudioFile: File? = null

    fun play(audio: ByteArray, onStatus: (String) -> Unit = {}) {
        stop()
        val file = File.createTempFile("jarvis-fish-", ".mp3", appContext.cacheDir)
        file.writeBytes(audio)
        currentAudioFile = file

        val nextPlayer = MediaPlayer()
        player = nextPlayer
        nextPlayer.setOnPreparedListener { mediaPlayer ->
            mediaPlayer.start()
            onStatus("Fish Audio sedang membacakan jawaban.")
        }
        nextPlayer.setOnCompletionListener {
            releasePlayer()
            onStatus("Selesai membacakan jawaban.")
        }
        nextPlayer.setOnErrorListener { _, what, extra ->
            releasePlayer()
            onStatus("Pemutaran Fish Audio gagal ($what/$extra).")
            true
        }
        try {
            nextPlayer.setDataSource(file.absolutePath)
            nextPlayer.prepareAsync()
            onStatus("Menyiapkan suara Fish Audio...")
        } catch (error: Exception) {
            releasePlayer()
            throw error
        }
    }

    fun stop() {
        try {
            player?.let {
                if (it.isPlaying) it.stop()
            }
        } catch (_: Exception) {
        }
        releasePlayer()
    }

    fun release() {
        stop()
    }

    private fun releasePlayer() {
        try {
            player?.reset()
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        currentAudioFile?.delete()
        currentAudioFile = null
    }
}
