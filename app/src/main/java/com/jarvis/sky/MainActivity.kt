package com.jarvis.sky

import android.Manifest
import androidx.activity.ComponentActivity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File

class MainActivity : ComponentActivity(), RecognitionListener {
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null
    private var modelDir: File? = null

    companion object {
        private const val REQUEST_VOSK_FOLDER = 501
        private const val REQUEST_QWEN_FILE = 502
        private const val REQUEST_MIC = 41
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 36, 28, 24)
        }
        layout.addView(TextView(this).apply {
            text = "JARVIS SKY"
            textSize = 27f
            gravity = Gravity.CENTER
        })
        status = TextView(this).apply { textSize = 15f; setPadding(0, 24, 0, 12) }
        transcript = TextView(this).apply { textSize = 18f; text = "Voice transcript appears here."; setPadding(0, 12, 0, 20) }
        fun addButton(label: String, click: () -> Unit) {
            layout.addView(Button(this).apply { text = label; setOnClickListener { click() } })
        }
        addButton("Select existing Vosk model folder") { selectVoskFolder() }
        addButton("Start offline listening") { startListening() }
        addButton("Stop listening") { stopListening() }
        addButton("Select Qwen3 GGUF model") { selectQwenFile() }
        addButton("Enable accessibility service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        layout.addView(status)
        layout.addView(transcript)
        setContentView(ScrollView(this).apply { addView(layout) })
        status.text = "Choose your existing Vosk model folder to begin."
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        }
    }

    private fun selectVoskFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, REQUEST_VOSK_FOLDER)
    }

    private fun selectQwenFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_QWEN_FILE)
    }

    @Deprecated("Deprecated by Android; retained for broad API compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) { }
        when (requestCode) {
            REQUEST_VOSK_FOLDER -> importVoskFolder(uri)
            REQUEST_QWEN_FILE -> copyQwen(uri)
        }
    }

    private fun importVoskFolder(uri: Uri) {
        status.text = "Importing Vosk model…"
        Thread {
            try {
                val destination = File(filesDir, "vosk-model")
                destination.deleteRecursively()
                destination.mkdirs()
                copyTree(uri, destination)
                modelDir = destination
                runOnUiThread { status.text = "Vosk model imported. Start listening." }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Import failed: ${e.message}" }
            }
        }.start()
    }

    private fun copyTree(treeUri: Uri, destination: File) {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        contentResolver.query(children, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        ), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                val name = cursor.getString(1).replace("/", "_")
                val mime = cursor.getString(2)
                val child = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                val output = File(destination, name)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    output.mkdirs()
                    copyTree(child, output)
                } else {
                    contentResolver.openInputStream(child)?.use { input ->
                        output.outputStream().use { out -> input.copyTo(out) }
                    }
                }
            }
        }
    }

    private fun copyQwen(uri: Uri) {
        status.text = "Copying Qwen GGUF into app storage…"
        Thread {
            try {
                val target = File(filesDir, "Qwen3-0.6B.Q4_K_M.gguf")
                contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Cannot read selected file")
                runOnUiThread {
                    status.text = "Qwen file copied (${target.length() / 1048576} MB). llama.cpp runtime integration is pending."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Qwen copy failed: ${e.message}" }
            }
        }.start()
    }

    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            status.text = "Microphone permission required."
            return
        }
        val dir = modelDir
        if (dir == null || !dir.exists()) {
            status.text = "Select the extracted Vosk model folder first."
            return
        }
        stopListening()
        status.text = "Loading offline Vosk model…"
        Thread {
            try {
                val loadedModel = Model(dir.absolutePath)
                val loadedRecognizer = Recognizer(loadedModel, 16000.0f)
                runOnUiThread {
                    model = loadedModel
                    recognizer = loadedRecognizer
                    speech = SpeechService(loadedRecognizer, 16000.0f).also { it.startListening(this) }
                    status.text = "Listening offline."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Vosk failed to start: ${e.message}" }
            }
        }.start()
    }

    private fun stopListening() {
        speech?.stop()
        speech?.shutdown()
        speech = null
        recognizer?.close()
        recognizer = null
        model?.close()
        model = null
    }

    private fun displayResult(json: String?, label: String) {
        val text = try { JSONObject(json ?: "{}").optString("text", "") } catch (_: Exception) { "" }
        runOnUiThread {
            transcript.text = if (text.isBlank()) label else text
            if (label == "Final" && text.isNotBlank()) status.text = "Heard: $text"
        }
    }

    override fun onPartialResult(hypothesis: String?) = displayResult(hypothesis, "Listening…")
    override fun onResult(hypothesis: String?) = displayResult(hypothesis, "Recognized")
    override fun onFinalResult(hypothesis: String?) = displayResult(hypothesis, "Final")
    override fun onError(exception: Exception?) {
        runOnUiThread { status.text = "Vosk error: ${exception?.message}" }
    }
    override fun onTimeout() {
        runOnUiThread { status.text = "Listening timeout. Start again." }
    }

    override fun onDestroy() {
        stopListening()
        super.onDestroy()
    }
}
