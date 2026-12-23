package com.aiagent.joy

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var apiKey: EditText
    private lateinit var taskInput: EditText
    private lateinit var modelInput: EditText
    private lateinit var permissionStatus: TextView
    private lateinit var mainStatus: TextView
    private lateinit var advancedArea: LinearLayout

    private val prefs by lazy { getSharedPreferences("joyride_settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val savedKey = runCatching { SecretStore.load(this) }.getOrDefault("")
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
            setBackgroundColor(0xFFF6F7FB.toInt())
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(page)
        }

        page.addView(label("AI Joyride", 30f, 0xFF17233C.toInt(), true))
        page.addView(label("ဖုန်းကို AI နဲ့ လွယ်လွယ်ကူကူ ခိုင်းစေပါ", 16f, 0xFF526078.toInt()))
        page.addView(space(18))

        val intro = card()
        intro.addView(label("စတင်အသုံးပြုရန်", 19f, 0xFF17233C.toInt(), true))
        intro.addView(label("အောက်ပါ အဆင့် ၃ ဆင့်ကို အစဉ်လိုက်လုပ်ပါ။ ပထမဆုံးအသုံးပြုချိန်မှာ Permission တစ်ကြိမ်ဖွင့်ပေးရပါမယ်။", 14f, 0xFF526078.toInt()))
        page.addView(intro)
        page.addView(space(14))

        val keyCard = card()
        keyCard.addView(label("၁။ Gemini API Key", 18f, 0xFF17233C.toInt(), true))
        keyCard.addView(label("Google AI Studio မှ ရရှိထားတဲ့ API Key ကို ထည့်ပါ။ ဖုန်းထဲမှာ encrypt လုပ်ပြီး သိမ်းထားပါတယ်။", 13f, 0xFF526078.toInt()))
        apiKey = EditText(this).apply {
            hint = "Gemini API Key ထည့်ရန်"
            setText(savedKey)
            inputType = 129
            singleLine = true
            textSize = 15f
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFFF0F2F7.toInt())
        }
        keyCard.addView(apiKey, matchWrap())
        keyCard.addView(space(8))
        keyCard.addView(actionButton("API Key သိမ်းမယ်") { saveSettings() })
        page.addView(keyCard)
        page.addView(space(12))

        val permissionCard = card()
        permissionCard.addView(label("၂။ ဖုန်းထိန်းချုပ်ခွင့်", 18f, 0xFF17233C.toInt(), true))
        permissionStatus = label("အခြေအနေ စစ်ဆေးနေသည်…", 14f, 0xFF526078.toInt())
        permissionCard.addView(permissionStatus)
        permissionCard.addView(space(8))
        permissionCard.addView(actionButton("Accessibility ဖွင့်ရန်") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        permissionCard.addView(space(6))
        permissionCard.addView(secondaryButton("ခွင့်ပြုချက် ပြန်စစ်မယ်") { refreshPermissionStatus() })
        page.addView(permissionCard)
        page.addView(space(12))

        val taskCard = card()
        taskCard.addView(label("၃။ AI ကို လုပ်ခိုင်းမယ်", 18f, 0xFF17233C.toInt(), true))
        taskCard.addView(label("ဥပမာ - Chrome ဖွင့်ပြီး weather in Bangkok ကို ရှာပါ။ လုပ်စေချင်တဲ့အလုပ်ကို ရှင်းရှင်းလင်းလင်းရေးပါ။", 13f, 0xFF526078.toInt()))
        taskInput = EditText(this).apply {
            hint = "ဘာလုပ်ပေးရမလဲ?"
            minLines = 3
            maxLines = 5
            textSize = 15f
            gravity = android.view.Gravity.TOP
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFFF0F2F7.toInt())
        }
        taskCard.addView(taskInput, matchWrap())
        taskCard.addView(space(10))
        taskCard.addView(actionButton("▶  စတင်မယ်") { startTask() })
        taskCard.addView(space(8))
        taskCard.addView(secondaryButton("■  ရပ်မယ်") {
            AiControlService.instance?.stopTask("အသုံးပြုသူက ရပ်လိုက်သည်")
            showStatus("လုပ်ဆောင်မှုကို ရပ်လိုက်ပါပြီ။")
        })
        page.addView(taskCard)
        page.addView(space(12))

        val statusCard = card()
        statusCard.addView(label("လက်ရှိအခြေအနေ", 17f, 0xFF17233C.toInt(), true))
        mainStatus = label("အသုံးပြုရန် အဆင်သင့်ဖြစ်မဖြစ် အပေါ်က အဆင့်များကို စစ်ဆေးပါ။", 14f, 0xFF526078.toInt())
        statusCard.addView(mainStatus)
        page.addView(statusCard)
        page.addView(space(10))

        val advanced = secondaryButton("အဆင့်မြင့် ပြင်ဆင်ချက်များ ▾") {
            advancedArea.visibility = if (advancedArea.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        page.addView(advanced)
        advancedArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        advancedArea.addView(label("Gemini Model", 14f, 0xFF526078.toInt(), true))
        modelInput = EditText(this).apply {
            setText(prefs.getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash")
            hint = "ဥပမာ gemini-2.5-flash"
            singleLine = true
            textSize = 14f
        }
        advancedArea.addView(modelInput, matchWrap())
        advancedArea.addView(secondaryButton("Model setting သိမ်းမယ်") { saveSettings() })
        page.addView(advancedArea)

        page.addView(space(16))
        page.addView(label("မှတ်ချက် - AI က ဖုန်းမျက်နှာပြင်ကို ဖတ်ပြီး Gemini ဆီ ပို့ကာ အဆင့်လိုက် လုပ်ဆောင်ပါတယ်။ မသိမ်းချင်တဲ့ ကိုယ်ရေးအချက်အလက်တွေ ပါတဲ့မျက်နှာပြင်မှာ မသုံးပါနဲ့။", 12f, 0xFF7A8498.toInt()))

        setContentView(scroll)
        refreshPermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::permissionStatus.isInitialized) refreshPermissionStatus()
    }

    private fun saveSettings(): Boolean {
        val key = apiKey.text.toString().trim()
        if (key.isNotEmpty()) {
            try {
                SecretStore.save(this, key)
            } catch (e: Exception) {
                showStatus("API Key ကို လုံခြုံစွာ မသိမ်းနိုင်ပါ: " + (e.message ?: "unknown error"))
                return false
            }
        }
        val selectedModel = modelInput.text.toString().trim().ifBlank { "gemini-2.5-flash" }
        prefs.edit().putString("model", selectedModel).apply()
        Toast.makeText(this, "ပြင်ဆင်ချက်များ သိမ်းပြီးပါပြီ", Toast.LENGTH_SHORT).show()
        return true
    }

    private fun startTask() {
        val key = apiKey.text.toString().trim()
        val task = taskInput.text.toString().trim()
        if (key.isEmpty()) {
            showStatus("အရင်ဆုံး Gemini API Key ထည့်ပြီး သိမ်းပါ။")
            apiKey.requestFocus()
            return
        }
        if (task.isEmpty()) {
            showStatus("AI ကို လုပ်ခိုင်းမယ့်အလုပ်ကို အရင်ရေးပါ။")
            taskInput.requestFocus()
            return
        }
        if (!isAccessibilityEnabled()) {
            showStatus("ဖုန်းထိန်းချုပ်ခွင့် မဖွင့်ရသေးပါ။ Accessibility ဖွင့်ပြီး ဒီ App ကို ပြန်လာပါ။")
            return
        }
        if (!saveSettings()) return

        val service = AiControlService.instance
        if (service == null) {
            showStatus("Accessibility ကို ဖွင့်ထားပေမယ့် Service မစတင်သေးပါ။ ခွင့်ပြုချက်ကို ပိတ်/ဖွင့် ပြန်လုပ်ပြီး စမ်းပါ။")
            return
        }
        val selectedModel = modelInput.text.toString().trim().ifBlank { "gemini-2.5-flash" }
        service.startTask(key, selectedModel, task) { message -> runOnUiThread { showStatus(message) } }
        showStatus("စတင်လိုက်ပါပြီ။ ခဏအတွင်း ယခင်ဖွင့်ထားတဲ့ App ဆီ ပြန်သွားပါမယ်။")
        window.decorView.postDelayed({ moveTaskToBack(true) }, 900)
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, AiControlService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun refreshPermissionStatus() {
        if (!::permissionStatus.isInitialized) return
        if (isAccessibilityEnabled()) {
            permissionStatus.text = "✓ ခွင့်ပြုချက် ဖွင့်ထားသည်"
            permissionStatus.setTextColor(0xFF16834A.toInt())
        } else {
            permissionStatus.text = "● ခွင့်ပြုချက် မဖွင့်ရသေးပါ"
            permissionStatus.setTextColor(0xFFB45309.toInt())
        }
    }

    private fun showStatus(message: String) {
        if (::mainStatus.isInitialized) mainStatus.text = message
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        setBackgroundColor(0xFFFFFFFF.toInt())
        elevation = dp(2).toFloat()
    }

    private fun label(textValue: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = textValue
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(3), 0, dp(5))
        }

    private fun actionButton(title: String, action: () -> Unit) = Button(this).apply {
        text = title
        textSize = 15f
        minHeight = dp(52)
        isAllCaps = false
        setOnClickListener { action() }
        layoutParams = matchWrap()
    }

    private fun secondaryButton(title: String, action: () -> Unit) = Button(this).apply {
        text = title
        textSize = 14f
        minHeight = dp(46)
        isAllCaps = false
        setOnClickListener { action() }
        layoutParams = matchWrap()
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
