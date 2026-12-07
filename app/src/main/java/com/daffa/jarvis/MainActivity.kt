package com.daffa.jarvis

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
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuSystemProperties
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var shizukuStatus: TextView
    private lateinit var diagnosticOutput: TextView
    private lateinit var deviceOverviewOutput: TextView
    private val requestCode = 1001
    private val backgroundExecutor = Executors.newSingleThreadExecutor()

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
            setPadding(0, 40, 0, 20)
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
        root.addView(Button(this).apply {
            text = "Run read-only system check"
            setOnClickListener { runReadOnlySystemCheck() }
        })
        diagnosticOutput = TextView(this).apply {
            text = "System check has not been run."
            textSize = 14f
            setPadding(0, 28, 0, 0)
        }
        root.addView(diagnosticOutput)

        root.addView(Button(this).apply {
            text = "Show device overview"
            setOnClickListener { runDeviceOverview() }
        })
        deviceOverviewOutput = TextView(this).apply {
            text = "Device overview has not been loaded."
            textSize = 14f
            setPadding(0, 28, 0, 0)
        }
        root.addView(deviceOverviewOutput)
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
                } else {
                    "Unavailable (requires Shizuku API 9)"
                }

                "CHECK SUCCESS\nExecution identity: $identity (UID $uid)\nShizuku API version: $apiVersion\nAndroid SDK version: $sdkVersion\n\nOnly read-only system information was queried."
            } catch (error: Exception) {
                "CHECK FAILED\n${error.javaClass.simpleName}: ${error.message ?: "No additional details"}"
            }

            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    diagnosticOutput.text = result
                }
            }
        }
    }

    private fun runDeviceOverview() {
        deviceOverviewOutput.text = "Reading device information..."
        backgroundExecutor.execute {
            val result = try {
                val batteryIntent = registerReceiver(
                    null,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                )
                val batteryLevel = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val batteryScale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                val batteryPercent = if (batteryLevel >= 0 && batteryScale > 0) {
                    (batteryLevel * 100) / batteryScale
                } else {
                    -1
                }
                val batteryStatus = batteryIntent?.getIntExtra(
                    BatteryManager.EXTRA_STATUS,
                    BatteryManager.BATTERY_STATUS_UNKNOWN
                ) ?: BatteryManager.BATTERY_STATUS_UNKNOWN
                val chargingText = when (batteryStatus) {
                    BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                    BatteryManager.BATTERY_STATUS_FULL -> "Full"
                    BatteryManager.BATTERY_STATUS_DISCHARGING -> "Not charging"
                    BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                    else -> "Unknown"
                }

                val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
                val memoryInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(memoryInfo)

                val statFs = StatFs(Environment.getDataDirectory().path)
                val storageTotal = statFs.totalBytes
                val storageAvailable = statFs.availableBytes
                val storageUsed = (storageTotal - storageAvailable).coerceAtLeast(0L)

                val batteryLine = if (batteryPercent >= 0) {
                    "$batteryPercent% • $chargingText"
                } else {
                    "Unavailable"
                }

                """
                    DEVICE OVERVIEW
                    Manufacturer: ${Build.MANUFACTURER}
                    Model: ${Build.MODEL}
                    Android version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})

                    Battery: $batteryLine
                    RAM total: ${formatBytes(memoryInfo.totalMem)}
                    RAM available: ${formatBytes(memoryInfo.availMem)}
                    Storage used: ${formatBytes(storageUsed)}
                    Storage available: ${formatBytes(storageAvailable)}
                    Storage total: ${formatBytes(storageTotal)}

                    Read-only device information. No settings were changed.
                """.trimIndent()
            } catch (error: Exception) {
                "DEVICE OVERVIEW FAILED\n${error.javaClass.simpleName}: ${error.message ?: "No additional details"}"
            }

            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    deviceOverviewOutput.text = result
                }
            }
        }
    }

    private fun formatBytes(bytes: Long): String {
        val gib = bytes / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.2f GB", gib)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        backgroundExecutor.shutdownNow()
        super.onDestroy()
    }
}
