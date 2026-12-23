# AI Joyride — Gemini Edition

An Android accessibility prototype that uses the official Gemini generateContent API to interpret screenshots and perform a small set of on-device actions.

## Current prototype

- Android 11+ (minSdk 30), Kotlin, Java 17, compile/target SDK 35.
- Uses AccessibilityService screenshot capture and gestures; it does not use MediaProjection or continuous screen recording.
- Sends one JPEG screenshot per reasoning step to the Gemini API.
- Supports tap, swipe, focused-field text entry, Back, Done and Error actions.
- Stops after at most 8 actions per task.
- Includes an in-app Stop button.
- Stores the Gemini API key encrypted with an Android Keystore AES-GCM key.
- The agent is instructed not to send messages, make purchases/payments, delete data, change account/security settings, or submit irreversible forms.

## Setup

1. Install the debug APK from the GitHub Actions artifact.
2. Open AI Joyride and enter your Gemini API key and model name.
3. Save settings. The key is encrypted locally using Android Keystore.
4. Open Enable Accessibility and enable AI Joyride Controls.
5. Return to the app, enter a simple task, and tap Start task.
6. Tap Stop to cancel the task at any time.

The default model field is editable. Use a model identifier currently enabled for your Gemini API key and region.

## Privacy and safety

- Screen content is sent to Google's Gemini API while a task is running. Do not use the prototype on screens containing information you do not want sent to the API.
- Screenshots are processed in memory and are not intentionally saved to disk.
- The API key is encrypted at rest using Android Keystore. It is still used in memory and sent to Google in the HTTPS request header.
- Accessibility access is powerful. Enable it only if you understand and accept the permissions.
- The current prototype is deliberately limited and is not suitable for unattended or high-impact actions.
- The 8-action limit is a guardrail, not a guarantee that every suggested action is correct.

## Build

GitHub Actions builds app-debug.apk on pushes to feat/android-gemini-apk, main, and master, and uploads it as an artifact. A GitHub Release is published only from main or master.

Local build command: gradle assembleDebug

## License

This Gemini implementation is a separate prototype. It does not include Joyride source code. If code is later adapted from fundotinc/joyride, preserve its MIT copyright and license notices and document the copied portions.
