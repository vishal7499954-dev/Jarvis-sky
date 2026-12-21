package com.jarvis.sky

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.cos
import kotlin.math.sin

private val Ink = Color(0xFF07111F)
private val Panel = Color(0xFF101F31)
private val Cyan = Color(0xFF55DDF5)
private val Muted = Color(0xFF91A8BC)
private val Green = Color(0xFF65E6B0)

class MainActivity : ComponentActivity(), RecognitionListener {
    private var statusText by mutableStateOf("Preparing offline voice model…")
    private var transcriptText by mutableStateOf("Your voice transcript will appear here.")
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
            JarvisSkyScreen(
                status = statusText,
                transcript = transcriptText,
                listening = listening,
                micGranted = micGranted,
                modelReady = modelReady,
                onListen = { if (listening) stopListening() else startListening() },
                onMicPermission = { requestMicPermission() },
                onAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            )
        }
        if (!micGranted && !getPreferences(MODE_PRIVATE).getBoolean("mic_prompted", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("mic_prompted", true).apply()
            window.decorView.post { requestMicPermission() }
        }
        prepareBundledModel()
    }

    private fun requestMicPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            micGranted = true
            statusText = if (modelReady) "Ready · Offline voice active" else statusText
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            micGranted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            statusText = if (micGranted) "Microphone allowed · Ready when model finishes" else "Microphone permission is off. You can allow it from the button below."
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
                    statusText = if (micGranted) "Ready · Vosk works offline" else "Voice model ready · Microphone permission needed"
                }
            } catch (error: Exception) {
                runOnUiThread { statusText = "Voice model could not load: ${error.message ?: "unknown error"}" }
            }
        }.start()
    }

    private fun copyAssetTree(assetPath: String, destination: File) {
        destination.mkdirs()
        val children = assets.list(assetPath) ?: emptyArray()
        if (children.isEmpty()) throw IOException("Bundled Vosk model assets are missing.")
        for (child in children) {
            val childAsset = "$assetPath/$child"
            val childTarget = File(destination, child)
            val nested = assets.list(childAsset) ?: emptyArray()
            if (nested.isNotEmpty()) copyAssetTree(childAsset, childTarget)
            else {
                childTarget.parentFile?.mkdirs()
                assets.open(childAsset).use { input -> childTarget.outputStream().buffered().use { output -> input.copyTo(output) } }
            }
        }
    }

    private fun startListening() {
        if (!micGranted) { requestMicPermission(); return }
        val loadedModel = model
        if (!modelReady || loadedModel == null) { statusText = "Still preparing offline voice model…"; return }
        stopListening()
        try {
            recognizer = Recognizer(loadedModel, 16000.0f)
            speech = SpeechService(recognizer, 16000.0f).also { it.startListening(this) }
            listening = true
            statusText = "Listening · Speak naturally"
            transcriptText = "I'm listening…"
        } catch (error: Exception) {
            listening = false
            statusText = "Could not start microphone: ${error.message}"
        }
    }

    private fun stopListening() {
        speech?.stop()
        speech?.shutdown()
        speech = null
        recognizer?.close()
        recognizer = null
        listening = false
        if (modelReady) statusText = "Ready · Offline voice active"
    }

    private fun updateTranscript(json: String?, partial: Boolean) {
        val text = try { JSONObject(json ?: "{}").optString("text", "") } catch (_: Exception) { "" }
        if (text.isNotBlank()) runOnUiThread {
            transcriptText = text
            if (!partial) statusText = "Heard · Ready for your next command"
        }
    }

    override fun onPartialResult(hypothesis: String?) = updateTranscript(hypothesis, true)
    override fun onResult(hypothesis: String?) = updateTranscript(hypothesis, false)
    override fun onFinalResult(hypothesis: String?) { updateTranscript(hypothesis, false); listening = false; speech?.shutdown(); speech = null; recognizer?.close(); recognizer = null }
    override fun onError(exception: Exception?) { runOnUiThread { listening = false; statusText = "Voice error · ${exception?.message ?: "Please try again"}" } }
    override fun onTimeout() { runOnUiThread { listening = false; statusText = "Listening paused · Tap the mic to try again" } }

    override fun onDestroy() {
        stopListening()
        model?.close()
        model = null
        super.onDestroy()
    }
}

