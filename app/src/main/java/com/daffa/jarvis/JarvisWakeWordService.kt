package com.daffa.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.atomic.AtomicBoolean

class JarvisWakeWordService : Service() {
    companion object {
        const val ACTION_START = "com.daffa.jarvis.WAKE_WORD_START"
        const val ACTION_STOP = "com.daffa.jarvis.WAKE_WORD_STOP"
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 7301
        private const val SAMPLE_RATE = 16000

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val keepListening = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var spotter: KeywordSpotter? = null
    private var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null
    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var overlayHint: TextView? = null
    private var lastTriggerAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (isRunning) return START_STICKY

        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        startWakeForeground()
        isRunning = true
        keepListening.set(true)

        try {
            startKeywordSpotter()
        } catch (error: Exception) {
            updateNotification("Wake word gagal dimulai: " + (error.message ?: error.javaClass.simpleName))
            stopSelf()
        }
        return START_STICKY
    }

    private fun startWakeForeground() {
        val stopIntent = Intent(this, JarvisWakeWordService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 7301, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Hey Jarvis aktif")
            .setContentText("Mikrofon aktif • wake word diproses lokal di perangkat")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Matikan", stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Hey Jarvis wake word", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun updateNotification(message: String) {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Hey Jarvis")
            .setContentText(message)
            .setOngoing(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun startKeywordSpotter() {
        val modelDir = "jarvis-kws/"
        val config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = modelDir + "encoder-epoch-13-avg-2-chunk-16-left-64.int8.onnx",
                    decoder = modelDir + "decoder-epoch-13-avg-2-chunk-16-left-64.onnx",
                    joiner = modelDir + "joiner-epoch-13-avg-2-chunk-16-left-64.int8.onnx"
                ),
                tokens = modelDir + "tokens.txt",
                modelType = "zipformer2",
                modelingUnit = "phone+ppinyin"
            ),
            keywordsFile = modelDir + "keywords.txt",
            keywordsScore = 1.5f,
            keywordsThreshold = 0.30f,
            numTrailingBlanks = 1
        )

        spotter = KeywordSpotter(assetManager = assets, config = config)
        stream = spotter!!.createStream()

        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        require(minBytes > 0) { "AudioRecord buffer tidak didukung perangkat" }
        val bufferBytes = maxOf(minBytes * 2, SAMPLE_RATE / 5 * 2)
        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferBytes
        )
        require(audioRecord?.state == AudioRecord.STATE_INITIALIZED) { "Mikrofon gagal diinisialisasi" }

        val power = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, packageName + ":HeyJarvis")
        wakeLock?.setReferenceCounted(false)
        wakeLock?.acquire()

        audioRecord?.startRecording()
        worker = Thread { listenLoop() }.apply {
            name = "JarvisWakeWord"
            start()
        }
    }

    private fun listenLoop() {
        val buffer = ShortArray(SAMPLE_RATE / 10)
        try {
            while (keepListening.get()) {
                val count = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                if (count <= 0) continue
                val samples = FloatArray(count) { index -> buffer[index] / 32768.0f }
                val localStream = stream ?: break
                val localSpotter = spotter ?: break
                localStream.acceptWaveform(samples, sampleRate = SAMPLE_RATE)
                while (localSpotter.isReady(localStream)) {
                    localSpotter.decode(localStream)
                    val detected = localSpotter.getResult(localStream).keyword
                    if (detected.isNotBlank()) {
                        localSpotter.reset(localStream)
                        val normalized = detected.uppercase()
                        if (normalized.contains("JARVIS") || normalized.contains("HEY")) {
                            onWakeWordDetected()
                        }
                    }
                }
            }
        } catch (error: Exception) {
            if (keepListening.get()) {
                handler.post { updateNotification("Wake word berhenti: " + (error.message ?: "kesalahan audio")) }
            }
        }
    }

    private fun onWakeWordDetected() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerAt < 8000L) return
        lastTriggerAt = now
        handler.post {
            showAssistantOverlay()
            if (!JarvisScreenCaptureService.isRunning) {
                handler.postDelayed({ openCaptureConsent() }, 450L)
            } else {
                overlayHint?.text = "Screen capture sedang aktif. Ucapkan perintah ke Jarvis."
            }
        }
    }

    private fun showAssistantOverlay() {
        if (overlayView != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
            updateNotification("Hey Jarvis terdeteksi. Izin tampilan mengambang belum aktif.")
            return
        }

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.rgb(17, 26, 45))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(73, 111, 170))
            }
        }
        root.addView(TextView(this).apply {
            text = "HEY JARVIS"
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        overlayHint = TextView(this).apply {
            text = "Jarvis aktif. Menyiapkan izin untuk melihat layar..."
            textSize = 13f
            setTextColor(Color.rgb(196, 210, 232))
            setPadding(0, dp(5), 0, dp(10))
        }
        root.addView(overlayHint)
        val captureButton = Button(this).apply {
            text = "Minta izin lihat layar"
            isAllCaps = false
            setOnClickListener { openCaptureConsent() }
        }
        root.addView(captureButton)
        val closeButton = Button(this).apply {
            text = "Tutup panel"
            isAllCaps = false
            setOnClickListener { removeAssistantOverlay() }
        }
        root.addView(closeButton)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(42)
            width = (resources.displayMetrics.widthPixels - dp(28)).coerceAtLeast(dp(260))
        }

        try {
            windowManager?.addView(root, params)
            overlayView = root
        } catch (error: Exception) {
            updateNotification("Tidak bisa menampilkan panel assistant: " + (error.message ?: "izin overlay"))
        }
    }

    private fun openCaptureConsent() {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_REQUEST_SCREEN_CAPTURE
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
        } catch (error: Exception) {
            overlayHint?.text = "Tekan Minta izin lihat layar untuk membuka dialog Android."
        }
    }

    private fun removeAssistantOverlay() {
        val view = overlayView ?: return
        try {
            windowManager?.removeView(view)
        } catch (_: Exception) {
        }
        overlayView = null
        overlayHint = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        keepListening.set(false)
        isRunning = false
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        try {
            stream?.release()
        } catch (_: Exception) {
        }
        stream = null
        try {
            spotter?.release()
        } catch (_: Exception) {
        }
        spotter = null
        try {
            wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
        removeAssistantOverlay()
        super.onDestroy()
    }
}
