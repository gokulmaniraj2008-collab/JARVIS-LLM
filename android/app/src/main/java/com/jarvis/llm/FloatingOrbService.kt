package com.jarvis.llm

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/** Tap the floating orb to speak to JARVIS while another app stays visible. */
class FloatingOrbService : Service() {
    private lateinit var windowManager: WindowManager
    private var orb: TextView? = null
    private var orbMenu: PopupWindow? = null
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var language = "en-IN"
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerUrl = "https://jarvis-groq-proxy.gokulmaniraj2008.workers.dev"

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow JARVIS to display over other apps first.", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        createForegroundNotification()
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("en", "IN")
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val diameter = (58 * density).toInt()
        val view = TextView(this).apply {
            text = "J"
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            contentDescription = "JARVIS floating assistant. Tap to speak."
            background = orbBackground(0xFF087EBD.toInt())
            elevation = 12f
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            diameter, diameter, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - diameter - (16 * density).toInt()).coerceAtLeast(0)
            y = resources.displayMetrics.heightPixels / 3
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var downAt = 0L
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y; moved = false; downAt = System.currentTimeMillis(); true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 10) moved = true
                    params.x = (startX + dx).coerceAtLeast(0)
                    params.y = (startY + dy).coerceAtLeast(0)
                    try { windowManager.updateViewLayout(view, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && System.currentTimeMillis() - downAt >= 650) {
                        showOrbMenu(view, params, diameter)
                    } else if (!moved) startListening()
                    true
                }
                else -> true
            }
        }
        try { windowManager.addView(view, params); orb = view }
        catch (_: Exception) { stopSelf() }
    }

    private fun showOrbMenu(anchor: View, params: WindowManager.LayoutParams, diameter: Int) {
        if (orbMenu?.isShowing == true) return
        val density = resources.displayMetrics.density
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply {
                setColor(0xFF172433.toInt())
                cornerRadius = 14 * density
                setStroke((1 * density).toInt(), 0xFF55BDEB.toInt())
            }
            elevation = 16 * density
        }
        fun addOption(label: String, action: () -> Unit) {
            val item = TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(0xFFFFFFFF.toInt())
                gravity = Gravity.CENTER_VERTICAL
                setPadding((16 * density).toInt(), (13 * density).toInt(), (16 * density).toInt(), (13 * density).toInt())
                isClickable = true
                setOnClickListener {
                    orbMenu?.dismiss()
                    orbMenu = null
                    action()
                }
            }
            menu.addView(item, LinearLayout.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            ))
        }
        addOption("Change language") {
            language = if (language == "en-IN") "ta-IN" else "en-IN"
            say(if (language == "ta-IN") "தமிழ் மொழி தேர்ந்தெடுக்கப்பட்டது." else "English selected.")
        }
        addOption("Remove JARVIS") {
            Toast.makeText(this, "Floating JARVIS removed. Open the app to enable it again.", Toast.LENGTH_SHORT).show()
            stopSelf()
        }
        val popup = PopupWindow(menu, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(GradientDrawable().apply { setColor(0xFF172433.toInt()) })
            isOutsideTouchable = true
            elevation = 16 * density
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                windowLayoutType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
        }
        orbMenu = popup
        try {
            popup.showAtLocation(anchor, Gravity.TOP or Gravity.START,
                params.x.coerceAtLeast(0), (params.y + diameter).coerceAtLeast(0))
        } catch (_: Exception) {
            orbMenu = null
            popup.dismiss()
            Toast.makeText(this, "Could not open JARVIS menu.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createForegroundNotification() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = "jarvis_voice_agent"
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(channel, "JARVIS voice agent", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS is ready")
            .setContentText("Tap the floating orb to speak.")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(73, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(73, notification)
        }
    }

    private fun orbBackground(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke((2 * resources.displayMetrics.density).toInt(), 0xFF75D9FF.toInt())
    }

    private fun setState(state: String) {
        val view = orb ?: return
        val color = when (state) {
            "listening" -> 0xFF16A6A0.toInt()
            "thinking" -> 0xFF7655C9.toInt()
            "executing" -> 0xFF27865D.toInt()
            "error" -> 0xFFB83D50.toInt()
            else -> 0xFF087EBD.toInt()
        }
        view.text = when (state) {
            "listening" -> "•••"
            "thinking" -> "◌"
            "executing" -> "✓"
            "error" -> "!"
            else -> "J"
        }
        view.background = orbBackground(color)
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            say("Please allow microphone permission in JARVIS.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            say("Speech recognition is unavailable on this phone.")
            return
        }
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Android 14+ can detect and switch between Tamil and English automatically.
            if (Build.VERSION.SDK_INT >= 34) {
                putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                putStringArrayListExtra(
                    "android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES",
                    arrayListOf("ta-IN", "en-IN")
                )
                putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", "balanced")
                putStringArrayListExtra(
                    "android.speech.extra.LANGUAGE_SWITCH_ALLOWED_LANGUAGES",
                    arrayListOf("ta-IN", "en-IN")
                )
            }
        }
        setState("listening")
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { setState("listening") }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { setState("thinking") }
            override fun onError(error: Int) { say("I could not hear that clearly. Tap the orb and try again.") }
            override fun onResults(results: Bundle?) {
                val command = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (command.isBlank()) say("I did not hear a command.") else processCommand(command)
            }
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer?.startListening(intent)
    }

    private fun processCommand(command: String) {
        ConversationStore.add(this, "YOU", command)
        val normalizedCommand = command.trim().lowercase(Locale.ROOT)
        if (normalizedCommand in setOf("open settings", "settings", "launch settings", "start settings", "please open settings")) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                say("Opening Android Settings.")
            } catch (_: Exception) {
                say("I could not open Android Settings.")
            }
            return
        }

        // Screen-description requests must bypass target/action classification.
        val screenQuestion = normalizedCommand.contains("what is on my screen") ||
            normalizedCommand.contains("what's on my screen") ||
            normalizedCommand.contains("read my screen") ||
            normalizedCommand.contains("describe my screen") ||
            normalizedCommand.contains("what can you see") ||
            normalizedCommand.contains("screen la enna") ||
            normalizedCommand.contains("screen la enna irukku") ||
            normalizedCommand.contains("enna theriyuthu") ||
            normalizedCommand.contains("என் திரையில் என்ன") ||
            normalizedCommand.contains("திரையில் என்ன இருக்கிறது")
        if (screenQuestion) {
            val phone = PhoneControlService.active
            if (phone == null) {
                say("Please enable JARVIS Phone Control in Android Accessibility settings.")
                return
            }
            val visibleItems = phone.screenContext()
            say(if (visibleItems.startsWith("No active screen") ||
                visibleItems.startsWith("The current app exposes no readable")) {
                visibleItems
            } else {
                "Here is what I can read on this screen: " +
                    visibleItems.lineSequence().filter { it.isNotBlank() }.take(14).joinToString("; ").take(1400)
            })
            return
        }

        val token = SecretStore.read(this)
        if (token.isBlank()) {
            say("Open JARVIS and long press the main circle to save your secure token.")
            return
        }
        val phone = PhoneControlService.active
        if (phone == null) {
            say("Please enable JARVIS Phone Control in Android Accessibility settings.")
            return
        }
        val screen = phone.screenContext()
        setState("thinking")
        executor.execute {
            try {
                val system = """You are JARVIS, a safe Android screen agent. Understand English, Tamil and Tanglish. Detect the language from the user's actual words, not only the script. Tamil speech may be transcribed in Tamil script; Tanglish is Tamil spoken using Latin letters (for example, 'enna panra', 'settings open pannu') and must NOT be mistaken for English. Reply in the same language: Tamil script for Tamil, natural Latin-script Tanglish for Tanglish, and English for English. Do not default to English when the command contains Tanglish. Use only the supplied current screen tree. Return ONLY JSON with action, app_name, target_text, input_text, response. Actions: chat, open_app, back, home, scroll_down, scroll_up, click_text, type_text, describe_screen, none. For ordinary conversation, greetings, general questions and language questions unrelated to phone control, use action chat and answer naturally in response; never reject them as unknown commands. For explicit navigation requests, click a visible clickable tab/button/chat by exact label. Never invent targets. type_text must never send or submit. Never send messages, place calls, make payments, delete data or change security settings. For ambiguity return none and ask a short question."""
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", "Command: " + command + "\nScreen:\n" + screen))
                val body = JSONObject().put("model", "openai/gpt-oss-20b").put("messages", messages)
                    .put("temperature", 0).put("max_tokens", 140)
                val conn = (URL(workerUrl + "/api/chat/completions").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 45000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer " + token)
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream.bufferedReader().use { it.readText() }
                conn.disconnect()
                if (code !in 200..299) throw IllegalStateException("Worker HTTP " + code)
                val answer = JSONObject(raw).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content")
                val json = answer.substringAfter("{", "").substringBeforeLast("}", "")
                val parsed = JSONObject("{" + json + "}")
                mainHandler.post { executeAgentAction(parsed) }
            } catch (_: Exception) {
                mainHandler.post { say("I could not connect to Groq. Check your internet and try again.") }
            }
        }
    }

    private fun executeAgentAction(parsed: JSONObject) {
        val action = parsed.optString("action", "none")
        val phone = PhoneControlService.active
        when (action) {
            "describe_screen" -> say(parsed.optString("response").ifBlank { "I can only read elements exposed by Android accessibility." })
            "chat" -> say(parsed.optString("response").ifBlank { "I am listening. Please try asking another way." })
            "none" -> say(parsed.optString("response").ifBlank { "I could not identify that target. Please be more specific." })
            "type_text" -> say("Text entry needs your confirmation in the JARVIS app. I have not typed anything.")
            "click_text" -> {
                setState("executing")
                val target = parsed.optString("target_text")
                val ok = phone?.clickByLabel(target) == true
                say(if (ok) "Clicked " + target + "." else "I could not find a visible clickable item named " + target + ".")
            }
            "back", "home", "scroll_down", "scroll_up" -> {
                setState("executing")
                val ok = phone?.runApprovedAction(action) == true
                say(if (ok) "Done. " + action.replace('_', ' ') + "." else "I could not complete that action.")
            }
            "open_app" -> {
                val requested = parsed.optString("app_name").trim()
                val match = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
                    .map { it to it.loadLabel(packageManager).toString() }
                    .firstOrNull { (_, label) -> label.equals(requested, true) || label.contains(requested, true) }
                val launch = match?.let { packageManager.getLaunchIntentForPackage(it.first.packageName) }
                if (launch == null) say("I could not find the app " + requested + ".")
                else {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                    say("Opening " + match.second + ".")
                }
            }
            else -> say(parsed.optString("response").ifBlank { "I cannot perform that action." })
        }
    }

    private fun say(message: String) {
        ConversationStore.add(this, "JARVIS", message)
        setState("speaking")
        if (ttsReady) {
            val speaksTamil = message.any { it in '\u0B80'..'\u0BFF' }
            val locale = if (speaksTamil) Locale("ta", "IN") else Locale("en", "IN")
            val result = tts?.setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Toast.makeText(this, "Install Tamil voice data in Android Text-to-speech settings.", Toast.LENGTH_LONG).show()
            } else {
                tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis_overlay_reply")
            }
        } else Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        orb?.postDelayed({ setState("idle") }, 2500)
    }

    override fun onDestroy() {
        try { orbMenu?.dismiss() } catch (_: Exception) {}
        orbMenu = null
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        executor.shutdownNow()
        orb?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        orb = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
