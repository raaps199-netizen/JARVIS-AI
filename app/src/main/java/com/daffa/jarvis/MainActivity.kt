package com.daffa.jarvis

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuSystemProperties
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var shizukuStatus: TextView
    private lateinit var diagnosticOutput: TextView
    private lateinit var deviceOverviewOutput: TextView
    private lateinit var appSearchInput: EditText
    private lateinit var appResults: LinearLayout
    private lateinit var appStatus: TextView
    private lateinit var voiceTranscriptInput: EditText
    private lateinit var voiceInputStatus: TextView
    private lateinit var voiceOutputStatus: TextView
    private lateinit var voiceEngine: VoiceEngine
    private lateinit var cloudAiStatus: TextView
    private lateinit var cloudAiOutput: TextView
    private lateinit var cloudAiInput: EditText
    private lateinit var cloudKeyInput: EditText
    private lateinit var cloudAiEngine: CloudAiEngine
    private var cloudAiBusy = false
    private val aiHistory = mutableListOf<Pair<String, String>>()
    private var latestCloudReply = ""
    private val requestCode = 1001
    private val microphoneRequestCode = 1002
    private val backgroundExecutor = Executors.newSingleThreadExecutor()
    private var installedApps: List<LaunchableApp> = emptyList()

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { code, _ ->
            if (code == requestCode) refreshShizukuStatus()
        }
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshShizukuStatus()
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shizukuStatus.text = "Shizuku: connection lost. Restart Shizuku and refresh."
        diagnosticOutput.text = "System check unavailable because Shizuku disconnected."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cloudAiEngine = CloudAiEngine(this)
        buildDashboard()
        initializeVoiceEngine()
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        refreshShizukuStatus()
        loadLaunchableApps()
    }

    override fun onResume() {
        super.onResume()
        refreshShizukuStatus()
    }

    private fun buildDashboard() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 48)
        }
        content.addView(TextView(this).apply {
            text = "JARVIS"
            textSize = 32f
            gravity = Gravity.CENTER
        })
        content.addView(TextView(this).apply {
            text = "Android System Assistant"
            textSize = 16f
            gravity = Gravity.CENTER
        })
        addSectionTitle(content, "SHIZUKU CONNECTION")
        shizukuStatus = addOutput(content, "Checking Shizuku status...")
        addButton(content, "Refresh Shizuku status") { refreshShizukuStatus() }
        addButton(content, "Request Shizuku permission") { requestShizukuPermission() }

        addSectionTitle(content, "SYSTEM DIAGNOSTICS")
        addButton(content, "Run read-only system check") { runReadOnlySystemCheck() }
        diagnosticOutput = addOutput(content, "System check has not been run.")

        addSectionTitle(content, "DEVICE OVERVIEW")
        addButton(content, "Show device overview") { runDeviceOverview() }
        deviceOverviewOutput = addOutput(content, "Device overview has not been loaded.")

        addSectionTitle(content, "VOICE INTELLIGENCE")
        voiceInputStatus = addOutput(content, "Voice input has not started.")
        voiceTranscriptInput = EditText(this).apply {
            hint = "Spoken command will appear here..."
            textSize = 16f
            minLines = 3
            maxLines = 5
            gravity = Gravity.TOP or Gravity.START
            setPadding(16, 16, 16, 16)
        }
        content.addView(voiceTranscriptInput, matchWidth())
        addButton(content, "Start voice input") { requestMicrophoneAndListen() }
        addButton(content, "Stop voice input") { voiceEngine.stopListening() }
        voiceOutputStatus = addOutput(content, "Preparing text-to-speech...")
        addButton(content, "Read text aloud") {
            voiceEngine.speak(voiceTranscriptInput.text.toString())
        }
        addButton(content, "Stop voice output") { voiceEngine.stopSpeaking() }
        content.addView(TextView(this).apply {
            text = "Voice transcription only fills this field. It does not execute commands."
            textSize = 12f
            setPadding(0, 8, 0, 8)
        })

        addSectionTitle(content, "CLOUD AI CHAT • CLOUDFLARE")
        cloudAiStatus = addOutput(
            content,
            if (cloudAiEngine.hasAccessKey) {
                "Access key tersimpan. Jarvis siap memakai Worker AI."
            } else {
                "Masukkan access key Worker untuk mengaktifkan chat cloud."
            }
        )
        cloudKeyInput = EditText(this).apply {
            hint = "Worker access key (JARVIS_ACCESS_KEY)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            textSize = 15f
        }
        content.addView(cloudKeyInput, matchWidth())
        addButton(content, "Save Worker access key") { saveCloudAccessKey() }
        cloudAiInput = EditText(this).apply {
            hint = "Tanya apa saja ke Jarvis..."
            textSize = 16f
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP or Gravity.START
            setPadding(16, 16, 16, 16)
        }
        content.addView(cloudAiInput, matchWidth())
        addButton(content, "Send message to Jarvis") {
            sendToCloudAi(cloudAiInput.text.toString())
        }
        addButton(content, "Send voice transcript to Jarvis") {
            sendToCloudAi(voiceTranscriptInput.text.toString())
        }
        cloudAiOutput = addOutput(content, "Percakapan AI akan muncul di sini.")
        addButton(content, "Read Jarvis response aloud") {
            if (latestCloudReply.isNotBlank()) voiceEngine.speak(latestCloudReply)
        }
        content.addView(TextView(this).apply {
            text = "Pesan dikirim ke Cloudflare Worker melalui HTTPS. Koneksi internet diperlukan. Access key disimpan terenkripsi menggunakan Android Keystore."
            textSize = 12f
            setPadding(0, 8, 0, 8)
        })

        addSectionTitle(content, "ANDROID APP CONTROL")
        appSearchInput = EditText(this).apply {
            hint = "Search installed apps..."
            setSingleLine(true)
            textSize = 16f
        }
        content.addView(appSearchInput, matchWidth())
        addButton(content, "Search apps") { renderAppResults(appSearchInput.text.toString()) }
        addButton(content, "Refresh app list") { loadLaunchableApps() }
        appStatus = addOutput(content, "Loading launchable apps...")
        appResults = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(appResults, matchWidth())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        setContentView(scroll)
    }

    private fun initializeVoiceEngine() {
        voiceEngine = VoiceEngine(this, object : VoiceEngine.Listener {
            override fun onInputStatus(message: String) {
                if (!isFinishing && !isDestroyed) voiceInputStatus.text = message
            }

            override fun onPartialResult(text: String) {
                if (!isFinishing && !isDestroyed) {
                    voiceInputStatus.text = "Mendengar: $text"
                }
            }

            override fun onFinalResult(text: String) {
                if (!isFinishing && !isDestroyed) {
                    voiceTranscriptInput.setText(text)
                    voiceTranscriptInput.setSelection(voiceTranscriptInput.text.length)
                }
            }

            override fun onOutputStatus(message: String) {
                if (!isFinishing && !isDestroyed) voiceOutputStatus.text = message
            }
        })
    }

    private fun requestMicrophoneAndListen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                microphoneRequestCode
            )
            return
        }
        voiceEngine.startListening()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == microphoneRequestCode) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                voiceEngine.startListening()
            } else {
                voiceInputStatus.text = "Izin mikrofon ditolak. Input suara tidak dapat digunakan."
            }
        }
    }


    private fun saveCloudAccessKey() {
        val key = cloudKeyInput.text.toString().trim()
        if (key.isBlank()) {
            cloudAiStatus.text = "Access key masih kosong."
            return
        }
        try {
            cloudAiEngine.saveAccessKey(key)
            cloudKeyInput.setText("")
            cloudAiStatus.text = "Access key tersimpan terenkripsi di perangkat."
        } catch (error: Exception) {
            cloudAiStatus.text = "Gagal menyimpan access key: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun sendToCloudAi(rawMessage: String) {
        val message = rawMessage.trim()
        if (message.isBlank()) {
            cloudAiStatus.text = "Tulis pesan atau gunakan input suara terlebih dahulu."
            return
        }
        if (message.length > 8000) {
            cloudAiStatus.text = "Pesan terlalu panjang. Batasi maksimal 8.000 karakter."
            return
        }
        if (cloudAiBusy) {
            cloudAiStatus.text = "Jarvis masih memproses pesan sebelumnya."
            return
        }
        if (handleLocalCommand(message)) return
        if (!cloudAiEngine.hasAccessKey) {
            cloudAiStatus.text = "Simpan Worker access key terlebih dahulu."
            return
        }

        cloudAiBusy = true
        cloudAiStatus.text = "Menghubungkan ke Cloudflare Workers AI..."
        cloudAiOutput.text = renderAiHistory(message, "Menghubungkan ke AI cloud...")
        val historySnapshot = aiHistory.toList()
        backgroundExecutor.execute {
            var reply = ""
            var error: String? = null
            try {
                reply = cloudAiEngine.generate(message, historySnapshot)
            } catch (failure: Exception) {
                error = failure.message ?: failure.javaClass.simpleName
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    cloudAiBusy = false
                    if (error == null && reply.isNotBlank()) {
                        aiHistory.add(message to reply)
                        while (aiHistory.size > 6) aiHistory.removeAt(0)
                        latestCloudReply = reply
                        cloudAiStatus.text = "Cloudflare Workers AI berhasil menjawab (${reply.length} karakter)."
                        val visibleHistory = aiHistory.takeLast(6).joinToString("\n\n") { (user, assistant) ->
                            "Kamu: $user\n\nJarvis: $assistant"
                        }
                        cloudAiOutput.text = if (visibleHistory.isBlank()) {
                            "Kamu: $message\n\nJarvis: $reply"
                        } else {
                            "$visibleHistory\n\nKamu: $message\n\nJarvis: $reply"
                        }
                        cloudAiOutput.visibility = View.VISIBLE
                        cloudAiOutput.invalidate()
                    } else {
                        cloudAiStatus.text = "AI cloud belum bisa menjawab: ${error ?: "Respons kosong"}"
                        cloudAiOutput.text = renderAiHistory(message, "Gagal mendapatkan jawaban.")
                    }
                }
            }
        }
    }

    private fun handleLocalCommand(message: String): Boolean {
        val result = LocalCommandEngine.interpret(message, installedApps)
        val recognized = result.actionType != "none" ||
            result.status != "Local command engine selesai memproses perintah." ||
            result.reply.startsWith("Halo.") ||
            result.reply.startsWith("Perintah yang tersedia:")
        if (!recognized) return false

        val reply = when (result.actionType) {
            "open_app" -> {
                val target = installedApps.firstOrNull {
                    it.label.equals(result.actionQuery, ignoreCase = true)
                }
                if (target != null && CommandPolicy.canExecuteAutomatically(CommandRisk.OPEN_APP)) {
                    launchApp(target)
                    "Oke, gue buka ${target.label}."
                } else {
                    "Aplikasi tidak ditemukan atau tidak bisa dibuka."
                }
            }
            "device_overview" -> collectDeviceOverview()
            else -> result.reply
        }

        aiHistory.add(message to reply)
        while (aiHistory.size > 6) aiHistory.removeAt(0)
        latestCloudReply = reply
        cloudAiStatus.text = if (result.actionType == "none") {
            "Jarvis menjawab secara lokal."
        } else {
            "Perintah lokal selesai: ${result.actionType}."
        }
        cloudAiOutput.text = aiHistory.takeLast(6).joinToString("\\n\\n") { (user, assistant) ->
            "Kamu: $user\\n\\nJarvis: $assistant"
        }
        cloudAiOutput.visibility = View.VISIBLE
        cloudAiOutput.invalidate()
        return true
    }

    private fun renderAiHistory(pendingUser: String? = null, pendingReply: String? = null): String {
        val lines = mutableListOf<String>()
        aiHistory.takeLast(6).forEach { (user, assistant) ->
            lines.add("Kamu: $user\n\nJarvis: $assistant")
        }
        if (pendingUser != null) {
            lines.add("Kamu: $pendingUser\n\nJarvis: ${pendingReply ?: "Sedang berpikir..."}")
        }
        return lines.joinToString("\n\n").ifBlank { "Percakapan AI akan muncul di sini." }
    }

    private fun openAppByQuery(query: String) {
        val normalized = query.trim().lowercase(Locale.ROOT)
        if (normalized.isBlank()) {
            appStatus.text = "Nama aplikasi tidak tersedia."
            return
        }

        val exactMatches = installedApps.filter {
            it.label.equals(normalized, ignoreCase = true) ||
                it.packageName.equals(normalized, ignoreCase = true)
        }
        val matches = if (exactMatches.isNotEmpty()) exactMatches else installedApps.filter {
            it.label.lowercase(Locale.ROOT).contains(normalized) ||
                it.packageName.lowercase(Locale.ROOT).contains(normalized)
        }

        when (matches.size) {
            0 -> appStatus.text = "Aplikasi '$query' tidak ditemukan di daftar aplikasi."
            1 -> launchApp(matches.first())
            else -> appStatus.text = "Nama '$query' cocok dengan beberapa aplikasi. Cari dan pilih secara manual."
        }
    }

    private fun addSectionTitle(parent: LinearLayout, title: String) {
        parent.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setPadding(0, 36, 0, 12)
        })
    }

    private fun addOutput(parent: LinearLayout, initial: String): TextView {
        return TextView(this).apply {
            text = initial
            textSize = 14f
            setPadding(0, 12, 0, 12)
            parent.addView(this, matchWidth())
        }
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            setOnClickListener { action() }
        }, matchWidth())
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun refreshShizukuStatus() {
        val binderReady = try { Shizuku.pingBinder() } catch (_: Exception) { false }
        if (!binderReady) {
            shizukuStatus.text = "Shizuku: not connected. Check that its service is running."
            return
        }
        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) { false }
        shizukuStatus.text = if (granted) {
            "Shizuku: connected • permission granted"
        } else {
            "Shizuku: connected • permission not granted"
        }
    }

    private fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            shizukuStatus.text = "Shizuku service unavailable. Open Shizuku and check its status."
            return
        }
        if (Shizuku.isPreV11()) {
            shizukuStatus.text = "Shizuku version is too old. Please update it."
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            refreshShizukuStatus()
        } else {
            Shizuku.requestPermission(requestCode)
        }
    }

    private fun runReadOnlySystemCheck() {
        if (!Shizuku.pingBinder()) {
            diagnosticOutput.text = "Check failed: Shizuku is not connected."
            return
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            diagnosticOutput.text = "Permission required. Tap Request Shizuku permission first."
            return
        }
        diagnosticOutput.text = "Running read-only system check..."
        backgroundExecutor.execute {
            val result = try {
                val uid = Shizuku.getUid()
                val apiVersion = Shizuku.getVersion()
                val identity = when (uid) {
                    0 -> "Root"
                    2000 -> "ADB shell"
                    else -> "UID $uid"
                }
                val sdkVersion = if (apiVersion >= 9) {
                    ShizukuSystemProperties.get("ro.build.version.sdk", "unknown")
                } else "Unavailable (requires Shizuku API 9)"
                "CHECK SUCCESS\nExecution identity: $identity (UID $uid)\nShizuku API version: $apiVersion\nAndroid SDK version: $sdkVersion\n\nOnly read-only system information was queried."
            } catch (error: Exception) {
                "CHECK FAILED\n${error.javaClass.simpleName}: ${error.message ?: "No additional details"}"
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) diagnosticOutput.text = result
            }
        }
    }

    private fun runDeviceOverview() {
        deviceOverviewOutput.text = "Reading device information..."
        backgroundExecutor.execute {
            val result = collectDeviceOverview()
            runOnUiThread {
                if (!isFinishing && !isDestroyed) deviceOverviewOutput.text = result
            }
        }
    }

    private fun collectDeviceOverview(): String {
        return try {
            val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            val status = batteryIntent?.getIntExtra(
                BatteryManager.EXTRA_STATUS,
                BatteryManager.BATTERY_STATUS_UNKNOWN
            ) ?: BatteryManager.BATTERY_STATUS_UNKNOWN
            val charging = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                BatteryManager.BATTERY_STATUS_FULL -> "Full"
                BatteryManager.BATTERY_STATUS_DISCHARGING,
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                else -> "Unknown"
            }
            val memory = ActivityManager.MemoryInfo()
            (getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            val storage = StatFs(Environment.getDataDirectory().path)
            val total = storage.totalBytes
            val available = storage.availableBytes
            val used = (total - available).coerceAtLeast(0L)
            val battery = if (percent >= 0) "$percent% • $charging" else "Unavailable"
            """
                DEVICE OVERVIEW
                Manufacturer: ${Build.MANUFACTURER}
                Model: ${Build.MODEL}
                Android version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})
                Battery: $battery
                RAM total: ${formatBytes(memory.totalMem)}
                RAM available: ${formatBytes(memory.availMem)}
                Storage used: ${formatBytes(used)}
                Storage available: ${formatBytes(available)}
                Storage total: ${formatBytes(total)}
                Read-only device information. No settings were changed.
            """.trimIndent()
        } catch (error: Exception) {
            "DEVICE OVERVIEW FAILED\\n${error.javaClass.simpleName}: ${error.message ?: "No additional details"}"
        }
    }

    private fun loadLaunchableApps() {
        appStatus.text = "Reading apps that expose a launcher icon..."
        backgroundExecutor.execute {
            val loaded = try {
                AppCatalog.load(this)
            } catch (_: Exception) {
                emptyList()
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    installedApps = loaded
                    appStatus.text = "Found ${loaded.size} launchable apps. Only apps with a launcher entry are shown."
                    renderAppResults(appSearchInput.text.toString())
                }
            }
        }
    }

    private fun renderAppResults(query: String) {
        appResults.removeAllViews()
        val normalized = query.trim().lowercase(Locale.ROOT)
        val matches = if (normalized.isBlank()) installedApps else installedApps.filter {
            it.label.lowercase(Locale.ROOT).contains(normalized)
        }
        if (matches.isEmpty()) {
            appResults.addView(TextView(this).apply {
                text = "No matching apps. Try another app name."
                textSize = 14f
            })
            return
        }
        matches.take(40).forEach { app ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 8, 0, 8)
            }
            row.addView(TextView(this).apply {
                text = "${app.label}\n${app.packageName}"
                textSize = 14f
            })
            addButton(row, "Open ${app.label}") { launchApp(app) }
            appResults.addView(row, matchWidth())
        }
        if (matches.size > 40) {
            appResults.addView(TextView(this).apply {
                text = "Showing first 40 of ${matches.size} matches. Refine your search."
                textSize = 12f
            })
        }
    }

    private fun launchApp(app: LaunchableApp) {
        val launchIntent = packageManager.getLaunchIntentForPackage(app.packageName)
        if (launchIntent == null) {
            appStatus.text = "Cannot open ${app.label}: Android did not provide a launch intent."
            return
        }
        try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
            appStatus.text = "Opened ${app.label}."
        } catch (error: Exception) {
            appStatus.text = "Could not open ${app.label}: ${error.message ?: "Unknown error"}"
        }
    }

    private fun formatBytes(bytes: Long): String {
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }

    override fun onStop() {
        if (::voiceEngine.isInitialized) {
            voiceEngine.stopListening()
            voiceEngine.stopSpeaking()
        }
        super.onStop()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        if (::voiceEngine.isInitialized) voiceEngine.shutdown()
        backgroundExecutor.shutdown()
        super.onDestroy()
    }
}
