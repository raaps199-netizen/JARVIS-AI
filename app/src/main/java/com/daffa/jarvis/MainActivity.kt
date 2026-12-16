package com.daffa.jarvis

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.ActivityManager
import android.app.role.RoleManager
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.provider.CalendarContract
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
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
    private lateinit var messagingApprovalStatus: TextView
    private lateinit var messagingApprovalToggle: Button
    private lateinit var messagingMentionAliasesInput: EditText
    private lateinit var messagingActivityStatus: TextView
    private lateinit var smartCallModeStatus: TextView
    private lateinit var dashboardScroll: ScrollView
    private lateinit var pageContainer: LinearLayout
    private lateinit var pageTitle: TextView
    private lateinit var backHomeButton: Button
    private val sectionPages = linkedMapOf<String, LinearLayout>()
    private lateinit var smartCallModeToggle: Button
    private lateinit var messagingAutoReplyToggle: Button
    private lateinit var contextAwarenessStatus: TextView
    private lateinit var contextAwarenessToggle: Button
    private lateinit var contextGoalInput: EditText
    private lateinit var memoryStatus: TextView
    private lateinit var selfAwarenessStatus: TextView
    private lateinit var memoryInput: EditText
    private val personalMemoryAttachmentRequestCode = 1008
    private val autoReplyNotificationRequestCode = 1006
    private val approvalNotificationRequestCode = 1007
    private var cloudAiBusy = false
    private var centralCommandStatus: TextView? = null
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
        updateAssistantCapabilitiesUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAssistantIntent(intent)
    }

    private fun buildDashboard() {
        dashboardScroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(15, 23, 36))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(24))
        }

        val header = makeCard()
        header.addView(TextView(this).apply {
            text = "JARVIS"
            textSize = 27f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        header.addView(TextView(this).apply {
            text = "PERSONAL ASSISTANT"
            textSize = 11f
            letterSpacing = 0.10f
            setTextColor(Color.rgb(164, 177, 196))
            setPadding(0, dp(3), 0, dp(2))
        })
        root.addView(header, sectionParams())

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        backHomeButton = addButton(navigation, "← Beranda") { showSection("home") }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(42)
            ).apply { bottomMargin = 0 }
        }
        pageTitle = TextView(this).apply {
            text = "Beranda"
            textSize = 18f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(10), 0, 0, 0)
        }
        navigation.addView(pageTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(navigation, sectionParams())

        pageContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(pageContainer, matchWidth())
        dashboardScroll.addView(root)
        setContentView(dashboardScroll)

        // Beranda: compact category tiles instead of stacking every control on one screen.
        val home = createSectionPage("home", "Beranda", "Pilih divisi untuk membuka fitur Jarvis.")
        val overview = makeCard()
        addOutput(overview, "AI cloud: " + if (cloudAiEngine.hasAccessKey) "konfigurasi tersimpan" else "access key belum disimpan")
        addOutput(overview, "WhatsApp: kelola arsip lokal, auto-reply, dan Mode Santai.")
        home.addView(overview, sectionParams())

        val commandCard = makeCard()
        addCardHeading(commandCard, "Pusat perintah", "Tulis atau ucapkan kebutuhan lu. Jarvis memilih fitur dan memeriksa hasilnya.")
        val homeCommandInput = EditText(this).apply {
            hint = "Contoh: cari video fisika di YouTube..."
            textSize = 14f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        commandCard.addView(homeCommandInput, sectionParams())
        centralCommandStatus = addOutput(commandCard, "Siap menerima perintah. Tindakan penting akan dimintai konfirmasi.")
        addButton(commandCard, "Jalankan perintah") {
            val command = homeCommandInput.text.toString().trim()
            if (command.isBlank()) centralCommandStatus?.text = "Tulis dulu perintahnya."
            else {
                centralCommandStatus?.text = "Sedang memahami perintah..."
                sendToCloudAi(command)
                homeCommandInput.setText("")
            }
        }
        home.addView(commandCard, sectionParams())

        addDivisionRow(
            home,
            "Percakapan AI", "Chat dan tanya jawab dengan Jarvis.", "chat",
            "WhatsApp", "Arsip chat, auto-reply, dan Mode Santai.", "whatsapp"
        )
        addDivisionRow(
            home,
            "Kontrol layar", "Baca layar dan navigasi perangkat.", "screen",
            "Suara", "Input suara dan pembaca jawaban.", "voice"
        )
        addDivisionRow(
            home,
            "Pengaturan AI", "Access key dan koneksi cloud.", "settings",
            "Diagnostik", "Shizuku dan informasi perangkat.", "diagnostics"
        )
        addDivisionRow(
            home,
            "Kelola aplikasi", "Cari dan buka aplikasi terpasang.", "apps",
            "Otak Jarvis", "Memori dan pemahaman konteks proaktif.", "assistant"
        )

        // Divisi 1: AI conversation.
        val chatPage = createSectionPage("chat", "Percakapan AI", "Tanya apa saja melalui AI cloud.")
        val chatCard = makeCard()
        cloudAiStatus = addOutput(
            chatCard,
            if (cloudAiEngine.hasAccessKey) "Konfigurasi AI cloud tersedia."
            else "Access key Worker belum disimpan."
        )
        conversationScroll = ScrollView(this).apply {
            isFillViewport = false
            isNestedScrollingEnabled = false
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        cloudAiOutput = TextView(this).apply {
            text = "Percakapan Jarvis akan muncul di sini."
            textSize = 14f
            setTextColor(Color.rgb(224, 230, 239))
            setPadding(dp(4), dp(6), dp(4), dp(6))
            setTextIsSelectable(true)
        }
        conversationScroll.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN,
                android.view.MotionEvent.ACTION_MOVE -> dashboardScroll.requestDisallowInterceptTouchEvent(true)
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> dashboardScroll.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        conversationScroll.addView(cloudAiOutput)
        chatCard.addView(conversationScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(250)
        ).apply { bottomMargin = dp(10) })
        cloudAiInput = EditText(this).apply {
            hint = "Tulis pesan ke Jarvis..."
            textSize = 14f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        chatCard.addView(cloudAiInput, sectionParams())
        addButton(chatCard, "Kirim pesan") {
            sendToCloudAi(cloudAiInput.text.toString())
            cloudAiInput.setText("")
        }
        addButton(chatCard, "Bacakan jawaban") {
            if (latestCloudReply.isNotBlank()) speakWithFishAudio(latestCloudReply)
        }
        chatPage.addView(chatCard, sectionParams())

        // Divisi 2: Assistant intelligence.
        val assistantPage = createSectionPage(
            "assistant",
            "Otak Jarvis",
            "Integrasi perangkat, pemahaman konteks, dan memori jangka panjang."
        )
        val contextCard = makeCard()
        addCardHeading(
            contextCard,
            "Proactive Context Awareness",
            "Jarvis menyimpan nama aplikasi yang sedang dibuka dan tujuan kerja yang lu tetapkan."
        )
        contextAwarenessStatus = addOutput(contextCard, JarvisProactiveContextStore.status(this))
        contextGoalInput = EditText(this).apply {
            hint = "Contoh: Gw sedang menyusun laporan SmartPlant"
            setSingleLine(false)
            minLines = 2
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setText(JarvisProactiveContextStore.activeGoal(this@MainActivity))
        }
        contextCard.addView(contextGoalInput, sectionParams())
        addButton(contextCard, "Simpan tujuan aktif") {
            JarvisProactiveContextStore.setActiveGoal(this, contextGoalInput.text.toString())
            updateAssistantCapabilitiesUi()
        }
        contextAwarenessToggle = addButton(contextCard, "Aktifkan pemahaman konteks") {
            val enabled = !JarvisProactiveContextStore.isEnabled(this)
            JarvisProactiveContextStore.setEnabled(this, enabled)
            updateAssistantCapabilitiesUi()
            if (enabled) {
                cloudAiStatus.text = "Pemahaman konteks aktif. Pastikan layanan Aksesibilitas Jarvis juga aktif."
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        addOutput(
            contextCard,
            "Privasi: hanya nama aplikasi dan urutannya yang dicatat saat pemantauan aktif. Jarvis tidak merekam isi layar, ketikan, atau notifikasi lewat fitur ini."
        )
        assistantPage.addView(contextCard, sectionParams())

        val memoryCard = makeCard()
        addCardHeading(
            memoryCard,
            "Multimodal Memory",
            "Simpan catatan pribadi dan referensi gambar, dokumen, audio, atau video."
        )
        memoryInput = EditText(this).apply {
            hint = "Tulis hal yang perlu Jarvis ingat atau keterangan lampiran..."
            setSingleLine(false)
            minLines = 3
            maxLines = 6
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        memoryCard.addView(memoryInput, sectionParams())
        addButton(memoryCard, "Simpan catatan ke memori") {
            val note = memoryInput.text.toString().trim()
            if (note.isBlank()) {
                memoryStatus.text = "Tulis dulu informasi yang ingin disimpan."
            } else if (JarvisMemoryStore.saveText(this, note.take(100), note)) {
                memoryInput.setText("")
                updateAssistantCapabilitiesUi()
            } else {
                memoryStatus.text = "Catatan tidak berhasil disimpan."
            }
        }
        addButton(memoryCard, "Tambahkan gambar / dokumen / audio / video") {
            selectPersonalMemoryAttachment()
        }
        memoryStatus = addOutput(memoryCard, "Memori belum dimuat.")
        addButton(memoryCard, "Hapus semua memori") {
            AlertDialog.Builder(this)
                .setTitle("Hapus seluruh memori Jarvis?")
                .setMessage("Catatan dan referensi lampiran yang tersimpan akan dihapus dari memori lokal Jarvis.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ ->
                    JarvisMemoryStore.clear(this)
                    updateAssistantCapabilitiesUi()
                }
                .show()
        }
        addOutput(
            memoryCard,
            "Lampiran disimpan sebagai referensi lokal beserta keterangan yang lu tulis. Di versi ini AI memakai catatan dan metadata lampiran; pemahaman isi gambar/audio secara otomatis memerlukan integrasi vision/audio cloud yang terpisah."
        )
        assistantPage.addView(memoryCard, sectionParams())

        val selfAwarenessCard = makeCard()
        addCardHeading(
            selfAwarenessCard,
            "Self-awareness operasional",
            "Profil kemampuan dan kondisi Jarvis yang dibaca langsung dari APK."
        )
        selfAwarenessStatus = addOutput(selfAwarenessCard, JarvisSelfAwareness.buildDashboardSummary(this))
        addButton(selfAwarenessCard, "Perbarui profil kemampuan") {
            selfAwarenessStatus.text = JarvisSelfAwareness.buildDashboardSummary(this)
        }
        addOutput(
            selfAwarenessCard,
            "Profil ini memuat status fitur, izin, dan metadata perangkat. Profil tidak membaca isi chat, layar, atau catatan pribadi."
        )
        assistantPage.addView(selfAwarenessCard, sectionParams())

        // Divisi 2: WhatsApp.
        val whatsappPage = createSectionPage("whatsapp", "WhatsApp", "Pengelolaan pesan dan memori percakapan.")
        val messagingCard = makeCard()
        addCardHeading(messagingCard, "Status akses", "Jarvis membaca pesan pribadi melalui notifikasi WhatsApp.")
        messagingAutoReplyStatus = addOutput(messagingCard, "Memeriksa izin notifikasi...")
        addButton(messagingCard, "Atur akses notifikasi Android") { openNotificationAccessSettings() }
        addDivider(messagingCard)

        addCardHeading(messagingCard, "Asisten persetujuan WhatsApp", "Pantau notifikasi meski Auto-reply mati. Jarvis akan bertanya sebelum mengirim balasan.")
        messagingApprovalStatus = addOutput(messagingCard, "Asisten persetujuan WhatsApp belum aktif.")
        messagingApprovalToggle = addButton(messagingCard, "Aktifkan pantauan & persetujuan") {
            toggleMessagingApprovalAssistant()
        }
        addOutput(messagingCard, "Nama/nomor yang dipakai saat grup menandai lu. Pisahkan beberapa alias dengan koma.")
        messagingMentionAliasesInput = EditText(this).apply {
            hint = "Daffa, Daf, +62..."
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setText(MessagingApprovalAssistantStore.mentionAliases(this@MainActivity))
        }
        messagingCard.addView(messagingMentionAliasesInput, sectionParams())
        addButton(messagingCard, "Simpan nama / nomor mention") {
            MessagingApprovalAssistantStore.setMentionAliases(
                this,
                messagingMentionAliasesInput.text.toString()
            )
            messagingApprovalStatus.text = "Alias mention disimpan."
        }
        addOutput(
            messagingCard,
            "Chat pribadi: Jarvis menampilkan pesan dan tombol Balas. Grup: konteks notifikasi dipantau, lalu Jarvis meminta arahan saat nama/nomor lu terdeteksi di mention. Balasan hanya terkirim setelah lu menekan Balas dan mengirim teks. Cuplikan konteks grup yang terdeteksi dikirim ke AI cloud untuk diringkas."
        )
        addDivider(messagingCard)

        addCardHeading(messagingCard, "Arsip riwayat chat", "Simpan pesan baru yang muncul di notifikasi.")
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
            "Arsip lokal hanya menangkap pesan pribadi yang muncul di notifikasi setelah diaktifkan, serta balasan Jarvis. Pesan lama, chat grup, dan pesan keluar yang lu ketik manual mungkin tidak tercatat. Saat ditanya, cuplikan relevan dikirim ke AI cloud."
        )
        addDivider(messagingCard)

        addCardHeading(messagingCard, "Status aktivitas", "Kasih tahu Jarvis aktivitas lu dan biarkan AI menjawab chat pribadi sesuai konteks.")
        messagingActivityStatus = addOutput(messagingCard, "STATUS AKTIVITAS MATI • Belum ada aktivitas yang dibagikan.")
        addButton(messagingCard, "Selesai / matikan status aktivitas") {
            stopMessagingActivityStatus()
        }
        addOutput(
            messagingCard,
            "Contoh: \"Gw mau ngedit, kalau ada yang WA balas dan kasih tahu gw lagi ngedit, kecuali grup.\" Status tetap aktif sampai lu bilang selesai atau mengganti aktivitas."
        )
        addDivider(messagingCard)

        addCardHeading(messagingCard, "Auto-reply", "Balasan otomatis sesuai aturan yang lu buat.")
        messagingRulesOutput = addOutput(messagingCard, "Belum ada aturan balasan otomatis.")
        messagingAutoReplyToggle = addButton(messagingCard, "Aktifkan auto-reply") {
            toggleMessagingAutoReply()
        }
        addButton(messagingCard, "Hapus semua aturan") {
            MessagingReplyRuleStore.clear(this)
            MessagingActivityStatusStore.clear(this)
            updateMessagingUi()
            messagingAutoReplyStatus.text = "Semua aturan balasan otomatis dan status aktivitas sudah dihapus."
        }
        addOutput(messagingCard, "Isi pesan yang tertangkap diproses AI untuk menyusun balasan sesuai aturan.")
        addDivider(messagingCard)

        addCardHeading(messagingCard, "Mode Santai", "Koordinasi panggilan saat percakapan memang membutuhkannya.")
        smartCallModeStatus = addOutput(messagingCard, "Mode Santai nonaktif.")
        smartCallModeToggle = addButton(messagingCard, "Aktifkan Mode Santai") { toggleSmartCallMode() }
        addOutput(
            messagingCard,
            "Setelah minimal 5 menit dan 3 pesan masuk, Jarvis dapat menawarkan panggilan bila sesuai konteks. Volume dering dinaikkan setelah kontak menyetujui. Mode senyap, getar, dan Jangan Ganggu tetap dihormati."
        )
        messagingDiagnosticsOutput = addOutput(messagingCard, "Diagnostik: belum ada event.")
        addButton(messagingCard, "Refresh status WhatsApp") { updateMessagingUi() }
        whatsappPage.addView(messagingCard, sectionParams())

        // Divisi 3: screen controls.
        val screenPage = createSectionPage("screen", "Kontrol layar", "Baca teks layar dan navigasikan perangkat setelah izin diberikan.")
        val screenCard = makeCard()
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
        screenPage.addView(screenCard, sectionParams())

        // Divisi 4: voice.
        val voicePage = createSectionPage("voice", "Suara", "Input suara, wake word, dan keluaran audio.")
        val wakeCard = makeCard()
        addCardHeading(wakeCard, "Hey Jarvis", "Wake word sementara diparkir.")
        wakeWordStatus = addOutput(wakeCard, "Periksa status Default Assistant.")
        wakeWordButton = addButton(wakeCard, "Jadikan Default Assistant") { toggleHeyJarvis() }
        addOutput(wakeCard, "Saat fitur wake word aktif, Android menampilkan indikator mikrofon dan notifikasi layanan.")
        voicePage.addView(wakeCard, sectionParams())

        val voiceCard = makeCard()
        addCardHeading(voiceCard, "Kontrol suara", "Ubah ucapan menjadi teks dan bacakan jawaban.")
        voiceInputStatus = addOutput(voiceCard, "Input suara belum dimulai.")
        voiceTranscriptInput = EditText(this).apply {
            hint = "Hasil transkripsi akan muncul di sini..."
            textSize = 14f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        voiceCard.addView(voiceTranscriptInput, sectionParams())
        addButton(voiceCard, "Mulai mendengarkan") { requestMicrophoneAndListen() }
        addButton(voiceCard, "Kirim transkripsi ke Jarvis") {
            sendToCloudAi(voiceTranscriptInput.text.toString())
        }
        voiceOutputStatus = addOutput(voiceCard, "Fish Audio belum dikonfigurasi pada Worker.")
        fishAutoReadButton = addButton(
            voiceCard,
            if (fishAutoReadEnabled) "Auto-bacakan: AKTIF" else "Auto-bacakan: MATI"
        ) {
            fishAutoReadEnabled = !fishAutoReadEnabled
            getSharedPreferences("jarvis_voice", MODE_PRIVATE).edit()
                .putBoolean("fish_auto_read", fishAutoReadEnabled).apply()
            fishAutoReadButton.text = if (fishAutoReadEnabled) "Auto-bacakan: AKTIF" else "Auto-bacakan: MATI"
            voiceOutputStatus.text = if (fishAutoReadEnabled) {
                "Jawaban baru akan dibacakan dengan Fish Audio."
            } else {
                "Auto-bacakan Fish Audio dimatikan."
            }
        }
        addButton(voiceCard, "Hentikan audio") {
            fishAudioEngine.stop()
            voiceEngine.stopSpeaking()
            voiceOutputStatus.text = "Pemutaran suara dihentikan."
        }
        voicePage.addView(voiceCard, sectionParams())

        // Divisi 5: cloud settings.
        val settingsPage = createSectionPage("settings", "Pengaturan AI", "Pengaturan koneksi AI cloud.")
        val settingsCard = makeCard()
        addCardHeading(settingsCard, "Cloudflare Worker", "Access key disimpan terenkripsi di perangkat.")
        addOutput(settingsCard, if (cloudAiEngine.hasAccessKey) "Status: access key tersimpan." else "Status: access key belum disimpan.")
        cloudKeyInput = EditText(this).apply {
            hint = "Worker access key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        settingsCard.addView(cloudKeyInput, sectionParams())
        addButton(settingsCard, "Simpan access key") { saveCloudAccessKey() }
        settingsPage.addView(settingsCard, sectionParams())

        // Divisi 6: diagnostics.
        val diagnosticsPage = createSectionPage("diagnostics", "Diagnostik", "Status Shizuku dan informasi sistem perangkat.")
        val shizukuCard = makeCard()
        addCardHeading(shizukuCard, "Shizuku", "Koneksi untuk fitur sistem yang memerlukan izin.")
        shizukuStatus = addOutput(shizukuCard, "Memeriksa koneksi Shizuku...")
        addButton(shizukuCard, "Refresh status Shizuku") { refreshShizukuStatus() }
        addButton(shizukuCard, "Minta izin Shizuku") { requestShizukuPermission() }
        addDivider(shizukuCard)
        addCardHeading(shizukuCard, "System check", "Pemeriksaan sistem read-only.")
        addButton(shizukuCard, "Jalankan pemeriksaan") { runReadOnlySystemCheck() }
        diagnosticOutput = addOutput(shizukuCard, "Pemeriksaan belum dijalankan.")
        addDivider(shizukuCard)
        addCardHeading(shizukuCard, "Device overview", "Informasi perangkat dan kapasitas.")
        addButton(shizukuCard, "Tampilkan informasi perangkat") { runDeviceOverview() }
        deviceOverviewOutput = addOutput(shizukuCard, "Informasi perangkat belum dimuat.")
        diagnosticsPage.addView(shizukuCard, sectionParams())

        // Divisi 7: installed apps.
        val appsPage = createSectionPage("apps", "Kelola aplikasi", "Cari dan buka aplikasi yang memiliki launcher.")
        val appsCard = makeCard()
        appSearchInput = EditText(this).apply {
            hint = "Cari nama aplikasi..."
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(145, 158, 177))
            background = roundedBackground(Color.rgb(16, 27, 43), dp(8))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        appsCard.addView(appSearchInput, sectionParams())
        addButton(appsCard, "Cari aplikasi") { renderAppResults(appSearchInput.text.toString()) }
        addButton(appsCard, "Refresh daftar aplikasi") { loadLaunchableApps() }
        appStatus = addOutput(appsCard, "Memuat aplikasi...")
        appResults = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        appsCard.addView(appResults, sectionParams())
        appsPage.addView(appsCard, sectionParams())

        val aboutPage = createSectionPage("about", "Tentang Jarvis", "Ringkasan divisi dan cakupan fitur.")
        val aboutCard = makeCard()
        addOutput(aboutCard, "Percakapan AI: chat dengan model cloud.")
        addOutput(aboutCard, "WhatsApp: arsip notifikasi lokal, auto-reply, dan Mode Santai.")
        addOutput(aboutCard, "Kontrol layar: baca teks layar dan navigasi setelah izin.")
        addOutput(aboutCard, "Suara: input mikrofon dan pembaca jawaban.")
        addOutput(aboutCard, "Pengaturan AI: simpan access key Worker.")
        addOutput(aboutCard, "Diagnostik: Shizuku dan informasi perangkat.")
        addOutput(aboutCard, "Kelola aplikasi: cari dan buka aplikasi yang terpasang.")
        aboutPage.addView(aboutCard, sectionParams())

        showSection("home")
    }

    private fun createSectionPage(key: String, title: String, subtitle: String): LinearLayout {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        page.addView(TextView(this).apply {
            text = subtitle
            textSize = 13f
            setTextColor(Color.rgb(163, 175, 192))
            setPadding(dp(2), 0, dp(2), dp(12))
        }, matchWidth())
        sectionPages[key] = page
        pageContainer.addView(page, matchWidth())
        return page
    }

    private fun showSection(key: String) {
        sectionPages.forEach { (name, page) ->
            page.visibility = if (name == key) View.VISIBLE else View.GONE
        }
        val titles = mapOf(
            "home" to "Beranda",
            "chat" to "Percakapan AI",
            "whatsapp" to "WhatsApp",
            "screen" to "Kontrol layar",
            "voice" to "Suara",
            "settings" to "Pengaturan AI",
            "diagnostics" to "Diagnostik",
            "apps" to "Kelola aplikasi",
            "about" to "Tentang Jarvis"
        )
        pageTitle.text = titles[key] ?: "Jarvis"
        backHomeButton.visibility = if (key == "home") View.GONE else View.VISIBLE
        dashboardScroll.post { dashboardScroll.scrollTo(0, 0) }
    }

    private fun addDivisionRow(
        parent: LinearLayout,
        leftTitle: String,
        leftDescription: String,
        leftKey: String,
        rightTitle: String,
        rightDescription: String,
        rightKey: String
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        row.addView(createDivisionTile(leftTitle, leftDescription, leftKey),
            LinearLayout.LayoutParams(0, dp(96), 1f).apply { rightMargin = dp(6) })
        row.addView(createDivisionTile(rightTitle, rightDescription, rightKey),
            LinearLayout.LayoutParams(0, dp(96), 1f).apply { leftMargin = dp(6) })
        parent.addView(row, sectionParams())
    }

    private fun createDivisionTile(title: String, description: String, key: String): LinearLayout {
        return makeCard().apply {
            background = roundedBackground(Color.rgb(28, 41, 59), dp(9))
            setPadding(dp(12), dp(12), dp(12), dp(10))
            addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 15f
                setTextColor(Color.WHITE)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@MainActivity).apply {
                text = description
                textSize = 11f
                setTextColor(Color.rgb(168, 180, 196))
                maxLines = 2
                setPadding(0, dp(5), 0, 0)
            })
            isClickable = true
            isFocusable = true
            setOnClickListener { showSection(key) }
        }
    }

    private fun addDivider(parent: LinearLayout) {
        parent.addView(View(this).apply {
            setBackgroundColor(Color.rgb(53, 66, 84))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(8)
            bottomMargin = dp(12)
        })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun makeCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBackground(Color.rgb(27, 39, 56), dp(11))
        setPadding(dp(14), dp(14), dp(14), dp(14))
    }

    private fun sectionParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(10) }

    private fun addCardHeading(parent: LinearLayout, title: String, subtitle: String) {
        parent.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }, sectionParams())
        parent.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(Color.rgb(166, 179, 197))
            setPadding(0, 0, 0, dp(6))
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
        } else if (requestCode == approvalNotificationRequestCode) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (granted) {
                MessagingApprovalAssistantStore.setEnabled(this, true)
                if (!hasNotificationListenerAccess()) openNotificationAccessSettings()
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

    private fun selectPersonalMemoryAttachment() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("image/*", "application/pdf", "text/*", "audio/*", "video/*")
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, personalMemoryAttachmentRequestCode)
        } catch (error: Exception) {
            memoryStatus.text = "Pemilih file tidak tersedia: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun updateAssistantCapabilitiesUi() {
        if (!::contextAwarenessStatus.isInitialized) return
        contextAwarenessStatus.text = JarvisProactiveContextStore.status(this)
        contextAwarenessToggle.text = if (JarvisProactiveContextStore.isEnabled(this)) {
            "Matikan pemahaman konteks"
        } else {
            "Aktifkan pemahaman konteks"
        }
        if (::contextGoalInput.isInitialized &&
            contextGoalInput.text.toString() != JarvisProactiveContextStore.activeGoal(this)
        ) {
            contextGoalInput.setText(JarvisProactiveContextStore.activeGoal(this))
        }
        if (::memoryStatus.isInitialized) {
            memoryStatus.text = "MEMORI AKTIF • ${JarvisMemoryStore.count(this)} catatan dan referensi lampiran tersimpan."
        }
        if (::selfAwarenessStatus.isInitialized) {
            selfAwarenessStatus.text = JarvisSelfAwareness.buildDashboardSummary(this)
        }
    }

    private fun openCalendarDraft(result: LocalCommandResult): String {
        val times = result.actionPayload.split("|")
        val begin = times.getOrNull(0)?.toLongOrNull()
        val end = times.getOrNull(1)?.toLongOrNull()
        if (begin == null || end == null) return "Waktu acara belum valid. Ulangi dengan tanggal dan jam yang jelas."
        val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).apply {
            putExtra(CalendarContract.Events.TITLE, result.actionQuery)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        }
        return try {
            if (intent.resolveActivity(packageManager) == null) {
                "Tidak ada aplikasi kalender yang bisa membuka draft acara."
            } else {
                startActivity(intent)
                "Draft kalender dibuka. Periksa nama acara, tanggal, dan jamnya, lalu tekan Simpan bila sudah benar."
            }
        } catch (error: Exception) {
            "Gagal membuka kalender: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun requestScreenCapturePermission() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(manager.createScreenCaptureIntent(), screenCaptureRequestCode)
    }

    @Deprecated("Deprecated by Android; result API is retained for compatibility with the existing app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == personalMemoryAttachmentRequestCode) {
            if (resultCode == RESULT_OK && data?.data != null) {
                val caption = memoryInput.text.toString()
                val saved = JarvisMemoryStore.saveMedia(this, data.data!!, caption)
                memoryStatus.text = if (saved) {
                    memoryInput.setText("")
                    "Lampiran dan keterangannya tersimpan di memori lokal."
                } else {
                    "Lampiran gagal disimpan. Coba pilih file lain."
                }
                updateAssistantCapabilitiesUi()
            }
            return
        }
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
        if (MessagingActivityStatusStore.isStopCommand(this, message)) {
            stopMessagingActivityStatus()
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
        if (MessagingOneTimeSendParser.looksLikeOneTimeSend(message)) {
            prepareOneTimeWhatsAppMessage(message)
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
        centralCommandStatus?.text = "AI sedang memahami perintah..."
        cloudAiStatus.text = "Menghubungkan ke pusat AI Jarvis..."
        cloudAiOutput.text = renderAiHistory(message, "Menghubungkan ke AI cloud...")
        scrollConversationToBottom()
        val historySnapshot = aiHistory.toList()
        backgroundExecutor.execute {
            var reply = ""
            var plannedTaskPlan: JarvisTaskPlan? = null
            var error: String? = null
            try {
                val contextParts = mutableListOf<String>()
                contextParts.add(JarvisSelfAwareness.buildProfile(this))
                if (historyQuestion && historyEnabled) {
                    val savedChats = MessagingChatHistoryStore.buildRelevantContext(this, message)
                    if (savedChats.isNotBlank()) contextParts.add("RIWAYAT WHATSAPP:\n$savedChats")
                }
                val personalMemory = JarvisMemoryStore.buildRelevantContext(this, message)
                if (personalMemory.isNotBlank()) contextParts.add("MEMORI PRIBADI:\n$personalMemory")
                val activityContext = JarvisProactiveContextStore.buildContext(this)
                if (activityContext.isNotBlank()) contextParts.add(activityContext)
                val whatsappContext = contextParts.joinToString("\n\n")
                if (whatsappContext.isNotBlank()) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            cloudAiStatus.text = "Mengirim konteks yang relevan ke AI cloud..."
                        }
                    }
                }
                val plannerResponse = cloudAiEngine.generate(
                    JarvisTaskPlanner.buildPrompt(message), historySnapshot, whatsappContext
                )
                plannedTaskPlan = JarvisTaskPlanner.parse(plannerResponse)
                if (plannedTaskPlan == null) reply = cloudAiEngine.generate(message, historySnapshot, whatsappContext)
                else reply = plannedTaskPlan?.reply.orEmpty()
            } catch (failure: Exception) {
                error = failure.message ?: failure.javaClass.simpleName
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    cloudAiBusy = false
                    if (error == null && plannedTaskPlan != null &&
                        plannedTaskPlan!!.mode == "action" && plannedTaskPlan!!.actions.isNotEmpty()
                    ) {
                        presentCentralPlan(message, plannedTaskPlan!!)
                        return@runOnUiThread
                    }
                    if (error == null && reply.isNotBlank()) {
                        aiHistory.add(message to reply)
                        while (aiHistory.size > 6) aiHistory.removeAt(0)
                        latestCloudReply = reply
                        cloudAiStatus.text = "Pusat AI Jarvis selesai memproses perintah."
                        val visibleHistory = aiHistory.takeLast(6).joinToString("\n\n") { (user, assistant) ->
                            "Kamu: $user\n\nJarvis: $assistant"
                        }
                        cloudAiOutput.text = visibleHistory.ifBlank {
                            "Kamu: $message\n\nJarvis: $reply"
                        }
                        cloudAiOutput.visibility = View.VISIBLE
                        centralCommandStatus?.text = reply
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

    private fun presentCentralPlan(userMessage: String, plan: JarvisTaskPlan) {
        val protectedActions = plan.actions.filter(::requiresCentralActionConfirmation)
        if (protectedActions.isEmpty()) {
            executeCentralPlan(userMessage, plan)
            return
        }

        val summary = protectedActions.joinToString("\n") { summarizeCentralAction(it) }
        AlertDialog.Builder(this)
            .setTitle("Konfirmasi tindakan terbatas")
            .setMessage(
                (if (plan.reply.isNotBlank()) plan.reply + "\n\n" else "") +
                    summary + "\n\nTindakan lain yang aman dan diminta secara jelas tetap dijalankan."
            )
            .setNegativeButton("Batal") { _, _ ->
                recordCentralResult(userMessage, "Tindakan yang memerlukan konfirmasi dibatalkan.")
            }
            .setPositiveButton("Lanjutkan") { _, _ -> executeCentralPlan(userMessage, plan) }
            .show()
    }

    private fun requiresCentralActionConfirmation(action: org.json.JSONObject): Boolean {
        return when (action.optString("type").lowercase()) {
            "call", "make_call", "initiate_call", "answer_call",
            "contact_add", "contact_create", "contact_edit", "contact_update", "contact_delete",
            "file_delete", "delete_file", "file_move", "move_file", "file_copy", "copy_file",
            "background_location", "request_background_location" -> true
            else -> false
        }
    }

    private fun summarizeCentralAction(action: org.json.JSONObject): String {
        return when (action.optString("type").lowercase()) {
            "open_app" -> "• Buka aplikasi: " + action.optString("app")
            "youtube_search" -> "• Cari di YouTube: " + action.optString("query")
            "youtube_video" -> "• Putar video YouTube: " + action.optString("url")
            "web_search" -> "• Cari di web: " + action.optString("query")
            "set_volume" -> "• Ubah volume " + action.optString("stream", "music") + " ke " + action.optInt("percent", 100) + "%"
            "schedule_routine" -> {
                val tasks = action.optJSONArray("tasks") ?: org.json.JSONArray()
                val detail = (0 until tasks.length()).mapNotNull { tasks.optJSONObject(it) }
                    .joinToString("; ") { summarizeCentralAction(it).removePrefix("• ") }
                "• Jadwalkan " + action.optString("label", "tugas Jarvis") + " pada " +
                    action.optString("datetime") + ": " + detail
            }
            "whatsapp_send" -> "• Siapkan pesan WhatsApp untuk " + action.optString("recipient")
            else -> "• Tindakan belum didukung: " + action.optString("type")
        }
    }

    private fun executeCentralPlan(userMessage: String, plan: JarvisTaskPlan) {
        val results = mutableListOf<String>()
        for (action in plan.actions) {
            try { results.add(executeCentralAction(action)) }
            catch (error: Exception) { results.add("Gagal: " + (error.message ?: error.javaClass.simpleName)) }
        }
        recordCentralResult(userMessage, results.joinToString("\n").ifBlank { "Tidak ada tindakan yang dijalankan." })
    }

    private fun executeCentralAction(action: org.json.JSONObject): String {
        return when (action.optString("type").lowercase()) {
            "open_app" -> {
                val query = action.optString("app").trim()
                val matches = installedApps.filter {
                    it.label.equals(query, true) || it.packageName.equals(query, true) || it.label.contains(query, true)
                }
                if (matches.size != 1) "Aplikasi '" + query + "' tidak bisa dipastikan."
                else {
                    val app = matches.first()
                    val launch = packageManager.getLaunchIntentForPackage(app.packageName)
                        ?: return "Android tidak menyediakan tombol buka untuk " + app.label + "."
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                    "Perintah buka " + app.label + " diteruskan ke Android."
                }
            }
            "youtube_search" -> {
                val query = action.optString("query").trim()
                require(query.isNotBlank()) { "Topik pencarian YouTube kosong." }
                val uri = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))
                val intent = Intent(Intent.ACTION_VIEW, uri)
                if (packageManager.getLaunchIntentForPackage("com.google.android.youtube") != null) {
                    intent.setPackage("com.google.android.youtube")
                }
                check(intent.resolveActivity(packageManager) != null) { "Tidak ada aplikasi untuk membuka YouTube." }
                startActivity(intent)
                "Hasil pencarian YouTube dibuka untuk: " + query + "."
            }
            "youtube_video" -> {
                val rawUrl = action.optString("url").trim()
                require(rawUrl.isNotBlank()) { "Link video YouTube belum tersedia." }
                val uri = Uri.parse(rawUrl)
                val host = uri.host?.lowercase().orEmpty()
                require(uri.scheme.equals("https", true) &&
                    host in setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be")
                ) { "Link harus berasal dari YouTube." }
                val intent = Intent(Intent.ACTION_VIEW, uri)
                if (packageManager.getLaunchIntentForPackage("com.google.android.youtube") != null) {
                    intent.setPackage("com.google.android.youtube")
                }
                check(intent.resolveActivity(packageManager) != null) { "Tidak ada aplikasi untuk membuka video YouTube." }
                val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
                startActivity(intent)
                "Video YouTube dibuka dan volume media dinaikkan."
            }
            "web_search" -> {
                val query = action.optString("query").trim()
                require(query.isNotBlank()) { "Kata kunci pencarian kosong." }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query)))
                check(intent.resolveActivity(packageManager) != null) { "Browser tidak tersedia." }
                startActivity(intent)
                "Hasil pencarian web dibuka untuk: " + query + "."
            }
            "set_volume" -> {
                val stream = when (action.optString("stream", "music").lowercase()) {
                    "alarm" -> AudioManager.STREAM_ALARM
                    "ring", "ringtone" -> AudioManager.STREAM_RING
                    else -> AudioManager.STREAM_MUSIC
                }
                val percent = action.optInt("percent", 100).coerceIn(0, 100)
                val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                val maximum = audio.getStreamMaxVolume(stream)
                val target = (maximum * percent / 100f).toInt().coerceIn(0, maximum)
                audio.setStreamVolume(stream, target, 0)
                val actual = audio.getStreamVolume(stream)
                "Volume " + action.optString("stream", "music") + " sekarang " +
                    (actual * 100 / maximum.coerceAtLeast(1)) + "%."
            }
            "schedule_routine" -> {
                if (Build.VERSION.SDK_INT >= 31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + packageName)))
                    return "Izin alarm presisi belum aktif. Aktifkan izin Jarvis, lalu ulangi perintah jadwal."
                }
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1009)
                    return "Izin notifikasi belum aktif. Izinkan notifikasi Jarvis, lalu ulangi perintah jadwal."
                }
                val label = JarvisRoutineScheduler.schedule(this, action)
                "Tugas '" + label + "' berhasil dijadwalkan. HP harus tetap menyala. Saat alarm aktif, Jarvis akan mencoba menyalakan layar, menaikkan volume media, dan membuka link YouTube. Android/XOS tetap dapat meminta autentikasi atau menahan aplikasi."
            }
            "whatsapp_send" -> {
                val recipient = action.optString("recipient").trim()
                val message = action.optString("message").trim()
                require(recipient.isNotBlank()) { "Nama kontak belum jelas." }
                require(message.isNotBlank()) { "Isi pesan belum tersedia." }
                val primary = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    setPackage("com.whatsapp")
                }
                val fallback = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    setPackage("com.whatsapp.w4b")
                }
                val sendIntent = when {
                    primary.resolveActivity(packageManager) != null -> primary
                    fallback.resolveActivity(packageManager) != null -> fallback
                    else -> throw IllegalStateException("WhatsApp tidak ditemukan.")
                }
                startActivity(sendIntent)
                "WhatsApp dibuka dengan pesan terisi untuk kontak: " + recipient +
                    ". Pilih kontak yang benar dan tekan Kirim. Pesan belum terkirim."
            }
            else -> "Tindakan '" + action.optString("type") + "' belum tersedia di executor Android."
        }
    }

    private fun recordCentralResult(userMessage: String, result: String) {
        val reply = result.trim().ifBlank { "Tidak ada hasil tindakan yang bisa diverifikasi." }
        aiHistory.add(userMessage to reply)
        while (aiHistory.size > 6) aiHistory.removeAt(0)
        latestCloudReply = reply
        cloudAiOutput.text = renderAiHistory()
        cloudAiOutput.visibility = View.VISIBLE
        cloudAiOutput.invalidate()
        cloudAiStatus.text = reply
        centralCommandStatus?.text = reply
        if (fishAutoReadEnabled) speakWithFishAudio(reply)
        scrollConversationToBottom()
    }

    private fun prepareOneTimeWhatsAppMessage(message: String) {
        if (cloudAiBusy) {
            cloudAiStatus.text = "Jarvis masih memproses pesan sebelumnya."
            return
        }
        if (!cloudAiEngine.hasAccessKey) {
            cloudAiStatus.text = "Simpan Worker access key terlebih dahulu untuk menyusun pesan."
            return
        }
        cloudAiBusy = true
        cloudAiStatus.text = "Menyusun pesan satu kali untuk WhatsApp..."
        cloudAiOutput.text = renderAiHistory(message, "Memahami penerima dan isi pesan...")
        backgroundExecutor.execute {
            var prepared: OneTimeWhatsAppMessage? = null
            var error: String? = null
            try {
                prepared = MessagingOneTimeSendParser.parse(cloudAiEngine, message)
            } catch (failure: Exception) {
                error = failure.message ?: failure.javaClass.simpleName
            }
            runOnUiThread {
                cloudAiBusy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                val draft = prepared
                if (draft == null) {
                    val reply = "Gw belum bisa memastikan penerima atau isi pesannya. Belum ada pesan yang dibuka atau dikirim." +
                        (error?.let { " Detail: $it" } ?: "")
                    aiHistory.add(message to reply)
                    while (aiHistory.size > 6) aiHistory.removeAt(0)
                    latestCloudReply = reply
                    cloudAiOutput.text = renderAiHistory()
                    cloudAiOutput.visibility = View.VISIBLE
                    cloudAiStatus.text = reply
                    return@runOnUiThread
                }
                try {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, draft.message)
                        setPackage("com.whatsapp")
                    }
                    val businessIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, draft.message)
                        setPackage("com.whatsapp.w4b")
                    }
                    val sendIntent = when {
                        shareIntent.resolveActivity(packageManager) != null -> shareIntent
                        businessIntent.resolveActivity(packageManager) != null -> businessIntent
                        else -> throw IllegalStateException("WhatsApp tidak ditemukan.")
                    }
                    startActivity(sendIntent)
                    val reply = "WhatsApp dibuka otomatis dengan teks untuk ${draft.recipientHint}. Penerima belum dipilih dan pesan belum terkirim otomatis; pengiriman langsung ke chat masih memerlukan integrasi navigasi kontak dan kontrol UI WhatsApp."
                    aiHistory.add(message to reply)
                    while (aiHistory.size > 6) aiHistory.removeAt(0)
                    latestCloudReply = reply
                    cloudAiOutput.text = renderAiHistory()
                    cloudAiOutput.visibility = View.VISIBLE
                    cloudAiStatus.text = reply
                } catch (failure: Exception) {
                    val reply = "WhatsApp gagal dibuka: ${failure.message ?: "unknown error"}. Pesan belum terkirim."
                    aiHistory.add(message to reply)
                    while (aiHistory.size > 6) aiHistory.removeAt(0)
                    latestCloudReply = reply
                    cloudAiOutput.text = renderAiHistory()
                    cloudAiOutput.visibility = View.VISIBLE
                    cloudAiStatus.text = reply
                }
            }
        }
    }

    private fun configureMessagingRule(message: String) {
        val activityRequest = MessagingActivityStatusStore.looksLikeActivationRequest(message)
        if (!hasNotificationListenerAccess()) {
            cloudAiStatus.text = if (activityRequest) {
                "Aktifkan akses notifikasi Jarvis dulu agar status aktivitas bisa dipakai untuk membalas chat."
            } else {
                "Aktifkan akses notifikasi Jarvis dulu agar auto-reply WhatsApp bisa membaca pesan masuk."
            }
            openNotificationAccessSettings()
            return
        }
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
                    val reply: String
                    if (activityRequest) {
                        val allContactsRule = configuredRule.copy(target = "*")
                        MessagingActivityStatusStore.activate(this, allContactsRule)
                        MessagingReplyRuleStore.setEnabled(this, true)
                        reply = "Siap. Status aktivitas lu sudah aktif untuk chat pribadi. AI Jarvis akan membaca isi pesan dan riwayat percakapan, lalu menyusun balasan natural yang memberi tahu aktivitas lu tanpa mengulang template terus. Chat grup tetap dilewati. Status akan berhenti saat lu bilang selesai atau memberi aktivitas baru."
                    } else {
                        MessagingReplyRuleStore.save(this, configuredRule)
                        val targetLabel = if (configuredRule.target == "*") "semua kontak WhatsApp pribadi" else configuredRule.target.replace(" | ", " dan ")
                        val outgoingReply = configuredRule.replyText ?: configuredRule.instruction
                        reply = "Siap. Aturan untuk $targetLabel sudah disimpan. Setiap ada pesan baru, AI Jarvis akan membaca isi notifikasi dan menyusun balasan sesuai konteks. Arah balasannya: \"$outgoingReply\""
                    }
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

    private fun toggleMessagingApprovalAssistant() {
        val enabling = !MessagingApprovalAssistantStore.isEnabled(this)
        if (enabling && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                approvalNotificationRequestCode
            )
            return
        }
        MessagingApprovalAssistantStore.setEnabled(this, enabling)
        if (enabling && !hasNotificationListenerAccess()) {
            messagingApprovalStatus.text = "Pantauan diaktifkan. Beri Akses Notifikasi Jarvis di pengaturan Android."
            openNotificationAccessSettings()
        }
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
        if (MessagingReplyRuleStore.all(this).isEmpty() && !MessagingActivityStatusStore.isActive(this)) {
            messagingAutoReplyStatus.text = "Belum ada aturan atau status aktivitas. Tulis instruksi auto-reply di chat Jarvis terlebih dahulu."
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
        val activityActive = MessagingActivityStatusStore.isActive(this)
        val approvalEnabled = MessagingApprovalAssistantStore.isEnabled(this)
        messagingAutoReplyStatus.text = when {
            !hasAccess && (enabled || activityActive) -> "Akses notifikasi Jarvis perlu diaktifkan kembali."
            activityActive && enabled -> "AUTO-REPLY AKTIF • AI membalas sesuai status aktivitas lu dan konteks chat pribadi."
            rules.isEmpty() && !activityActive -> "Belum ada aturan auto-reply."
            enabled -> "AUTO-REPLY AKTIF • WhatsApp pribadi dipantau melalui notifikasi."
            else -> "AUTO-REPLY MATI • Aturan tersimpan dan siap diaktifkan."
        }
        messagingActivityStatus.text = MessagingActivityStatusStore.statusLabel(this)
        messagingApprovalStatus.text = when {
            !approvalEnabled -> "PANTAU & PERSETUJUAN MATI • Auto-reply tidak terpengaruh."
            !hasAccess -> "PANTAU AKTIF • Akses Notifikasi Jarvis perlu diaktifkan kembali."
            else -> "PANTAU AKTIF • Chat pribadi meminta persetujuan; mention grup diringkas. Auto-reply tetap punya sakelar sendiri."
        }
        messagingApprovalToggle.text = if (approvalEnabled) {
            "Matikan pantauan & persetujuan"
        } else {
            "Aktifkan pantauan & persetujuan"
        }
        messagingRulesOutput.text = if (rules.isEmpty()) {
            if (activityActive) "AI memakai status aktivitas aktif sebagai konteks balasan."
            else "Belum ada aturan balasan otomatis."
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

    private fun stopMessagingActivityStatus() {
        val stopped = MessagingActivityStatusStore.clear(this)
        if (MessagingReplyRuleStore.all(this).isEmpty()) {
            MessagingReplyRuleStore.setEnabled(this, false)
        }
        updateMessagingUi()
        val reply = if (stopped) {
            "Status aktivitas dimatikan. Jarvis tidak akan lagi menyebut aktivitas sebelumnya saat membalas chat."
        } else {
            "Tidak ada status aktivitas yang sedang aktif."
        }
        if (::cloudAiOutput.isInitialized) {
            aiHistory.add("Matikan status aktivitas" to reply)
            while (aiHistory.size > 6) aiHistory.removeAt(0)
            latestCloudReply = reply
            cloudAiOutput.text = renderAiHistory()
            cloudAiOutput.visibility = View.VISIBLE
            cloudAiStatus.text = reply
        }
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
            "self_awareness" -> JarvisSelfAwareness.buildProfile(this)
            "memory_save" -> if (JarvisMemoryStore.saveText(this, result.actionQuery.take(100), result.actionQuery)) {
                updateAssistantCapabilitiesUi()
                "Oke, catatan itu gue simpan ke memori jangka panjang."
            } else {
                "Catatan gagal disimpan."
            }
            "calendar_event" -> openCalendarDraft(result)
            "calendar_need_details" -> result.reply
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
            setTextColor(Color.rgb(190, 200, 214))
            setPadding(dp(2), dp(5), dp(2), dp(5))
            parent.addView(this, matchWidth())
        }
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit): Button {
        val button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            minHeight = dp(44)
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(55, 72, 94), dp(8))
            setPadding(dp(12), dp(6), dp(12), dp(6))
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
            "DEVICE OVERVIEW FAILED\n${error.javaClass.simpleName}: ${error.message ?: "No additional details"}"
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
