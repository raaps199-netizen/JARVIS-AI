package com.daffa.jarvis

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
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
        val show = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java), flags)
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
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "Alarm Jarvis" }
        val tasks = try {
            JSONArray(intent.getStringExtra(EXTRA_TASKS).orEmpty())
        } catch (_: Exception) {
            JSONArray()
        }
        var query = ""
        var videoUrl = ""
        var appName = ""
        var hasMediaVolume = false

        for (i in 0 until tasks.length()) {
            val task = tasks.optJSONObject(i) ?: continue
            when (task.optString("type").lowercase()) {
                "youtube_search" -> query = task.optString("query").trim()
                "youtube_video", "youtube_open" -> {
                    videoUrl = validateYoutubeUrl(task.optString("url").trim()).orEmpty()
                }
                "open_app" -> appName = task.optString("app").trim()
                "set_volume" -> {
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val streamName = task.optString("stream", "music").lowercase()
                    val stream = when (streamName) {
                        "alarm" -> AudioManager.STREAM_ALARM
                        "ring", "ringtone" -> AudioManager.STREAM_RING
                        else -> AudioManager.STREAM_MUSIC
                    }
                    if (stream == AudioManager.STREAM_MUSIC) hasMediaVolume = true
                    val max = audio.getStreamMaxVolume(stream)
                    val pct = task.optInt("percent", 100).coerceIn(0, 100)
                    audio.setStreamVolume(stream, (max * pct / 100f).toInt().coerceIn(0, max), 0)
                }
            }
        }

        if (videoUrl.isNotBlank() && !hasMediaVolume) {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        }
        val searchUrl = if (query.isNotBlank()) {
            "https://www.youtube.com/results?search_query=" + Uri.encode(query)
        } else ""
        val destination = videoUrl.ifBlank { searchUrl }
        notifyAlarm(context, label, destination, appName, intent.getIntExtra(EXTRA_ID, 7401))
    }

    private fun validateYoutubeUrl(raw: String): String? {
        if (raw.isBlank()) return null
        return try {
            val uri = Uri.parse(raw)
            val host = uri.host?.lowercase().orEmpty()
            val validHost = host == "youtube.com" || host == "www.youtube.com" ||
                host == "m.youtube.com" || host == "youtu.be"
            if (uri.scheme.equals("https", true) && validHost) uri.toString() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun notifyAlarm(context: Context, label: String, destination: String, appName: String, id: Int) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL,
                "Jarvis alarm routines",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full-screen alarms for scheduled Jarvis routines"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 250, 500)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val alarmUi = Intent(context, JarvisAlarmActivity::class.java).apply {
            putExtra(JarvisAlarmActivity.EXTRA_LABEL, label)
            putExtra(JarvisAlarmActivity.EXTRA_DESTINATION, destination)
            putExtra(JarvisAlarmActivity.EXTRA_APP_NAME, appName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val fullScreen = PendingIntent.getActivity(
            context, id, alarmUi,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val description = when {
            destination.contains("youtube.com/watch") || destination.contains("youtu.be/") ||
                destination.contains("youtube.com/shorts") -> "Mencoba memutar video YouTube."
            destination.isNotBlank() -> "Membuka YouTube."
            appName.isNotBlank() -> "Membuka $appName."
            else -> "Rutinitas alarm Jarvis dimulai."
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL)
            else @Suppress("DEPRECATION") Notification.Builder(context)
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label)
            .setContentText(description)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setPriority(Notification.PRIORITY_MAX)
            .setAutoCancel(false)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .build()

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

class JarvisAlarmActivity : Activity() {
    private var destination: String = ""
    private var appName: String = ""
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wakeDisplayOverKeyguard()
        destination = intent.getStringExtra(EXTRA_DESTINATION).orEmpty()
        appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty()
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "Alarm Jarvis" }
        showAlarmFallback(label, "Menyalakan layar dan menyiapkan video...")
        if (savedInstanceState == null) {
            window.decorView.post { launchDestination() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        destination = intent.getStringExtra(EXTRA_DESTINATION).orEmpty()
        appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty()
        launchDestination()
    }

    private fun wakeDisplayOverKeyguard() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun showAlarmFallback(label: String, message: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.rgb(15, 23, 36))
        }
        root.addView(TextView(this).apply {
            text = label
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        statusText = TextView(this).apply {
            text = message
            textSize = 16f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }
        root.addView(statusText)
        root.addView(Button(this).apply {
            text = "Coba buka video lagi"
            isAllCaps = false
            setOnClickListener { launchDestination() }
        })
        setContentView(root)
    }

    private fun launchDestination() {
        val target = try {
            when {
                destination.isNotBlank() -> {
                    val uri = Uri.parse(destination)
                    val target = Intent(Intent.ACTION_VIEW, uri)
                    val host = uri.host?.lowercase().orEmpty()
                    if (packageManager.getLaunchIntentForPackage(YOUTUBE_PACKAGE) != null &&
                        host in setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be")
                    ) {
                        target.setPackage(YOUTUBE_PACKAGE)
                    }
                    target
                }
                appName.isNotBlank() -> {
                    val app = packageManager.getInstalledApplications(0).firstOrNull {
                        packageManager.getApplicationLabel(it).toString().equals(appName, true) ||
                            it.packageName.equals(appName, true)
                    }
                    app?.let { packageManager.getLaunchIntentForPackage(it.packageName) }
                        ?: throw IllegalStateException("Aplikasi $appName tidak ditemukan.")
                }
                else -> throw IllegalStateException("Link video atau aplikasi belum tersimpan.")
            }
        } catch (error: Exception) {
            statusText.text = "Tidak bisa menyiapkan tujuan: ${error.message ?: "kesalahan tidak diketahui"}"
            return
        }

        try {
            if (target.resolveActivity(packageManager) == null) {
                statusText.text = "Tidak ada aplikasi yang bisa membuka tujuan ini."
                return
            }
            startActivity(target)
            finish()
        } catch (error: Exception) {
            statusText.text = "Android menahan pembukaan otomatis. Buka kunci HP bila diminta, lalu ketuk tombol di bawah. ${error.message ?: ""}"
        }
    }

    companion object {
        const val EXTRA_LABEL = "jarvis_alarm_label"
        const val EXTRA_DESTINATION = "jarvis_alarm_destination"
        const val EXTRA_APP_NAME = "jarvis_alarm_app_name"
        private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    }
}
