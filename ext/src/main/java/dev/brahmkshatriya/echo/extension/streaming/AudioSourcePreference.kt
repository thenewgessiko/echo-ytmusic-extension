package dev.brahmkshatriya.echo.extension.streaming

import java.net.URI

/** Persist ITAGs, not bitrates: the legacy bitrate limit is deliberately not reused. */
internal data class AudioSourcePreference private constructor(val single: Boolean, val itag: Int) {
    companion object {
        const val SINGLE_KEY = "ytmusic_single_quality"
        const val ITAG_KEY = "ytmusic_audio_itag"
        val formats = linkedMapOf(
            251 to "WebM · Opus 160 kbps",
            250 to "WebM · Opus 70 kbps",
            249 to "WebM · Opus 50 kbps",
            140 to "MP4 · M4A 128 kbps",
            139 to "MP4 · M4A 48 kbps"
        )
        fun from(single: Boolean?, storedItag: String?): AudioSourcePreference =
            AudioSourcePreference(single == true, storedItag?.toIntOrNull()?.takeIf { it in formats } ?: 251)
    }

    val label: String get() = formats.getValue(itag)
    fun mode(preferVideos: Boolean): String = when {
        preferVideos -> "video_preferred"
        single -> "single"
        else -> "all"
    }

    /** Strict single-format selection; never substitute a different ITAG. */
    fun <T> select(sources: List<T>, preferVideos: Boolean, identify: (T) -> Int?): List<T> =
        if (!single || preferVideos) sources else sources.firstOrNull { identify(it) == itag }?.let(::listOf).orEmpty()
}

/** Read only the explicit format identifier, never log or modify the URL. */
internal fun audioSourceItag(url: String): Int? {
    val query = try { URI(url).rawQuery } catch (_: java.net.URISyntaxException) { null } ?: return null
    return query.split('&').filter { it.substringBefore('=') == "itag" }
        .singleOrNull()?.substringAfter('=', "")?.toIntOrNull()?.takeIf { it > 0 }
}
