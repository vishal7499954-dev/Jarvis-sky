package com.jarvis.sky

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.moonshine.voice.MicTranscriber
import java.util.concurrent.Executors

private val Background = Color(0xFF090D14)
private val SurfaceDark = Color(0xFF151C27)
private val Accent = Color(0xFF78DCE8)
private val Secondary = Color(0xFF9BA9BA)

class MainActivity : ComponentActivity() {
    private var statusText by mutableStateOf("Preparing Moonshine speech model…")
    private var transcriptText by mutableStateOf("")
    private var listening by mutableStateOf(false)
    private var micGranted by mutableStateOf(false)
    private var modelReady by mutableStateOf(false)

    // Keep model loading separate from the blocking microphone session.
    private val modelWorker = Executors.newSingleThreadExecutor()
    private val listenWorker = Executors.newSingleThreadExecutor()
    private var transcriber: MicTranscriber? = null
    private val finishedLines = StringBuilder()

    companion object { private const val REQUEST_MIC = 41 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        micGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        transcriber = MicTranscriber(this)
            .onText { text ->
                runOnUiThread {
                    transcriptText = finishedLines.toString() + text
                }
            }
            .onLine { line ->
                runOnUiThread {
                    finishedLines.append(line.text ?: "").append('\n')
                    transcriptText = finishedLines.toString()
                }
            }
            .onError { error ->
                runOnUiThread {
                    listening = false
                    statusText = "Microphone error: ${error.message ?: "please try again"}"
                }
            }
            .onProgress { fraction, file ->
                runOnUiThread {
                    statusText = "Preparing speech model · ${(fraction * 100).toInt()}% · $file"
                }
            }

        setContent {
            SpeechTestScreen(
                status = statusText,
                transcript = transcriptText,
                listening = listening,
                micGranted = micGranted,
                modelReady = modelReady,
                onListen = { if (listening) stopListening() else startListening() },
                onMicPermission = { requestMicPermission() }
            )
        }

        if (!micGranted) requestMicPermission()
        loadModel()
    }

    private fun loadModel() {
        val activeTranscriber = transcriber ?: return
        modelWorker.execute {
            try {
                activeTranscriber.load()
                runOnUiThread {
                    modelReady = true
                    statusText = if (micGranted) {
                        "Ready · Tap START JARVIS and speak"
                    } else {
                        "Speech model ready · Allow microphone"
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    modelReady = false
                    statusText = "Model download/load failed: ${error.message ?: "check internet and try again"}"
                }
            }
        }
    }

    private fun requestMicPermission() {
        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            micGranted = true
            if (modelReady) statusText = "Ready · Tap START JARVIS and speak"
        } else {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            micGranted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            statusText = when {
                !micGranted -> "Microphone permission is required"
                modelReady -> "Ready · Tap START JARVIS and speak"
                else -> "Microphone allowed · Preparing speech model"
            }
        }
    }

    private fun startListening() {
        if (!micGranted) { requestMicPermission(); return }
        if (!modelReady) {
            statusText = "Speech model is still loading"
            return
        }
        val activeTranscriber = transcriber ?: return
        finishedLines.setLength(0)
        transcriptText = ""
        listening = true
        statusText = "Listening · Speak normally"
        listenWorker.execute {
            try {
                activeTranscriber.start()
            } catch (error: Exception) {
                runOnUiThread {
                    listening = false
                    statusText = "Could not start microphone: ${error.message ?: "please try again"}"
                }
            }
        }
    }

    private fun stopListening() {
        try {
            transcriber?.stop()
        } catch (_: Exception) {
        }
        listening = false
        statusText = "Stopped · Tap START JARVIS to try again"
    }

    override fun onDestroy() {
        try {
            transcriber?.stop()
            transcriber?.close()
        } catch (_: Exception) {
        }
        modelWorker.shutdownNow()
        listenWorker.shutdownNow()
        transcriber = null
        super.onDestroy()
    }
}

@Composable
private fun SpeechTestScreen(
    status: String,
    transcript: String,
    listening: Boolean,
    micGranted: Boolean,
    modelReady: Boolean,
    onListen: () -> Unit,
    onMicPermission: () -> Unit
) {
    MaterialTheme(colorScheme = darkColorScheme(
        background = Background,
        surface = SurfaceDark,
        primary = Accent,
        onBackground = Color.White,
        onSurface = Color.White
    )) {
        Column(
            Modifier.fillMaxSize().background(Background).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(28.dp))
            Text("JARVIS SKY", color = Color.White, fontSize = 25.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text("LIVE SPEECH TRANSCRIPTION", color = Secondary, fontSize = 10.sp,
                letterSpacing = 2.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(42.dp))
            Box(Modifier.size(12.dp).clip(CircleShape).background(
                if (listening) Accent else if (modelReady) Color(0xFF5AC58A) else Color(0xFFFFC36A)
            ))
            Text(
                if (listening) "LISTENING" else if (modelReady) "READY" else "PREPARING MODEL",
                color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp, modifier = Modifier.padding(top = 14.dp)
            )
            Text(status, color = Secondary, fontSize = 12.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(34.dp))
            Surface(
                color = SurfaceDark, shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                Column(Modifier.fillMaxSize().padding(18.dp)) {
                    Text("LIVE TRANSCRIPT", color = Accent, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = transcript.ifBlank {
                            if (listening) "Listening for your words…" else "Your recognized words will appear here."
                        },
                        color = if (transcript.isBlank()) Secondary else Color.White,
                        fontSize = 18.sp, lineHeight = 27.sp
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onListen,
                enabled = modelReady,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (listening) Color(0xFF9D4050) else Color(0xFF167F91),
                    disabledContainerColor = Color(0xFF303946)
                )
            ) {
                Text(if (listening) "STOP JARVIS" else "START JARVIS",
                    fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            }
            if (!micGranted) {
                TextButton(onClick = onMicPermission) {
                    Text("ALLOW MICROPHONE", color = Accent)
                }
            } else {
                Text("On-device English recognition · Offline after first model download",
                    color = Secondary, fontSize = 10.sp,
                    modifier = Modifier.padding(top = 13.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
