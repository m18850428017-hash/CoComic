package com.jmcomiccu.platform

import android.app.Activity
import android.content.Context

/** Holds the Android application/activity references used by the shared code. */
object AndroidHost {
    @Volatile
    lateinit var appContext: Context

    @Volatile
    var activity: Activity? = null

    var pickImageHandler: (suspend () -> ByteArray?)? = null
    var pickDocumentHandler: (suspend () -> ByteArray?)? = null
    var pickLocalFilesHandler: (suspend () -> List<PickedLocalFile>)? = null
    var pickLocalFolderHandler: (suspend () -> List<PickedLocalFile>)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun hasContext(): Boolean = ::appContext.isInitialized
}
