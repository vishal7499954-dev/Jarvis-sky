# Jarvis Sky

New Android project, separate from the existing Jarvis repositories.

## Current milestone
- Vosk Android dependency pinned to 0.3.47.
- Select and import an already-extracted Vosk model folder.
- Run Vosk offline speech recognition and show transcript.
- Select/copy Qwen3 GGUF into private app storage (not bundled in APK).
- Accessibility service shell with fail-closed protected-app foreground state.
- GitHub Actions builds a debug APK on push to main and uploads it as an artifact.

## Not yet implemented
The Qwen GGUF file is selected and copied, but llama.cpp Android native/JNI inference is not yet integrated. There is no task-planning brain, OCR/screen perception, floating overlay, or automation executor yet. The accessibility service only tracks foreground package safety state; it does not tap, swipe, type, or execute commands.

Do not treat this milestone as the finished SkyDive-like agent. Payment/UPI automation is intentionally not implemented. Unknown foreground state defaults to blocked.

## Build
GitHub Actions workflow: Actions > Android APK. Download the artifact named Jarvis-Sky-debug-apk after a successful run.
