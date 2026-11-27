package com.jarvis.llm

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast

/** User-started draggable shortcut. Tap opens JARVIS; long-press removes the orb. */
class FloatingOrbService : Service() {
    private lateinit var windowManager: WindowManager
    private var orb: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow JARVIS to display over other apps first.", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val diameter = (58 * density).toInt()
        val view = TextView(this).apply {
            text = "J"
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            contentDescription = "JARVIS floating assistant. Tap to open; long press to close."
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF087EBD.toInt())
                setStroke((2 * density).toInt(), 0xFF75D9FF.toInt())
            }
            elevation = 12f
        }
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            diameter, diameter, windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - diameter - (16 * density).toInt()).coerceAtLeast(0)
            y = resources.displayMetrics.heightPixels / 3
        }
        var downX = 0f
        var downY = 0f
        var originX = 0
        var originY = 0
        var moved = false
        var downAt = 0L
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    originX = lp.x; originY = lp.y; moved = false; downAt = System.currentTimeMillis(); true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 10) moved = true
                    lp.x = (originX + dx).coerceAtLeast(0)
                    lp.y = (originY + dy).coerceAtLeast(0)
                    try { windowManager.updateViewLayout(view, lp) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val held = System.currentTimeMillis() - downAt
                    if (!moved && held >= 650) {
                        stopSelf()
                    } else if (!moved) {
                        val launch = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        startActivity(launch)
                    }
                    true
                }
                else -> true
            }
        }
        try { windowManager.addView(view, lp); orb = view; layoutParams = lp }
        catch (_: Exception) { stopSelf() }
    }

    override fun onDestroy() {
        orb?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        orb = null
        layoutParams = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}