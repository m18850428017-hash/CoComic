package com.jmcomiccu

import android.net.Uri
import android.os.Bundle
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

/** Android entry point for the shared CopyCu Compose UI. */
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidHost.init(applicationContext)
        AndroidHost.activity = this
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
    }

    override fun onDestroy() {
        if (AndroidHost.activity === this) AndroidHost.activity = null
        super.onDestroy()
    }
}
