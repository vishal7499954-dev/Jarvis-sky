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
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.IOException

private val Background = Color(0xFF090D14)
private val SurfaceDark = Color(0xFF151C27)
private val Accent = Color(0xFF78DCE8)
private val Secondary = Color(0xFF9BA9BA)

class MainActivity : ComponentActivity(), RecognitionListener {
    private var statusText by mutableStateOf("Loading offline speech model…")
    private var transcriptText by mutableStateOf("")
    private var listening by mutableStateOf(false)
    private var micGranted by mutableStateOf(false)
    private var modelReady by mutableStateOf(false)
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null

    companion object { private const val REQUEST_MIC = 41 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        setContent {
            SpeechTestScreen(
                status = statusText,
                transcript = transcriptText,
                listening = listening,
                micGranted = micGranted,
                modelReady = modelReady,
                onListen = { if (listening) stopListening() else startListening() },
                onMicPermission = { requestMicPermission() },
                onClear = { transcriptText = "" }
            )
        }
        if (!micGranted) requestMicPermission()
        prepareBundledModel()
    }

    private fun requestMicPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            micGranted = true
            statusText = if (modelReady) "Ready to test" else statusText
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            micGranted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            statusText = if (micGranted) "Microphone allowed · Ready to test" else "Microphone permission is required to test speech recognition"
        }
    }

    private fun prepareBundledModel() {
        Thread {
            try {
                val destination = File(filesDir, "vosk-model-small-en-us-0.15")
                val marker = File(destination, "conf/model.conf")
                if (!marker.exists()) {
                    destination.deleteRecursively()
                    copyAssetTree("vosk-model", destination)
                }
                val loaded = Model(destination.absolutePath)
                runOnUiThread {
                    model = loaded
                    modelReady = true
                    statusText = if (micGranted) "Ready · Speak and watch the transcript" else "Speech model ready · Allow microphone"
                }
            } catch (error: Exception) {
                runOnUiThread { statusText = "Model error: ${error.message ?: "unknown error"}" }
            }
        }.start()
    }

    private fun copyAssetTree(assetPath: String, destination: File) {
        destination.mkdirs()
        val children = assets.list(assetPath) ?: emptyArray()
        if (children.isEmpty()) throw IOException("Bundled Vosk model assets are missing")
        for (child in children) {
            val childAsset = "$assetPath/$child"
            val childTarget = File(destination, child)
            val nested = assets.list(childAsset) ?: emptyArray()
            if (nested.isNotEmpty()) copyAssetTree(childAsset, childTarget)
            else {
                childTarget.parentFile?.mkdirs()
                assets.open(childAsset).use { input ->
                    childTarget.outputStream().buffered().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    private fun startListening() {
        if (!micGranted) { requestMicPermission(); return }
        val loadedModel = model
        if (!modelReady || loadedModel == null) { statusText = "Speech model is still loading"; return }
        stopListening()
        try {
            recognizer = Recognizer(loadedModel, 16000.0f)
            speech = SpeechService(recognizer, 16000.0f).also { it.startListening(this) }
            listening = true
            statusText = "Listening · Speak normally"
            transcriptText = ""
        } catch (error: Exception) {
            listening = false
            statusText = "Microphone error: ${error.message ?: "could not start"}"
            releaseRecognizer()
        }
    }

    private fun releaseRecognizer() {
        speech?.shutdown()
        speech = null
        recognizer?.close()
        recognizer = null
    }

    private fun stopListening() {
        speech?.stop()
        releaseRecognizer()
        listening = false
        if (modelReady) statusText = "Stopped · Tap to test again"
    }

    private fun updateTranscript(json: String?, partial: Boolean) {
        val key = if (partial) "partial" else "text"
        val recognized = try { JSONObject(json ?: "{}").optString(key, "") } catch (_: Exception) { "" }
        runOnUiThread {
            if (recognized.isNotBlank()) transcriptText = recognized
            if (!partial && recognized.isNotBlank()) statusText = "Recognized · Keep speaking or stop"
        }
    }

    override fun onPartialResult(hypothesis: String?) = updateTranscript(hypothesis, true)
    override fun onResult(hypothesis: String?) = updateTranscript(hypothesis, false)
    override fun onFinalResult(hypothesis: String?) {
        updateTranscript(hypothesis, false)
        runOnUiThread {
            listening = false
            releaseRecognizer()
            if (modelReady) statusText = "Finished · Tap to test again"
        }
    }
    override fun onError(exception: Exception?) {
        runOnUiThread {
            listening = false
            releaseRecognizer()
            statusText = "Recognition error: ${exception?.message ?: "please try again"}"
        }
    }
    override fun onTimeout() {
        runOnUiThread {
            listening = false
            releaseRecognizer()
            statusText = "No speech detected · Tap to try again"
        }
    }

    override fun onDestroy() {
        releaseRecognizer()
        model?.close()
        model = null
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
    onMicPermission: () -> Unit,
    onClear: () -> Unit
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
            Text("JARVIS SKY", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text("SPEECH RECOGNITION TEST", color = Secondary, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(42.dp))
            Box(Modifier.size(12.dp).clip(CircleShape).background(if (listening) Accent else if (modelReady) Color(0xFF5AC58A) else Color(0xFFFFC36A)))
            Text(if (listening) "LISTENING" else if (modelReady) "READY" else "LOADING MODEL", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.padding(top = 14.dp))
            Text(status, color = Secondary, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(34.dp))
            Surface(color = SurfaceDark, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.fillMaxSize().padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("LIVE TRANSCRIPT", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClear) { Text("CLEAR", color = Secondary, fontSize = 10.sp) }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = transcript.ifBlank { if (listening) "Listening for your words…" else "Your recognized words will appear here." },
                        color = if (transcript.isBlank()) Secondary else Color.White,
                        fontSize = 18.sp,
                        lineHeight = 27.sp
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onListen,
                enabled = modelReady,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (listening) Color(0xFF9D4050) else Color(0xFF167F91), disabledContainerColor = Color(0xFF303946))
            ) {
                Text(if (listening) "STOP TEST" else "START TEST", fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            }
            if (!micGranted) {
                TextButton(onClick = onMicPermission) { Text("ALLOW MICROPHONE", color = Accent) }
            } else {
                Text("Offline recognition · Audio stays on this phone", color = Secondary, fontSize = 10.sp, modifier = Modifier.padding(top = 13.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
