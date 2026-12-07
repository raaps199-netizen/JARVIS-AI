package com.daffa.jarvis

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class JarvisChatMessage(
    val role: String,
    val content: String
)

data class JarvisAiConfig(
    val endpoint: String,
    val accessToken: String
)

data class JarvisAiResult(
    val reply: String,
    val actionType: String,
    val actionQuery: String
)

class AiEngine(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "jarvis_ai_settings",
        Context.MODE_PRIVATE
    )
    private val secretStore = AiSecretStore(context.applicationContext)

    fun saveConfig(endpoint: String, accessToken: String) {
        val normalized = endpoint.trim().trimEnd('/')
        val uri = Uri.parse(normalized)
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) {
            throw IllegalArgumentException("Backend URL harus berupa URL HTTPS yang valid.")
        }
        if (accessToken.isNotBlank()) {
            secretStore.save(accessToken)
        }
        if (secretStore.load().isNullOrBlank()) {
            throw IllegalArgumentException("Access token backend belum diisi.")
        }
        preferences.edit().putString("backend_url", normalized).apply()
    }

    fun loadConfig(): JarvisAiConfig? {
        val endpoint = preferences.getString("backend_url", null)?.trim()
        val token = secretStore.load()
        if (endpoint.isNullOrBlank() || token.isNullOrBlank()) return null
        return JarvisAiConfig(endpoint, token)
    }

    fun ask(
        message: String,
        history: List<JarvisChatMessage>,
        deviceContext: String
    ): JarvisAiResult {
        val config = loadConfig()
            ?: throw IllegalStateException("Koneksi AI belum dikonfigurasi.")

        val historyJson = JSONArray()
        history.takeLast(12).forEach { item ->
            val role = if (item.role == "assistant") "assistant" else "user"
            historyJson.put(
                JSONObject()
                    .put("role", role)
                    .put("content", item.content.take(1000))
            )
        }

        val body = JSONObject()
            .put("message", message.take(1500))
            .put("history", historyJson)
            .put("deviceContext", deviceContext.take(1000))

        val connection = (URL(config.endpoint + "/api/chat").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 45000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer " + config.accessToken)

            connection.outputStream.use { output ->
                output.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val statusCode = connection.responseCode
            val responseText = (if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            })?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            val response = try {
                JSONObject(responseText)
            } catch (_: Exception) {
                throw IOException("Backend mengirim respons yang tidak valid (HTTP $statusCode).")
            }

            if (statusCode !in 200..299) {
                val reason = response.optString("error", "HTTP $statusCode")
                throw IOException(reason.take(220))
            }

            val reply = response.optString("reply").trim()
            val action = response.optJSONObject("action")
            val actionType = action?.optString("type", "none") ?: "none"
            val actionQuery = action?.optString("query", "")?.trim().orEmpty()

            if (reply.isBlank()) throw IOException("AI mengirim jawaban kosong.")

            val safeAction = when (actionType) {
                "open_app" -> if (actionQuery.isNotBlank()) "open_app" else "none"
                "device_overview" -> "device_overview"
                else -> "none"
            }

            return JarvisAiResult(
                reply = reply.take(1200),
                actionType = safeAction,
                actionQuery = actionQuery.take(80)
            )
        } finally {
            connection.disconnect()
        }
    }
}
