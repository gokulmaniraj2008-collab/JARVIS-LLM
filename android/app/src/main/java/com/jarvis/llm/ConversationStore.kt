package com.jarvis.llm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Small on-device conversation history shared by the app and floating assistant. */
object ConversationStore {
    private const val PREFS = "jarvis_conversation"
    private const val KEY_MESSAGES = "messages"
    private const val LIMIT = 80

    @Synchronized
    fun add(context: Context, speaker: String, message: String) {
        if (message.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString(KEY_MESSAGES, "[]")) } catch (_: Exception) { JSONArray() }
        val next = JSONArray()
        val start = (old.length() - LIMIT + 1).coerceAtLeast(0)
        for (i in start until old.length()) next.put(old.getJSONObject(i))
        next.put(JSONObject().put("speaker", speaker).put("message", message.trim()).put("time", System.currentTimeMillis()))
        prefs.edit().putString(KEY_MESSAGES, next.toString()).apply()
    }

    @Synchronized
    fun render(context: Context): String {
        val data = try {
            JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MESSAGES, "[]"))
        } catch (_: Exception) { JSONArray() }
        if (data.length() == 0) return "Tap the circle and speak. Your commands and JARVIS replies will appear here."
        return buildString {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val speaker = item.optString("speaker", "JARVIS")
                val message = item.optString("message", "")
                if (message.isNotBlank()) {
                    if (isNotEmpty()) append("\n\n")
                    append(if (speaker == "YOU") "YOU" else "JARVIS")
                    append("\n")
                    append(message)
                }
            }
        }
    }
}