package com.daffa.jarvis

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var shizukuStatus: TextView
    private val requestCode = 1001

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { code, _ ->
            if (code == requestCode) refreshShizukuStatus()
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshShizukuStatus()
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shizukuStatus.text = "Shizuku: connection lost. Restart Shizuku and refresh."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildDashboard()
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        refreshShizukuStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshShizukuStatus()
    }

    private fun buildDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(40, 56, 40, 40)
        }
        root.addView(TextView(this).apply {
            text = "JARVIS"
            textSize = 32f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "Android System Assistant"
            textSize = 16f
            gravity = Gravity.CENTER
        })
        shizukuStatus = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 48, 0, 24)
        }
        root.addView(shizukuStatus)
        root.addView(Button(this).apply {
            text = "Refresh Shizuku status"
            setOnClickListener { refreshShizukuStatus() }
        })
        root.addView(Button(this).apply {
            text = "Request Shizuku permission"
            setOnClickListener { requestShizukuPermission() }
        })
        setContentView(root)
    }

    private fun refreshShizukuStatus() {
        val binderReady = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }

        if (!binderReady) {
            shizukuStatus.text = "Shizuku: not connected. Check that its service is running."
            return
        }

        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }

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

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        super.onDestroy()
    }
}
