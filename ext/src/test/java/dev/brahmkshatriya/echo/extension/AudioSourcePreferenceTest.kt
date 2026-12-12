package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.streaming.AudioSourcePreference
import dev.brahmkshatriya.echo.extension.streaming.audioSourceItag
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class AudioSourcePreferenceTest {
    private val sources = listOf(251, 250, 249, 140, 139)
    @Test fun defaultsToAllWithSavedOpusPreference() {
        val p = AudioSourcePreference.from(null, null)
        assertFalse(p.single)
        assertEquals(251, p.itag)
        assertSame(sources, p.select(sources, false) { it })
    }
    @Test fun disabledIgnoresSelectedItag() {
        val p = AudioSourcePreference.from(false, "139")
        assertEquals(139, p.itag)
        assertSame(sources, p.select(sources, false) { error("must not inspect") })
    }
    @Test fun allFiveStrictSelections() {
        for (itag in sources) {
            val p = AudioSourcePreference.from(true, itag.toString())
            assertEquals(listOf(itag), p.select(sources, false) { it })
            assertEquals("single", p.mode(false))
        }
    }
    @Test fun missingFormatNeverDowngrades() {
        val p = AudioSourcePreference.from(true, "251")
        assertTrue(p.select(listOf(140, 250), false) { it }.isEmpty())
    }
    @Test fun duplicateFormatReturnsOnlyOne() {
        val p = AudioSourcePreference.from(true, "251")
        assertEquals(listOf("first"), p.select(listOf("first", "second"), false) { 251 })
    }
    @Test fun videoPreferenceBypassesAudioFilter() {
        val p = AudioSourcePreference.from(true, "139")
        assertSame(sources, p.select(sources, true) { error("must not inspect") })
        assertEquals("video_preferred", p.mode(true))
    }
    @Test fun invalidSettingsDefaultToOpusNotLegacyBitrate() {
        for (value in listOf(null, "", "128", "999999", "bad")) {
            assertEquals(251, AudioSourcePreference.from(true, value).itag)
        }
    }
    @Test fun itagIsReadFromExplicitQueryParameter() {
        assertEquals(251, audioSourceItag("https://example.test/v?expire=123&itag=251&sig=x"))
        assertNull(audioSourceItag("https://example.test/v?other=itag%3D251"))
        assertNull(audioSourceItag("https://example.test/v?itag=251&itag=140"))
        assertNull(audioSourceItag("https://example.test/v?itag=bad"))
        assertNull(audioSourceItag("not a url"))
    }
    @Test fun refreshedSourcesUseSameExactItag() {
        val p = AudioSourcePreference.from(true, "140")
        val original = listOf("https://example.test/v?itag=140&sig=a", "https://example.test/v?itag=251")
        val refreshed = listOf("https://example.test/v?itag=251", "https://example.test/v?itag=140&sig=b")
        assertEquals(listOf(original[0]), p.select(original, false, ::audioSourceItag))
        assertEquals(listOf(refreshed[1]), p.select(refreshed, false, ::audioSourceItag))
    }
    @Test fun newStringsFollowAllSupportedLocales() {
        val keys = listOf("singleQuality", "singleQualityHelp", "fixedAudioQuality", "fixedAudioQualityHelp", "fixedAudioQualityUnavailable")
        for (lang in listOf("en","it","fr","es","de","pt","ru","pl","tr","ja","zh","ko","ar")) {
            for (key in keys) {
                val value = AudioQualityLabels.text(key, Locale.forLanguageTag(lang))
                assertFalse(value.isNullOrBlank())
                assertEquals(value, YouTubeLocalization.text(key, Locale.forLanguageTag(lang)))
            }
        }
        assertEquals("Preferenza singola qualità", YouTubeLocalization.text("singleQuality", Locale.ITALIAN))
        assertEquals("Single Quality Preference", YouTubeLocalization.text("singleQuality", Locale.forLanguageTag("xx")))
        assertNull(AudioQualityLabels.text("unrelated", Locale.ENGLISH))
    }
}
