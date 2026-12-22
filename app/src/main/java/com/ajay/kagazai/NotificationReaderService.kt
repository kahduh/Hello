package com.ajay.kagazai

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedMessage(
    val appName: String,
    val sender: String,
    val text: String,
    val time: String,
    val timestamp: Long
)

class NotificationReaderService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        val appName = supportedPackages[pkg] ?: return

        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val shortText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val text = if (!bigText.isNullOrEmpty()) bigText else shortText.orEmpty()

        if (text.isBlank()) return
        val lower = text.lowercase(Locale.ROOT)
        if (lower.contains("new messages") && sender.equals("WhatsApp", ignoreCase = true)) return
        if (lower.contains("checking for new messages")) return

        val now = System.currentTimeMillis()
        val timeLabel = SimpleDateFormat("hh:mm a", Locale("hi", "IN")).format(Date(now))
        saveMessage(
            this,
            SavedMessage(
                appName = appName,
                sender = if (sender.isBlank()) "अज्ञात" else sender,
                text = text,
                time = timeLabel,
                timestamp = now
            )
        )
    }

    companion object {
        private const val PREF_NAME = "kagaz_ai_prefs"
        private const val KEY_MESSAGES = "saved_messages"
        private const val MAX_MESSAGES = 20

        private val supportedPackages = mapOf(
            "com.whatsapp" to "व्हाट्सएप",
            "com.whatsapp.w4b" to "व्हाट्सएप बिज़नेस",
            "com.instagram.android" to "इंस्टाग्राम",
            "org.telegram.messenger" to "टेलीग्राम",
            "com.samsung.android.messaging" to "SMS",
            "com.google.android.apps.messaging" to "SMS",
            "com.android.mms" to "SMS"
        )

        @Synchronized
        fun saveMessage(context: Context, msg: SavedMessage) {
            val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val existing = getMessages(context).toMutableList()
            val first = existing.firstOrNull()
            if (first != null &&
                first.appName == msg.appName &&
                first.sender == msg.sender &&
                first.text == msg.text &&
                (msg.timestamp - first.timestamp) < 5000L
            ) {
                return
            }
            existing.add(0, msg)
            val trimmed = existing.take(MAX_MESSAGES)
            val arr = JSONArray()
            for (m in trimmed) {
                val obj = JSONObject()
                obj.put("appName", m.appName)
                obj.put("sender", m.sender)
                obj.put("text", m.text)
                obj.put("time", m.time)
                obj.put("timestamp", m.timestamp)
                arr.put(obj)
            }
            prefs.edit().putString(KEY_MESSAGES, arr.toString()).apply()
        }

        fun getMessages(context: Context): List<SavedMessage> {
            val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_MESSAGES, "[]") ?: "[]"
            val list = mutableListOf<SavedMessage>()
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    list.add(
                        SavedMessage(
                            appName = obj.optString("appName"),
                            sender = obj.optString("sender"),
                            text = obj.optString("text"),
                            time = obj.optString("time"),
                            timestamp = obj.optLong("timestamp")
                        )
                    )
                }
            } catch (_: Exception) {
            }
            return list
        }

        fun clearMessages(context: Context) {
            val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_MESSAGES).apply()
        }

        fun buildReadText(context: Context, limit: Int = 5): String {
            val msgs = getMessages(context).take(limit)
            if (msgs.isEmpty()) {
                return "अभी कोई नया सेव किया हुआ मैसेज नहीं है।"
            }
            val sb = StringBuilder("आपके हाल के ${msgs.size} मैसेज हैं: ")
            msgs.forEachIndexed { idx, m ->
                sb.append("${idx + 1}. ${m.sender} का ${m.appName} मैसेज (${m.time}): ${m.text}. ")
            }
            return sb.toString()
        }
    }
}
