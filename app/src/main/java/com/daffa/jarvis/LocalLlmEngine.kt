package com.daffa.jarvis

import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class LocalLlmEngine(context: Context) {
    private val appContext = context.applicationContext
    private val modelDirectory = File(appContext.filesDir, "models")
    val modelFile = File(modelDirectory, "qwen2.5-0.5b-instruct-q4_k_m.gguf")
    private val legacyModelFile = File(modelDirectory, "qwen2.5-1.5b-instruct-q4_k_m.gguf")
    private val partialFile = File(modelDirectory, "${modelFile.name}.part")
    private var nativeReady = false

    val isModelDownloaded: Boolean
        get() = modelFile.exists() && modelFile.length() > 350_000_000L

    init {
        nativeReady = try {
            System.loadLibrary("jarvisllm")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    fun downloadModel(onProgress: (Long, Long) -> Unit): String? {
        if (isModelDownloaded) return null
        modelDirectory.mkdirs()

        val available = StatFs(appContext.filesDir.path).availableBytes
        if (available < 600_000_000L) {
            return "Ruang kosong kurang dari 600 MB. Kosongkan penyimpanan lalu coba lagi."
        }

        var connection: HttpURLConnection? = null
        return try {
            val existingBytes = if (partialFile.exists()) partialFile.length() else 0L
            connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Jarvis-Android/1.0")
                if (existingBytes > 0L) setRequestProperty("Range", "bytes=$existingBytes-")
            }

            val response = connection.responseCode
            if (response != HttpURLConnection.HTTP_OK && response != HttpURLConnection.HTTP_PARTIAL) {
                return "Server model mengembalikan HTTP $response."
            }

            val append = response == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            if (!append && partialFile.exists()) partialFile.delete()

            val responseLength = connection.contentLengthLong
            val totalLength = if (responseLength > 0L) {
                responseLength + if (append) existingBytes else 0L
            } else {
                -1L
            }
            var downloaded = if (append) existingBytes else 0L
            connection.inputStream.use { input ->
                FileOutputStream(partialFile, append).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var lastReported = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (downloaded - lastReported >= 4L * 1024L * 1024L) {
                            onProgress(downloaded, totalLength)
                            lastReported = downloaded
                        }
                    }
                    output.fd.sync()
                }
            }

            if (partialFile.length() < 350_000_000L ||
                (totalLength > 0L && partialFile.length() != totalLength)
            ) {
                return "Unduhan belum lengkap. Tekan unduh lagi untuk melanjutkan."
            }

            if (modelFile.exists()) modelFile.delete()
            if (!partialFile.renameTo(modelFile)) {
                return "Tidak bisa menyimpan file model ke penyimpanan aplikasi."
            }
            onProgress(modelFile.length(), modelFile.length())
            null
        } catch (error: Exception) {
            "Unduhan gagal: ${error.message ?: error.javaClass.simpleName}. Coba lagi dengan koneksi stabil."
        } finally {
            connection?.disconnect()
        }
    }

    fun loadModel(): String? {
        if (!nativeReady) return "Library AI native tidak tersedia di APK ini."
        if (!isModelDownloaded) return "File model belum tersedia atau ukurannya tidak lengkap."
        return try {
            val result = nativeLoadModel(modelFile.absolutePath, 4)
            if (result.isBlank()) {
                // Remove the previous 1.5B model only after the replacement loaded successfully.
                if (legacyModelFile.exists()) legacyModelFile.delete()
                null
            } else result
        } catch (error: Exception) {
            "Gagal memuat model: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    fun generate(prompt: String): String {
        if (!nativeReady) throw IllegalStateException("Library AI native tidak tersedia.")
        val result = nativeGenerate(prompt, 96)
        if (result.isBlank()) throw IllegalStateException("Model tidak menghasilkan teks.")
        return result.trim()
    }

    fun release() {
        if (nativeReady) {
            try {
                nativeRelease()
            } catch (_: Exception) {
                // Native memory is reclaimed by Android when the process exits.
            }
        }
    }

    private external fun nativeLoadModel(modelPath: String, threads: Int): String
    private external fun nativeGenerate(prompt: String, maxTokens: Int): String
    private external fun nativeRelease()

    companion object {
        private const val MODEL_URL =
            "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf?download=true"
    }
}
