package org.jplayer.core

object StreamLinks {
    private val schemes = setOf("http", "https", "rtsp", "rtsps", "rtmp", "rtmps")

    fun looksLikeUrl(text: String?): Boolean {
        val value = text?.trim().orEmpty()
        if (value.isEmpty() || value.contains(' ') || value.contains('\n')) return false
        val scheme = value.substringBefore("://", missingDelimiterValue = "").lowercase()
        return scheme in schemes && value.length > scheme.length + 3
    }

    fun normalize(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (!looksLikeUrl(value)) return null
        return value
    }

    fun clipboardUrl(text: String?): String? = normalize(text)

    fun remember(history: List<String>, url: String, limit: Int = 20): List<String> {
        val normalized = normalize(url) ?: return history
        return (listOf(normalized) + history.filter { it != normalized }).take(limit)
    }

    fun unsupportedReason(url: String): String? {
        val normalized = normalize(url) ?: return "Enter an http, https, rtsp, or rtmp link."
        val scheme = normalized.substringBefore("://").lowercase()
        if (scheme !in schemes) return "This link type is not supported."
        return null
    }
}
