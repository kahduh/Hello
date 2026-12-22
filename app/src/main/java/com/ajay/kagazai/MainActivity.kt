package com.ajay.kagazai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private val prefName = "kagaz_ai_prefs"
    private val keyApiKey = "gemini_api_key"
    private val keyModel = "gemini_model"
    private val defaultModel = "gemini-3.5-flash-lite"

    private val reqPermissions = 101

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false

    private lateinit var chatContainer: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var inputBox: EditText
    private lateinit var micBtn: Button
    private lateinit var statusLine: TextView
    private lateinit var permRow: LinearLayout

    // White-paper theme palette
    private val colorPaper = Color.parseColor("#FAF8F2")
    private val colorCard = Color.parseColor("#FFFFFF")
    private val colorBorder = Color.parseColor("#D8D2C5")
    private val colorInk = Color.parseColor("#1E2430")
    private val colorMuted = Color.parseColor("#5B6472")
    private val colorAccent = Color.parseColor("#1D4ED8")
    private val colorGreenBg = Color.parseColor("#DCFCE7")
    private val colorGreenInk = Color.parseColor("#166534")
    private val colorRedBg = Color.parseColor("#FEE2E2")
    private val colorRedInk = Color.parseColor("#991B1B")
    private val colorUserBubble = Color.parseColor("#DBEAFE")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Show assistant over lock screen (without bypassing PIN/pattern)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        window.statusBarColor = colorPaper
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }

        tts = TextToSpeech(this, this)
        buildUi()
        addAssistantMessage(
            "नमस्ते! मैं KagazAI हूँ। माइक दबाकर कुछ भी बोलिए — जैसे 'Instagram खोलो', 'नेट बंद करो', 'मैसेज पढ़ो', 'राहुल को WhatsApp भेजो हेलो' या कोई भी सवाल पूछिए।"
        )
        requestCorePermissions()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionPills()
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("hi", "IN"))
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            if (!ttsReady) {
                tts?.setLanguage(Locale.ENGLISH)
                ttsReady = true
            }
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colorPaper)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        // Top Header Card
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardDrawable(colorCard, colorBorder, 14)
            setPadding(dp(14), dp(10), dp(10), dp(10))
        }
        val titleWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this).apply {
            text = "KagazAI"
            setTextColor(colorInk)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        statusLine = TextView(this).apply {
            text = "तैयार है • बोलें या लिखें"
            setTextColor(colorMuted)
            textSize = 12f
        }
        titleWrap.addView(title)
        titleWrap.addView(statusLine)

        val settingsBtn = Button(this).apply {
            text = "सेटिंग्स"
            textSize = 12f
            isAllCaps = false
            setTextColor(colorInk)
            background = cardDrawable(colorPaper, colorBorder, 10)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { showSettingsDialog() }
        }
        header.addView(titleWrap)
        header.addView(settingsBtn)
        root.addView(header)

        // Status / Permission Pills
        val permScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = dp(8)
            layoutParams = lp
        }
        permRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        permScroll.addView(permRow)
        root.addView(permScroll)

        // Quick Action Chips
        val quickScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = dp(8)
            layoutParams = lp
        }
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val quickActions = listOf(
            "मैसेज पढ़ें" to { readMessages() },
            "नेट पैनल" to { handleNetworkAction("TOGGLE_DATA") },
            "Instagram" to { openAppByName("instagram") },
            "WhatsApp" to { openAppByName("whatsapp") },
            "YouTube" to { openAppByName("youtube") },
            "टॉर्च ऑन" to { setTorch(true) },
            "टॉर्च ऑफ" to { setTorch(false) },
            "बैटरी" to { reportBattery() }
        )
        for ((label, action) in quickActions) {
            val chip = Button(this).apply {
                text = label
                textSize = 12f
                isAllCaps = false
                setTextColor(colorInk)
                background = cardDrawable(colorCard, colorBorder, 18)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(34)
                )
                lp.rightMargin = dp(6)
                layoutParams = lp
                setOnClickListener { action() }
            }
            quickRow.addView(chip)
        }
        quickScroll.addView(quickRow)
        root.addView(quickScroll)

        // Ruled-paper chat area
        chatScroll = ScrollView(this).apply {
            background = cardDrawable(colorCard, colorBorder, 14)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            lp.topMargin = dp(10)
            lp.bottomMargin = dp(10)
            layoutParams = lp
        }
        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        chatScroll.addView(chatContainer)
        root.addView(chatScroll)

        // Bottom Input Bar
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardDrawable(colorCard, colorBorder, 14)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        inputBox = EditText(this).apply {
            hint = "यहाँ लिखें या माइक दबाएँ..."
            setHintTextColor(colorMuted)
            setTextColor(colorInk)
            textSize = 14f
            background = null
            maxLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        val sendBtn = Button(this).apply {
            text = "भेजें"
            textSize = 12f
            isAllCaps = false
            setTextColor(colorInk)
            background = cardDrawable(colorPaper, colorBorder, 10)
            val lp = LinearLayout.LayoutParams(dp(58), dp(42))
            lp.rightMargin = dp(6)
            layoutParams = lp
            setOnClickListener {
                val txt = inputBox.text.toString().trim()
                if (txt.isNotEmpty()) {
                    inputBox.setText("")
                    processUserInput(txt)
                }
            }
        }

        micBtn = Button(this).apply {
            text = "बोलें"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = cardDrawable(colorAccent, colorAccent, 12)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(42))
            setOnClickListener { toggleVoiceListening() }
        }

        bottomBar.addView(inputBox)
        bottomBar.addView(sendBtn)
        bottomBar.addView(micBtn)
        root.addView(bottomBar)

        setContentView(root)
    }

    private fun refreshPermissionPills() {
        permRow.removeAllViews()
        val hasMic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasContacts = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val hasNotif = isNotificationAccessEnabled()
        val hasAcc = isAccessibilityEnabled()
        val hasApi = getApiKey().isNotBlank()

        addPill(if (hasMic && hasContacts) "माइक/कॉन्टैक्ट: OK" else "माइक/कॉन्टैक्ट दें", hasMic && hasContacts) {
            requestCorePermissions()
        }
        addPill(if (hasNotif) "मैसेज रीडर: ON" else "मैसेज रीडर OFF", hasNotif) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        addPill(if (hasAcc) "ऑटो कंट्रोल: ON" else "ऑटो कंट्रोल OFF", hasAcc) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addPill(if (hasApi) "Gemini AI: सेट" else "API Key डालें", hasApi) {
            showSettingsDialog()
        }
    }

    private fun addPill(label: String, ok: Boolean, onClick: () -> Unit) {
        val tv = TextView(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (ok) colorGreenInk else colorRedInk)
            background = cardDrawable(if (ok) colorGreenBg else colorRedBg, if (ok) colorGreenBg else colorRedBg, 14)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.rightMargin = dp(6)
            layoutParams = lp
            setOnClickListener { onClick() }
        }
        permRow.addView(tv)
    }

    private fun addBubble(text: String, isUser: Boolean) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (isUser) Gravity.END else Gravity.START
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(8)
            layoutParams = lp
        }
        val tv = TextView(this).apply {
            this.text = text
            setTextColor(colorInk)
            textSize = 14f
            setLineSpacing(dp(2).toFloat(), 1.1f)
            background = cardDrawable(if (isUser) colorUserBubble else colorPaper, colorBorder, 12)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            maxWidth = dp(280)
        }
        wrap.addView(tv)
        chatContainer.addView(wrap)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun addAssistantMessage(text: String, speakOut: Boolean = false) {
        addBubble(text, false)
        if (speakOut) {
            speak(text)
        }
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        val clean = text.replace("*", "").replace("#", "")
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "kagazai_${System.currentTimeMillis()}")
    }

    private fun requestCorePermissions() {
        val missing = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO)
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.READ_CONTACTS)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), reqPermissions)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPermissionPills()
    }

    private fun toggleVoiceListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestCorePermissions()
            return
        }
        if (isListening) {
            speechRecognizer?.stopListening()
            setListeningUi(false)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "वॉइस रिकग्निशन उपलब्ध नहीं है — Google ऐप जाँचें।", Toast.LENGTH_LONG).show()
            return
        }
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        statusLine.text = "सुन रहा हूँ... अब बोलिए"
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        statusLine.text = "समझ रहा हूँ..."
                    }

                    override fun onError(error: Int) {
                        setListeningUi(false)
                        statusLine.text = "दोबारा बोलने के लिए माइक दबाएँ"
                    }

                    override fun onResults(results: Bundle?) {
                        setListeningUi(false)
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spoken = matches?.firstOrNull()?.trim().orEmpty()
                        if (spoken.isNotEmpty()) {
                            processUserInput(spoken)
                        } else {
                            statusLine.text = "कुछ साफ़ सुनाई नहीं दिया"
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        tts?.stop()
        setListeningUi(true)
        speechRecognizer?.startListening(intent)
    }

    private fun setListeningUi(listening: Boolean) {
        isListening = listening
        if (listening) {
            micBtn.text = "रोकें"
            micBtn.background = cardDrawable(Color.parseColor("#DC2626"), Color.parseColor("#DC2626"), 12)
            statusLine.text = "माइक चालू है..."
        } else {
            micBtn.text = "बोलें"
            micBtn.background = cardDrawable(colorAccent, colorAccent, 12)
            statusLine.text = "तैयार है • बोलें या लिखें"
        }
    }

    private fun processUserInput(text: String) {
        addBubble(text, true)

        // 1. Check fast offline rules first
        if (tryHandleOfflineCommand(text)) {
            return
        }

        // 2. If Gemini API key is saved, ask Gemini for smart reply + action JSON
        val apiKey = getApiKey()
        if (apiKey.isNotBlank()) {
            askGemini(text, apiKey)
        } else {
            addAssistantMessage(
                "यह सामान्य सवाल है। पूरा AI दिमाग़ चालू करने के लिए ऊपर 'API Key डालें' पर क्लिक करके Google AI Studio की फ्री की पेस्ट करें। अभी भी मैं ऐप खोलना, नेट पैनल, मैसेज पढ़ना, WhatsApp/SMS भेजना और टॉर्च काम कर सकता हूँ।",
                true
            )
        }
    }

    private fun tryHandleOfflineCommand(input: String): Boolean {
        val lower = input.lowercase(Locale.ROOT).trim()

        // Screen lock explanation
        if ((lower.contains("लॉक") || lower.contains("lock")) &&
            (lower.contains("खोल") || lower.contains("unlock") || lower.contains("ओपन") || lower.contains("हटा"))
        ) {
            addAssistantMessage(
                "Android सुरक्षा नियमों के कारण कोई भी ऐप आपका PIN, पैटर्न या फ़िंगरप्रिंट लॉक बायपास नहीं कर सकता। हाँ, Samsung सेटिंग्स में Smart Lock (Extend Unlock) चालू करके ब्लूटूथ ईयरबड्स से जुड़े रहते हुए फ़ोन आसानी से अनलॉक रख सकते हैं।",
                true
            )
            return true
        }

        // Read messages
        if ((lower.contains("मैसेज") || lower.contains("message") || lower.contains("नोटिफिकेशन")) &&
            (lower.contains("पढ़") || lower.contains("read") || lower.contains("सुना") || lower.contains("बता"))
        ) {
            readMessages()
            return true
        }

        // Clear saved messages
        if ((lower.contains("मैसेज") || lower.contains("message")) &&
            (lower.contains("साफ़") || lower.contains("हटा") || lower.contains("clear") || lower.contains("डिलीट"))
        ) {
            NotificationReaderService.clearMessages(this)
            addAssistantMessage("सेव किए हुए सभी नोटिफिकेशन मैसेज हटा दिए हैं।", true)
            return true
        }

        // Internet / Data / Wi-Fi
        if (lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("वाईफाई") || lower.contains("वाई-फाई")) {
            handleNetworkAction(AssistantAccessibilityService.ACTION_TOGGLE_WIFI)
            return true
        }
        if (lower.contains("नेट") || lower.contains("डेटा") || lower.contains("डाटा") || lower.contains("data") || lower.contains("internet")) {
            if (lower.contains("ऑन") || lower.contains("ऑफ") || lower.contains("बंद") || lower.contains("चालू") ||
                lower.contains("खोल") || lower.contains("on") || lower.contains("off") || lower.contains("open") || lower.contains("close")
            ) {
                handleNetworkAction(AssistantAccessibilityService.ACTION_TOGGLE_DATA)
                return true
            }
        }

        // Flashlight
        if (lower.contains("टॉर्च") || lower.contains("फ्लैश") || lower.contains("torch") || lower.contains("flash")) {
            val turnOff = lower.contains("बंद") || lower.contains("ऑफ") || lower.contains("off")
            setTorch(!turnOff)
            return true
        }

        // Battery & Time
        if (lower.contains("बैटरी") || lower.contains("battery")) {
            reportBattery()
            return true
        }
        if (lower.contains("टाइम") || lower.contains("समय") || lower.contains("time") || lower.contains("कितने बजे")) {
            val now = SimpleDateFormat("hh:mm a, dd MMMM", Locale("hi", "IN")).format(Date())
            addAssistantMessage("अभी समय हुआ है: $now", true)
            return true
        }

        // Simple offline send message pattern: "<name> ko whatsapp/sms/message bhejo <text>"
        val sendRegex = Regex(
            "^(.+?)\\s+(?:को|ko)\\s+(whatsapp|व्हाट्सएप|वॉट्सऐप|sms|एसएमएस|मैसेज|message)\\s*(?:मैसेज|message)?\\s*(?:भेजो|bhejo|send|करो|karo|लिखो|likho|बोलो|bolo)?\\s*(?:कि|ki)?\\s*(.+)$",
            RegexOption.IGNORE_CASE
        )
        val m = sendRegex.find(input.trim())
        if (m != null) {
            val target = m.groupValues[1].trim()
            val channel = m.groupValues[2].lowercase(Locale.ROOT)
            val msg = m.groupValues[3].trim()
            if (target.isNotEmpty() && msg.isNotEmpty()) {
                if (channel.contains("sms") || channel.contains("एसएमएस")) {
                    sendSms(target, msg)
                } else {
                    sendWhatsApp(target, msg)
                }
                return true
            }
        }

        // Simple app open commands
        val openKeywords = listOf("खोलो", "खोल दो", "खोल दे", "ओपन", "open", "चलाओ", "स्टार्ट")
        if (openKeywords.any { lower.contains(it) }) {
            val cleaned = lower
                .replace("ऐप", "")
                .replace("app", "")
                .replace("खोल दो", "")
                .replace("खोल दे", "")
                .replace("खोलो", "")
                .replace("ओपन करो", "")
                .replace("ओपन", "")
                .replace("open", "")
                .replace("चलाओ", "")
                .replace("स्टार्ट", "")
                .replace("मेरा", "")
                .replace("मेरे", "")
                .trim()
            if (cleaned.isNotEmpty()) {
                if (openAppByName(cleaned)) {
                    return true
                }
            }
        }

        return false
    }

    private fun readMessages() {
        if (!isNotificationAccessEnabled()) {
            addAssistantMessage(
                "मैसेज पढ़ने के लिए ऊपर 'मैसेज रीडर OFF' बटन पर टैप करके KagazAI को Notification Access की अनुमति दें।",
                true
            )
            return
        }
        val text = NotificationReaderService.buildReadText(this, 5)
        addAssistantMessage(text, true)
    }

    private fun handleNetworkAction(action: String) {
        if (isAccessibilityEnabled() && AssistantAccessibilityService.triggerQuickTile(action)) {
            val label = if (action == AssistantAccessibilityService.ACTION_TOGGLE_WIFI) "Wi-Fi" else "मोबाइल डेटा"
            addAssistantMessage("ठीक है, Quick Settings खोलकर $label बटन दबाने की कोशिश कर रहा हूँ।", true)
        } else {
            AssistantAccessibilityService.openInternetPanelFallback(this)
            addAssistantMessage(
                "इंटरनेट पैनल खोल दिया है—यहाँ 1 टैप में डेटा या Wi-Fi चालू/बंद कर सकते हैं। (ऑटो-टैप के लिए 'ऑटो कंट्रोल' अनुमति चालू करें।)",
                true
            )
        }
    }

    private fun openAppByName(spoken: String): Boolean {
        val key = spoken.lowercase(Locale.ROOT).trim()
        val aliasMap = mapOf(
            "whatsapp" to "com.whatsapp",
            "व्हाट्सएप" to "com.whatsapp",
            "वॉट्सऐप" to "com.whatsapp",
            "whatsapp business" to "com.whatsapp.w4b",
            "instagram" to "com.instagram.android",
            "इंस्टाग्राम" to "com.instagram.android",
            "insta" to "com.instagram.android",
            "इंस्टा" to "com.instagram.android",
            "youtube" to "com.google.android.youtube",
            "यूट्यूब" to "com.google.android.youtube",
            "facebook" to "com.facebook.katana",
            "फेसबुक" to "com.facebook.katana",
            "fb" to "com.facebook.katana",
            "chrome" to "com.android.chrome",
            "क्रोम" to "com.android.chrome",
            "telegram" to "org.telegram.messenger",
            "टेलीग्राम" to "org.telegram.messenger",
            "gmail" to "com.google.android.gm",
            "जीमेल" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "मैप" to "com.google.android.apps.maps",
            "मैप्स" to "com.google.android.apps.maps",
            "spotify" to "com.spotify.music",
            "स्पॉटिफाई" to "com.spotify.music",
            "settings" to "com.android.settings",
            "सेटिंग" to "com.android.settings",
            "सेटिंग्स" to "com.android.settings"
        )

        val directPkg = aliasMap[key] ?: aliasMap.entries.firstOrNull { key.contains(it.key) }?.value
        if (directPkg != null) {
            val launch = packageManager.getLaunchIntentForPackage(directPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                addAssistantMessage("$spoken खोल रहा हूँ।", true)
                return true
            }
        }

        // Dynamic scan of all installed launchable apps
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = packageManager.queryIntentActivities(mainIntent, 0)
        for (info in apps) {
            val label = info.loadLabel(packageManager).toString()
            if (label.equals(key, ignoreCase = true) || label.lowercase(Locale.ROOT).contains(key)) {
                val launch = packageManager.getLaunchIntentForPackage(info.activityInfo.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                    addAssistantMessage("$label खोल रहा हूँ।", true)
                    return true
                }
            }
        }

        addAssistantMessage("मुझे '$spoken' ऐप फोन में नहीं मिला।", true)
        return false
    }

    private fun sendWhatsApp(target: String, message: String) {
        val number = findPhoneNumber(target)
        try {
            if (number != null) {
                val clean = normalizeIndianNumber(number)
                val uri = Uri.parse(
                    "https://api.whatsapp.com/send?phone=$clean&text=${URLEncoder.encode(message, "UTF-8")}"
                )
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (isAccessibilityEnabled()) {
                    AssistantAccessibilityService.scheduleAction(
                        AssistantAccessibilityService.ACTION_SEND_WHATSAPP,
                        9000L
                    )
                }
                startActivity(intent)
                addAssistantMessage(
                    if (isAccessibilityEnabled()) "$target को WhatsApp पर '$message' भेज रहा हूँ।"
                    else "$target की WhatsApp चैट तैयार है, अब Send दबा दें।",
                    true
                )
            } else {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage("com.whatsapp")
                    putExtra(Intent.EXTRA_TEXT, message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(share)
                addAssistantMessage(
                    "'$target' का नंबर कॉन्टैक्ट्स में नहीं मिला—मैसेज तैयार करके WhatsApp खोल दिया है, चैट चुनकर भेजें।",
                    true
                )
            }
        } catch (_: Exception) {
            addAssistantMessage("WhatsApp खोलने में समस्या आई—जाँचें कि WhatsApp इंस्टॉल है।", true)
        }
    }

    private fun sendSms(target: String, message: String) {
        val number = findPhoneNumber(target) ?: ""
        try {
            val uri = Uri.parse("smsto:$number")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            addAssistantMessage(
                if (number.isNotEmpty()) "$target के लिए SMS तैयार है—बस Send दबा दें।"
                else "SMS ऐप खोल दिया है—नंबर चुनकर भेज दें।",
                true
            )
        } catch (_: Exception) {
            addAssistantMessage("SMS ऐप नहीं खुल पाया।", true)
        }
    }

    private fun findPhoneNumber(nameOrNumber: String): String? {
        val digitsOnly = nameOrNumber.filter { it.isDigit() }
        if (digitsOnly.length >= 10) return digitsOnly

        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val cursor = contentResolver.query(
            uri,
            projection,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$nameOrNumber%"),
            null
        )
        cursor?.use {
            if (it.moveToFirst()) {
                return it.getString(1)
            }
        }
        return null
    }

    private fun normalizeIndianNumber(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 10 -> "91$digits"
            digits.length == 11 && digits.startsWith("0") -> "91${digits.substring(1)}"
            else -> digits
        }
    }

    private fun setTorch(on: Boolean) {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                if (hasFlash && isBack) {
                    cm.setTorchMode(id, on)
                    addAssistantMessage(if (on) "टॉर्च चालू कर दी है।" else "टॉर्च बंद कर दी है।", true)
                    return
                }
            }
            addAssistantMessage("इस फ़ोन में टॉर्च उपलब्ध नहीं मिली।", true)
        } catch (_: Exception) {
            addAssistantMessage("टॉर्च बदलने में समस्या आई।", true)
        }
    }

    private fun reportBattery() {
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        addAssistantMessage("आपके फ़ोन की बैटरी अभी $pct प्रतिशत है।", true)
    }

    private fun askGemini(userPrompt: String, apiKey: String) {
        statusLine.text = "AI सोच रहा है..."
        val model = getModelName()

        Thread {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 15000
                conn.readTimeout = 25000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("x-goog-api-key", apiKey)

                val systemPrompt = """
You are KagazAI, a personal Hindi Android voice assistant running on the user's phone.
ALWAYS return ONLY valid raw JSON (no markdown fences) matching:
{"action":"ACTION","target":"","message":"","reply":"short natural Hindi reply"}
Allowed ACTION values:
- OPEN_APP (target = app name like instagram, whatsapp, youtube)
- TOGGLE_DATA (mobile data / internet on or off)
- TOGGLE_WIFI (wifi on or off)
- READ_MESSAGES (read recent notifications)
- SEND_WHATSAPP (target = contact name or phone number, message = message text)
- SEND_SMS (target = contact name or phone number, message = message text)
- TORCH_ON
- TORCH_OFF
- BATTERY
- TIME
- UNLOCK_INFO (if user asks to unlock screen lock/PIN)
- CHAT (any general question, study help, advice, conversation)
Keep reply concise, friendly, in Hindi.
""".trimIndent()

                val body = JSONObject().apply {
                    put(
                        "system_instruction",
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                    )
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                        )
                    )
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body.toString())
                    writer.flush()
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                conn.disconnect()

                runOnUiThread {
                    statusLine.text = "तैयार है • बोलें या लिखें"
                    if (code !in 200..299) {
                        addAssistantMessage("API एरर ($code): सेटिंग्स में API Key या मॉडल नाम जाँचें।", true)
                        return@runOnUiThread
                    }
                    handleGeminiResponse(responseText)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusLine.text = "तैयार है • बोलें या लिखें"
                    addAssistantMessage("इंटरनेट या API कनेक्शन में समस्या आई: ${e.localizedMessage ?: "अज्ञात"}", true)
                }
            }
        }.start()
    }

    private fun handleGeminiResponse(rawJson: String) {
        try {
            val root = JSONObject(rawJson)
            val text = root.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()

            val clean = text.replace("```json", "").replace("```", "").trim()
            if (clean.startsWith("{")) {
                val obj = JSONObject(clean)
                val action = obj.optString("action", "CHAT").uppercase(Locale.ROOT)
                val target = obj.optString("target", "")
                val message = obj.optString("message", "")
                val reply = obj.optString("reply", "")

                when (action) {
                    "OPEN_APP" -> if (target.isNotBlank()) openAppByName(target)
                    "TOGGLE_DATA" -> handleNetworkAction(AssistantAccessibilityService.ACTION_TOGGLE_DATA)
                    "TOGGLE_WIFI" -> handleNetworkAction(AssistantAccessibilityService.ACTION_TOGGLE_WIFI)
                    "READ_MESSAGES" -> readMessages()
                    "SEND_WHATSAPP" -> if (message.isNotBlank()) sendWhatsApp(target, message)
                    "SEND_SMS" -> if (message.isNotBlank()) sendSms(target, message)
                    "TORCH_ON" -> setTorch(true)
                    "TORCH_OFF" -> setTorch(false)
                    "BATTERY" -> reportBattery()
                    "TIME" -> {
                        val now = SimpleDateFormat("hh:mm a, dd MMMM", Locale("hi", "IN")).format(Date())
                        addAssistantMessage("अभी समय हुआ है: $now", true)
                    }
                    "UNLOCK_INFO" -> addAssistantMessage(
                        if (reply.isNotBlank()) reply else "Android सुरक्षा के कारण ऐप PIN या पैटर्न लॉक नहीं खोल सकता।",
                        true
                    )
                    else -> addAssistantMessage(if (reply.isNotBlank()) reply else clean, true)
                }
            } else {
                addAssistantMessage(clean, true)
            }
        } catch (_: Exception) {
            addAssistantMessage("जवाब पढ़ने में दिक्कत आई, कृपया दोबारा बोलें।", true)
        }
    }

    private fun showSettingsDialog() {
        val prefs = getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }

        val apiLabel = TextView(this).apply {
            text = "Google AI Studio API Key:"
            setTextColor(colorInk)
            textSize = 13f
        }
        val apiInput = EditText(this).apply {
            hint = "AIza..."
            setText(prefs.getString(keyApiKey, ""))
        }

        val modelLabel = TextView(this).apply {
            text = "Gemini मॉडल नाम:"
            setTextColor(colorInk)
            textSize = 13f
            setPadding(0, dp(10), 0, 0)
        }
        val modelInput = EditText(this).apply {
            setText(prefs.getString(keyModel, defaultModel))
        }

        layout.addView(apiLabel)
        layout.addView(apiInput)
        layout.addView(modelLabel)
        layout.addView(modelInput)

        AlertDialog.Builder(this)
            .setTitle("KagazAI सेटिंग्स")
            .setView(layout)
            .setPositiveButton("सेव करें") { _, _ ->
                val newKey = apiInput.text.toString().trim()
                val newModel = modelInput.text.toString().trim().ifEmpty { defaultModel }
                prefs.edit()
                    .putString(keyApiKey, newKey)
                    .putString(keyModel, newModel)
                    .apply()
                refreshPermissionPills()
                Toast.makeText(this, "सेटिंग्स सेव हो गईं", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("मैसेज साफ़ करें") { _, _ ->
                NotificationReaderService.clearMessages(this)
                Toast.makeText(this, "सेव किए गए मैसेज साफ़ हुए", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("बंद करें", null)
            .show()
    }

    private fun getApiKey(): String =
        getSharedPreferences(prefName, Context.MODE_PRIVATE).getString(keyApiKey, "").orEmpty().trim()

    private fun getModelName(): String =
        getSharedPreferences(prefName, Context.MODE_PRIVATE)
            .getString(keyModel, defaultModel)
            .orEmpty()
            .trim()
            .ifEmpty { defaultModel }

    private fun isNotificationAccessEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(packageName)
    }

    private fun isAccessibilityEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return flat.contains(packageName)
    }

    private fun cardDrawable(fill: Int, stroke: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            setStroke(dp(1), stroke)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
