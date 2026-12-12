package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.streaming.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.Assert.*

class StreamValidationTest {
    private val forbidden = mapOf(0 to ValidationStatus.HTTP_403, 1 to ValidationStatus.REDIRECT, 4 to ValidationStatus.HTTP_403)
    @Test fun disabledDoesNotProbe() = runBlocking {
        val result = validateAndRecover("original", false, true,
            { error("unexpected probe") }, { error("unexpected refresh") },
            { _, _, _ -> error("unexpected repair") }, { error("unexpected window") })
        assertEquals("original", result)
    }
    @Test fun successAndInconclusiveKeepOriginal() = runBlocking {
        for (status in ValidationStatus.values().filter { it != ValidationStatus.HTTP_403 }) {
            val result = validateAndRecover("original", true, true, { mapOf(0 to status) },
                { error("unexpected refresh") }, { _, _, _ -> error("unexpected repair") }, { error("unexpected window") })
            assertEquals("original", result)
        }
    }
    @Test fun validationOnlyDoesNotRecover() = runBlocking {
        val result = validateAndRecover("original", true, false, { forbidden },
            { error("unexpected refresh") }, { _, _, _ -> error("unexpected repair") }, { error("unexpected window") })
        assertEquals("original", result)
    }
    @Test fun mixed403RecoversExactlyOnce() = runBlocking {
        var probes = 0
        var refreshes = 0
        val result = validateAndRecover("original", true, true,
            { probes++; forbidden }, { refreshes++; "fresh" },
            { before, after, targets ->
                assertEquals("original", before); assertEquals("fresh", after)
                assertEquals(setOf(0,4), targets); SourceRepair("merged", targets.size, targets.size)
            }, { it() })
        assertEquals("merged", result)
        assertEquals(1, probes)
        assertEquals(1, refreshes)
    }
    @Test fun partialRepairKeepsConfirmedReplacement() = runBlocking {
        val result = validateAndRecover("original", true, true, { forbidden }, { "fresh" },
            { _, _, targets -> SourceRepair("partially merged", targets.size, 1) }, { it() })
        assertEquals("partially merged", result)
        assertEquals("PARTIAL", SourceRepair("value", 2, 1).outcome)
    }
    @Test fun persistent403FailsOpenWithoutLoop() = runBlocking {
        var refreshes = 0
        val result = validateAndRecover("original", true, true, { forbidden },
            { refreshes++; "fresh" }, { before, _, targets -> SourceRepair(before, targets.size, 0) }, { it() })
        assertEquals("original", result)
        assertEquals(1, refreshes)
    }
    @Test fun timeoutPreservesOriginal() = runBlocking {
        val result = validateAndRecover("original", true, true, { forbidden },
            { delay(1000); "fresh" }, { _, _, _ -> error("unexpected repair") },
            { block -> withTimeoutOrNull(10) { block() } })
        assertEquals("original", result)
    }
    @Test fun missingRefreshPreservesOriginal() = runBlocking {
        val result = validateAndRecover("original", true, true, { forbidden }, { null },
            { _, _, _ -> error("unexpected repair") }, { it() })
        assertEquals("original", result)
    }
    @Test fun callerCancellationPropagates() = runBlocking {
        var refreshes = 0
        try {
            withTimeout(20) {
                validateAndRecover("original", true, true, { delay(1000); forbidden },
                    { refreshes++; "fresh" }, { _, _, _ -> error("unexpected repair") }, { it() })
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {}
        assertEquals(0, refreshes)
    }
    @Test fun callerCancellationDuringRecoveryPropagates() = runBlocking {
        try {
            withTimeout(30) {
                validateAndRecover("original", true, true, { forbidden },
                    { delay(1000); "fresh" }, { _, _, _ -> error("unexpected repair") },
                    { block -> withTimeoutOrNull(1000) { block() } })
            }
            fail("Expected caller cancellation")
        } catch (_: CancellationException) {}
    }
    @Test fun formatMappingPreservesOrderAndQuality() {
        val a = SourceFormatKey(251,160,"opus")
        val b = SourceFormatKey(139,48,"m4a")
        val c = SourceFormatKey(140,128,"m4a")
        val matches = matchRecoveryIndices(listOf(a,c,b), listOf(b,a,c), setOf(0,2))
        assertEquals(mapOf(0 to 1, 2 to 0), matches)
        val merged = mergeConfirmedSources(listOf("old160","old128","old48"), listOf("new48","new160","new128"),
            matches, mapOf(1 to ValidationStatus.OK, 0 to ValidationStatus.TIMEOUT))
        assertEquals(listOf("new160","old128","old48"), merged)
    }
    @Test fun missingOrAmbiguousFormatsNeverSubstitute() {
        val a = SourceFormatKey(251,160,"opus")
        val b = SourceFormatKey(140,160,"m4a")
        assertTrue(matchRecoveryIndices(listOf(a), listOf(b), setOf(0)).isEmpty())
        assertTrue(matchRecoveryIndices(listOf(a), listOf(a,a), setOf(0)).isEmpty())
        assertTrue(matchRecoveryIndices(listOf(a,a), listOf(a), setOf(0)).isEmpty())
        assertTrue(matchRecoveryIndices(listOf(null), listOf(null), setOf(0)).isEmpty())
        assertTrue(matchRecoveryIndices(listOf(a), listOf(a.copy(quality=128)), setOf(0)).isEmpty())
    }
}
