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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var tokenInput: EditText
    private lateinit var commandInput: EditText
    private lateinit var pairingCodeInput: EditText
    private lateinit var status: TextView
    private lateinit var pending: TextView
    private lateinit var listenButton: Button
    private lateinit var confirmButton: Button
    private lateinit var languageButton: Button
    private var language = "en-IN"
    private var pendingAction = JSONObject()
    private var pendingRelayCommandId: String? = null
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
            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFF0B1020.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)

        fun heading(text: String, size: Float = 20f) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(0xFFF3F6FF.toInt())
                setPadding(0, 12, 0, 10)
            })
        }
        fun addButton(text: String, action: () -> Unit): Button {
            val b = Button(this).apply {
                this.text = text
                setOnClickListener { action() }
            }
            content.addView(b, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return b
        }

        heading("JARVIS", 30f)
        heading("Groq-powered phone voice control", 15f)
        status = TextView(this).apply {
            text = "Setup required: save your private Worker token."
            textSize = 14f
            setTextColor(0xFFB9C7E8.toInt())
        }
        content.addView(status)

        heading("Private connection token", 16f)
        tokenInput = EditText(this).apply {
            hint = "Paste JARVIS_CLIENT_TOKEN"
            setSingleLine(true)
            inputType = 0x00000081
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA8C7.toInt())
        }
        content.addView(tokenInput, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addButton("Save token securely") {
            val token = tokenInput.text.toString().trim()
            if (token.isEmpty()) {
                Toast.makeText(this, "Enter the Worker client token first.", Toast.LENGTH_SHORT).show()
            } else {
                SecretStore.save(this, token)
                status.text = "Token saved using Android Keystore-backed encryption."
                Toast.makeText(this, "Saved on this device.", Toast.LENGTH_SHORT).show()
            }
        }

        heading("Secure phone pairing", 16f)
        pairingCodeInput = EditText(this).apply {
            hint = "Enter 6-digit code from JARVIS Control Center"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA8C7.toInt())
        }
        content.addView(pairingCodeInput, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addButton("Pair this phone") { pairDevice() }
        addButton("Check for approved relay command") { pollRelay() }
        addButton("Unpair this phone") {
            SecretStore.clearDevice(this)
            status.text = "This phone has been unpaired locally. Revoke its device in Control Center too."
        }
        val pairedId = SecretStore.readDeviceId(this)
        if (pairedId.isNotBlank()) status.text = "Phone paired. Device ID: $pairedId"

        heading("Voice command", 16f)
        commandInput = EditText(this).apply {
            hint = "Example: Open YouTube / Go back / Scroll down"
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA8C7.toInt())
        }
        content.addView(commandInput, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        languageButton = addButton("Language: English (tap to switch to Tamil)") {
            language = if (language == "en-IN") "ta-IN" else "en-IN"
            languageButton.text = if (language == "en-IN") {
                "Language: English (tap to switch to Tamil)"
            } else {
                "Language: தமிழ் (tap to switch to English)"
            }
        }
        listenButton = addButton("Listen") { startListening() }
        addButton("Understand command with Groq") { understand(commandInput.text.toString()) }

        heading("Approval", 16f)
        pending = TextView(this).apply {
            text = "No action waiting for approval."
            textSize = 15f
            setTextColor(0xFFF3F6FF.toInt())
            setPadding(0, 12, 0, 12)
        }
        content.addView(pending)
        confirmButton = addButton("Approve and execute") { executeApprovedAction() }
        confirmButton.isEnabled = false
        addButton("Cancel action") {
            val relayId = pendingRelayCommandId
            if (relayId != null) {
                val deviceToken = SecretStore.readDeviceToken(this)
                executor.execute {
                    try {
                        postJson("$workerUrl/relay/device/result", deviceToken,
                            JSONObject().put("id", relayId).put("ok", false).put("message", "Cancelled on phone"))
                    } catch (_: Exception) { }
                }
            }
            pendingRelayCommandId = null
            pendingAction = JSONObject()
            pending.text = "Action cancelled."
            confirmButton.isEnabled = false
        }
        addButton("Enable JARVIS phone controls") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton("Check Worker connection") { checkWorker() }

        heading("Safety", 16f)
        content.addView(TextView(this).apply {
            text = "JARVIS proposes actions; you approve each one. This first version supports opening apps, Back, Home and scrolling only. No background listening, messaging, calls, payments or destructive actions."
            textSize = 13f
            setTextColor(0xFFB9C7E8.toInt())
        })

        val orbStart = Button(this).apply {
            text = "Enable floating JARVIS Orb"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    Toast.makeText(this@MainActivity, "Allow display over other apps, then return and tap Enable again.", Toast.LENGTH_LONG).show()
                } else {
                    startService(Intent(this@MainActivity, FloatingOrbService::class.java))
                    Toast.makeText(this@MainActivity, "Floating JARVIS Orb enabled.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val orbStop = Button(this).apply {
            text = "Disable floating JARVIS Orb"
            setOnClickListener { stopService(Intent(this@MainActivity, FloatingOrbService::class.java)) }
        }
        root.addView(orbStart, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        root.addView(orbStop, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition is unavailable on this device."
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        status.text = "Listening…"
        listenButton.isEnabled = false
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening…" }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { status.text = "Processing speech…" }
            override fun onError(error: Int) {
                status.text = "Speech recognition error ($error). Try again."
                listenButton.isEnabled = true
                recognizer.destroy()
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                commandInput.setText(spoken)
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
            status.text = "Speak or type a command first."
            return
        }
        val token = SecretStore.read(this)
        if (token.isBlank()) {
            status.text = "Save your JARVIS_CLIENT_TOKEN first."
            return
        }
        status.text = "Groq is understanding your command…"
        listenButton.isEnabled = false
        executor.execute {
            try {
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put(
                        "content",
                        """You are JARVIS phone command parser. Understand English, Tamil and Tanglish. Return ONLY JSON with keys action and app_name. Allowed actions: open_app, back, home, scroll_down, scroll_up, none. For open_app, app_name must be the common app name requested. For all other actions app_name is empty. Never propose messaging, calls, payments, deleting data, security changes or other sensitive actions. If unclear, return {"action":"none","app_name":""}. Do not execute anything."""
                    ))
                    .put(JSONObject().put("role", "user").put("content", command))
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
                    if (action == "none" || action !in setOf("open_app", "back", "home", "scroll_down", "scroll_up")) {
                        pending.text = "I couldn't safely identify that command. Try again."
                        confirmButton.isEnabled = false
                    } else {
                        pending.text = if (action == "open_app") "Proposed: Open $app" else "Proposed: ${action.replace('_', ' ')}"
                        confirmButton.isEnabled = true
                    }
                    status.text = "Groq response received. Review before approving."
                    listenButton.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Groq error: ${e.message ?: "request failed"}"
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

    private fun pollRelay() {
        val deviceToken = SecretStore.readDeviceToken(this)
        if (deviceToken.isBlank()) { status.text = "Pair this phone first."; return }
        status.text = "Checking for an approved command…"
        executor.execute {
            try {
                val connection = (URL("$workerUrl/relay/device/poll").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Authorization", "Bearer $deviceToken")
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream.bufferedReader().use { it.readText() }
                connection.disconnect()
                if (code !in 200..299) throw IllegalStateException("Relay HTTP $code: $responseText")
                val command = JSONObject(responseText).optJSONObject("command")
                runOnUiThread {
                    if (command == null || command.length() == 0) {
                        status.text = "No approved command waiting."
                    } else {
                        val action = command.getJSONObject("action")
                        val type = action.getString("type")
                        val proposed = JSONObject().put("action", type)
                        if (type == "open_app") proposed.put("app_name", action.getString("package_name"))
                        pendingAction = proposed
                        pendingRelayCommandId = command.getString("id")
                        pending.text = "Relay proposes: " + type.replace("_", " ") + if (type == "open_app") " " + proposed.optString("app_name") else ""
                        confirmButton.isEnabled = true
                        status.text = "Command received. Review and approve on this phone too."
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Relay poll failed: " + (e.message ?: "request failed") }
            }
        }
    }

    private fun findLaunchIntent(requestedName: String): Intent? {
        val requested = requestedName.trim()
        if (requested.isEmpty()) return null

        fun normalize(value: String): String =
            value.lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() }

        val installedApps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        val exactPackage = installedApps.firstOrNull {
            it.packageName.equals(requested, ignoreCase = true)
        }
        val matchingApp = exactPackage ?: installedApps.firstOrNull { app ->
            normalize(app.loadLabel(packageManager).toString()) == normalize(requested)
        }

        return matchingApp?.let { packageManager.getLaunchIntentForPackage(it.packageName) }
    }

    private fun executeApprovedAction() {
        val action = pendingAction.optString("action")
        var succeeded = false
        var resultMessage = ""
        if (action == "open_app") {
            val requested = pendingAction.optString("app_name").trim()
            val launch = findLaunchIntent(requested)
            if (launch != null) {
                try {
                    startActivity(launch)
                    succeeded = true
                    resultMessage = "Opened " + requested
                } catch (e: Exception) {
                    resultMessage = "Could not open " + requested + ": " + (e.message ?: "launch failed")
                }
            } else {
                resultMessage = "Couldn't find an installed app named " + requested
            }
        } else {
            val service = PhoneControlService.active
            if (service == null) {
                status.text = "Enable JARVIS Phone Control in Android Accessibility settings first."
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                return
            }
            succeeded = service.runApprovedAction(action)
            resultMessage = if (succeeded) "Action completed" else "Action could not be completed"
        }
        status.text = "$resultMessage."
        val relayId = pendingRelayCommandId
        if (relayId != null) {
            val deviceToken = SecretStore.readDeviceToken(this)
            executor.execute {
                try {
                    postJson("$workerUrl/relay/device/result", deviceToken, JSONObject().put("id", relayId).put("ok", succeeded).put("message", resultMessage))
                } catch (e: Exception) {
                    runOnUiThread { status.text = "$resultMessage; relay report failed: ${e.message}" }
                }
            }
        }
        pendingRelayCommandId = null
        pendingAction = JSONObject()
        pending.text = "No action waiting for approval."
        confirmButton.isEnabled = false
    }

    private fun pairDevice() {
        val code = pairingCodeInput.text.toString().trim()
        if (!code.matches(Regex("^[0-9]{6}$"))) {
            status.text = "Enter the 6-digit pairing code from Control Center."
            return
        }
        status.text = "Pairing this Vivo phone securely…"
        executor.execute {
            try {
                val body = JSONObject().put("code", code).put("label", "Vivo Y29")
                val response = postPublicJson("$workerUrl/relay/pair/complete", body)
                val deviceId = response.getString("device_id")
                val deviceToken = response.getString("device_token")
                SecretStore.saveDevice(this, deviceId, deviceToken)
                runOnUiThread {
                    pairingCodeInput.setText("")
                    status.text = "Paired successfully. Device ID: $deviceId"
                    Toast.makeText(this, "JARVIS phone paired.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Pairing failed: ${e.message ?: "request failed"}" }
            }
        }
    }

    private fun postPublicJson(endpoint: String, body: JSONObject): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream.bufferedReader().use { it.readText() }
        connection.disconnect()
        if (code !in 200..299) throw IllegalStateException("Relay HTTP $code: $responseText")
        return JSONObject(responseText)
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
        super.onDestroy()
    }
}
