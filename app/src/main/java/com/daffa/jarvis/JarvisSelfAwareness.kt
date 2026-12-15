package com.daffa.jarvis

import android.Manifest
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.speech.SpeechRecognizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import rikka.shizuku.Shizuku

/**
 * A factual, locally generated snapshot of Jarvis and the device services it can access.
 * It does not imply human-like consciousness and never reads message or screen contents.
 */
object JarvisSelfAwareness {
    fun buildProfile(context: Context): String {
        val app = context.applicationContext
        val notificationAccess = hasNotificationListenerAccess(app)
        val accessibilityEnabled = isAccessibilityEnabled(app)
        val microphoneGranted = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val notificationPermission = Build.VERSION.SDK_INT < 33 ||
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val cloudReady = CloudAiEngine(app).hasAccessKey
        val proactiveEnabled = JarvisProactiveContextStore.isEnabled(app)
        val memoryCount = JarvisMemoryStore.count(app)
        val archivedMessages = MessagingChatHistoryStore.messageCount(app)
        val digestEnabled = WhatsAppDigestStore.isEnabled(app)
        val pendingDigest = if (digestEnabled) WhatsAppDigestStore.pending(app).size else 0
        val autoReplyEnabled = MessagingReplyRuleStore.isEnabled(app)
        val autoReplyRules = MessagingReplyRuleStore.all(app).size
        val approvalEnabled = MessagingApprovalAssistantStore.isEnabled(app)
        val historyEnabled = MessagingChatHistoryStore.isEnabled(app)
        val relaxModeEnabled = SmartCallEscalationStore.isRelaxModeEnabled(app)
        val voiceRecognitionAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(app)
        } catch (_: Exception) {
            false
        }
        val fishAutoRead = app.getSharedPreferences("jarvis_voice", Context.MODE_PRIVATE)
            .getBoolean("fish_auto_read", false)
        val shizukuStatus = readShizukuStatus()
        val battery = readBattery(app)
        val memory = readMemory(app)
        val storage = readStorage()
        val version = readAppVersion(app)
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault())
            .format(Date())

        return buildString {
            appendLine("PROFIL OPERASIONAL JARVIS")
            appendLine("Snapshot lokal: " + timestamp)
            appendLine("Identitas: aplikasi Jarvis, paket " + app.packageName + ", versi " + version)
            appendLine("Perangkat: " + Build.MANUFACTURER + " " + Build.MODEL +
                "; Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")")
            appendLine("Kondisi perangkat: baterai " + battery +
                "; RAM tersedia " + memory + "; penyimpanan tersedia " + storage)
            appendLine()
            appendLine("KEMAMPUAN DAN STATUS")
            appendLine("- AI cloud: " + (if (cloudReady) "access key tersimpan; siap mengirim permintaan ke Worker." else "belum siap; Worker access key belum disimpan."))
            appendLine("- Perintah lokal: membuka aplikasi yang memiliki launcher, membaca info perangkat, menyiapkan draft kalender, dan menyimpan catatan.")
            appendLine("- Memori: " + memoryCount + " catatan/referensi tersimpan. Lampiran adalah referensi file; isi media belum dianalisis otomatis.")
            appendLine("- Kontrol layar: Aksesibilitas " + onOff(accessibilityEnabled) +
                "; baca teks, scroll, kembali, dan ketuk elemen hanya tersedia saat layanan aktif.")
            appendLine("- Screen capture: " + onOff(JarvisScreenCaptureService.isRunning) +
                "; sesi dimulai melalui persetujuan Android dan indikator layanan foreground.")
            appendLine("- Pemantauan aplikasi: " + onOff(proactiveEnabled) +
                "; membutuhkan Aksesibilitas. Jika aktif, yang dicatat hanya nama aplikasi dan urutannya.")
            appendLine("- WhatsApp notification access: " + onOff(notificationAccess) +
                "; alur pesan mendukung WhatsApp dan WhatsApp Business, bukan semua aplikasi chat.")
            appendLine("- Asisten persetujuan WhatsApp: " + onOff(approvalEnabled) +
                "; hanya dapat bekerja bila akses notifikasi tersedia.")
            appendLine("- Auto-reply WhatsApp: " + onOff(autoReplyEnabled) +
                "; aturan tersimpan " + autoReplyRules + "; memerlukan akses notifikasi dan pesan yang mendukung balasan.")
            appendLine("- Arsip WhatsApp: " + onOff(historyEnabled) +
                "; tersimpan " + archivedMessages + " pesan notifikasi.")
            appendLine("- Ringkasan WhatsApp: " + onOff(digestEnabled) +
                "; antrean saat ini " + pendingDigest + " pesan; WorkManager berjalan berkala sekitar 30 menit dan dapat ditunda Android.")
            appendLine("- Mode Santai: " + onOff(relaxModeEnabled) +
                "; mengoordinasikan penawaran panggilan dari konteks chat, bukan melakukan panggilan SIM keluar.")
            appendLine("- Input suara: " + (if (!voiceRecognitionAvailable) "layanan pengenalan ucapan tidak tersedia." else if (microphoneGranted) "tersedia; mikrofon hanya digunakan saat input suara dimulai." else "layanan tersedia, tetapi izin mikrofon belum diberikan."))
            appendLine("- Output suara: Android Text-to-Speech tersedia melalui VoiceEngine; auto-baca Fish Audio " + onOff(fishAutoRead) + ".")
            appendLine("- Hey Jarvis: nonaktif/diparkir pada build ini; tidak ada wake-word standby.")
            appendLine("- Shizuku: " + shizukuStatus + ".")
            appendLine("- Izin notifikasi aplikasi: " + onOff(notificationPermission) +
                "; diperlukan untuk alert yang ditampilkan aplikasi.")
            appendLine()
            appendLine("BATASAN PENTING")
            appendLine("- Belum ada panggilan telepon SIM keluar, pemahaman otomatis isi foto/audio/video, atau dukungan auto-reply universal untuk Instagram, Telegram, dan SMS.")
            appendLine("- Status AKTIF berarti sakelar/izin terkait aktif, bukan jaminan layanan pihak ketiga selalu mengirim notifikasi.")
            appendLine("- Profil ini adalah data operasional aplikasi, bukan bukti kesadaran seperti manusia.")
            appendLine("- Profil hanya memuat metadata kemampuan dan status perangkat; tidak memuat isi chat, isi layar, atau isi catatan pribadi.")
        }.trim()
    }

    fun buildDashboardSummary(context: Context): String = buildProfile(context)

    private fun hasNotificationListenerAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        return enabled.split(':').any { value ->
            ComponentName.unflattenFromString(value)?.packageName == context.packageName
        }
    }

    private fun isAccessibilityEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val target = ComponentName(context, JarvisAccessibilityService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(target, ignoreCase = true) }
    }

    private fun readShizukuStatus(): String = try {
        when {
            !Shizuku.pingBinder() -> "tidak tersambung"
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ->
                "tersambung dan izin diberikan"
            else -> "tersambung tetapi izin belum diberikan"
        }
    } catch (_: Exception) {
        "status tidak dapat diperiksa"
    }

    private fun readBattery(context: Context): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return "tidak diketahui"
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(
            BatteryManager.EXTRA_STATUS,
            BatteryManager.BATTERY_STATUS_UNKNOWN
        )
        val charging = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "mengisi daya"
            BatteryManager.BATTERY_STATUS_FULL -> "penuh"
            BatteryManager.BATTERY_STATUS_DISCHARGING,
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "tidak mengisi daya"
            else -> "status daya tidak diketahui"
        }
        val percentage = if (level >= 0 && scale > 0) (level * 100 / scale).toString() + "%" else "?"
        return percentage + ", " + charging
    }

    private fun readMemory(context: Context): String {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return "tidak diketahui"
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return formatBytes(info.availMem)
    }

    private fun readStorage(): String = try {
        val stats = StatFs(Environment.getDataDirectory().path)
        formatBytes(stats.availableBytes)
    } catch (_: Exception) {
        "tidak diketahui"
    }

    @Suppress("DEPRECATION")
    private fun readAppVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "tidak diketahui"
    } catch (_: Exception) {
        "tidak diketahui"
    }

    private fun formatBytes(bytes: Long): String =
        String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))

    private fun onOff(enabled: Boolean): String = if (enabled) "AKTIF" else "MATI"
}
