# JARVIS for Android

Native Android voice-command and accessibility assistant with an Iron Man-inspired HUD.

## Features
- Local "Hey JARVIS" wake-word detection powered by [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx).
- Wake-word model runs on-device; no cloud service or API key is needed to detect the wake phrase.
- Android speech recognition is launched after the wake phrase. Its availability and offline behavior depend on the speech service configured on the phone.
- Spoken responses using Android TextToSpeech.
- Optional local AI conversation through Ollama on a trusted local network.
- Launch installed apps by name.
- Open Wi-Fi, Bluetooth, and airplane-mode settings.
- Flashlight, media volume, and screen brightness controls.
- Open dialer and SMS composer, create alarms and timers, and search the web.
- Accessibility-based Home, Back, Recents, Quick Settings, Notifications, and Lock Screen.
- Gesture swipe/tap, click visible text, type into focused fields, and read visible screen text.

## Enable Hey JARVIS
1. Install the APK and grant microphone permission.
2. Open **Options** and choose **Start Hey JARVIS wake word**.
3. Keep the persistent JARVIS wake-word notification visible while listening is enabled.
4. Say **Hey JARVIS**. JARVIS opens the speech input so you can give a command.
5. Choose **Stop wake word** in Options to stop microphone monitoring.

Wake-word detection runs locally. Android may restrict microphone foreground services depending on device software, battery settings, and permission state. The wake-word detector is English-only in this build. The follow-up speech-to-text uses the phone's configured Android speech recognition provider and is not guaranteed to work offline.

## First launch
Grant microphone permission when asked. For navigation, gestures, typing, and reading the screen, enable **JARVIS Control** under Android Settings > Accessibility. For brightness, allow Modify system settings when prompted. Flashlight permission is requested when used.

## Limitations
This build does not include a cloud AI API or paid model. The optional Ollama connection is local-network only. Calls and SMS open the appropriate app for user confirmation; they are not sent silently. Android vendor versions may restrict some functions. Wake-word listening uses the microphone continuously while enabled and will increase battery use.

## Build
GitHub Actions downloads the Sherpa-ONNX Android runtime and English keyword model, then builds the debug APK on pushes to main or master. The APK is uploaded as the **JARVIS-debug-APK** artifact.
