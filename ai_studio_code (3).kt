package com.aiagent.joy

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : Activity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("ai_joyride", MODE_PRIVATE)

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "🤖 AI Joyride (Gemini Edition)"
            textSize = 22f
            setPadding(0, 0, 0, 24)
        }

        val apiLabel = TextView(this).apply { text = "Gemini API Key (from aistudio.google.com):" }
        val apiInput = EditText(this).apply {
            hint = "AIzaSy..."
            setText(prefs.getString("api_key", ""))
        }

        val modelLabel = TextView(this).apply {
            text = "Model ID (e.g. gemini-3.5-flash-lite or gemini-3.7-flash):"
            setPadding(0, 24, 0, 0)
        }
        val modelInput = EditText(this).apply {
            setText(prefs.getString("model", "gemini-3.5-flash-lite"))
        }

        val saveBtn = Button(this).apply {
            text = "Save API Key & Model"
            setOnClickListener {
                prefs.edit()
                    .putString("api_key", apiInput.text.toString().trim())
                    .putString("model", modelInput.text.toString().trim().ifEmpty { "gemini-3.5-flash-lite" })
                    .apply()
                Toast.makeText(this@MainActivity, "Saved!", Toast.LENGTH_SHORT).show()
            }
        }

        val micBtn = Button(this).apply {
            text = "1. Grant Microphone Permission"
            setOnClickListener {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
                } else {
                    Toast.makeText(this@MainActivity, "Microphone already granted!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val accBtn = Button(this).apply {
            text = "2. Enable AI Joyride in Accessibility"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        statusText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 32, 0, 0)
        }

        layout.addView(title)
        layout.addView(apiLabel)
        layout.addView(apiInput)
        layout.addView(modelLabel)
        layout.addView(modelInput)
        layout.addView(saveBtn)
        layout.addView(micBtn)
        layout.addView(accBtn)
        layout.addView(statusText)

        scroll.addView(layout)
        setContentView(scroll)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val micOk = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val accOk = AiControlService.isRunning
        statusText.text = buildString {
            append("Microphone: ${if (micOk) "✅ Granted" else "❌ Not granted"}\n")
            append("Accessibility Service: ${if (accOk) "✅ Active (Floating bar is ON)" else "❌ Disabled"}\n\n")
            append("How to use:\n")
            append("1. Paste your Gemini API key & Save.\n")
            append("2. Grant Mic & Enable AI Joyride in Accessibility.\n")
            append("3. Go to any screen/app and tap 🎙️ or ⌨️ on the floating bar!")
        }
    }
}