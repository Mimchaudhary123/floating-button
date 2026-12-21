package com.personal.floatbutton

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("pos", MODE_PRIVATE)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        fun label(value: String) = TextView(this).apply {
            text = value
            textSize = 18f
            setPadding(0, 32, 0, 16)
        }

        fun slider(name: String, key: String, low: Int, high: Int, start: Int, unit: String) {
            val now = prefs.getInt(key, start)
            val title = label("$name: $now$unit")
            val bar = SeekBar(this)
            bar.max = high - low
            bar.progress = now - low
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    title.text = "$name: ${p + low}$unit"
                    prefs.edit().putInt(key, p + low).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
            page.addView(title)
            page.addView(bar)
        }

        page.addView(label("Tap = volume down\nHold = screenshot\nDrag = move\nVersion 3"))
        slider("Visibility (lower = more transparent)", "alpha", 15, 100, 80, "%")
        slider("Button size", "size", 40, 90, 56, "")
        slider("Hold time for screenshot", "hold", 1, 4, 1, " sec")

        val open = Button(this)
        open.text = "Open Accessibility settings"
        open.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        page.addView(open)

        setContentView(ScrollView(this).apply { addView(page) })
    }
}
