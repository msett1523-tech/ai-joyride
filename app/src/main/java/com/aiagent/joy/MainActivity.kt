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
        val savedKey = runCatching { SecretStore.load(this) }.getOrDefault("")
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
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            root.addView(edit)
            return edit
        }
        root.addView(TextView(this).apply { text = "AI Joyride · Gemini Edition"; textSize = 22f })
        root.addView(TextView(this).apply {
            text = "Open the app you want to control first. Then start a task here; AI Joyride returns to the previous app. Screenshots are sent to Gemini only while the task runs."
            textSize = 13f
            setPadding(0, 12, 0, 12)
        })
        apiKey = field("Gemini API key (encrypted on device)", savedKey, true)
        model = field("Gemini model", prefs.getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash")
        instruction = field("What should I do on this phone?")
        status = TextView(this).apply {
            text = "Save API key, enable Accessibility, open the target app, then start a task."
            setPadding(0, 16, 0, 16)
        }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Save settings"
            setOnClickListener {
                try {
                    SecretStore.save(this@MainActivity, apiKey.text.toString().trim())
                    prefs.edit().putString("model", model.text.toString().trim()).apply()
                    Toast.makeText(this@MainActivity, "Encrypted settings saved", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    status.text = "Could not securely save API key: " + (e.message ?: "unknown error")
                }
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
                try {
                    SecretStore.save(this@MainActivity, key)
                    prefs.edit().putString("model", selectedModel).apply()
                } catch (e: Exception) {
                    status.text = "Could not securely save API key: " + (e.message ?: "unknown error")
                    return@setOnClickListener
                }
                val service = AiControlService.instance
                if (service == null) {
                    status.text = "Enable AI Joyride Controls in Android Accessibility settings, then return here."
                } else {
                    service.startTask(key, selectedModel, task) { message ->
                        runOnUiThread { status.text = message }
                    }
                    status.text = "Task started. Returning to your previous app…"
                    window.decorView.postDelayed({ moveTaskToBack(true) }, 800)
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
