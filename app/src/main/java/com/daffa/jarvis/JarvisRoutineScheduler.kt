package com.daffa.jarvis

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

object JarvisRoutineScheduler {
    fun schedule(context: Context, action: JSONObject): String {
        val time = action.optString("datetime").trim()
        require(time.isNotBlank()) { "Waktu tugas belum ditentukan." }
        val trigger = try {
            OffsetDateTime.parse(time).toInstant().toEpochMilli()
        } catch (_: Exception) {
            LocalDateTime.parse(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        require(trigger > System.currentTimeMillis() + 5_000L) { "Waktu tugas harus di masa depan." }
        val tasks = action.optJSONArray("tasks") ?: JSONArray()
        require(tasks.length() > 0) { "Rangkaian tugas kosong." }
        val label = action.optString("label").ifBlank { "Tugas Jarvis" }.take(80)
        val id = (trigger xor (trigger ushr 32)).toInt() and 0x7fffffff
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val alarmIntent = Intent(context, JarvisRoutineReceiver::class.java).apply {
            putExtra(JarvisRoutineReceiver.EXTRA_LABEL, label)
            putExtra(JarvisRoutineReceiver.EXTRA_TASKS, tasks.toString())
            putExtra(JarvisRoutineReceiver.EXTRA_ID, id)
        }
        val operation = PendingIntent.getBroadcast(context, id, alarmIntent, flags)
        val show = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java), flags
        )
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) {
            throw SecurityException("Izin alarm presisi belum diberikan.")
        }
        manager.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, show), operation)
        return label
    }
}

class JarvisRoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "Tugas Jarvis" }
        val tasks = try { JSONArray(intent.getStringExtra(EXTRA_TASKS).orEmpty()) } catch (_: Exception) { JSONArray() }
        var query = ""
        var appName = ""
        for (i in 0 until tasks.length()) {
            val task = tasks.optJSONObject(i) ?: continue
            when (task.optString("type").lowercase()) {
                "youtube_search" -> query = task.optString("query").trim()
                "open_app" -> appName = task.optString("app").trim()
                "set_volume" -> {
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val stream = when (task.optString("stream", "music").lowercase()) {
                        "alarm" -> AudioManager.STREAM_ALARM
                        "ring", "ringtone" -> AudioManager.STREAM_RING
                        else -> AudioManager.STREAM_MUSIC
                    }
                    val max = audio.getStreamMaxVolume(stream)
                    val pct = task.optInt("percent", 100).coerceIn(0, 100)
                    audio.setStreamVolume(stream, (max * pct / 100f).toInt().coerceIn(0, max), 0)
                }
            }
        }
        notifyAlarm(context, label, query, appName, intent.getIntExtra(EXTRA_ID, 7401))
    }

    private fun notifyAlarm(context: Context, label: String, query: String, appName: String, id: Int) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Jarvis scheduled tasks", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alarm notifications for scheduled Jarvis routines"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 250, 500)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
            }
            manager.createNotificationChannel(channel)
        }
        val launch = if (query.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))).apply {
                if (context.packageManager.getLaunchIntentForPackage("com.google.android.youtube") != null) {
                    setPackage("com.google.android.youtube")
                }
            }
        } else if (appName.isNotBlank()) {
            val pkg = context.packageManager.getInstalledApplications(0).firstOrNull {
                context.packageManager.getApplicationLabel(it).toString().equals(appName, true) ||
                    it.packageName.equals(appName, true)
            }?.packageName
            pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
                ?: Intent(context, MainActivity::class.java)
        } else Intent(context, MainActivity::class.java)

        val content = PendingIntent.getActivity(
            context, id, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val description = when {
            query.isNotBlank() -> "Ketuk untuk membuka YouTube: " + query
            appName.isNotBlank() -> "Ketuk untuk membuka " + appName
            else -> "Tugas terjadwal Jarvis dimulai."
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL)
            else @Suppress("DEPRECATION") Notification.Builder(context)
        val notification = builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label).setContentText(description)
            .setCategory(Notification.CATEGORY_ALARM).setPriority(Notification.PRIORITY_MAX)
            .setAutoCancel(true).setContentIntent(content).build()
        val allowed = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) manager.notify(id, notification)
    }

    companion object {
        const val EXTRA_LABEL = "jarvis_routine_label"
        const val EXTRA_TASKS = "jarvis_routine_tasks"
        const val EXTRA_ID = "jarvis_routine_id"
        private const val CHANNEL = "jarvis_scheduled_routines"
    }
}
