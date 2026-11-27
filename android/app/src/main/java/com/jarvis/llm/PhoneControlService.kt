package com.jarvis.llm

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent

/**
 * User-enabled Android accessibility bridge.
 * It reads the active app's exposed accessibility tree and performs semantic UI actions.
 * It does not capture hidden/private app data or bypass Android permission boundaries.
 */
class PhoneControlService : AccessibilityService() {
    override fun onServiceConnected() { active = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (active === this) active = null
        super.onDestroy()
    }

    fun runApprovedAction(action: String): Boolean = when (action) {
        "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "scroll_down" -> rootInActiveWindow?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
        "scroll_up" -> rootInActiveWindow?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) ?: false
        else -> false
    }

    /** Returns a compact, bounded description of visible, accessibility-exposed UI elements. */
    fun screenContext(maxChars: Int = 6500): String {
        val root = rootInActiveWindow ?: return "No active screen is available. Unlock the phone and try again."
        val out = StringBuilder()
        appendNode(root, out, 0, maxChars)
        return out.toString().ifBlank { "The current app exposes no readable screen elements." }
    }

    private fun appendNode(node: AccessibilityNodeInfo, out: StringBuilder, depth: Int, maxChars: Int) {
        if (out.length >= maxChars || depth > 18) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val cls = node.className?.toString()?.substringAfterLast('.') ?: "View"
        if (text.isNotEmpty() || desc.isNotEmpty() || node.isClickable || node.isEditable) {
            out.append("  ".repeat(depth.coerceAtMost(8)))
            out.append(cls)
            if (text.isNotEmpty()) out.append(" text=\"").append(text.take(180)).append("\"")
            if (desc.isNotEmpty() && desc != text) out.append(" description=\"").append(desc.take(180)).append("\"")
            if (node.isClickable) out.append(" [clickable]")
            if (node.isEditable) out.append(" [editable]")
            out.append('\n')
        }
        for (i in 0 until node.childCount) {
            if (out.length >= maxChars) break
            node.getChild(i)?.let { child -> appendNode(child, out, depth + 1, maxChars) }
        }
    }

    /** Clicks a visible element by its text or accessibility description. */
    fun clickByLabel(label: String): Boolean {
        if (label.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        val target = findNode(root) { node ->
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            node.isVisibleToUser && (text.equals(label, true) || desc.equals(label, true) ||
                text.contains(label, true) || desc.contains(label, true))
        } ?: return false
        return performClick(target)
    }

    private fun performClick(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        var parent = node.parent
        var depth = 0
        while (parent != null && depth++ < 8) {
            if (parent.isClickable) return parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            parent = parent.parent
        }
        return false
    }

    /** Enters dictated text into the first visible editable field. */
    fun typeIntoFocusedOrFirstField(value: String): Boolean {
        if (value.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        val field = findNode(root) { it.isVisibleToUser && it.isEditable } ?: return false
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findNode(root: AccessibilityNodeInfo, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (match(root)) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val found = findNode(child, match)
            if (found != null) return found
        }
        return null
    }

    companion object {
        @Volatile var active: PhoneControlService? = null
            private set
    }
}
