package org.jplayer.app.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

object DisplayTuning {
    fun applyLibrary(activity: Activity) {
        edgeToEdge(activity)
        preferHighestRefresh(activity)
        showSystemBars(activity)
    }

    fun applyPlayer(activity: Activity) {
        edgeToEdge(activity)
        drawIntoCutout(activity)
        enableHdrIfAvailable(activity)
        preferHighestRefresh(activity)
        hideSystemBars(activity)
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun edgeToEdge(activity: Activity) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
    }

    fun drawIntoCutout(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 28) {
            val attrs = activity.window.attributes
            attrs.layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            activity.window.attributes = attrs
        }
    }

    fun enableHdrIfAvailable(activity: Activity) {
        if (Build.VERSION.SDK_INT < 26) return
        val display = activity.display ?: return
        val hdr = display.isHdr
        activity.window.colorMode = if (hdr) {
            ActivityInfo.COLOR_MODE_HDR
        } else {
            ActivityInfo.COLOR_MODE_DEFAULT
        }
        if (Build.VERSION.SDK_INT >= 26) {
            val caps = display.hdrCapabilities
            val supportsHdr10Plus = caps?.supportedHdrTypes?.contains(
                android.view.Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS,
            ) == true
            if (supportsHdr10Plus || hdr) {
                activity.window.colorMode = ActivityInfo.COLOR_MODE_HDR
            }
        }
    }

    fun preferHighestRefresh(activity: Activity) {
        val display = activity.display ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: display.supportedModes.maxByOrNull { it.refreshRate }
            ?: return
        val attrs = activity.window.attributes
        attrs.preferredDisplayModeId = best.modeId
        if (Build.VERSION.SDK_INT >= 30) {
            attrs.preferredRefreshRate = best.refreshRate
        }
        activity.window.attributes = attrs
    }

    fun matchVideoFrameRate(activity: Activity, surface: Surface?, frameRate: Float) {
        if (frameRate <= 1f) {
            preferHighestRefresh(activity)
            return
        }
        if (Build.VERSION.SDK_INT >= 30 && surface != null && surface.isValid) {
            surface.setFrameRate(frameRate, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
        }
        val display = activity.display ?: return
        val current = display.mode
        val candidates = display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }.ifEmpty { display.supportedModes.toList() }
        val matched = candidates.minByOrNull { mode ->
            val ratio = mode.refreshRate / frameRate
            val nearestMultiple = kotlin.math.round(ratio).coerceAtLeast(1f)
            kotlin.math.abs(mode.refreshRate - frameRate * nearestMultiple)
        } ?: return
        val attrs = activity.window.attributes
        attrs.preferredDisplayModeId = matched.modeId
        if (Build.VERSION.SDK_INT >= 30) {
            attrs.preferredRefreshRate = matched.refreshRate
        }
        activity.window.attributes = attrs
    }

    fun hideSystemBars(activity: Activity) {
        val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    fun showSystemBars(activity: Activity) {
        val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}
