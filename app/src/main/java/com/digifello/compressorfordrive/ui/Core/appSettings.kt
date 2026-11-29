package com.digifello.compressorfordrive.ui.Core

import android.content.Context

/** Small settings store shared by the screen and the background worker. */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var level: CompressionLevel
        get() = runCatching { CompressionLevel.valueOf(prefs.getString("level", "")!!) }
            .getOrDefault(CompressionLevel.BALANCED)
        set(value) = prefs.edit().putString("level", value.name).apply()

    /** The person ticked "I have read the instructions" on the Main screen. */
    var guideRead: Boolean
        get() = prefs.getBoolean("guideRead", false)
        set(value) = prefs.edit().putBoolean("guideRead", value).apply()

    /** Skip videos completely: photos finish many times faster than videos. */
    var photosOnly: Boolean
        get() = prefs.getBoolean("photosOnly", false)
        set(value) = prefs.edit().putBoolean("photosOnly", value).apply()
}