@Composable
private fun JarvisSkyScreen(
    status: String,
    transcript: String,
    listening: Boolean,
    micGranted: Boolean,
    modelReady: Boolean,
    onListen: () -> Unit,
    onMicPermission: () -> Unit,
    onAccessibility: () -> Unit
) {
    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Cyan,
        onBackground = Color(0xFFEAF7FF), onSurface = Color(0xFFEAF7FF)
    )) {
        Column(
            Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("JARVIS", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                    Text("SKY  ·  PERSONAL AI OPERATOR", color = Muted, fontSize = 9.sp, letterSpacing = 1.8.sp)
                }
                Surface(color = Color(0xFF12352F), shape = RoundedCornerShape(50)) {
                    Row(Modifier.padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (modelReady) Green else Color(0xFFFFC36A)))
                        Spacer(Modifier.width(7.dp))
                        Text(if (modelReady) "OFFLINE" else "STARTING", color = if (modelReady) Green else Color(0xFFFFC36A), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Box(Modifier.size(238.dp), contentAlignment = Alignment.Center) {
                AiCore(active = listening)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (listening) "LISTENING" else "READY", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
                    Text("JARVIS", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light, letterSpacing = 5.sp)
                }
            }
            Text(status, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp, bottom = 20.dp))
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(17.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("VOICE TRANSCRIPT", color = Muted, fontSize = 10.sp, letterSpacing = 1.6.sp, modifier = Modifier.weight(1f))
                        Text(if (listening) "LIVE" else "LOCAL", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(transcript, color = if (transcript.startsWith("Your voice")) Muted else Color(0xFFEAF7FF), fontSize = 16.sp, lineHeight = 23.sp, minLines = 2)
                }
            }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onListen,
                enabled = modelReady,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (listening) Color(0xFF8A3544) else Color(0xFF087F9B), disabledContainerColor = Color(0xFF263746))
            ) {
                Text(if (listening) "STOP LISTENING" else "START LISTENING", fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            }
            Spacer(Modifier.height(20.dp))
            Text("PERMISSIONS & PRIVACY", color = Muted, fontSize = 10.sp, letterSpacing = 1.8.sp, modifier = Modifier.align(Alignment.Start))
            Spacer(Modifier.height(10.dp))
            PermissionTile(
                title = "Microphone access",
                detail = if (micGranted) "Allowed · Audio is processed on this device" else "Needed only when you ask Jarvis to listen",
                granted = micGranted,
                action = onMicPermission,
                actionLabel = if (micGranted) "ALLOWED" else "ALLOW"
            )
            Spacer(Modifier.height(9.dp))
            PermissionTile(
                title = "Accessibility control",
                detail = "Optional · Enables screen interaction. Jarvis will pause in payment apps.",
                granted = false,
                action = onAccessibility,
                actionLabel = "OPEN SETTINGS"
            )
            Spacer(Modifier.height(18.dp))
            Text("Your Vosk speech model is bundled in this app. Voice recognition works offline; no audio is uploaded.", color = Muted, fontSize = 10.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun PermissionTile(title: String, detail: String, granted: Boolean, action: () -> Unit, actionLabel: String) {
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(detail, color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = action, enabled = !granted) { Text(actionLabel, color = if (granted) Green else Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun AiCore(active: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.36f
        drawCircle(Cyan.copy(alpha = 0.045f), r * 1.65f, c)
        drawCircle(Cyan.copy(alpha = 0.12f), r * 1.3f, c, style = Stroke(1.2.dp.toPx()))
        drawCircle(Cyan.copy(alpha = 0.35f), r, c, style = Stroke(1.4.dp.toPx()))
        for (i in 0 until 72) {
            val a = Math.toRadians(i * 5.0)
            val inner = r * 1.08f
            val outer = r * if (i % 6 == 0) 1.28f else 1.16f
            val p1 = Offset(c.x + cos(a).toFloat() * inner, c.y + sin(a).toFloat() * inner)
            val p2 = Offset(c.x + cos(a).toFloat() * outer, c.y + sin(a).toFloat() * outer)
            drawLine(Cyan.copy(alpha = if (i % 6 == 0) 0.85f else 0.3f), p1, p2, if (i % 6 == 0) 2.dp.toPx() else 1.dp.toPx(), cap = StrokeCap.Round)
        }
        drawCircle(Cyan.copy(alpha = if (active) 0.22f else 0.10f), r * 0.68f, c)
        drawCircle(Cyan.copy(alpha = 0.6f), r * 0.58f, c, style = Stroke(1.dp.toPx()))
    }
}
