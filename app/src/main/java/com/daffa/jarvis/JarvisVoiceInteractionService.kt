package com.daffa.jarvis

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.util.Log

class JarvisVoiceInteractionService : VoiceInteractionService() {
    companion object {
        const val ACTION_WAKE_WORD_DETECTED = "com.daffa.jarvis.INTERNAL_WAKE_WORD_DETECTED"
        const val ACTION_RESUME_WAKE_WORD = "com.daffa.jarvis.INTERNAL_RESUME_WAKE_WORD"
        private const val TAG = "JarvisAssistant"
        private const val WAKE_WORD_ENABLED = false
    }

    private var receiverRegistered = false
    private val assistantReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_WAKE_WORD_DETECTED -> {
                    stopService(Intent(this@JarvisVoiceInteractionService, JarvisWakeWordService::class.java))
                    try {
                        showSession(Bundle(), VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
                    } catch (error: Exception) {
                        Log.e(TAG, "Unable to show assistant session", error)
                        startWakeWordService()
                    }
                }
                ACTION_RESUME_WAKE_WORD -> startWakeWordService()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(ACTION_WAKE_WORD_DETECTED)
            addAction(ACTION_RESUME_WAKE_WORD)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(assistantReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(assistantReceiver, filter)
        }
        receiverRegistered = true
    }

    override fun onReady() {
        super.onReady()
        startWakeWordService()
    }

    private fun startWakeWordService() {
        if (!WAKE_WORD_ENABLED) {
            stopService(Intent(this, JarvisWakeWordService::class.java))
            Log.i(TAG, "Wake word is paused while messaging automation is prioritized.")
            return
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Microphone permission has not been granted; wake word remains paused.")
            return
        }
        try {
            val intent = Intent(this, JarvisWakeWordService::class.java)
                .setAction(JarvisWakeWordService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start the foreground wake-word service", error)
        }
    }

    override fun onShutdown() {
        stopService(Intent(this, JarvisWakeWordService::class.java))
        super.onShutdown()
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(assistantReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        stopService(Intent(this, JarvisWakeWordService::class.java))
        super.onDestroy()
    }
}
