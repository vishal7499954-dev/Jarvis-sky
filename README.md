# Jarvis Sky — Speech Test

This milestone has exactly two app features:
- Offline speech recognition using Vosk.
- A live transcript showing interim and finalized recognized words.

## How to test
1. Install the APK on the phone and allow microphone access.
2. Wait until the status says the speech model is ready.
3. Tap **START TEST** and speak naturally in English.
4. Watch the live transcript update while you are speaking.
5. Tap **STOP TEST** and repeat with different sentences.

Use quiet and noisy environments and compare short phrases, longer sentences, and your normal speaking speed. The transcript shows what the recognizer actually heard; it does not execute commands.

## Recognition model
The build downloads and verifies Vosk's small US English model, then bundles it into the APK. Recognition runs on-device; audio is not uploaded. The US English model may not be optimal for every Indian English accent, so accuracy must be tested on the target phone before choosing another model.

## Not included in this milestone
No wake word, speech output, AI chat, app launching, accessibility control, or phone automation.
