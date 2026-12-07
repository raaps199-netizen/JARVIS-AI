package com.daffa.jarvis

import android.app.Activity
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
        Shizuku.OnRequestPermissionResultListener { code, grantResult ->
            if (code == requestCode) {
                refreshShizukuStatus()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        buildDashboard()
        refreshShizukuStatus()
    }

    private fun buildDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(40, 56, 40, 40)
        }

        val title = TextView(this).apply {
            text = "JARVIS"
            textSize = 32f
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Android System Assistant"
            textSize = 16f
            gravity = Gravity.CENTER
        }

        shizukuStatus = TextView(this).apply {
            textSize = 16f
            setPadding(0, 48, 0, 24)
        }

        val refreshButton = Button(this).apply {
            text = "Refresh Shizuku status"
            setOnClickListener { refreshShizukuStatus() }
        }

        val permissionButton = Button(this).apply {
            text = "Request Shizuku permission"
            setOnClickListener { requestShizukuPermission() }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(shizukuStatus)
        root.addView(refreshButton)
        root.addView(permissionButton)
        setContentView(root)
    }

    private fun refreshShizukuStatus() {
        val binderReady = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }

        val hasPermission = binderReady && Shizuku.checkSelfPermission() ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

        shizukuStatus.text = when {
            !binderReady -> "Shizuku: not connected"
            hasPermission -> "Shizuku: connected • permission granted"
            else -> "Shizuku: connected • permission not granted"
        }
    }

    private fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            shizukuStatus.text = "Start Shizuku, then refresh this screen."
            return
        }

        if (Shizuku.isPreV11()) {
            shizukuStatus.text = "Shizuku version is too old."
            return
        }

        if (Shizuku.checkSelfPermission() ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            refreshShizukuStatus()
            return
        }

        Shizuku.requestPermission(requestCode)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }
}
