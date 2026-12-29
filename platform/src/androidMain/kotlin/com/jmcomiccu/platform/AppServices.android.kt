package com.jmcomiccu.platform

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import android.text.format.DateFormat
import java.util.Date
import java.util.Locale

private fun context(): Context = AndroidHost.appContext

actual fun createKeyValuePrefs(name: String): KeyValuePrefs = object : KeyValuePrefs {
    private val prefs = context().getSharedPreferences(name, Context.MODE_PRIVATE)
    private fun fullKey(key: String) = "$name.$key"

    override fun getString(key: String): String? = prefs.getString(fullKey(key), null)

    override fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(fullKey(key)) else putString(fullKey(key), value)
        }.apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(fullKey(key)).apply()
    }

    override fun clear() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("$name.") }.forEach { editor.remove(it) }
        editor.apply()
    }
}

actual fun createWidgetPrefs(): KeyValuePrefs = createKeyValuePrefs("widget")

actual object AppEnvironment {
    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else Handler(Looper.getMainLooper()).post(block)
    }

    actual val filesDirectory: String get() = context().filesDir.absolutePath
    actual val cacheDirectory: String get() = context().cacheDir.absolutePath
    actual val systemLanguageTag: String get() = Locale.getDefault().toLanguageTag()
    actual val systemLocaleTag: String get() = Locale.getDefault().toString()
    actual val deviceModel: String get() = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    actual val osVersion: String get() = "Android ${Build.VERSION.RELEASE}"
    actual val appVersion: String
        get() = runCatching {
            context().packageManager.getPackageInfo(context().packageName, 0).versionName
        }.getOrNull() ?: "0.3.0"
    actual val screenWidthDp: Int get() = context().resources.configuration.screenWidthDp
    actual val screenHeightDp: Int get() = context().resources.configuration.screenHeightDp
    actual val isTablet: Boolean get() = context().resources.configuration.smallestScreenWidthDp >= 600
    actual val physicalMemoryBytes: Long
        get() {
            val manager = context().getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            return info.totalMem
        }

    actual fun toast(message: String) {
        runOnMain { Toast.makeText(context(), message, Toast.LENGTH_SHORT).show() }
    }

    actual fun copyToClipboard(text: String) {
        val manager = context().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("CoComic", text))
    }

    actual fun clipboardText(): String? {
        val manager = context().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = manager.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0).coerceToText(context())?.toString()
    }

    actual fun openUrl(url: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = AndroidHost.activity
        if (activity != null) activity.startActivity(intent) else context().startActivity(intent)
        true
    }.getOrElse { false }

    actual fun shareText(text: String) {
        runOnMain {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { val a = AndroidHost.activity; if (a != null) a.startActivity(chooser) else context().startActivity(chooser) }
        }
    }

    actual fun shareFile(path: String) {
        runOnMain {
            runCatching {
                val file = File(path)
                val uri = if (file.exists()) {
                    FileProvider.getUriForFile(context(), "${context().packageName}.fileprovider", file)
                } else null
                val send = if (uri != null) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, path)
                    }
                }
                val chooser = Intent.createChooser(send, "CoComic").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val a = AndroidHost.activity
                if (a != null) a.startActivity(chooser) else context().startActivity(chooser)
            }.onFailure { shareText(path) }
        }
    }

    actual fun exitApp() {
        runOnMain {
            AndroidHost.activity?.finishAffinity()
            Process.killProcess(Process.myPid())
        }
    }

    actual fun log(tag: String, message: String, cause: Throwable?) {
        if (cause != null) Log.e(tag, message, cause) else Log.d(tag, message)
    }

    actual fun isReduceMotionEnabled(): Boolean = runCatching {
        Settings.Global.getFloat(context().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    private var lastStatusBarDark: Boolean? = null

    actual fun setStatusBarDark(dark: Boolean) {
        if (lastStatusBarDark == dark) return
        lastStatusBarDark = dark
        runOnMain {
            val activity = AndroidHost.activity ?: return@runOnMain
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    actual fun batteryLevelPercent(): Int? = runCatching {
        val manager = context().getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val value = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (value in 0..100) value else {
            val intent = context().registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100 / scale) else null
        }
    }.getOrNull()

    actual fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context().packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { val a = AndroidHost.activity; if (a != null) a.startActivity(intent) else context().startActivity(intent) }
    }

    actual fun notifyWidgets() = Unit

    actual fun freeDiskBytes(path: String): Long = runCatching {
        val target = if (path.isBlank()) context().filesDir else File(path)
        StatFs(target.absolutePath).availableBytes
    }.getOrDefault(0L)

    actual fun clockText(): String = DateFormat.getTimeFormat(context()).format(Date())

    actual fun setImmersive(hideBars: Boolean, keepScreenOn: Boolean) {
        runOnMain {
            val activity = AndroidHost.activity ?: return@runOnMain
            val window = activity.window
            if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hideBars) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    actual fun setScreenBrightness(value: Float?) {
        runOnMain {
            val activity = AndroidHost.activity ?: return@runOnMain
            activity.window.attributes = activity.window.attributes.apply {
                screenBrightness = value?.coerceIn(0f, 1f) ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
}

actual suspend fun pickImageBytes(): ByteArray? = AndroidHost.pickImageHandler?.invoke()

actual suspend fun pickDocumentBytes(): ByteArray? = AndroidHost.pickDocumentHandler?.invoke()

actual suspend fun pickLocalComicFiles(): List<PickedLocalFile> =
    AndroidHost.pickLocalFilesHandler?.invoke() ?: emptyList()

actual suspend fun pickLocalComicFolder(): List<PickedLocalFile> =
    AndroidHost.pickLocalFolderHandler?.invoke() ?: emptyList()

actual suspend fun saveImageToPhotos(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < 29) return@withContext false
    runCatching {
        val resolver = context().contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "copycu_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CoComic")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@runCatching false
        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
        true
    }.getOrDefault(false)
}

actual fun loadBundledResource(name: String, extension: String): ByteArray? = runCatching {
    context().assets.open("$name.$extension").use { it.readBytes() }
}.getOrNull()
