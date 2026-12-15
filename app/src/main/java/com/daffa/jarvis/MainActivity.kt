package com.daffa.jarvis

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.role.RoleManager
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.media.projection.MediaProjectionManager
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
    private lateinit var fishAudioEngine: FishAudioEngine
    private lateinit var fishAutoReadButton: Button
    private var fishAutoReadEnabled = false
    private lateinit var cloudAiStatus: TextView
    private lateinit var cloudAiOutput: TextView
    private lateinit var conversationScroll: ScrollView
    private lateinit var cloudAiInput: EditText
    private lateinit var cloudKeyInput: EditText
    private lateinit var cloudAiEngine: CloudAiEngine
    private lateinit var messagingAutoReplyStatus: TextView
    private lateinit var messagingRulesOutput: TextView
    private lateinit var messagingDiagnosticsOutput: TextView
    private lateinit var messagingHistoryStatus: TextView
    private lateinit var messagingHistoryToggle: Button
    private lateinit var smartCallModeStatus: TextView
    private lateinit var dashboardScroll: ScrollView
    private lateinit var pageContainer: LinearLayout
    private lateinit var pageTitle: TextView
    private lateinit var backHomeButton: Button
    private val sectionPages = linkedMapOf<String, LinearLayout>()
    private lateinit var smartCallModeToggle: Button
    private lateinit var messagingAutoReplyToggle: Button
    private val autoReplyNotificationRequestCode = 1006
    private var cloudAiBusy = false
    private val aiHistory = mutableListOf<Pair<String, String>>()
    private var latestCloudReply = ""
    private val requestCode = 1001
    private val microphoneRequestCode = 1002
    private val wakeWordPermissionRequestCode = 1003
    private val screenCaptureRequestCode = 1004
    private val assistantRoleRequestCode = 1005
    private lateinit var wakeWordStatus: TextView
    private lateinit var wakeWordButton: Button
    private var screenCaptureStatus: TextView? = null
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
        fishAudioEngine = FishAudioEngine(this)
        fishAutoReadEnabled = getSharedPreferences("jarvis_voice", MODE_PRIVATE).getBoolean("fish_auto_read", false)
        buildDashboard()
        initializeVoiceEngine()
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        refreshShizukuStatus()
        loadLaunchableApps()
        handleAssistantIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshShizukuStatus()
        updateWakeWordUi()
        updateMessagingUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAssistantIntent(intent)
    }

    private fun buildDashboard() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(10, 15, 28))
            isFillViewport = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(28))
        }

        val header = makeCard()
        header.addView(TextView(this).apply {
            text = "JARVIS"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        header.addView(TextView(this).apply {
            text = "PERSONAL AI ASSISTANT"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(Color.rgb(133, 166, 220))
            setPadding(0, dp(3), 0, dp(12))
        })
        header.addView(TextView(this).apply {
            text = "Gemma Cloud  •  Android Control"
            textSize = 13f
            setTextColor(Color.rgb(191, 203, 224))
        })
        content.addView(header, sectionParams())

        val chatCard = makeCard()
        addCardHeading(chatCard, "Percakapan", "Tanya apa saja. Jarvis akan menggunakan AI cloud.")
        cloudAiStatus = addOutput(chatCard,
            if (cloudAiEngine.hasAccessKey) "Terhubung ke konfigurasi cloud. Siap menerima pesan."
            else "Access key Worker belum disimpan.")
        conversationScroll = ScrollView(this).apply {
            isFillViewport = false
            isNestedScrollingEnabled = false
            background = roundedBackground(Color.rgb(14, 22, 39), dp(14))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        cloudAiOutput = TextView(this).apply {
            text = "Percakapan Jarvis akan muncul di sini."
            textSize = 15f
            setTextColor(Color.rgb(225, 232, 244))
            setPadding(dp(4), dp(8), dp(4), dp(8))
            setTextIsSelectable(true)
        }
        conversationScroll.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN,
                android.view.MotionEvent.ACTION_MOVE -> scroll.requestDisallowInterceptTouchEvent(true)
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> scroll.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        conversationScroll.addView(cloudAiOutput)
        chatCard.addView(conversationScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(300)
        ).apply { bottomMargin = dp(12) })
        cloudAiInput = EditText(this).apply {
            hint = "Tulis pesan ke Jarvis..."
            textSize = 15f
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP or Gravity.START
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(126, 142, 166))
            background = roundedBackground(Color.rgb(14, 22, 39), dp(12))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        chatCard.addView(cloudAiInput, sectionParams())
        addButton(chatCard, "Kirim pesan") {
            sendToCloudAi(cloudAiInput.text.toString())
            cloudAiInput.setText("")
        }
        addButton(chatCard, "Bacakan jawaban dengan Fish Audio") {
            if (latestCloudReply.isNotBlank()) speakWithFishAudio(latestCloudReply)
        }
        content.addView(chatCard, sectionParams())

        val messagingCard = makeCard()
        addCardHeading(
            messagingCard,
            "WhatsApp auto-reply",
            "Jarvis bisa membalas pesan masuk sesuai aturan yang lu berikan."
        )
        messagingAutoReplyStatus = addOutput(messagingCard, "Memeriksa izin notifikasi...")
        smartCallModeStatus = addOutput(messagingCard, "Mode Santai nonaktif.")
        smartCallModeToggle = addButton(messagingCard, "Aktifkan Mode Santai") {
            toggleSmartCallMode()
        }
        addOutput(
            messagingCard,
            "Mode Santai: setelah percakapan pribadi berjalan minimal 5 menit dan setidaknya 3 pesan masuk, Jarvis dapat menawarkan panggilan. Volume dering dinaikkan ke maksimum hanya setelah kontak menyetujui, lalu tetap maksimum sampai lu ubah sendiri. Mode senyap, getar, atau Jangan Ganggu tetap dihormati."
        )
        messagingRulesOutput = addOutput(messagingCard, "Belum ada aturan balasan otomatis.")
        messagingHistoryStatus = addOutput(messagingCard, "Arsip riwayat WhatsApp belum aktif.")
        messagingHistoryToggle = addButton(messagingCard, "Mulai simpan riwayat chat") {
            toggleMessagingHistory()
        }
        addButton(messagingCard, "Hapus arsip riwayat chat") {
            MessagingChatHistoryStore.clear(this)
            updateMessagingUi()
            messagingHistoryStatus.text = "Arsip riwayat chat lokal sudah dihapus."
        }
        addOutput(
            messagingCard,
            "Arsip hanya menangkap pesan WhatsApp pribadi yang muncul di notifikasi setelah diaktifkan, plus balasan yang dikirim Jarvis. Chat grup, pesan lama, dan pesan keluar yang lu ketik manual belum tentu tercatat. Arsip disimpan lokal; saat lu bertanya tentang chat, cuplikan relevan dikirim ke AI cloud untuk dijawab."
        )
        messagingDiagnosticsOutput = addOutput(messagingCard, "Diagnostik: belum ada event.")
        addButton(messagingCard, "Refresh diagnostik") { updateMessagingUi() }
        addButton(messagingCard, "Atur akses notifikasi Android") { openNotificationAccessSettings() }
        messagingAutoReplyToggle = addButton(messagingCard, "Aktifkan auto-reply") {
            toggleMessagingAutoReply()
        }
        addButton(messagingCard, "Hapus semua aturan") {
            MessagingReplyRuleStore.clear(this)
            updateMessagingUi()
            messagingAutoReplyStatus.text = "Semua aturan balasan otomatis sudah dihapus."
        }
        addOutput(
            messagingCard,
            "Saat aktif, Jarvis membaca isi notifikasi WhatsApp pribadi dan mengirim teks pesan ke Worker AI lu untuk menyusun balasan. Chat grup dan aplikasi lain belum diproses."
        )
        content.addView(messagingCard, sectionParams())

        val screenCard = makeCard()
        addCardHeading(screenCard, "Kontrol layar", "Baca teks layar dan jalankan perintah navigasi setelah izin diaktifkan.")
        val screenStatus = addOutput(screenCard, "Aksesibilitas Jarvis belum diperiksa.")
        screenCaptureStatus = addOutput(screenCard, "Screen capture belum aktif.")
        addButton(screenCard, "Minta izin lihat layar") { requestScreenCapturePermission() }
        addButton(screenCard, "Aktifkan kontrol layar") {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton(screenCard, "Baca layar sekarang") {
            screenStatus.text = JarvisAccessibilityService.readScreen()
        }
        addButton(screenCard, "Scroll ke bawah") {
            screenStatus.text = if (JarvisAccessibilityService.scrollScreen(true)) "Layar digulir ke bawah." else "Aksesibilitas belum aktif atau layar tidak bisa digulir."
        }
        addButton(screenCard, "Scroll ke atas") {
            screenStatus.text = if (JarvisAccessibilityService.scrollScreen(false)) "Layar digulir ke atas." else "Aksesibilitas belum aktif atau layar tidak bisa digulir."
        }
        addButton(screenCard, "Kembali") {
            screenStatus.text = if (JarvisAccessibilityService.goBack()) "Kembali." else "Aksesibilitas belum aktif."
        }
        content.addView(screenCard, sectionParams())

        val voiceCard = makeCard()
        addCardHeading(voiceCard, "Hey Jarvis (diparkir)", "Fitur wake word sementara dinonaktifkan agar fokus ke pesan otomatis.")
        wakeWordStatus = addOutput(voiceCard, "Periksa status Default Assistant.")
        wakeWordButton = addButton(voiceCard, "Jadikan Default Assistant") { toggleHeyJarvis() }
        addOutput(voiceCard, "Wake word diproses lokal. Notifikasi foreground dan indikator mikrofon Android tetap terlihat saat standby.")
        addCardHeading(voiceCard, "Kontrol suara", "Input suara dan pembaca jawaban.")
        voiceInputStatus = addOutput(voiceCard, "Input suara belum dimulai.")
        voiceTranscriptInput = EditText(this).apply {
            hint = "Hasil transkripsi akan muncul di sini..."
            textSize = 14f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(126, 142, 166))
            background = roundedBackground(Color.rgb(14, 22, 39), dp(12))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        voiceCard.addView(voiceTranscriptInput, sectionParams())
        addButton(voiceCard, "Mulai mendengarkan") { requestMicrophoneAndListen() }
        addButton(voiceCard, "Kirim transkripsi ke Jarvis") {
            sendToCloudAi(voiceTranscriptInput.text.toString())
        }
        voiceOutputStatus = addOutput(voiceCard, "Fish Audio belum dikonfigurasi pada Worker.")
        fishAutoReadButton = addButton(voiceCard, if (fishAutoReadEnabled) "Auto-bacakan: AKTIF" else "Auto-bacakan: MATI") {
            fishAutoReadEnabled = !fishAutoReadEnabled
            getSharedPreferences("jarvis_voice", MODE_PRIVATE).edit()
                .putBoolean("fish_auto_read", fishAutoReadEnabled).apply()
            fishAutoReadButton.text = if (fishAutoReadEnabled) "Auto-bacakan: AKTIF" else "Auto-bacakan: MATI"
            voiceOutputStatus.text = if (fishAutoReadEnabled) "Jawaban baru akan dibacakan dengan Fish Audio." else "Auto-bacakan Fish Audio dimatikan."
        }
        addButton(voiceCard, "Hentikan audio") {
            fishAudioEngine.stop()
            voiceEngine.stopSpeaking()
            voiceOutputStatus.text = "Pemutaran suara dihentikan."
        }
        content.addView(voiceCard, sectionParams())

        addCollapsibleSection(content, "Pengaturan AI cloud", false) {
            addOutput(this, "Access key Worker disimpan terenkripsi di perangkat.")
            cloudKeyInput = EditText(this@MainActivity).apply {
                hint = "Worker access key"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setSingleLine(true)
                textSize = 14f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.rgb(126, 142, 166))
                background = roundedBackground(Color.rgb(14, 22, 39), dp(12))
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            addView(cloudKeyInput, sectionParams())
            addButton(this, "Simpan access key") { saveCloudAccessKey() }
        }

        addCollapsibleSection(content, "Diagnostik perangkat", false) {
            addSectionTitle(this, "SHIZUKU")
            shizukuStatus = addOutput(this, "Memeriksa koneksi Shizuku...")
            addButton(this, "Refresh status Shizuku") { refreshShizukuStatus() }
            addButton(this, "Minta izin Shizuku") { requestShizukuPermission() }
            addSectionTitle(this, "SYSTEM CHECK")
            addButton(this, "Jalankan pemeriksaan read-only") { runReadOnlySystemCheck() }
            diagnosticOutput = addOutput(this, "Pemeriksaan belum dijalankan.")
            addSectionTitle(this, "DEVICE OVERVIEW")
            addButton(this, "Tampilkan informasi perangkat") { runDeviceOverview() }
            deviceOverviewOutput = addOutput(this, "Informasi perangkat belum dimuat.")
        }

        addCollapsibleSection(content, "Kelola aplikasi", false) {
            appSearchInput = EditText(this@MainActivity).apply {
                hint = "Cari aplikasi..."
                setSingleLine(true)
                textSize = 14f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.rgb(126, 142, 166))
                background = roundedBackground(Color.rgb(14, 22, 39), dp(12))
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            addView(appSearchInput, sectionParams())
            addButton(this, "Cari aplikasi") { renderAppResults(appSearchInput.text.toString()) }
            addButton(this, "Refresh daftar aplikasi") { loadLaunchableApps() }
            appStatus = addOutput(this, "Memuat aplikasi...")
            appResults = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
            }
            addView(appResults, sectionParams())
        }

        scroll.addView(content)
        setContentView(scroll)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun makeCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBackground(Color.rgb(21, 30, 48), dp(18))
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun sectionParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(10) }

    private fun addCardHeading(parent: LinearLayout, title: String, subtitle: String) {
        parent.addView(TextView(this).apply {
            text = title
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }, sectionParams())
        parent.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(Color.rgb(151, 168, 195))
            setPadding(0, 0, 0, dp(10))
        }, sectionParams())
    }

    private fun addCollapsibleSection(
        parent: LinearLayout,
        title: String,
        initiallyExpanded: Boolean,
        contentBuilder: LinearLayout.() -> Unit
    ) {
        val card = makeCard()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (initiallyExpanded) View.VISIBLE else View.GONE
        }
        val toggle = TextView(this).apply {
            text = (if (initiallyExpanded) "⌄  " else "›  ") + title
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, dp(4), 0, dp(4))
            setOnClickListener {
                val expanded = body.visibility != View.VISIBLE
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                text = (if (expanded) "⌄  " else "›  ") + title
            }
        }
        card.addView(toggle)
        contentBuilder(body)
        card.addView(body)
        parent.addView(card, sectionParams())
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
        } else if (requestCode == wakeWordPermissionRequestCode) {
            val microphoneGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (microphoneGranted && notificationsGranted) {
                requestAssistantRole()
            } else {
                wakeWordStatus.text = "Izin mikrofon dan notifikasi diperlukan untuk standby Hey Jarvis."
            }
        } else if (requestCode == assistantRoleRequestCode) {
            updateWakeWordUi()
            if (isAssistantRoleHeld()) {
                wakeWordStatus.text = "Jarvis menjadi Default Assistant. Menyiapkan Hey Jarvis otomatis..."
            } else {
                wakeWordStatus.text = "Jarvis belum dipilih sebagai Default Assistant."
            }
        } else if (requestCode == autoReplyNotificationRequestCode) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (granted && hasNotificationListenerAccess()) {
                MessagingReplyRuleStore.setEnabled(this, true)
            }
            updateMessagingUi()
        }
    }

    private fun toggleHeyJarvis() {
        val missingPermissions = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missingPermissions.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            missingPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missingPermissions.isNotEmpty()) {
            requestPermissions(missingPermissions.toTypedArray(), wakeWordPermissionRequestCode)
            return
        }
        requestAssistantRole()
    }

    private fun isAssistantRoleHeld(): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val roleManager = getSystemService(RoleManager::class.java) ?: return false
        return roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
            roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < 29) {
            wakeWordStatus.text = "Android pada perangkat ini belum menyediakan pemilihan Default Assistant melalui RoleManager."
            return
        }
        val roleManager = getSystemService(RoleManager::class.java)
        if (roleManager == null || !roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            wakeWordStatus.text = "XOS tidak menyediakan role Default Assistant untuk aplikasi pihak ketiga."
            return
        }
        if (roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            updateWakeWordUi()
            wakeWordStatus.text = "Jarvis sudah menjadi Default Assistant. Wake word berjalan otomatis dari layanan sistem."
            return
        }
        try {
            startActivityForResult(
                roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT),
                assistantRoleRequestCode
            )
        } catch (error: Exception) {
            wakeWordStatus.text = "Tidak dapat membuka pemilihan assistant: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun updateWakeWordUi() {
        if (!::wakeWordButton.isInitialized || !::wakeWordStatus.isInitialized) return
        wakeWordButton.text = "Wake Word sementara diparkir"
        wakeWordButton.isEnabled = false
        wakeWordStatus.text = "Wake word dimatikan sementara. Fokus pengembangan sekarang adalah pesan otomatis WhatsApp."
    }

    private fun handleAssistantIntent(incoming: Intent?) {
        if (incoming?.action == ACTION_REQUEST_SCREEN_CAPTURE) {
            incoming.action = null
            window.decorView.post { requestScreenCapturePermission() }
        }
    }

    private fun requestScreenCapturePermission() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(manager.createScreenCaptureIntent(), screenCaptureRequestCode)
    }

    @Deprecated("Deprecated by Android; result API is retained for compatibility with the existing app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != screenCaptureRequestCode) return

        if (resultCode == RESULT_OK && data != null) {
            val captureIntent = Intent(this, JarvisScreenCaptureService::class.java).apply {
                action = JarvisScreenCaptureService.ACTION_START
                putExtra(JarvisScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(JarvisScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(captureIntent)
            } else {
                startService(captureIntent)
            }
            screenCaptureStatus?.text = "Izin diterima. Sesi screen capture sedang dimulai."
        } else {
            screenCaptureStatus?.text = "Screen capture dibatalkan. Tidak ada layar yang diambil."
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
        val lowerMessage = message.lowercase()
        val compactCommand = lowerMessage.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").replace(Regex("\\s+"), " ").trim().removePrefix("jarvis ").removeSuffix(" ya").trim()
        val enableRelaxMode = listOf(
            "aktifkan mode santai", "nyalakan mode santai", "mode santai on",
            "gw lagi mode santai", "gue lagi mode santai", "saya sedang mode santai",
            "aku lagi mode santai", "mulai mode santai"
        ).any { compactCommand == it }
        val disableRelaxMode = listOf(
            "matikan mode santai", "nonaktifkan mode santai", "mode santai off",
            "akhiri mode santai", "stop mode santai", "aktifkan mode fokus"
        ).any { compactCommand == it }
        if (enableRelaxMode) {
            if (!hasNotificationListenerAccess()) {
                cloudAiStatus.text = "Mode Santai belum aktif. Aktifkan Akses Notifikasi Jarvis di pengaturan Android, lalu ulangi perintah."
                openNotificationAccessSettings()
                return
            }
            SmartCallEscalationStore.setRelaxModeEnabled(this, true)
            updateMessagingUi()
            val reply = "Mode Santai aktif. Jarvis akan memantau percakapan WhatsApp pribadi. Setelah minimal 5 menit dan 3 pesan masuk, Jarvis dapat menawarkan panggilan. Volume dering hanya dinaikkan ke 100% setelah kontak menyetujui, dan tidak akan diturunkan otomatis."
            aiHistory.add(message to reply)
            latestCloudReply = reply
            cloudAiOutput.text = renderAiHistory()
            cloudAiOutput.visibility = View.VISIBLE
            cloudAiStatus.text = reply
            return
        }
        if (disableRelaxMode) {
            SmartCallEscalationStore.setRelaxModeEnabled(this, false)
            updateMessagingUi()
            val reply = "Mode Santai dimatikan. Volume dering tetap pada level terakhir; Jarvis tidak akan menaikkan atau mengubahnya lagi."
            aiHistory.add(message to reply)
            latestCloudReply = reply
            cloudAiOutput.text = renderAiHistory()
            cloudAiOutput.visibility = View.VISIBLE
            cloudAiStatus.text = reply
            return
        }
        if ((lowerMessage.contains("matikan") || lowerMessage.contains("nonaktifkan") || lowerMessage.contains("stop")) &&
            (lowerMessage.contains("auto-reply") || lowerMessage.contains("auto reply") || lowerMessage.contains("balasan otomatis"))
        ) {
            MessagingReplyRuleStore.setEnabled(this, false)
            val reply = "Siap. Balasan otomatis Jarvis dimatikan."
            aiHistory.add(message to reply)
            latestCloudReply = reply
            cloudAiOutput.text = renderAiHistory()
            cloudAiOutput.visibility = View.VISIBLE
            cloudAiStatus.text = reply
            updateMessagingUi()
            return
        }
        if (MessagingInstructionParser.looksLikeRuleInstruction(message)) {
            configureMessagingRule(message)
            return
        }
        if (cloudAiBusy) {
            cloudAiStatus.text = "Jarvis masih memproses pesan sebelumnya."
            return
        }
        if (handleLocalCommand(message)) return

        val historyQuestion = MessagingChatHistoryStore.isHistoryRelatedQuery(this, message)
        val historyEnabled = MessagingChatHistoryStore.isEnabled(this)
        if (historyQuestion && !historyEnabled) {
            val localReply = "Arsip riwayat WhatsApp belum diaktifkan. Aktifkan tombol 'Mulai simpan riwayat chat' di bagian WhatsApp dulu. Jarvis hanya bisa mengingat pesan sejak fitur itu aktif."
            aiHistory.add(message to localReply)
            while (aiHistory.size > 6) aiHistory.removeAt(0)
            latestCloudReply = localReply
            cloudAiOutput.text = renderAiHistory()
            cloudAiOutput.visibility = View.VISIBLE
            cloudAiStatus.text = localReply
            return
        }
        if (historyQuestion && MessagingChatHistoryStore.messageCount(this) == 0) {
            val localReply = "Belum ada pesan WhatsApp yang tersimpan. Pastikan Akses Notifikasi Jarvis aktif dan arsip riwayat dinyalakan, lalu tunggu pesan baru masuk."
            aiHistory.add(message to localReply)
            while (aiHistory.size > 6) aiHistory.removeAt(0)
            latestCloudReply = localReply
            cloudAiOutput.text = renderAiHistory()
            cloudAiOutput.visibility = View.VISIBLE
            cloudAiStatus.text = localReply
            return
        }
        if (!cloudAiEngine.hasAccessKey) {
            cloudAiStatus.text = "Simpan Worker access key terlebih dahulu."
            return
        }

        cloudAiBusy = true
        cloudAiStatus.text = "Menghubungkan ke Cloudflare Workers AI..."
        cloudAiOutput.text = renderAiHistory(message, "Menghubungkan ke AI cloud...")
        scrollConversationToBottom()
        val historySnapshot = aiHistory.toList()
        backgroundExecutor.execute {
            var reply = ""
            var error: String? = null
            try {
                val whatsappContext = if (historyQuestion && historyEnabled) {
                    MessagingChatHistoryStore.buildRelevantContext(this, message)
                } else {
                    ""
                }
                if (whatsappContext.isNotBlank()) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            cloudAiStatus.text = "Mengirim cuplikan riwayat WhatsApp yang relevan ke AI cloud..."
                        }
                    }
                }
                reply = cloudAiEngine.generate(message, historySnapshot, whatsappContext)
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
                        cloudAiOutput.text = visibleHistory.ifBlank {
                            "Kamu: $message\n\nJarvis: $reply"
                        }
                        cloudAiOutput.visibility = View.VISIBLE
                        cloudAiOutput.invalidate()
                        scrollConversationToBottom()
                        if (fishAutoReadEnabled) {
                            speakWithFishAudio(reply)
                        }
                    } else {
                        cloudAiStatus.text = "AI cloud belum bisa menjawab: ${error ?: "Respons kosong"}"
                        cloudAiOutput.text = renderAiHistory(message, "Gagal mendapatkan jawaban.")
                        scrollConversationToBottom()
                    }
                }
            }
        }
    }

    private fun configureMessagingRule(message: String) {
        if (cloudAiBusy) {
            cloudAiStatus.text = "Jarvis masih memproses pesan sebelumnya."
            return
        }
        if (!cloudAiEngine.hasAccessKey) {
            cloudAiStatus.text = "Simpan Worker access key terlebih dahulu untuk memahami aturan auto-reply."
            return
        }

        cloudAiBusy = true
        cloudAiStatus.text = "Memahami aturan pesan otomatis..."
        cloudAiOutput.text = renderAiHistory(message, "Sedang mengatur aturan auto-reply...")
        scrollConversationToBottom()

        backgroundExecutor.execute {
            var rule: MessagingReplyRule? = null
            var error: String? = null
            try {
                rule = MessagingInstructionParser.parse(cloudAiEngine, message)
            } catch (failure: Exception) {
                error = failure.message ?: failure.javaClass.simpleName
            }
            runOnUiThread {
                cloudAiBusy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                val configuredRule = rule
                if (configuredRule != null) {
                    MessagingReplyRuleStore.save(this, configuredRule)
                    val targetLabel = if (configuredRule.target == "*") "semua kontak WhatsApp pribadi" else configuredRule.target.replace(" | ", " dan ")
                    val outgoingReply = configuredRule.replyText ?: configuredRule.instruction
                    val reply = "Siap. Aturan untuk $targetLabel sudah disimpan. Setiap ada pesan baru, AI Jarvis akan membaca isi notifikasi dan menyusun balasan sesuai konteks. Arah balasannya: \"$outgoingReply\""
                    aiHistory.add(message to reply)
                    while (aiHistory.size > 6) aiHistory.removeAt(0)
                    latestCloudReply = reply
                    cloudAiOutput.text = renderAiHistory()
                    cloudAiOutput.visibility = View.VISIBLE
                    cloudAiStatus.text = "Aturan auto-reply berhasil disimpan."
                    updateMessagingUi()
                    scrollConversationToBottom()
                } else {
                    val reply = "Gw belum bisa memastikan siapa target pesan atau aturan balasannya. Coba sebutkan nama kontaknya atau bilang dengan jelas kalau aturannya berlaku untuk siapa pun."
                    aiHistory.add(message to reply)
                    while (aiHistory.size > 6) aiHistory.removeAt(0)
                    latestCloudReply = reply
                    cloudAiOutput.text = renderAiHistory()
                    cloudAiOutput.visibility = View.VISIBLE
                    cloudAiStatus.text = "Aturan belum disimpan: " + (error ?: "instruksi belum jelas")
                    scrollConversationToBottom()
                }
            }
        }
    }

    private fun hasNotificationListenerAccess(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        return enabledListeners.split(':').any { value ->
            android.content.ComponentName.unflattenFromString(value)?.packageName == packageName
        }
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            messagingAutoReplyStatus.text = "Pengaturan akses notifikasi tidak tersedia di perangkat ini."
        }
    }

    private fun toggleSmartCallMode() {
        if (!hasNotificationListenerAccess()) {
            messagingAutoReplyStatus.text = "Aktifkan akses notifikasi Jarvis di Pengaturan Android dulu."
            openNotificationAccessSettings()
            return
        }
        val enabled = !SmartCallEscalationStore.isRelaxModeEnabled(this)
        SmartCallEscalationStore.setRelaxModeEnabled(this, enabled)
        updateMessagingUi()
    }

    private fun toggleMessagingHistory() {
        val enabled = MessagingChatHistoryStore.isEnabled(this)
        if (!enabled && !hasNotificationListenerAccess()) {
            messagingHistoryStatus.text = "Aktifkan akses notifikasi Jarvis di Pengaturan Android dulu, lalu tekan tombol arsip lagi."
            openNotificationAccessSettings()
            return
        }
        MessagingChatHistoryStore.setEnabled(this, !enabled)
        updateMessagingUi()
    }

    private fun toggleMessagingAutoReply() {
        if (MessagingReplyRuleStore.all(this).isEmpty()) {
            messagingAutoReplyStatus.text = "Belum ada aturan. Tulis instruksi auto-reply di chat Jarvis terlebih dahulu."
            return
        }
        if (!hasNotificationListenerAccess()) {
            messagingAutoReplyStatus.text = "Aktifkan akses notifikasi Jarvis di Pengaturan Android dulu."
            openNotificationAccessSettings()
            return
        }
        MessagingReplyRuleStore.setEnabled(this, !MessagingReplyRuleStore.isEnabled(this))
        updateMessagingUi()
    }

    private fun updateMessagingUi() {
        if (!::messagingAutoReplyStatus.isInitialized) return
        val rules = MessagingReplyRuleStore.all(this)
        val hasAccess = hasNotificationListenerAccess()
        val enabled = MessagingReplyRuleStore.isEnabled(this)
        messagingAutoReplyStatus.text = when {
            rules.isEmpty() -> "Belum ada aturan auto-reply."
            !hasAccess -> "Aturan tersimpan, tetapi akses notifikasi Jarvis belum diaktifkan."
            enabled -> "AUTO-REPLY AKTIF • WhatsApp pribadi dipantau melalui notifikasi."
            else -> "AUTO-REPLY MATI • Aturan tersimpan dan siap diaktifkan."
        }
        messagingRulesOutput.text = if (rules.isEmpty()) {
            "Belum ada aturan balasan otomatis."
        } else {
            rules.joinToString("\n\n") { item ->
                val target = if (item.target == "*") "Semua kontak" else item.target
                val outgoingReply = item.replyText
                if (!outgoingReply.isNullOrBlank()) {
                    "$target:\nAI menyesuaikan balasan dengan pesan masuk. Arah balasan: $outgoingReply"
                } else {
                    "$target:\nPanduan balasan lama: ${item.instruction}"
                }
            }
        }
        messagingAutoReplyToggle.text = if (enabled) "Matikan auto-reply" else "Aktifkan auto-reply"

        val historyEnabled = MessagingChatHistoryStore.isEnabled(this)
        val archivedCount = MessagingChatHistoryStore.messageCount(this)
        messagingHistoryStatus.text = when {
            historyEnabled && !hasAccess ->
                "ARSIP RIWAYAT AKTIF • Akses notifikasi perlu diaktifkan kembali. Tersimpan: $archivedCount pesan."
            historyEnabled ->
                "ARSIP RIWAYAT AKTIF • Menyimpan pesan WhatsApp pribadi dari notifikasi. Tersimpan: $archivedCount pesan."
            else ->
                "ARSIP RIWAYAT MATI • Tidak ada pesan baru yang disimpan. Arsip yang sudah ada tetap tersimpan."
        }
        messagingHistoryToggle.text = if (historyEnabled) "Matikan arsip riwayat chat" else "Mulai simpan riwayat chat"
        messagingDiagnosticsOutput.text = "Diagnostik terakhir: " + MessagingReplyDiagnostics.latest(this)
        val relaxMode = SmartCallEscalationStore.isRelaxModeEnabled(this)
        smartCallModeStatus.text = when {
            !hasAccess && relaxMode -> "Mode Santai tersimpan, tetapi akses notifikasi perlu diaktifkan kembali."
            relaxMode -> "MODE SANTAI AKTIF • Panggilan hanya ditawarkan setelah 5 menit dan persetujuan kontak."
            else -> "MODE SANTAI MATI • Fitur Smart Call tidak berjalan."
        }
        smartCallModeToggle.text = if (relaxMode) "Matikan Mode Santai" else "Aktifkan Mode Santai"
    }

    private fun scrollConversationToBottom() {
        if (!::conversationScroll.isInitialized) return
        conversationScroll.post {
            conversationScroll.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun speakWithFishAudio(text: String) {
        if (text.isBlank()) return
        voiceOutputStatus.text = "Mengirim teks ke Fish Audio..."
        backgroundExecutor.execute {
            try {
                val audio = cloudAiEngine.synthesizeSpeech(text)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        try {
                            fishAudioEngine.play(audio) { status ->
                                if (!isFinishing && !isDestroyed) voiceOutputStatus.text = status
                            }
                        } catch (error: Exception) {
                            voiceOutputStatus.text = "Fish Audio gagal diputar. Menggunakan suara Android."
                            voiceEngine.speak(text)
                        }
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        voiceOutputStatus.text = "Fish Audio belum siap: ${error.message ?: "Worker belum diperbarui"}. Memakai TTS Android."
                        voiceEngine.speak(text)
                    }
                }
            }
        }
    }

    private fun handleLocalCommand(message: String): Boolean {
        val result = LocalCommandEngine.interpret(message, installedApps)
        val recognized = result.actionType != "none" ||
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
            "screen_read" -> JarvisAccessibilityService.readScreen()
            "screen_scroll_down" -> if (JarvisAccessibilityService.scrollScreen(true)) "Layar digulir ke bawah." else "Aksesibilitas belum aktif atau layar tidak bisa digulir."
            "screen_scroll_up" -> if (JarvisAccessibilityService.scrollScreen(false)) "Layar digulir ke atas." else "Aksesibilitas belum aktif atau layar tidak bisa digulir."
            "screen_back" -> if (JarvisAccessibilityService.goBack()) "Kembali." else "Aksesibilitas belum aktif."
            "screen_click" -> if (JarvisAccessibilityService.clickText(result.actionQuery)) "Elemen diketuk: ${result.actionQuery}." else "Elemen tidak ditemukan atau tidak bisa diketuk."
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
        cloudAiOutput.text = aiHistory.takeLast(6).joinToString("\n\n") { (user, assistant) ->
            "Kamu: $user\n\nJarvis: $assistant"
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
            textSize = 12f
            letterSpacing = 0.12f
            setTextColor(Color.rgb(133, 166, 220))
            setPadding(0, dp(18), 0, dp(8))
        })
    }

    private fun addOutput(parent: LinearLayout, initial: String): TextView {
        return TextView(this).apply {
            text = initial
            textSize = 13f
            setTextColor(Color.rgb(191, 203, 224))
            setPadding(dp(2), dp(8), dp(2), dp(8))
            parent.addView(this, matchWidth())
        }
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit): Button {
        val button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(48, 91, 160), dp(12))
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { action() }
        }
        parent.addView(button, sectionParams())
        return button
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
        if (::fishAudioEngine.isInitialized) fishAudioEngine.release()
        backgroundExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_REQUEST_SCREEN_CAPTURE = "com.daffa.jarvis.REQUEST_SCREEN_CAPTURE"
    }
}
