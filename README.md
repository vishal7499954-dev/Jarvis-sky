# Jarvis Sky

An Android-first, local-first AI operator prototype.

## Included in build 0.2
- Vosk Android engine 0.3.47.
- Bundled Vosk small English speech model (about 40 MB), copied to private app storage on first launch.
- Offline speech recognition; no speech audio is uploaded.
- First-launch Android microphone permission request.
- Clean dark AI dashboard with live transcript and listening status.
- Optional Accessibility settings shortcut. Android requires the user to enable an Accessibility service manually in system settings.

## Permissions
- Microphone: requested by Android on first launch; needed only for voice input.
- Accessibility: optional and never enabled silently. The app explains the purpose and opens Android settings only after the user taps the button.
- No contacts, SMS, call log, location, or storage permission is requested.

## Current limitations
The Qwen3 GGUF picker/inference, visual screen understanding, floating panel, and autonomous action executor are not yet implemented in this milestone. The app currently provides the bundled Vosk voice-recognition shell and UI. The Vosk model is US English; it may be less accurate with some Indian-accented speech than an Indian-English model.

## Build
GitHub Actions downloads the Vosk model, verifies its SHA-256 checksum, bundles it into the APK, builds the debug APK, and uploads the APK artifact.
