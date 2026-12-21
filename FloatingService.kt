package com.personal.floatbutton

import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Display
import android.widget.Toast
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
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    override fun onServiceConnected() {
        if (button != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val prefs = getSharedPreferences("pos", MODE_PRIVATE)
        val density = resources.displayMetrics.density
        val size = (prefs.getInt("size", 56) * density).toInt()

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
        // a finger rolls a little while holding, so allow some movement
        val slop = 20 * density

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
                    handler.postDelayed(longPress, prefs.getInt("hold", 1) * 1000L)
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
                    else if (!shot) {
                        val held = e.eventTime - e.downTime
                        if (held >= prefs.getInt("hold", 1) * 1000L) {
                            takeShot(view)
                        } else {
                            volumeDown()
                            if (held > 600) toast("Held ${held / 1000f} sec, too short for screenshot")
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
            }
            true
        }

        view.alpha = prefs.getInt("alpha", 80) / 100f
        wm.addView(view, params)
        button = view

        listener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "alpha") view.alpha = p.getInt("alpha", 80) / 100f
            if (key == "size") {
                params.width = (p.getInt("size", 56) * density).toInt()
                params.height = params.width
                wm.updateViewLayout(view, params)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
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
        handler.postDelayed({ capture() }, 200)
        handler.postDelayed({ view.visibility = View.VISIBLE }, 1200)
    }

    private fun capture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (!performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)) toast("Screenshot refused")
            return
        }
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val hard = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                    val copy = hard?.copy(Bitmap.Config.ARGB_8888, false)
                    result.hardwareBuffer.close()
                    if (copy == null) toast("Screenshot failed") else save(copy)
                }

                override fun onFailure(errorCode: Int) {
                    toast("Screenshot failed, code $errorCode")
                }
            })
    }

    private fun save(image: Bitmap) {
        Thread {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "Screenshot_${System.currentTimeMillis()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Screenshots")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                contentResolver.openOutputStream(uri)!!.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                toast("Screenshot saved")
            } catch (e: Exception) {
                toast("Could not save: ${e.message}")
            }
        }.start()
    }

    private fun toast(message: String) {
        handler.post { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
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
