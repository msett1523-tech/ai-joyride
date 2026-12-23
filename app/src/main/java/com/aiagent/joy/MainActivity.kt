package com.aiagent.joy

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var apiKey: EditText
    private lateinit var model: EditText
    private lateinit var instruction: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("joyride_settings", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(24, 28, 24, 24)
        }
        fun field(hintText: String, value: String = "", secret: Boolean = false): EditText {
            val edit = EditText(this).apply {
                hint = hintText
                setText(value)
                if (secret) inputType = 129
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            root.addView(edit)
            return edit
        }
        root.addView(TextView(this).apply { text = "AI Joyride · Gemini Edition"; textSize = 22f })
        root.addView(TextView(this).apply {
            text = "Your screen is captured only while a task is running. Screenshots are sent to Gemini for that task."
            textSize = 13f
            setPadding(0, 12, 0, 12)
        })
        apiKey = field("Gemini API key", prefs.getString("api_key", "") ?: "", true)
        model = field("Gemini model", prefs.getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash")
        instruction = field("What should I do on this phone?")
        status = TextView(this).apply { text = "Save API key, enable Accessibility, then start a task."; setPadding(0, 16, 0, 16) }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Save settings"
            setOnClickListener {
                prefs.edit().putString("api_key", apiKey.text.toString().trim())
                    .putString("model", model.text.toString().trim()).apply()
                Toast.makeText(this@MainActivity, "Settings saved on this device", Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(Button(this).apply {
            text = "Enable Accessibility"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        root.addView(Button(this).apply {
            text = "Start task"
            setOnClickListener {
                val key = apiKey.text.toString().trim()
                val task = instruction.text.toString().trim()
                if (key.isEmpty() || task.isEmpty()) {
                    status.text = "Enter your Gemini API key and task first."
                    return@setOnClickListener
                }
                val selectedModel = model.text.toString().trim().ifBlank { "gemini-2.5-flash" }
                prefs.edit().putString("api_key", key).putString("model", selectedModel).apply()
                val service = AiControlService.instance
                if (service == null) {
                    status.text = "Enable AI Joyride Controls in Android Accessibility settings, then return here."
                } else {
                    service.startTask(key, selectedModel, task) { message -> runOnUiThread { status.text = message } }
                    status.text = "Task started. Press Stop here at any time."
                }
            }
        })
        root.addView(Button(this).apply {
            text = "Stop"
            setOnClickListener {
                AiControlService.instance?.stopTask("Stopped by user")
                status.text = "Stopped."
            }
        })
        setContentView(root)
    }
}
