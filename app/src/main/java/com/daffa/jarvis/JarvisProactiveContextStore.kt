package com.daffa.jarvis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Opt-in foreground-app awareness. It stores app labels and timestamps only,
 * never screen text, keystrokes, or notification contents.
 */
object JarvisProactiveContextStore {
    private const val PREFS = "jarvis_proactive_context"
    private const val ENABLED = "enabled"
    private const val GOAL = "active_goal"
    private const val EVENTS = "app_events"
    private const val MAX_EVENTS = 20

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(ENABLED, enabled).apply()
    }

    fun activeGoal(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(GOAL, "").orEmpty()

    fun setActiveGoal(context: Context, goal: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(GOAL, goal.trim().take(500)).apply()
    }

    @Synchronized
    fun recordForegroundApp(context: Context, packageName: String) {
        if (!isEnabled(context) || packageName.isBlank() || packageName == context.packageName) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val events = try { JSONArray(prefs.getString(EVENTS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val previous = events.optJSONObject(events.length() - 1)?.optString("package").orEmpty()
        if (previous == packageName) return

        val label = try {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName.substringAfterLast('.')
        }
        events.put(
            JSONObject()
                .put("package", packageName.take(180))
                .put("label", label.take(100))
                .put("time", System.currentTimeMillis())
        )
        val trimmed = JSONArray()
        val start = (events.length() - MAX_EVENTS).coerceAtLeast(0)
        for (i in start until events.length()) trimmed.put(events.getJSONObject(i))
        prefs.edit().putString(EVENTS, trimmed.toString()).apply()
    }

    fun buildContext(context: Context): String {
        if (!isEnabled(context)) return ""
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val goal = prefs.getString(GOAL, "").orEmpty()
        val events = try { JSONArray(prefs.getString(EVENTS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val recentApps = buildList {
            for (i in 0 until events.length()) {
                val item = events.optJSONObject(i) ?: continue
                val label = item.optString("label").trim()
                if (label.isNotBlank()) add(label)
            }
        }.distinct().takeLast(10)
        if (goal.isBlank() && recentApps.isEmpty()) return ""
        return buildString {
            append("KONTEKS AKTIVITAS PERANGKAT (opt-in):\n")
            if (goal.isNotBlank()) append("Tujuan aktif yang ditulis pengguna: ").append(goal).append("\n")
            if (recentApps.isNotEmpty()) append("Aplikasi yang baru dibuka (urutan terakhir): ").append(recentApps.joinToString(" → ")).append("\n")
            append("Data ini hanya menunjukkan nama aplikasi dan urutannya, bukan isi layar. Jangan menganggapnya sebagai bukti bahwa pengguna melakukan tindakan tertentu.")
        }.take(1800)
    }

    fun status(context: Context): String {
        val goal = activeGoal(context)
        return when {
            !isEnabled(context) -> "PEMANTAUAN MATI • Tidak ada aplikasi yang dicatat."
            goal.isBlank() -> "PEMANTAUAN AKTIF • Pantauan aplikasi aktif, belum ada tujuan kerja."
            else -> "PEMANTAUAN AKTIF • Tujuan: $goal"
        }
    }
}
