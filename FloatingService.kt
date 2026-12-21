package com.personal.floatbutton

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import kotlin.math.abs

class FloatingService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var button: TextView? = null

    override fun onServiceConnected() {
        if (button != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val prefs = getSharedPreferences("pos", MODE_PRIVATE)
        val size = (56 * resources.displayMetrics.density).toInt()

        val view = TextView(this).apply {
            text = "\u2212"
            textSize = 32f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(170, 0, 0, 0))
                setStroke(4, Color.WHITE)
            }
        }

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", 20)
            y = prefs.getInt("y", 400)
        }

        var startX = 0
        var startY = 0
        var downX = 0f
        var downY = 0f
        var moved = false
        var shot = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop

        val longPress = Runnable {
            shot = true
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            takeShot(view)
        }

        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = e.rawX
                    downY = e.rawY
                    moved = false
                    shot = false
                    handler.postDelayed(longPress, 3000)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!shot && (moved || abs(dx) > slop || abs(dy) > slop)) {
                        moved = true
                        handler.removeCallbacks(longPress)
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        wm.updateViewLayout(view, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPress)
                    if (moved) prefs.edit().putInt("x", params.x).putInt("y", params.y).apply()
                    else if (!shot) volumeDown()
                }
                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
            }
            true
        }

        wm.addView(view, params)
        button = view
    }

    private fun volumeDown() {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            audio.adjustSuggestedStreamVolume(
                AudioManager.ADJUST_LOWER,
                AudioManager.USE_DEFAULT_STREAM_TYPE,
                AudioManager.FLAG_SHOW_UI
            )
        } catch (e: SecurityException) {
            // Android blocks switching to silent without Do Not Disturb access
        }
    }

    private fun takeShot(view: View) {
        view.visibility = View.INVISIBLE
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 200)
        handler.postDelayed({ view.visibility = View.VISIBLE }, 1200)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        button?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        button = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
