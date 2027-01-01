package org.jplayer.app.util

import android.Manifest
import android.os.Build

object Permissions {
    fun videoReadPermission(sdkInt: Int = Build.VERSION.SDK_INT): String {
        return if (sdkInt >= 33) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun extraLegacyWritePermission(sdkInt: Int = Build.VERSION.SDK_INT): String? {
        return if (sdkInt <= 28) Manifest.permission.WRITE_EXTERNAL_STORAGE else null
    }

    fun needsNotificationPermission(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= 33
}
