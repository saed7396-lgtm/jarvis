# JARVIS for Android

Native Android voice-command and accessibility assistant.

## Features
- Voice recognition using Android speech services and spoken responses using Android TextToSpeech.
- Launch installed apps by name.
- Open Wi-Fi, Bluetooth, and airplane-mode settings.
- Flashlight, media volume, and screen brightness controls.
- Open dialer and SMS composer, create alarms and timers, and search the web.
- Accessibility-based Home, Back, Recents, Quick Settings, Notifications, and Lock Screen.
- Gesture swipe/tap, click visible text, type into focused fields, and read visible screen text.

## First launch
Grant microphone permission when asked. For navigation, gestures, typing, and reading the screen, enable **JARVIS Control** under Android Settings > Accessibility. For brightness, allow Modify system settings when prompted. Flashlight permission is requested when used.

## Limitations
Speech recognition may use the device's configured speech provider and may require internet. This build does not include a paid AI model/API, always-on wake-word service, hidden background recording, bypass of Android protections, or root-only system operations. Calls and SMS open the appropriate app for user confirmation; they are not sent silently. Android vendor versions may restrict some functions.

## Build
GitHub Actions builds the debug APK on pushes to main or master. The APK is uploaded as the **JARVIS-debug-APK** artifact.
