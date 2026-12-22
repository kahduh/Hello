package com.ajay.kagazai

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class AssistantAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val action = pendingAction ?: return
        if (System.currentTimeMillis() > pendingExpiresAt) {
            clearPending()
            return
        }

        if (action == ACTION_SEND_WHATSAPP) {
            val pkg = event.packageName?.toString() ?: return
            if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
                val root = rootInActiveWindow ?: return
                val sent = clickWhatsAppSend(root, pkg)
                if (sent) {
                    clearPending()
                }
            }
        }
    }

    override fun onInterrupt() {
        clearPending()
    }

    override fun onDestroy() {
        if (instance == this) {
            instance = null
        }
        super.onDestroy()
    }

    private fun clickWhatsAppSend(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val byId = root.findAccessibilityNodeInfosByViewId("$pkg:id/send")
        if (!byId.isNullOrEmpty()) {
            for (node in byId) {
                if (node.isEnabled && clickNodeOrParent(node)) {
                    return true
                }
            }
        }
        return findAndClickByKeywords(root, listOf("send", "भेजें"))
    }

    private fun toggleQuickSetting(keywords: List<String>) {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        handler.postDelayed({
            if (pendingAction == null) return@postDelayed
            val root = rootInActiveWindow
            if (root != null && findAndClickByKeywords(root, keywords)) {
                clearPending()
                handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 600L)
            } else {
                handler.postDelayed({
                    if (pendingAction == null) return@postDelayed
                    val root2 = rootInActiveWindow
                    if (root2 != null && findAndClickByKeywords(root2, keywords)) {
                        clearPending()
                        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 600L)
                    } else {
                        clearPending()
                        openInternetPanelFallback(this)
                    }
                }, 900L)
            }
        }, 700L)
    }

    private fun findAndClickByKeywords(root: AccessibilityNodeInfo?, keywords: List<String>): Boolean {
        if (root == null) return false
        val text = root.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val desc = root.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()

        val label = when {
            desc.isNotEmpty() && desc.length <= 45 -> desc
            text.isNotEmpty() && text.length <= 45 -> text
            else -> ""
        }

        if (label.isNotEmpty() && keywords.any { kw -> label == kw || label.startsWith("$kw,") || label.contains(kw) }) {
            if (clickNodeOrParent(root)) {
                return true
            }
        }

        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            if (findAndClickByKeywords(child, keywords)) {
                return true
            }
        }
        return false
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    companion object {
        const val ACTION_TOGGLE_DATA = "TOGGLE_DATA"
        const val ACTION_TOGGLE_WIFI = "TOGGLE_WIFI"
        const val ACTION_SEND_WHATSAPP = "SEND_WHATSAPP"

        @Volatile
        var instance: AssistantAccessibilityService? = null

        @Volatile
        var pendingAction: String? = null

        @Volatile
        var pendingExpiresAt: Long = 0L

        fun scheduleAction(action: String, timeoutMs: Long = 8000L) {
            pendingAction = action
            pendingExpiresAt = System.currentTimeMillis() + timeoutMs
        }

        fun clearPending() {
            pendingAction = null
            pendingExpiresAt = 0L
        }

        fun triggerQuickTile(action: String): Boolean {
            val svc = instance ?: return false
            val keywords = when (action) {
                ACTION_TOGGLE_DATA -> listOf("mobile data", "मोबाइल डेटा", "मोबाइल डाटा", "cellular data")
                ACTION_TOGGLE_WIFI -> listOf("wi-fi", "wifi", "वाई-फ़ाई", "वाईफाई")
                else -> return false
            }
            scheduleAction(action, 5000L)
            svc.toggleQuickSetting(keywords)
            return true
        }

        fun openInternetPanelFallback(context: Context) {
            try {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_WIRELESS_SETTINGS)
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }
}
