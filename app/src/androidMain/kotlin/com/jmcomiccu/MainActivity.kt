package com.jmcomiccu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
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
import com.jmcomiccu.platform.PickedLocalFile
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
    private var localFilesDeferred: CompletableDeferred<List<PickedLocalFile>>? = null
    private var localFolderDeferred: CompletableDeferred<List<PickedLocalFile>>? = null

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        resolveBytes(uri, imageDeferred)
        imageDeferred = null
    }

    private val documentPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        resolveBytes(uri, documentDeferred)
        documentDeferred = null
    }

    private val localFilesPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val deferred = localFilesDeferred
        localFilesDeferred = null
        if (deferred == null) return@registerForActivityResult
        ioScope.launch {
            val files = uris.mapNotNull { uri ->
                runCatching {
                    val name = queryDisplayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    PickedLocalFile(name, name, bytes)
                }.getOrNull()
            }
            deferred.complete(files)
        }
    }

    private val localFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val deferred = localFolderDeferred
        localFolderDeferred = null
        if (deferred == null) return@registerForActivityResult
        if (uri == null) {
            deferred.complete(emptyList())
            return@registerForActivityResult
        }
        ioScope.launch {
            val files = runCatching { readDocumentTree(uri) }.getOrDefault(emptyList())
            deferred.complete(files)
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun readDocumentTree(treeUri: Uri): List<PickedLocalFile> {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        val rootName = queryDisplayName(rootUri) ?: rootId.substringAfterLast('/').substringAfterLast(':').ifBlank { "folder" }
        val result = ArrayList<PickedLocalFile>()
        fun walk(parentUri: Uri, prefix: String) {
            val parentId = DocumentsContract.getDocumentId(parentUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val columns = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            contentResolver.query(childrenUri, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: "file"
                    val mime = cursor.getString(2)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    val relative = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(docUri, relative)
                    } else if (isImageName(name)) {
                        val bytes = runCatching { contentResolver.openInputStream(docUri)?.use { it.readBytes() } }.getOrNull()
                        if (bytes != null) result += PickedLocalFile(name, "$rootName/$relative", bytes)
                    }
                }
            }
        }
        walk(rootUri, "")
        return result
    }

    private fun isImageName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "jfif")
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
        appendLine("App: 1.2.0-beta1")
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
            if (old.contains("App: 1.2.0-beta1")) {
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
            AndroidHost.pickLocalFilesHandler = {
                val deferred = CompletableDeferred<List<PickedLocalFile>>()
                localFilesDeferred = deferred
                runCatching { localFilesPicker.launch(arrayOf("*/*")) }.onFailure { deferred.complete(emptyList()) }
                deferred.await()
            }
            AndroidHost.pickLocalFolderHandler = {
                val deferred = CompletableDeferred<List<PickedLocalFile>>()
                localFolderDeferred = deferred
                runCatching { localFolderPicker.launch(null) }.onFailure { deferred.complete(emptyList()) }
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
