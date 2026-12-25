package com.roamcinema.app.data

import android.content.Context

enum class FitMode {
    FIT,
    FILL;

    fun toggled(): FitMode = if (this == FIT) FILL else FIT
}

/** 不属于账号凭据的本地观看偏好，只有画面适配方式这一项。 */
class LocalPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("roam_local", Context.MODE_PRIVATE)

    var fitMode: FitMode
        get() = prefs.getString(KEY_FIT, null)?.let { stored -> FitMode.entries.firstOrNull { it.name == stored } }
            ?: FitMode.FIT
        set(value) {
            prefs.edit().putString(KEY_FIT, value.name).apply()
        }

    private companion object {
        const val KEY_FIT = "fit_mode"
    }
}
