# JARVIS for Android

Native Android personal assistant with an Iron Man-inspired HUD, offline voice input, local AI chat, and phone automation.

## What works in this build

- **Offline wake word:** “Hey JARVIS” is detected on-device with sherpa-onnx.
- **Offline speech-to-text:** the dashboard Voice control and wake-word flow open the bundled Moonshine English recognizer. Speech is processed locally; no speech-recognition cloud provider is used.
- **On-device AI chat:** Qwen3 0.6B runs locally through LiteRT-LM after its one-time model download. No API key or hosted AI account is required.
- **Local speech output:** Android TextToSpeech is used. JARVIS prefers a locally installed voice; available languages depend on voices installed on the phone.
- **Phone controls:** battery, estimated CPU load, RAM, network, flashlight, media volume, brightness, Wi-Fi/Bluetooth settings, app launching, alarms, timers, and web search.
- **Accessibility controls:** Home, Back, Recents, Quick Settings, Notifications, Lock Screen, tap, swipe, click visible text, type into a focused field, and read visible screen text.
- **Private memory:** save, list, and clear notes stored in the app's private on-device preferences.
- **Reminders:** one-time and daily reminders, with alarms restored after reboot or app update.
- **Camera text reading:** capture an image and extract readable text locally with ML Kit OCR.
- **Chat history:** multiple local conversations are saved on the phone.

## First launch

1. Install the APK and open JARVIS.
2. Grant microphone permission when prompted.
3. Open **Options → Offline AI chat** and download the Qwen3 model (about 614 MB). This requires internet once. The app verifies the downloaded file with SHA-256 before loading it.
4. Speech recognition and wake-word models are bundled in the APK. Voice input works locally after installation.
5. To let JARVIS navigate, tap, type, or read other apps, enable **JARVIS Control** under Android Settings → Accessibility.
6. Allow Modify system settings if you want brightness control. Camera permission is requested when the flashlight is used.

## Hey JARVIS wake word

1. Open **Options → Start Hey JARVIS wake word**.
2. Keep the ongoing wake-word notification visible while listening is enabled.
3. Say **Hey JARVIS**. JARVIS opens the chat and starts the local speech recognizer.
4. Choose **Stop wake word** in Options to stop microphone monitoring.

Wake-word detection is English-only. Continuous microphone monitoring uses battery. Android and device-vendor background limits may stop the service; after a reboot, start wake-word listening again from Options. Android may also restrict opening an activity directly from a background service, so tap the JARVIS notification if the chat does not open automatically.

## Voice and language limits

- Offline speech recognition currently supports English.
- AI replies can be configured for Auto, English, Persian, Hindi, or Arabic.
- Spoken output in a selected language requires a compatible voice installed on Android. Some device TTS voices may require network access; JARVIS prefers an offline voice when one is available.
- The dashboard Voice button now uses the same bundled offline recognizer as chat, rather than the phone's external speech-recognition provider.

## Android permissions and safety

- Calls and SMS open the dialer or messaging app for user confirmation; JARVIS does not silently place calls or send messages.
- Wi-Fi, Bluetooth, and airplane mode open Android settings instead of changing restricted system toggles directly.
- Accessibility actions require the user to enable the JARVIS Control service.
- Reminders use inexact, doze-compatible alarms. Android may deliver them later than the requested minute under battery-saving conditions.
- Some phone controls vary by Android version and manufacturer.

## Build

GitHub Actions downloads the Sherpa-ONNX runtime, English wake-word model, and English Moonshine ASR model, runs the offline intent unit tests, builds the debug APK, and uploads it as the **JARVIS-debug-APK** artifact.
