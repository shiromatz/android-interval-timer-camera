package com.example.longintervalcamera.ui

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build

/** The theme chosen in the app, in the order of R.array.app_themes. */
enum class AppTheme(private val nightMode: Int, private val uiMode: Int) {
    SYSTEM(UiModeManager.MODE_NIGHT_AUTO, Configuration.UI_MODE_NIGHT_UNDEFINED),
    LIGHT(UiModeManager.MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_NO),
    DARK(UiModeManager.MODE_NIGHT_YES, Configuration.UI_MODE_NIGHT_YES);

    companion object {
        private const val PREFS = "appearance"
        private const val KEY_THEME = "theme"

        fun current(context: Context): AppTheme {
            val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_THEME, null)
            return entries.firstOrNull { it.name == name } ?: SYSTEM
        }

        fun choose(activity: Activity, theme: AppTheme) {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_THEME, theme.name).apply()
            sync(activity)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) activity.recreate()
        }

        /** Android 12 and later apply the theme to the whole app, including its launch screen. */
        fun sync(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(UiModeManager::class.java).setApplicationNightMode(current(context).nightMode)
            }
        }

        /** Older versions need the override in each activity's attachBaseContext. */
        fun attach(activity: Activity, base: Context) {
            val theme = current(base)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || theme == SYSTEM) return
            activity.applyOverrideConfiguration(Configuration().apply {
                // Zero keeps the device's font size; a new Configuration would reset it to 1.
                fontScale = 0f
                uiMode = theme.uiMode
            })
        }
    }
}
