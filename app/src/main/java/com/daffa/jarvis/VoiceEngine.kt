package com.daffa.jarvis

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceEngine(
    context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onInputStatus(message: String)
        fun onPartialResult(text: String)
        fun onFinalResult(text: String)
        fun onOutputStatus(message: String)
    }

    private val context = context
    private var recognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var listening = false
    private var closed = false

    init {
        listener.onOutputStatus("Menyiapkan suara Jarvis...")
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            if (closed) return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                val languageStatus = textToSpeech?.setLanguage(Locale("id", "ID"))
                    ?: TextToSpeech.ERROR
                ttsReady = languageStatus != TextToSpeech.LANG_MISSING_DATA &&
                    languageStatus != TextToSpeech.LANG_NOT_SUPPORTED &&
                    languageStatus != TextToSpeech.ERROR
                listener.onOutputStatus(
                    if (ttsReady) "Output suara Bahasa Indonesia siap."
                    else "Mesin TTS belum memiliki data suara Bahasa Indonesia."
                )
            } else {
                listener.onOutputStatus("Mesin text-to-speech tidak tersedia.")
            }
        }
    }

    fun startListening() {
        if (closed) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onInputStatus("Layanan pengenalan suara tidak tersedia di perangkat ini.")
            return
        }

        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(createRecognitionListener())
                }
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Silakan bicara kepada Jarvis")
            }

            listening = true
            listener.onInputStatus("Jarvis siap mendengarkan. Silakan bicara.")
            recognizer?.startListening(intent)
        } catch (error: Exception) {
            listening = false
            listener.onInputStatus(
                "Tidak dapat memulai pengenalan suara: ${error.message ?: error.javaClass.simpleName}"
            )
        }
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        listener.onInputStatus("Input suara dihentikan.")
    }

    fun speak(text: String) {
        if (closed) return
        val message = text.trim().take(1500)
        if (message.isBlank()) {
            listener.onOutputStatus("Belum ada teks untuk dibacakan.")
            return
        }
        if (!ttsReady) {
            listener.onOutputStatus("Output suara belum siap. Periksa ketersediaan suara Bahasa Indonesia.")
            return
        }

        val result = textToSpeech?.speak(
            message,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "jarvis-voice-output"
        ) ?: TextToSpeech.ERROR

        listener.onOutputStatus(
            if (result == TextToSpeech.ERROR) "Gagal memutar output suara."
            else "Jarvis sedang membacakan teks."
        )
    }

    fun stopSpeaking() {
        try {
            textToSpeech?.stop()
            listener.onOutputStatus("Output suara dihentikan.")
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        closed = true
        listening = false
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {
        }
        textToSpeech = null
        ttsReady = false
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!closed) listener.onInputStatus("Mendengarkan... bicara sekarang.")
        }

        override fun onBeginningOfSpeech() {
            if (!closed) listener.onInputStatus("Suara terdeteksi. Silakan lanjutkan.")
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (!closed) listener.onInputStatus("Ucapan diterima. Sedang memproses...")
        }

        override fun onError(error: Int) {
            listening = false
            if (!closed) listener.onInputStatus(errorMessage(error))
        }

        override fun onResults(results: Bundle?) {
            listening = false
            if (closed) return
            val spokenText = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()

            if (spokenText.isBlank()) {
                listener.onInputStatus("Tidak ada ucapan yang berhasil dikenali. Coba lagi.")
            } else {
                listener.onFinalResult(spokenText)
                listener.onInputStatus("Transkripsi selesai.")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (closed) return
            val partialText = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partialText.isNotBlank()) listener.onPartialResult(partialText)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun errorMessage(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Input audio bermasalah. Periksa mikrofon."
            SpeechRecognizer.ERROR_CLIENT -> "Input suara dibatalkan atau layanan dimulai ulang."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin mikrofon belum diberikan."
            SpeechRecognizer.ERROR_NETWORK -> "Jaringan bermasalah saat mengenali suara."
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Waktu koneksi pengenalan suara habis."
            SpeechRecognizer.ERROR_NO_MATCH -> "Ucapan belum dikenali. Coba bicara lebih jelas."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Layanan suara sedang sibuk. Coba lagi."
            SpeechRecognizer.ERROR_SERVER -> "Layanan pengenalan suara mengalami gangguan."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tidak ada ucapan yang terdeteksi."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Bahasa Indonesia tidak didukung layanan suara."
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Paket bahasa Indonesia belum tersedia."
            else -> "Pengenalan suara gagal (kode $error)."
        }
    }
}
