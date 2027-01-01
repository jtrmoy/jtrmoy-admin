package org.jplayer.core

object AppInfo {
    const val NAME = "JPlayer"
    const val VERSION = "1.1.1"
    const val DEVELOPER = "Jyotirmoy Mondal"
    const val CREDIT = "Developed by Jyotirmoy Mondal"
    const val COPYRIGHT = "© 2027 Jyotirmoy Mondal"
    const val USER_AGENT = "JPlayer/1.1.1"

    val licenses = listOf(
        "JPlayer application code: Apache License 2.0. Copyright 2027 Jyotirmoy Mondal.",
        "Android playback: AndroidX Media3, Apache License 2.0.",
        "Android extra audio formats: Media3 FFmpeg decoder with FFmpeg under LGPL-2.1-or-later.",
        "Desktop playback: libmpv, GPL-2.0-or-later, loaded dynamically through JNA.",
        "Desktop packages that bundle libmpv are distributed under GPL-3.0.",
        "JNA: Apache License 2.0 or LGPL-2.1.",
    )
}
