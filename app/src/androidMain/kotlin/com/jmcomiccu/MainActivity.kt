package com.jmcomiccu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.jmcomiccu.platform.AndroidHost
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Android entry point for the shared CoComic Compose UI. */
class MainActivity : ComponentActivity() {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var imageDeferred: CompletableDeferred<ByteArray?>? = null
    private var documentDeferred: CompletableDeferred<ByteArray?>? = null

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        resolveBytes(uri, imageDeferred)
        imageDeferred = null
    }

    private val documentPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        resolveBytes(uri, documentDeferred)
        documentDeferred = null
    }

    private fun resolveBytes(uri: Uri?, deferred: CompletableDeferred<ByteArray?>?) {
        if (deferred == null) return
        if (uri == null) {
            deferred.complete(null)
            return
        }
        ioScope.launch {
            val bytes = runCatching {
                contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            deferred.complete(bytes)
        }
    }

    private val crashFile: File get() = File(filesDir, "last_crash.txt")

    private fun crashText(throwable: Throwable): String = buildString {
        appendLine("CoComic Android crash report")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("App: 0.4.1")
        appendLine()
        appendLine(throwable.stackTraceToString())
    }

    private fun showCrashScreen(text: String) {
        val scroll = ScrollView(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 72, 36, 48)
            setBackgroundColor(Color.rgb(18, 22, 30))
        }
        val title = TextView(this).apply {
            this.text = "CoComic 启动失败，已捕获错误。请截图或复制下面的信息发给开发者。"
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 20)
        }
        val body = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(Color.rgb(210, 225, 245))
            setTextIsSelectable(true)
            movementMethod = ScrollingMovementMethod()
        }
        val copy = Button(this).apply {
            this.text = "复制错误信息"
            setOnClickListener {
                val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                manager.setPrimaryClip(ClipData.newPlainText("CoComic crash", text))
                Toast.makeText(this@MainActivity, "已复制错误信息", Toast.LENGTH_SHORT).show()
            }
        }
        val clear = Button(this).apply {
            this.text = "清除日志并重新启动"
            setOnClickListener {
                runCatching { crashFile.delete() }
                recreate()
            }
        }
        column.addView(title)
        column.addView(body)
        column.addView(copy, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 24, 0, 0) })
        column.addView(clear, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        scroll.addView(column)
        setContentView(scroll)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidHost.init(applicationContext)
        AndroidHost.activity = this
        if (crashFile.exists()) {
            val old = runCatching { crashFile.readText() }.getOrDefault("")
            if (old.contains("App: 0.4.1")) {
                runCatching { showCrashScreen(old) }
                return
            }
            runCatching { crashFile.delete() }
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (thread == Looper.getMainLooper().thread) {
                runCatching { crashFile.writeText(crashText(throwable)) }
            }
            previous?.uncaughtException(thread, throwable)
        }
        try {
            AndroidHost.pickImageHandler = {
                val deferred = CompletableDeferred<ByteArray?>()
                imageDeferred = deferred
                runCatching { imagePicker.launch("image/*") }.onFailure { deferred.complete(null) }
                deferred.await()
            }
            AndroidHost.pickDocumentHandler = {
                val deferred = CompletableDeferred<ByteArray?>()
                documentDeferred = deferred
                runCatching { documentPicker.launch("*/*") }.onFailure { deferred.complete(null) }
                deferred.await()
            }
            enableEdgeToEdge()
            initializeApp()
            setContent { AppContent() }
        } catch (t: Throwable) {
            runCatching { crashFile.writeText(crashText(t)) }
            showCrashScreen(crashText(t))
        }
    }

    override fun onDestroy() {
        if (AndroidHost.activity === this) AndroidHost.activity = null
        super.onDestroy()
    }
}
