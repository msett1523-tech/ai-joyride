package com.aiagent.joy

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

class AiControlService : AccessibilityService() {

    companion object {
        var isRunning = false
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayLayout: LinearLayout? = null
    private var statusView: TextView? = null
    private var currentJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        showFloatingBar()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        currentJob?.cancel()
        scope.cancel()
        speechRecognizer?.destroy()
        try {
            overlayLayout?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {}
    }

    private fun showFloatingBar() {
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.argb(215, 15, 23, 42))
                setPadding(16, 12, 16, 12)
            }

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

            val micBtn = Button(this).apply {
                text = "🎙️"
                textSize = 15f
                setOnClickListener { startVoiceCommand() }
            }
            val typeBtn = Button(this).apply {
                text = "⌨️"
                textSize = 15f
                setOnClickListener { showTypeDialog() }
            }
            val stopBtn = Button(this).apply {
                text = "⏹️"
                textSize = 15f
                setOnClickListener {
                    currentJob?.cancel()
                    updateStatus("Stopped")
                }
            }

            statusView = TextView(this).apply {
                text = "🤖 Ready"
                setTextColor(Color.WHITE)
                textSize = 11f
                setPadding(4, 6, 4, 0)
            }

            row.addView(micBtn)
            row.addView(typeBtn)
            row.addView(stopBtn)
            container.addView(row)
            container.addView(statusView)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 20
                y = 140
            }

            overlayLayout = container
            windowManager?.addView(container, params)
        } catch (_: Exception) {}
    }

    private fun updateStatus(msg: String) {
        mainHandler.post { statusView?.text = msg }
    }

    private fun showTypeDialog() {
        try {
            val input = EditText(this).apply { hint = "e.g. Open YouTube and search relaxing music" }
            val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("🤖 AI Joyride Command")
                .setView(input)
                .setPositiveButton("Run") { _, _ ->
                    val cmd = input.text.toString().trim()
                    if (cmd.isNotEmpty()) runAgentTask(cmd)
                }
                .setNegativeButton("Cancel", null)
                .create()
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            dialog.show()
        } catch (e: Exception) {
            updateStatus("Dialog err: ${e.message}")
        }
    }

    private fun startVoiceCommand() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateStatus("Voice unavailable, use ⌨️")
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { updateStatus("🎙️ Listening...") }
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim()
                    if (!spoken.isNullOrEmpty()) runAgentTask(spoken)
                    else updateStatus("Didn't catch that")
                }
                override fun onError(error: Int) { updateStatus("Mic err $error — use ⌨️") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        }
        speechRecognizer?.startListening(intent)
    }

    private fun runAgentTask(goal: String) {
        val prefs = getSharedPreferences("ai_joyride", MODE_PRIVATE)
        val apiKey = prefs.getString("api_key", "") ?: ""
        val model = prefs.getString("model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"

        if (apiKey.isBlank()) {
            updateStatus("❌ Set API Key in app!")
            return
        }

        currentJob?.cancel()
        currentJob = scope.launch {
            val history = mutableListOf<String>()
            for (step in 1..6) {
                updateStatus("👀 Step $step: Reading screen...")
                val base64Img = captureScreenBase64()
                if (base64Img == null) {
                    updateStatus("❌ Screenshot failed")
                    break
                }

                updateStatus("🤖 Step $step: Thinking...")
                val decision = withContext(Dispatchers.IO) {
                    askGemini(apiKey, model, goal, history, base64Img)
                }

                if (decision == null) {
                    updateStatus("❌ API Error (check key)")
                    break
                }

                val action = decision.optString("action", "error")
                val msg = decision.optString("message", action)
                history.add("Step $step -> $action ($msg)")

                if (action == "done") {
                    updateStatus("✅ $msg")
                    break
                } else if (action == "error") {
                    updateStatus("⚠️ $msg")
                    break
                }

                executeAction(decision)
                delay(1500)
            }
        }
    }

    private suspend fun captureScreenBase64(): String? = suspendCancellableCoroutine { cont ->
        mainHandler.post { overlayLayout?.visibility = View.INVISIBLE }
        mainHandler.postDelayed({
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            overlayLayout?.visibility = View.VISIBLE
                            try {
                                val hwBuffer = screenshot.hardwareBuffer
                                val hwBmp = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                                val softBmp = hwBmp?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBmp?.recycle()
                                hwBuffer.close()

                                if (softBmp == null) {
                                    cont.resume(null)
                                    return
                                }

                                val maxW = 720
                                val scale = maxW.toFloat() / softBmp.width
                                val resized = if (scale < 1f) {
                                    Bitmap.createScaledBitmap(softBmp, maxW, (softBmp.height * scale).toInt(), true)
                                } else softBmp

                                val out = ByteArrayOutputStream()
                                resized.compress(Bitmap.CompressFormat.JPEG, 70, out)
                                if (resized !== softBmp) resized.recycle()
                                softBmp.recycle()

                                cont.resume(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                            } catch (_: Exception) {
                                cont.resume(null)
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            overlayLayout?.visibility = View.VISIBLE
                            cont.resume(null)
                        }
                    }
                )
            } catch (_: Exception) {
                overlayLayout?.visibility = View.VISIBLE
                cont.resume(null)
            }
        }, 120)
    }

    private fun askGemini(
        apiKey: String,
        model: String,
        goal: String,
        history: List<String>,
        base64Jpeg: String
    ): JSONObject? {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
                doOutput = true
                connectTimeout = 15000
                readTimeout = 25000
            }

            val prompt = """
                You are an Android phone automation agent. Look at the screenshot and accomplish the user's goal.
                User Goal: "$goal"
                Previous steps: ${if (history.isEmpty()) "None" else history.joinToString("; ")}

                Return ONLY valid JSON with:
                {
                  "action": "tap" | "swipe" | "type" | "back" | "home" | "open_app" | "done" | "error",
                  "x": 0..1000,
                  "y": 0..1000,
                  "x2": 0..1000,
                  "y2": 0..1000,
                  "text": "text to type OR app name for open_app",
                  "message": "short status"
                }
                Coordinates x,y are normalized 0 to 1000 (top-left is 0,0, bottom-right is 1000,1000).
                Use "open_app" if the user asks to open a specific app.
                Use "done" as soon as the goal is complete.
            """.trimIndent()

            val body = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", prompt))
                        put(JSONObject().put("inline_data", JSONObject().apply {
                            put("mime_type", "image/jpeg")
                            put("data", base64Jpeg)
                        }))
                    })
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("temperature", 0.2)
                })
            }

            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = stream.bufferedReader().readText()
            if (code !in 200..299) return null

            val root = JSONObject(respText)
            val textResp = root.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            JSONObject(textResp)
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun executeAction(cmd: JSONObject) {
        val action = cmd.optString("action")
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()

        val px = (cmd.optDouble("x", 500.0) / 1000.0 * w).toFloat()
        val py = (cmd.optDouble("y", 500.0) / 1000.0 * h).toFloat()
        val px2 = (cmd.optDouble("x2", 500.0) / 1000.0 * w).toFloat()
        val py2 = (cmd.optDouble("y2", 200.0) / 1000.0 * h).toFloat()
        val text = cmd.optString("text", "")
        val msg = cmd.optString("message", action)

        updateStatus("⚡ $msg")

        when (action) {
            "tap" -> dispatchSwipe(px, py, px, py, 60L)
            "swipe" -> dispatchSwipe(px, py, px2, py2, 350L)
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "open_app" -> openAppByName(text)
            "type" -> {
                dispatchSwipe(px, py, px, py, 60L)
                delay(350)
                val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                focused?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        }
    }

    private fun dispatchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, duration: Long) {
        val path = Path().apply {
            moveTo(x1, y1)
            if (x1 != x2 || y1 != y2) lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    @Suppress("DEPRECATION")
    private fun openAppByName(appName: String) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, 0)
        val target = apps.firstOrNull {
            it.loadLabel(packageManager).toString().contains(appName, ignoreCase = true)
        }
        if (target != null) {
            val launchIntent = packageManager.getLaunchIntentForPackage(target.activityInfo.packageName)
            launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launchIntent != null) startActivity(launchIntent)
        }
    }
}