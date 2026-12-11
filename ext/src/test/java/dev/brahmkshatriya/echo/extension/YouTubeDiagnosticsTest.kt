package dev.brahmkshatriya.echo.extension

import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*

class YouTubeDiagnosticsTest {
    @Test fun retentionRecoveryAndPrivacy() = runBlocking {
        val d = YouTubeDiagnostics
        d.configure(false)
        d.configure(true)
        try {
            val secret = "private-track-https://signed.example/token=secret"
            try {
                d.observe("stream.resolve", secret) { throw IllegalStateException("Response code: 403") }
            } catch (_: IllegalStateException) {}
            d.observe("stream.resolve", secret) { 1 }
            d.httpStatus(403)
            d.httpStatus(429)
            d.playbackSignal(secret, true)
            val first = d.report(true, Locale.ITALIAN)
            assertTrue(first.contains("Stream resolution recoveries: 1"))
            assertTrue(first.contains("NewPipe HTTP 403 responses: 1"))
            assertTrue(first.contains("NewPipe HTTP 429 responses: 1"))
            assertTrue(first.contains("ERROR HTTP 403"))
            assertFalse(first.contains(secret))
            repeat(230) { d.observe("metadata.track", secret) { 1 } }
            val report = d.report(true, Locale.ITALIAN)
            assertTrue(report.contains("Recent events (200/200):"))
            assertEquals(200, report.lineSequence().count { it.startsWith("+") })
            assertFalse(report.contains(secret))
        } finally { d.configure(false) }
        assertTrue(d.report(false, Locale.ENGLISH).isBlank())
    }

    @Test fun localSettingsFallback() {
        assertEquals("Sviluppatore", YouTubeLocalization.text("developer", Locale.ITALIAN))
        assertEquals("Qualità audio", YouTubeLocalization.originalSetting("providers.audio_quality_25b5fc", Locale.ITALIAN))
        assertEquals("音質", YouTubeLocalization.originalSetting("providers.audio_quality_25b5fc", Locale.JAPANESE))
        assertEquals("Developer", YouTubeLocalization.text("developer", Locale("xx")))
        assertNull(YouTubeLocalization.originalSetting("providers.audio_quality_25b5fc", Locale("xx")))
        assertNull(YouTubeLocalization.originalSetting("unrelated.key", Locale.ITALIAN))
    }
}
