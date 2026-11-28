package com.lobbyism.app.ui

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.WindowManager

/** Window setup shared by the app's screen: always on, edge to edge, system bars hidden. */
object Fullscreen {

    /** Once in onCreate: keep the screen on and draw under a display cutout. */
    fun setup(activity: Activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            activity.window.attributes = activity.window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    /** Hides status and navigation bars again (after dialogs, focus changes). */
    @Suppress("DEPRECATION") // WindowInsetsController needs API 30; these flags work on every supported version.
    fun hideSystemBars(activity: Activity) {
        activity.window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }

    /** Version name of the installed build, e.g. "0.0a-12". */
    fun buildLabel(activity: Activity): String = try {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }
}
