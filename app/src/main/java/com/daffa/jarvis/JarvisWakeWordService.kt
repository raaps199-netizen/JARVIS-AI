package com.daffa.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ln
import kotlin.math.sqrt

class JarvisWakeWordService : Service() {
    companion object {
        const val ACTION_START = "com.daffa.jarvis.WAKE_WORD_START"
        const val ACTION_STOP = "com.daffa.jarvis.WAKE_WORD_STOP"
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 7301
        private const val SAMPLE_RATE = 16000
        private const val TAG = "JarvisWakeWord"

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val keepListening = AtomicBoolean(false)
    private val totalSamplesRead = AtomicLong(0L)
    private val totalDecodeCalls = AtomicLong(0L)
    private val maxMicLevelDbfs = AtomicInteger(-96)
    private var diagnosticsRunnable: Runnable? = null
    private var audioRecord: AudioRecord? = null
    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null
    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastTriggerAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> Unit
            else -> if (isRunning) return START_STICKY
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
            Log.e(TAG, "Wake word failed to start", error)
            updateNotification("Gagal mulai: ${error.message ?: error.javaClass.simpleName}")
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
            .setContentTitle("Hey Jarvis standby")
            .setContentText("Mikrofon aktif • pendeteksian lokal • ucapkan Hey Jarvis")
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
            getSystemService(NotificationManager::class.java).createNotificationChannel(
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
                    encoder = modelDir + "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                    decoder = modelDir + "decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                    joiner = modelDir + "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
                ),
                tokens = modelDir + "tokens.txt",
                modelType = ""
            ),
            keywordsFile = modelDir + "keywords.txt",
            keywordsScore = 1.5f,
            keywordsThreshold = 0.25f,
            numTrailingBlanks = 1
        )

        spotter = KeywordSpotter(assetManager = assets, config = config)
        stream = spotter!!.createStream()
        Log.i(TAG, "Sherpa keyword spotter initialized")

        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        require(minBytes > 0) { "AudioRecord buffer tidak didukung perangkat" }
        val bufferBytes = maxOf(minBytes * 2, SAMPLE_RATE / 5 * 2)
        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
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
        require(audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Mikrofon tidak masuk mode recording" }
        updateNotification("Mikrofon aktif • inferensi wake word dimulai")
        Log.i(TAG, "Microphone recording started; sampleRate=$SAMPLE_RATE")
        startDiagnostics()
        worker = Thread { listenLoop() }.apply {
            name = "JarvisWakeWord"
            start()
        }
    }

    private fun startDiagnostics() {
        diagnosticsRunnable?.let { handler.removeCallbacks(it) }
        val task = object : Runnable {
            override fun run() {
                if (!keepListening.get()) return
                val audioSeconds = totalSamplesRead.get() / SAMPLE_RATE
                val decodeCalls = totalDecodeCalls.get()
                val micDbfs = maxMicLevelDbfs.getAndSet(-96)
                updateNotification("Audio ${audioSeconds}s • mic ${micDbfs}dB • decode ${decodeCalls}x")
                handler.postDelayed(this, 10_000L)
            }
        }
        diagnosticsRunnable = task
        handler.postDelayed(task, 10_000L)
    }
    private fun listenLoop() {
        val buffer = ShortArray(SAMPLE_RATE / 10)
        try {
            while (keepListening.get()) {
                val count = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                if (count < 0) throw IllegalStateException("AudioRecord.read gagal: $count")
                if (count == 0) continue
                totalSamplesRead.addAndGet(count.toLong())
                var sumSquares = 0.0
                for (index in 0 until count) {
                    val value = buffer[index] / 32768.0
                    sumSquares += value * value
                }
                val rms = sqrt(sumSquares / count)
                val micDbfs = if (rms <= 0.00001) -96 else
                    (20.0 * ln(rms) / ln(10.0)).toInt().coerceIn(-96, 0)
                maxMicLevelDbfs.updateAndGet { previous -> maxOf(previous, micDbfs) }
                val samples = FloatArray(count) { index -> buffer[index] / 32768.0f }
                val localStream = stream ?: break
                val localSpotter = spotter ?: break
                localStream.acceptWaveform(samples, sampleRate = SAMPLE_RATE)
                while (localSpotter.isReady(localStream)) {
                    localSpotter.decode(localStream)
                    totalDecodeCalls.incrementAndGet()
                    val detected = localSpotter.getResult(localStream).keyword
                    if (detected.isNotBlank()) {
                        localSpotter.reset(localStream)
                        Log.i(TAG, "Keyword candidate detected: $detected")
                        val normalized = detected.uppercase()
                        if (normalized.contains("JARVIS") || normalized.contains("HEY")) {
                            onWakeWordDetected()
                            return
                        }
                    }
                }
            }
        } catch (error: Exception) {
            if (keepListening.get()) {
                Log.e(TAG, "Wake word listening loop failed", error)
                handler.post { updateNotification("Pendeteksian berhenti: ${error.message ?: "kesalahan audio"}") }
            }
        }
    }

    private fun onWakeWordDetected() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerAt < 8000L) return
        lastTriggerAt = now
        keepListening.set(false)
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        handler.post {
            updateNotification("Hey Jarvis terdeteksi. Membuka sesi assistant...")
            sendBroadcast(
                Intent(JarvisVoiceInteractionService.ACTION_WAKE_WORD_DETECTED).setPackage(packageName)
            )
            stopSelf()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        keepListening.set(false)
        diagnosticsRunnable?.let { handler.removeCallbacks(it) }
        diagnosticsRunnable = null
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
        super.onDestroy()
    }
}
