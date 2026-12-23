package com.aiagent.joy

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.util.Base64
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AiControlService : AccessibilityService() {
    companion object {
        @Volatile var instance: AiControlService? = null
            private set
        private const val MAX_STEPS = 8
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var taskJob: Job? = null
    private var report: ((String) -> Unit)? = null

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { stopTask("Accessibility interrupted") }

    fun startTask(apiKey: String, model: String, instruction: String, onStatus: (String) -> Unit) {
        stopTask("Replacing previous task", notify = false)
        report = onStatus
        lateinit var launchedJob: Job
        launchedJob = scope.launch {
            try {
                delay(1200)
                for (step in 1..MAX_STEPS) {
                    report?.invoke("Step $step/$MAX_STEPS · Reading screen…")
                    val screenshot = captureScreen()
                    val screenWidth = screenshot.width
                    val screenHeight = screenshot.height
                    val action = try {
                        withContext(Dispatchers.IO) { askGemini(apiKey, model, instruction, step, screenshot) }
                    } finally {
                        if (!screenshot.isRecycled) screenshot.recycle()
                    }
                    when (action.optString("action")) {
                        "tap" -> {
                            val x = action.optInt("x", -1); val y = action.optInt("y", -1)
                            require(x in 0 until screenWidth && y in 0 until screenHeight) { "Tap coordinates are outside the screenshot" }
                            performTap(x.toFloat(), y.toFloat())
                        }
                        "swipe" -> {
                            val x1 = action.optInt("x1", -1); val y1 = action.optInt("y1", -1)
                            val x2 = action.optInt("x2", -1); val y2 = action.optInt("y2", -1)
                            require(x1 in 0 until screenWidth && x2 in 0 until screenWidth && y1 in 0 until screenHeight && y2 in 0 until screenHeight) { "Swipe coordinates are outside the screenshot" }
                            performSwipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat())
                        }
                        "type" -> {
                            val value = action.optString("text")
                            require(value.isNotBlank() && value.length <= 500) { "Invalid text action" }
                            typeIntoFocusedField(value)
                        }
                        "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                        "done" -> {
                            report?.invoke("Completed: " + action.optString("message", "Task finished"))
                            return@launch
                        }
                        "error" -> error(action.optString("message", "Gemini could not continue"))
                        else -> error("Unsupported action returned by Gemini")
                    }
                    delay(700)
                }
                report?.invoke("Stopped safely after $MAX_STEPS actions. Review the screen before continuing.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report?.invoke("Stopped: " + (e.message ?: "Unknown error"))
            } finally {
                if (taskJob === launchedJob) taskJob = null
            }
        }
        taskJob = launchedJob
    }

    fun stopTask(reason: String = "Stopped", notify: Boolean = true) {
        taskJob?.cancel()
        taskJob = null
        if (notify) report?.invoke(reason)
    }

    private suspend fun captureScreen(): Bitmap = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT < 30) {
            cont.resumeWithException(IllegalStateException("Android 11 or later is required"))
            return@suspendCancellableCoroutine
        }
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                try {
                    val hardware = result.hardwareBuffer
                    val wrapped = Bitmap.wrapHardwareBuffer(hardware, result.colorSpace)
                        ?: throw IllegalStateException("Could not read screenshot")
                    val copy = wrapped.copy(Bitmap.Config.ARGB_8888, false)
                    wrapped.recycle()
                    hardware.close()
                    if (copy == null) throw IllegalStateException("Could not copy screenshot")
                    if (cont.isActive) cont.resume(copy) else copy.recycle()
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
            override fun onFailure(errorCode: Int) {
                if (cont.isActive) cont.resumeWithException(IllegalStateException("Screenshot failed (code $errorCode)"))
            }
        })
    }

    private suspend fun performTap(x: Float, y: Float) {
        dispatch(Path().apply { moveTo(x, y) }, 80)
    }
    private suspend fun performSwipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        dispatch(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, 450)
    }
    private suspend fun dispatch(path: Path, duration: Long) = suspendCancellableCoroutine<Unit> { cont ->
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration)).build()
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(Unit) }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resumeWithException(IllegalStateException("Gesture cancelled"))
            }
        }, null)
        if (!accepted && cont.isActive) cont.resumeWithException(IllegalStateException("Gesture rejected"))
    }

    private fun typeIntoFocusedField(value: String) {
        val root = rootInActiveWindow ?: error("No active window")
        val node = findFocusedEditable(root)
        if (node == null) { root.recycle(); error("Tap a text field before typing") }
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        val success = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        node.recycle(); root.recycle()
        if (!success) error("Focused field rejected text input")
    }
    private fun findFocusedEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return AccessibilityNodeInfo.obtain(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFocusedEditable(child)
            child.recycle()
            if (found != null) return found
        }
        return null
    }

    private fun askGemini(apiKey: String, model: String, instruction: String, step: Int, bitmap: Bitmap): JSONObject {
        val imageBytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 65, out); out.toByteArray()
        }
        val prompt = """
You are a cautious Android screen-control agent. User task: $instruction
Action $step of $MAX_STEPS. Inspect the screenshot and return exactly one JSON object, no markdown:
{"action":"tap","x":100,"y":200}
{"action":"swipe","x1":100,"y1":500,"x2":100,"y2":200}
{"action":"type","text":"..."}
{"action":"back"}
{"action":"done","message":"..."}
{"action":"error","message":"..."}
Coordinates are absolute pixels in the screenshot. Only choose actions clearly needed for the task. Never send messages, make purchases/payments, delete data, change security/account settings, or submit irreversible forms. Stop and ask the user to do those manually. If uncertain, return error. Never claim completion without visible evidence.
""".trimIndent()
        val parts = JSONArray()
            .put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", "image/jpeg")
                .put("data", Base64.encodeToString(imageBytes, Base64.NO_WRAP))))
        val payload = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 0.1)
                .put("maxOutputTokens", 256).put("responseMimeType", "application/json"))
        val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val connection = endpoint.openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("x-goog-api-key", apiKey)
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                error("Gemini API $status: " + (detail ?: body.take(250)))
            }
            val responseText = JSONObject(body).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            val fence = 96.toChar().toString().repeat(3)
            val cleaned = responseText.trim().removePrefix(fence + "json")
                .removePrefix(fence).removeSuffix(fence).trim()
            return JSONObject(cleaned)
        } finally {
            connection.disconnect()
        }
    }

    override fun onDestroy() {
        stopTask("Service closed")
        scope.cancel()
        instance = null
        super.onDestroy()
    }
}
