package com.daffa.jarvis

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.CalendarContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.service.voice.VoiceInteractionSession
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.Executors

class JarvisVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    companion object {
        private const val INITIAL_SILENCE_TIMEOUT_MS = 6500L
        private const val COMPLETE_SILENCE_TIMEOUT_MS = 2400
        private const val POSSIBLE_SILENCE_TIMEOUT_MS = 1300
        private const val RESPONSE_CLOSE_DELAY_MS = 1800L
        private val history = mutableListOf<Pair<String, String>>()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val cloudAi = CloudAiEngine(context.applicationContext)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var statusView: TextView? = null
    private var transcriptView: TextView? = null
    private var borderView: AssistantBorderPulseView? = null
    private var listeningStarted = false
    private var speechStarted = false
    private var sessionEnding = false
    private var noSpeechTimeout: Runnable? = null
    private var responseTimeout: Runnable? = null

    override fun onCreateContentView(): View {
        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = false
        }

        borderView = AssistantBorderPulseView(context)
        root.addView(
            borderView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.rgb(15, 23, 40))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(85, 115, 166))
            }
            elevation = dp(14).toFloat()
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(context).apply {
            text = "HEY JARVIS"
            textSize = 17f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(context).apply {
            text = "TUTUP"
            textSize = 11f
            setTextColor(Color.rgb(169, 194, 235))
            setPadding(dp(10), dp(8), dp(4), dp(8))
            setOnClickListener { endSessionAndResume() }
        })
        panel.addView(header)

        statusView = TextView(context).apply {
            text = "Menyiapkan mikrofon..."
            textSize = 13f
            setTextColor(Color.rgb(183, 202, 231))
            setPadding(0, dp(8), 0, dp(8))
        }
        panel.addView(statusView)

        transcriptView = TextView(context).apply {
            text = "Ucapkan perintah setelah animasi menyala."
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, dp(2))
            maxLines = 5
        }
        panel.addView(transcriptView)

        root.addView(
            panel,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                leftMargin = dp(16)
                rightMargin = dp(16)
                bottomMargin = dp(30)
            }
        )
        return root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        configureSessionWindow()
        borderView?.startPulse()
        initializeTextToSpeech()
        startSpeechRecognition()
    }

    private fun configureSessionWindow() {
        val window = getWindow()?.window ?: return
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        window.setDimAmount(0f)
        window.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
        window.attributes = window.attributes.apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            gravity = Gravity.TOP or Gravity.START
        }
    }

    private fun startSpeechRecognition() {
        if (listeningStarted || sessionEnding) return
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            statusView?.text = "Izin mikrofon belum diberikan."
            mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            statusView?.text = "Layanan pengenalan suara Android tidak tersedia."
            mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
            return
        }

        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(createRecognitionListener())
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, POSSIBLE_SILENCE_TIMEOUT_MS)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, COMPLETE_SILENCE_TIMEOUT_MS)
            }
            listeningStarted = true
            statusView?.text = "Mendengarkan... pengenal suara Android aktif."
            recognizer?.startListening(intent)
            noSpeechTimeout = Runnable {
                if (!speechStarted && !sessionEnding) {
                    statusView?.text = "Tidak ada ucapan. Jarvis kembali standby."
                    endSessionAndResume()
                }
            }.also { mainHandler.postDelayed(it, INITIAL_SILENCE_TIMEOUT_MS) }
        } catch (error: Exception) {
            statusView?.text = "Gagal memulai pengenalan suara: ${error.message ?: error.javaClass.simpleName}"
            mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
        }
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            statusView?.text = "Siap mendengarkan. Silakan bicara."
        }

        override fun onBeginningOfSpeech() {
            speechStarted = true
            noSpeechTimeout?.let { mainHandler.removeCallbacks(it) }
            statusView?.text = "Mendengar suara lu..."
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            statusView?.text = "Hening terdeteksi. Memproses ucapan..."
        }

        override fun onError(error: Int) {
            if (sessionEnding) return
            listeningStarted = false
            statusView?.text = when (error) {
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tidak ada ucapan. Jarvis kembali standby."
                SpeechRecognizer.ERROR_NO_MATCH -> "Ucapan belum dikenali."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin mikrofon tidak tersedia."
                else -> "Pengenalan suara gagal (kode $error)."
            }
            mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
        }

        override fun onResults(results: Bundle?) {
            if (sessionEnding) return
            listeningStarted = false
            noSpeechTimeout?.let { mainHandler.removeCallbacks(it) }
            responseTimeout?.let { mainHandler.removeCallbacks(it) }
            val spokenText = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            releaseRecognizer()
            if (spokenText.isBlank()) {
                statusView?.text = "Ucapan kosong. Jarvis kembali standby."
                mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
            } else {
                transcriptView?.text = "Lu: $spokenText"
                processCommand(spokenText)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (sessionEnding) return
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotBlank()) transcriptView?.text = "Lu: $partial"
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun processCommand(message: String) {
        statusView?.text = "Memahami perintah..."
        val apps = try {
            AppCatalog.load(context)
        } catch (_: Exception) {
            emptyList()
        }
        val local = LocalCommandEngine.interpret(message, apps)
        val isLocal = local.actionType != "none" ||
            local.reply.startsWith("Halo.") ||
            local.reply.startsWith("Perintah yang tersedia:")

        if (isLocal) {
            val reply = executeLocalCommand(local, apps)
            remember(message, reply)
            showReply(reply)
            return
        }

        if (!cloudAi.hasAccessKey) {
            showReply("AI cloud belum dikonfigurasi. Buka aplikasi Jarvis untuk menyimpan Worker access key.")
            return
        }

        val historySnapshot = synchronized(history) { history.toList() }
        executor.execute {
            val reply = try {
                val savedContext = listOf(
                    JarvisSelfAwareness.buildProfile(context),
                    JarvisMemoryStore.buildRelevantContext(context, message).takeIf { it.isNotBlank() }
                        ?.let { "MEMORI PRIBADI:\n$it" },
                    JarvisProactiveContextStore.buildContext(context).takeIf { it.isNotBlank() }
                ).filterNotNull().joinToString("\n\n")
                cloudAi.generate(message, historySnapshot, savedContext)
            } catch (error: Exception) {
                "Gue gagal memproses perintah: ${error.message ?: error.javaClass.simpleName}"
            }
            mainHandler.post {
                if (sessionEnding) return@post
                remember(message, reply)
                showReply(reply)
            }
        }
    }

    private fun executeLocalCommand(result: LocalCommandResult, apps: List<LaunchableApp>): String {
        return when (result.actionType) {
            "open_app" -> {
                val target = apps.firstOrNull { it.label.equals(result.actionQuery, ignoreCase = true) }
                val launchIntent = target?.let { context.packageManager.getLaunchIntentForPackage(it.packageName) }
                if (target != null && launchIntent != null && CommandPolicy.canExecuteAutomatically(CommandRisk.OPEN_APP)) {
                    try {
                        hide()
                        startVoiceActivity(launchIntent)
                        "Oke, gue buka ${target.label}."
                    } catch (error: Exception) {
                        "Gagal membuka ${target.label}: ${error.message ?: error.javaClass.simpleName}"
                    }
                } else {
                    "Aplikasi tidak ditemukan atau tidak dapat dibuka."
                }
            }
            "device_overview" -> collectDeviceOverview()
            "self_awareness" -> JarvisSelfAwareness.buildProfile(context)
            "memory_save" -> if (JarvisMemoryStore.saveText(context, result.actionQuery.take(100), result.actionQuery)) {
                "Oke, catatan itu gue simpan ke memori jangka panjang."
            } else {
                "Catatan gagal disimpan."
            }
            "calendar_event" -> createCalendarDraft(result)
            "calendar_need_details" -> result.reply
            "screen_read" -> JarvisAccessibilityService.readScreen()
            "screen_scroll_down" -> if (JarvisAccessibilityService.scrollScreen(true)) "Layar digulir ke bawah." else "Aksesibilitas belum aktif atau layar tidak bisa digulir."
            "screen_scroll_up" -> if (JarvisAccessibilityService.scrollScreen(false)) "Layar digulir ke atas." else "Aksesibilitas belum aktif atau layar tidak bisa digulir."
            "screen_back" -> if (JarvisAccessibilityService.goBack()) "Kembali." else "Aksesibilitas belum aktif."
            "screen_click" -> if (JarvisAccessibilityService.clickText(result.actionQuery)) "Elemen diketuk: ${result.actionQuery}." else "Elemen tidak ditemukan atau tidak bisa diketuk."
            else -> result.reply
        }
    }

    private fun createCalendarDraft(result: LocalCommandResult): String {
        val values = result.actionPayload.split("|")
        val begin = values.getOrNull(0)?.toLongOrNull()
        val end = values.getOrNull(1)?.toLongOrNull()
        if (begin == null || end == null) return "Waktu acara belum valid. Ulangi dengan tanggal dan jam yang jelas."

        val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).apply {
            putExtra(CalendarContract.Events.TITLE, result.actionQuery)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        }
        return try {
            hide()
            startVoiceActivity(intent)
            "Draft kalender dibuka. Periksa nama acara, tanggal, dan jamnya, lalu tekan Simpan bila sudah benar."
        } catch (error: Exception) {
            "Gagal membuka kalender: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun collectDeviceOverview(): String {
        return try {
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            val memory = ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            val storage = StatFs(Environment.getDataDirectory().path)
            val available = storage.availableBytes
            val total = storage.totalBytes
            "Status HP: baterai ${if (percent >= 0) "$percent%" else "tidak tersedia"}, RAM tersedia ${memory.availMem / (1024 * 1024)} MB, penyimpanan tersedia ${available / (1024 * 1024 * 1024)} GB dari ${total / (1024 * 1024 * 1024)} GB."
        } catch (error: Exception) {
            "Gagal membaca status perangkat: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun remember(user: String, assistant: String) {
        synchronized(history) {
            history.add(user to assistant)
            while (history.size > 6) history.removeAt(0)
        }
    }

    private fun showReply(reply: String) {
        if (sessionEnding) return
        statusView?.text = "Jarvis"
        transcriptView?.text = reply
        speakReply(reply)
    }

    private fun initializeTextToSpeech() {
        if (tts != null) return
        tts = TextToSpeech(context) { result ->
            if (result == TextToSpeech.SUCCESS && !sessionEnding) {
                val language = tts?.setLanguage(Locale("id", "ID")) ?: TextToSpeech.ERROR
                ttsReady = language != TextToSpeech.LANG_MISSING_DATA &&
                    language != TextToSpeech.LANG_NOT_SUPPORTED &&
                    language != TextToSpeech.ERROR
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { statusView?.text = "Jarvis sedang bicara..." }
                    }
                    override fun onDone(utteranceId: String?) {
                        mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
                    }
                    override fun onError(utteranceId: String?) {
                        mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
                    }
                })
                pendingSpeech?.let {
                    pendingSpeech = null
                    speakReply(it)
                }
            }
        }
    }

    private fun speakReply(reply: String) {
        if (sessionEnding) return
        if (!ttsReady) {
            pendingSpeech = reply
            if (tts == null) initializeTextToSpeech()
            responseTimeout?.let { mainHandler.removeCallbacks(it) }
            responseTimeout = Runnable { endSessionAndResume() }.also {
                mainHandler.postDelayed(it, 7000L)
            }
            return
        }
        val result = tts?.speak(
            reply.take(1800),
            TextToSpeech.QUEUE_FLUSH,
            null,
            "jarvis-session-reply"
        ) ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) {
            mainHandler.postDelayed({ endSessionAndResume() }, RESPONSE_CLOSE_DELAY_MS)
        }
    }

    private fun releaseRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        listeningStarted = false
    }

    private fun endSessionAndResume() {
        if (sessionEnding) return
        sessionEnding = true
        noSpeechTimeout?.let { mainHandler.removeCallbacks(it) }
        responseTimeout?.let { mainHandler.removeCallbacks(it) }
        releaseRecognizer()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        executor.shutdownNow()
        context.sendBroadcast(
            Intent(JarvisVoiceInteractionService.ACTION_RESUME_WAKE_WORD).setPackage(context.packageName)
        )
        hide()
        finish()
    }

    override fun onBackPressed() {
        endSessionAndResume()
    }

    override fun onHide() {
        super.onHide()
        if (!sessionEnding) {
            releaseRecognizer()
        }
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}

