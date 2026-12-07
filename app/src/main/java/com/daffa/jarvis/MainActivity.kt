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
import android.view.Gravity
import android.text.InputType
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
    private lateinit var aiEngine: AiEngine
    private lateinit var aiEndpointInput: EditText
    private lateinit var aiTokenInput: EditText
    private lateinit var aiStatus: TextView
    private lateinit var aiResponseOutput: TextView
    private val conversationHistory = mutableListOf<JarvisChatMessage>()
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
        buildDashboard()
        initializeVoiceEngine()
        initializeAiEngine()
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

        addSectionTitle(content, "AI BRAIN • GEMINI")
        aiStatus = addOutput(content, "AI backend belum dikonfigurasi.")
        aiEndpointInput = EditText(this).apply {
            hint = "Backend URL (https://...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            textSize = 15f
        }
        content.addView(aiEndpointInput, matchWidth())
        aiTokenInput = EditText(this).apply {
            hint = "Access token backend (disimpan terenkripsi)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            textSize = 15f
        }
        content.addView(aiTokenInput, matchWidth())
        addButton(content, "Save AI connection") { saveAiConnection() }
        addButton(content, "Ask Jarvis AI") { askJarvisAi() }
        aiResponseOutput = addOutput(content, "AI response will appear here.")
        addButton(content, "Read AI response aloud") {
            voiceEngine.speak(aiResponseOutput.text.toString())
        }
        content.addView(TextView(this).apply {
            text = "Voice input only fills the command field. Jarvis sends it to AI only after you tap Ask Jarvis AI."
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


    private fun initializeAiEngine() {
        aiEngine = AiEngine(this)
        val config = aiEngine.loadConfig()
        if (config != null) {
            aiEndpointInput.setText(config.endpoint)
            aiStatus.text = "AI backend tersimpan. Siap menerima perintah."
        } else {
            aiStatus.text = "Masukkan URL backend dan access token untuk menghubungkan AI."
        }
    }

    private fun saveAiConnection() {
        val endpoint = aiEndpointInput.text.toString().trim()
        val token = aiTokenInput.text.toString().trim()
        try {
            aiEngine.saveConfig(endpoint, token)
            aiTokenInput.setText("")
            aiStatus.text = "Koneksi AI tersimpan. Access token dienkripsi di perangkat."
        } catch (error: Exception) {
            aiStatus.text = "Gagal menyimpan koneksi AI: " +
                (error.message ?: error.javaClass.simpleName)
        }
    }

    private fun askJarvisAi() {
        val message = voiceTranscriptInput.text.toString().trim()
        if (message.isBlank()) {
            aiStatus.text = "Tulis atau ucapkan perintah terlebih dahulu."
            return
        }
        if (aiEngine.loadConfig() == null) {
            aiStatus.text = "Koneksi AI belum siap. Simpan backend URL dan access token dulu."
            return
        }

        aiStatus.text = "Jarvis sedang menghubungi Gemini..."
        aiResponseOutput.text = "Memproses perintah..."
        val historySnapshot = conversationHistory.toList()
        val deviceContext = buildDeviceContext()

        backgroundExecutor.execute {
            val outcome = try {
                aiEngine.ask(message, historySnapshot, deviceContext)
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        aiStatus.text = "AI gagal: " +
                            (error.message ?: error.javaClass.simpleName)
                        aiResponseOutput.text = "Permintaan belum berhasil diproses."
                    }
                }
                return@execute
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread

                conversationHistory.add(JarvisChatMessage("user", message))
                conversationHistory.add(JarvisChatMessage("assistant", outcome.reply))
                if (conversationHistory.size > 12) {
                    conversationHistory.subList(0, conversationHistory.size - 12).clear()
                }

                aiStatus.text = "Gemini merespons. Aksi: " + outcome.actionType
                aiResponseOutput.text = outcome.reply

                when (outcome.actionType) {
                    "open_app" -> openAppByQuery(outcome.actionQuery)
                    "device_overview" -> runDeviceOverview()
                    else -> Unit
                }
            }
        }
    }

    private fun openAppByQuery(query: String) {
        val normalized = query.trim().lowercase(Locale.ROOT)
        if (normalized.isBlank()) {
            appStatus.text = "AI tidak memberikan nama aplikasi."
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

    private fun buildDeviceContext(): String {
        return try {
            val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val battery = if (level >= 0 && scale > 0) {
                (level * 100 / scale).toString() + "%"
            } else {
                "unknown"
            }

            val memory = ActivityManager.MemoryInfo()
            (getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            val storage = StatFs(Environment.getDataDirectory().path)

            "Manufacturer: " + Build.MANUFACTURER +
                "; model: " + Build.MODEL +
                "; Android: " + Build.VERSION.RELEASE +
                "; battery: " + battery +
                "; RAM available: " + formatBytes(memory.availMem) +
                "; storage available: " + formatBytes(storage.availableBytes)
        } catch (_: Exception) {
            "Manufacturer: " + Build.MANUFACTURER +
                "; model: " + Build.MODEL +
                "; Android: " + Build.VERSION.RELEASE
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
            val result = try {
                val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
                val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
                    ?: BatteryManager.BATTERY_STATUS_UNKNOWN
                val charging = when (status) {
                    BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                    BatteryManager.BATTERY_STATUS_FULL -> "Full"
                    BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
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
                "DEVICE OVERVIEW FAILED\n${error.javaClass.simpleName}: ${error.message ?: "No additional details"}"
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) deviceOverviewOutput.text = result
            }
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
        backgroundExecutor.shutdownNow()
        super.onDestroy()
    }
}
