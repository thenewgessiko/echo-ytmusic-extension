package dev.brahmkshatriya.echo.extension

import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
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

    @Test fun searchTimingPrivacyAndCancellation() = runBlocking {
        val d = YouTubeDiagnostics
        d.configure(false); d.configure(true)
        val secret = "private search query"
        try {
            d.observe("search.api.song", searchQuery = secret, classify = { "EMPTY" }, describe = { "items=0" }) { 0 }
            d.observe("search.api.video", searchQuery = secret, describe = { "items=4" }) { 4 }
            try {
                withTimeout(10) { d.observe("search.api.album", searchQuery = secret) { delay(1000) } }
                fail("Expected timeout")
            } catch (_: TimeoutCancellationException) {}
            try {
                d.observe("search.api.artist", searchQuery = secret) { throw CancellationException("private cancellation") }
                fail("Expected cancellation")
            } catch (_: CancellationException) {}
            val report = d.report(false, Locale.ENGLISH)
            assertTrue(report.contains("Diagnostics schema: 10"))
            assertTrue(report.contains("Search endpoint calls: 4"))
            assertTrue(report.contains("Search endpoint successes: 1"))
            assertTrue(report.contains("Search endpoint empty results: 1"))
            assertTrue(report.contains("Search endpoint timeout cancellations: 1"))
            assertTrue(report.contains("Search endpoint other cancellations: 1"))
            assertTrue(report.contains("Search references assigned: 1"))
            assertTrue(report.contains("query#1"))
            assertTrue(report.contains("epochMs="))
            assertTrue(report.contains("items=4"))
            assertTrue(report.contains("Active observations: 0"))
            assertFalse(report.contains(secret))
            assertFalse(report.contains("private cancellation"))
        } finally { d.configure(false) }
    }

    @Test fun streamCancellationIsNotRecovery() = runBlocking {
        val d = YouTubeDiagnostics
        d.configure(false); d.configure(true)
        try {
            try {
                d.observe("stream.resolve", "test-track") {
                    throw IllegalStateException("wrapped", CancellationException("skip"))
                }
            } catch (_: IllegalStateException) {}
            d.observe("stream.resolve", "test-track") { 1 }
            val report = d.report(false, Locale.ENGLISH)
            assertTrue(report.contains("Stream resolution cancellations: 1"))
            assertTrue(report.contains("Stream resolution errors: 0"))
            assertTrue(report.contains("Stream resolution recoveries: 0"))
            assertTrue(report.contains("Active observations: 0"))
        } finally { d.configure(false) }
    }

    @Test fun startupWarmupReport() {
        val d = YouTubeDiagnostics
        d.configure(false); d.configure(true)
        try {
            val report = d.report(false, Locale.ENGLISH,
                dev.brahmkshatriya.echo.extension.utils.StartupWarmup.Snapshot(
                    dev.brahmkshatriya.echo.extension.utils.StartupWarmup.Status.READY, 42L))
            assertTrue(report.contains("Smart Startup Warmup: READY"))
            assertTrue(report.contains("Startup warmup duration ms: 42"))
        } finally { d.configure(false) }
    }

    @Test fun streamFingerprintsAndProbeReport() = runBlocking {
        val d = YouTubeDiagnostics
        d.configure(false); d.configure(true)
        val secret = "https://example.invalid/audio?sig=private-secret"
        try {
            val first = d.streamFingerprint(secret)
            assertEquals(first, d.streamFingerprint(secret))
            assertTrue(first != d.streamFingerprint(secret + "x"))
            d.observe("stream.validation", "private-track", classify = { "HTTP_403" }, describe = { "source=$first" }) { 403 }
            d.observe("stream.recovery", "private-track", classify = { "OK" }) { true }
            val report = d.report(false, Locale.ENGLISH, validationEnabled = true, recoveryEnabled = true)
            assertTrue(report.contains("Stream validation HTTP 403: 1"))
            assertTrue(report.contains("Stream candidate HTTP 403: 0"))
            assertTrue(report.contains("Stream validation mixed outcomes: 0"))
            assertTrue(report.contains("Stream recovery successes: 1"))
            assertTrue(report.contains("Stream recovery partial repairs: 0"))
            assertTrue(report.contains("Stream recovery budget skips: 0"))
            assertTrue(report.contains("Stream redirect follow attempts: 0"))
            assertFalse(report.contains(secret))
            assertFalse(report.contains("private-track"))
            d.configure(false); d.configure(true)
            assertTrue(first != d.streamFingerprint(secret))
        } finally { d.configure(false) }
    }

    @Test fun localSettingsFallback() {
        assertEquals("Smart Stream Validation", YouTubeLocalization.text("streamValidation", Locale.ITALIAN))
        assertEquals("Smart Stream Recovery", YouTubeLocalization.text("streamRecovery", Locale("xx")))
        assertEquals("Smart Startup Warmup", YouTubeLocalization.text("startupWarmup", Locale.ITALIAN))
        assertTrue(YouTubeLocalization.text("startupWarmupHelp", Locale.ITALIAN).contains("Riavvia Echo"))
        assertTrue(YouTubeLocalization.text("startupWarmupHelp", Locale("xx")).contains("Restart Echo"))
        assertEquals("Sviluppatore", YouTubeLocalization.text("developer", Locale.ITALIAN))
        assertEquals("Qualità audio", YouTubeLocalization.originalSetting("providers.audio_quality_25b5fc", Locale.ITALIAN))
        assertEquals("音質", YouTubeLocalization.originalSetting("providers.audio_quality_25b5fc", Locale.JAPANESE))
        assertEquals("Developer", YouTubeLocalization.text("developer", Locale("xx")))
        assertNull(YouTubeLocalization.originalSetting("providers.audio_quality_25b5fc", Locale("xx")))
        assertNull(YouTubeLocalization.originalSetting("unrelated.key", Locale.ITALIAN))
    }
}