private class AssistantBorderPulseView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = context.resources.displayMetrics.density * 3.2f
        strokeCap = Paint.Cap.ROUND
        setShadowLayer(context.resources.displayMetrics.density * 11f, 0f, 0f, Color.WHITE)
    }
    private var progress = 0f
    private var flashAlpha = 0
    private var animator: ValueAnimator? = null
    private var fadeAnimator: ValueAnimator? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        isClickable = false
        isFocusable = false
    }

    fun startPulse() {
        animator?.cancel()
        fadeAnimator?.cancel()
        progress = 0f
        flashAlpha = 255
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        postDelayed({
            fadeAnimator = ValueAnimator.ofInt(255, 0).apply {
                duration = 420L
                addUpdateListener {
                    flashAlpha = it.animatedValue as Int
                    invalidate()
                }
                start()
            }
        }, 900L)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (flashAlpha <= 0 || width <= 0 || height <= 0) return
        paint.alpha = flashAlpha
        val edge = context.resources.displayMetrics.density * 5f
        val endY = height * (1f - progress)
        val faintAlpha = (flashAlpha * 0.25f).toInt()
        paint.alpha = faintAlpha
        canvas.drawLine(edge, height.toFloat(), edge, endY, paint)
        canvas.drawLine(width - edge, height.toFloat(), width - edge, endY, paint)
        paint.alpha = flashAlpha
        val sweepLength = context.resources.displayMetrics.density * 76f
        val startY = (endY + sweepLength).coerceAtMost(height.toFloat())
        canvas.drawLine(edge, startY, edge, endY, paint)
        canvas.drawLine(width - edge, startY, width - edge, endY, paint)
        if (progress > 0.94f) {
            canvas.drawLine(edge, edge, width - edge, edge, paint)
        }
    }
}
