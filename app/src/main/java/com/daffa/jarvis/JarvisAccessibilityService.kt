package com.daffa.jarvis

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class JarvisAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 250
        }
        instance = this
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val packageName = event.packageName?.toString().orEmpty()
            JarvisProactiveContextStore.recordForegroundApp(this, packageName)
        }
    }
    override fun onInterrupt() = Unit
    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
    fun readVisibleScreen(): String {
        val root = rootInActiveWindow ?: return "Tidak bisa membaca layar aktif."
        val lines = linkedSetOf<String>()
        collectText(root, lines)
        return lines.take(100).joinToString("\n").ifBlank { "Tidak ditemukan teks yang bisa dibaca." }
    }
    private fun collectText(node: AccessibilityNodeInfo?, output: MutableSet<String>) {
        if (node == null || output.size >= 120) return
        node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { output.add(it.take(300)) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { output.add(it.take(300)) }
        for (i in 0 until node.childCount) collectText(node.getChild(i), output)
    }
    fun scroll(down: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        return scrollNode(root, down)
    }
    private fun scrollNode(node: AccessibilityNodeInfo, down: Boolean): Boolean {
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (node.isScrollable && node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (scrollNode(child, down)) return true
        }
        return false
    }
    fun clickVisibleText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return clickNode(root, query.trim().lowercase())
    }
    private fun clickNode(node: AccessibilityNodeInfo, query: String): Boolean {
        val label = listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).joinToString(" ").lowercase()
        if (query.isNotBlank() && label.contains(query) && node.isClickable && node.isEnabled) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (clickNode(child, query)) return true
        }
        return false
    }
    companion object {
        @Volatile private var instance: JarvisAccessibilityService? = null
        fun readScreen(): String = instance?.readVisibleScreen() ?: "Aksesibilitas Jarvis belum aktif."
        fun scrollScreen(down: Boolean): Boolean = instance?.scroll(down) == true
        fun clickText(query: String): Boolean = instance?.clickVisibleText(query) == true
        fun goBack(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_BACK) == true
    }
}
