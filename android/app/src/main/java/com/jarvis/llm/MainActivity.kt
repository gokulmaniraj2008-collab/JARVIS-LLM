package com.jarvis.llm

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.speech.tts.TextToSpeech
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var tokenInput: EditText
    private lateinit var commandInput: EditText
    private lateinit var status: TextView
    private lateinit var pending: TextView
    private lateinit var listenButton: Button
    private lateinit var confirmButton: Button
    private lateinit var languageButton: Button
    private var language = "en-IN"
    private var pendingAction = JSONObject()
    private lateinit var orbView: TextView
    private lateinit var transcript: TextView
    private lateinit var transcriptScroll: ScrollView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val workerUrl = "https://jarvis-groq-proxy.gokulmaniraj2008.workers.dev"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        tokenInput.setText(SecretStore.read(this))
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((22 * resources.displayMetrics.density).toInt(), (28 * resources.displayMetrics.density).toInt(), (22 * resources.displayMetrics.density).toInt(), (18 * resources.displayMetrics.density).toInt())
            setBackgroundColor(0xFF050914.toInt())
        }
        status = TextView(this)
        pending = TextView(this)
        commandInput = EditText(this)
        tokenInput = EditText(this)
        listenButton = Button(this)
        confirmButton = Button(this)
        languageButton = Button(this)
        orbView = TextView(this).apply {
            text = "J"
            textSize = 48f
            gravity = Gravity.CENTER
            setTextColor(0xFFEAF8FF.toInt())
            background = orbBackground(0xFF087EBD.toInt())
            elevation = 24f
            contentDescription = "JARVIS. Tap to speak. Long press for setup."
            setOnClickListener { startListening() }
            setOnLongClickListener { showSetup(); true }
        }
        val density = resources.displayMetrics.density
        val heading = TextView(this).apply {
            text = "J A R V I S"
            textSize = 14f
            letterSpacing = 0.24f
            gravity = Gravity.CENTER
            setTextColor(0xFF8ADFFF.toInt())
        }
        root.addView(heading, LinearLayout.LayoutParams(-1, (38 * density).toInt()))
        val diameter = (176 * density).toInt()
        val orbParams = LinearLayout.LayoutParams(diameter, diameter).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = (12 * density).toInt()
            bottomMargin = (22 * density).toInt()
        }
        root.addView(orbView, orbParams)
        val conversationTitle = TextView(this).apply {
            text = "CONVERSATION"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(0xFF75D9FF.toInt())
            setPadding(0, (8 * density).toInt(), 0, (10 * density).toInt())
        }
        root.addView(conversationTitle, LinearLayout.LayoutParams(-1, -2))
        transcript = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFFEAF1FA.toInt())
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
            text = ConversationStore.render(this@MainActivity)
        }
        transcriptScroll = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable().apply {
                setColor(0xFF0D1728.toInt())
                cornerRadius = 18 * density
                setStroke((1 * density).toInt(), 0xFF20364D.toInt())
            }
            addView(transcript, ViewGroup.LayoutParams(-1, -2))
        }
        root.addView(transcriptScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("en", "IN")
        }
    }

    private fun orbBackground(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke((3 * resources.displayMetrics.density).toInt(), 0xFF8ADFFF.toInt())
    }

    private fun setOrbState(state: String) {
        if (!::orbView.isInitialized) return
        val color = when (state) {
            "listening" -> 0xFF16A6A0.toInt()
            "thinking" -> 0xFF7655C9.toInt()
            "speaking" -> 0xFF087EBD.toInt()
            "executing" -> 0xFF27865D.toInt()
            "approval" -> 0xFFB7791F.toInt()
            "error" -> 0xFFB83D50.toInt()
            else -> 0xFF087EBD.toInt()
        }
        orbView.background = orbBackground(color)
        orbView.text = when (state) {
            "listening" -> "•••"
            "thinking" -> "◌"
            "speaking" -> ")))"
            "executing" -> "✓"
            "approval" -> "?"
            "error" -> "!"
            else -> "J"
        }
    }

    private fun speakReply(message: String) {
        if (message.isBlank()) return
        ConversationStore.add(this, "JARVIS", message)
        refreshTranscript()
        setOrbState("speaking")
        if (ttsReady) {
            val speaksTamil = message.any { it in '\u0B80'..'\u0BFF' }
            val locale = if (speaksTamil) Locale("ta", "IN") else Locale("en", "IN")
            val result = tts?.setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Toast.makeText(this, "Tamil voice data is missing. Install Tamil voice data in Android Text-to-speech settings.", Toast.LENGTH_LONG).show()
            } else {
                tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
            }
        } else {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
        orbView.postDelayed({ if (!isFinishing) setOrbState("idle") }, 2500)
    }

    private fun showSetup() {
        val choices = arrayOf("Save secure token", "Enable screen control", "Enable floating orb")
        android.app.AlertDialog.Builder(this)
            .setTitle("JARVIS setup")
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> {
                        val token = EditText(this).apply {
                            hint = "JARVIS client token"
                            setSingleLine(true)
                            inputType = 0x00000081
                            setText(SecretStore.read(this@MainActivity))
                        }
                        android.app.AlertDialog.Builder(this)
                            .setTitle("Secure connection")
                            .setView(token)
                            .setPositiveButton("Save") { _, _ ->
                                val value = token.text.toString().trim()
                                if (value.isNotBlank()) {
                                    SecretStore.save(this, value)
                                    speakReply("Secure token saved.")
                                } else speakReply("Please enter your client token.")
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                    1 -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    2 -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
                        } else {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                startForegroundService(Intent(this, FloatingOrbService::class.java))
                            } else {
                                startService(Intent(this, FloatingOrbService::class.java))
                            }
                            speakReply("Floating JARVIS is enabled. Tap the small orb over any app to speak.")
                        }
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speakReply("Speech recognition is unavailable on this device.")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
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
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        status.text = "Listening…"
        listenButton.isEnabled = false
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { setOrbState("listening") }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { setOrbState("thinking") }
            override fun onError(error: Int) {
                setOrbState("error")
                speakReply("I could not hear that clearly. Please try again.")
                listenButton.isEnabled = true
                recognizer.destroy()
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                commandInput.setText(spoken)
                if (spoken.isNotBlank()) {
                    ConversationStore.add(this@MainActivity, "YOU", spoken)
                    refreshTranscript()
                }
                setOrbState("thinking")
                recognizer.destroy()
                listenButton.isEnabled = true
                understand(spoken)
            }
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer.startListening(intent)
    }

    private fun understand(command: String) {
        if (command.isBlank()) {
            speakReply("Please say a command.")
            return
        }
        // Android Settings is a system activity; launch it through its public intent.
        val normalizedCommand = command.trim().lowercase(Locale.ROOT)
        if (normalizedCommand in setOf("open settings", "settings", "launch settings", "start settings", "please open settings")) {
            launchAppWithFloatingOrb(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        // Handle straightforward app-launch commands locally; they should not depend on Groq
        // interpreting the screen tree or on Accessibility being enabled.
        val normalized = command.trim().lowercase(Locale.ROOT)
            .removePrefix("please ").removePrefix("can you ").removePrefix("open ")
            .removePrefix("launch ").removePrefix("start ").trim()
        val launchIntent = if (command.trim().lowercase(Locale.ROOT).startsWith("open ") ||
            command.trim().lowercase(Locale.ROOT).startsWith("launch ") ||
            command.trim().lowercase(Locale.ROOT).startsWith("start ") ||
            command.trim().lowercase(Locale.ROOT).startsWith("please open ")) {
            val installed = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
                .map { app -> app to app.loadLabel(packageManager).toString() }
            val match = installed.firstOrNull { (_, label) -> label.equals(normalized, true) }
                ?: installed.firstOrNull { (_, label) ->
                    label.contains(normalized, true) || normalized.contains(label, true)
                }
            match?.let { packageManager.getLaunchIntentForPackage(it.first.packageName) }
        } else null
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launchAppWithFloatingOrb(launchIntent)
            return
        }
        val token = SecretStore.read(this)
        if (token.isBlank()) {
            speakReply("Long press the JARVIS circle to add your secure connection token.")
            return
        }
        setOrbState("thinking")
        listenButton.isEnabled = false
        val screenSnapshot = PhoneControlService.active?.screenContext()
            ?: "Accessibility service is not enabled; screen elements cannot be inspected yet."
        executor.execute {
            try {
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put(
                        "content",
                        """You are JARVIS, a safe Android screen agent. Understand English, Tamil and Tanglish. Detect the language from the user's actual words, not only the script. Tamil speech may be transcribed in Tamil script; Tanglish is Tamil spoken using Latin letters (for example, 'enna panra', 'settings open pannu') and must NOT be mistaken for English. Reply in the same language: Tamil script for Tamil, natural Latin-script Tanglish for Tanglish, and English for English. Do not default to English when the command contains Tanglish. You receive the current screen's accessibility tree. Return ONLY JSON keys action, app_name, target_text, input_text, response. Allowed actions: chat, open_app, back, home, scroll_down, scroll_up, click_text, type_text, describe_screen, none. For ordinary conversation, greetings, general questions and language questions unrelated to phone control, use action chat and answer naturally in response; never reject them as unknown commands. For clear user-requested navigation commands such as opening an app, clicking a visible tab, button or chat, scrolling or going back, choose the matching action directly. click_text target_text must match a visible clickable label or description. Use type_text only for explicitly dictated text; never submit or send it. describe_screen must be grounded only in the screen tree. Never invent elements. Never send messages, place calls, make payments, delete data, change security settings or perform irreversible actions. For ambiguous targets use none and ask a short clarification."""
                    ))
                    .put(JSONObject().put("role", "user").put("content", "User command: " + command + "\\n\\nCurrent screen accessibility tree:\\n" + screenSnapshot))
                val payload = JSONObject()
                    .put("model", "openai/gpt-oss-20b")
                    .put("messages", messages)
                    .put("temperature", 0)
                    .put("max_tokens", 120)
                val response = postJson("$workerUrl/api/chat/completions", token, payload)
                val answer = response.getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content")
                val jsonText = answer.substringAfter("{", "").substringBeforeLast("}", "")
                val parsed = JSONObject("{$jsonText}")
                runOnUiThread {
                    pendingAction = parsed
                    val action = parsed.optString("action", "none")
                    val app = parsed.optString("app_name", "")
                    val target = parsed.optString("target_text", "")
                    val responseText = parsed.optString("response", "")
                    when (action) {
                        "describe_screen" -> {
                            confirmButton.isEnabled = false
                            speakReply(responseText.ifBlank { "I can only describe elements exposed by Android accessibility." })
                        }
                        "chat" -> {
                            confirmButton.isEnabled = false
                            speakReply(responseText.ifBlank { "I am listening. Please try asking another way." })
                        }
                        "none" -> {
                            confirmButton.isEnabled = false
                            speakReply(responseText.ifBlank { "I could not identify that command. Please try again." })
                        }
                        "type_text" -> {
                            confirmButton.isEnabled = true
                            setOrbState("approval")
                            speakReply("I am ready to enter the dictated text. Please confirm before I type.")
                        }
                        "open_app", "back", "home", "scroll_down", "scroll_up", "click_text" -> {
                            confirmButton.isEnabled = false
                            setOrbState("executing")
                            executeApprovedAction()
                        }
                        else -> speakReply("I cannot perform that action.")
                    }
                    listenButton.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setOrbState("error")
                    speakReply("I could not connect to JARVIS. Please check your internet connection.")
                    listenButton.isEnabled = true
                }
            }
        }
    }

    private fun postJson(endpoint: String, token: String, body: JSONObject): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream.bufferedReader().use { it.readText() }
        connection.disconnect()
        if (code !in 200..299) throw IllegalStateException("Worker HTTP $code: $responseText")
        return JSONObject(responseText)
    }

    /**
     * Keep JARVIS available as a small overlay, then leave the launched app in front.
     * Called while MainActivity is foregrounded so Android permits the foreground service start.
     */
    private fun launchAppWithFloatingOrb(launch: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            speakReply("Please allow JARVIS to display over other apps, then repeat the command.")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
            return
        }
        val serviceIntent = Intent(this, FloatingOrbService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
        try {
            startActivity(launch)
            // Close the full-screen JARVIS activity; the foreground overlay remains available.
            finish()
        } catch (e: Exception) {
            stopService(serviceIntent)
            speakReply("I could not open that app.")
        }
    }

    private fun executeApprovedAction() {
        val action = pendingAction.optString("action")
        if (action == "open_app") {
            val requested = pendingAction.optString("app_name").trim()
            val match = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
                .map { app -> app to app.loadLabel(packageManager).toString() }
                .firstOrNull { (_, label) ->
                    label.equals(requested, ignoreCase = true) ||
                        label.contains(requested, ignoreCase = true) ||
                        requested.contains(label, ignoreCase = true)
                }
            val launch = match?.let { packageManager.getLaunchIntentForPackage(it.first.packageName) }
            if (launch == null) {
                speakReply("I could not find an installed app matching $requested.")
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                    speakReply("Please enable display over other apps in the permission screen, then try again.")
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
                    return
                }
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                launchAppWithFloatingOrb(launch)
            }
        } else {
            val service = PhoneControlService.active
            if (service == null) {
                speakReply("Please enable JARVIS Phone Control in Android Accessibility settings, then try again.")
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                return
            }
            val success = when (action) {
                "click_text" -> service.clickByLabel(pendingAction.optString("target_text"))
                "type_text" -> service.typeIntoFocusedOrFirstField(pendingAction.optString("input_text"))
                else -> service.runApprovedAction(action)
            }
            if (success) {
                val clickedTarget = pendingAction.optString("target_text")
                val confirmation = when (action) {
                    "click_text" -> "Clicked $clickedTarget."
                    "scroll_down" -> "Scrolled down."
                    "scroll_up" -> "Scrolled up."
                    "back" -> "Went back."
                    "home" -> "Returned to home screen."
                    "type_text" -> "Entered the dictated text."
                    else -> "Action completed."
                }
                speakReply(confirmation)
            } else {
                speakReply("I could not complete that action. The target may not be visible or clickable.")
            }
        }
        pendingAction = JSONObject()
        pending.text = "No action waiting for approval."
        confirmButton.isEnabled = false
    }
    private fun refreshTranscript() {
        if (!::transcript.isInitialized) return
        transcript.text = ConversationStore.render(this)
        if (::transcriptScroll.isInitialized) transcriptScroll.post { transcriptScroll.fullScroll(ViewGroup.FOCUS_DOWN) }
    }

    override fun onResume() {
        super.onResume()
        if (::transcript.isInitialized) refreshTranscript()
    }

    private fun checkWorker() {
        executor.execute {
            try {
                val connection = (URL("$workerUrl/health").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                val responseText = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()
                val configured = JSONObject(responseText).optBoolean("configured")
                runOnUiThread {
                    status.text = if (configured) "Worker online and secrets configured." else "Worker online, but add both Cloudflare secrets."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Worker check failed: ${e.message}" }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
