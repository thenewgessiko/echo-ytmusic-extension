package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.streaming.ValidationStatus
import dev.brahmkshatriya.echo.extension.streaming.validateAndRecover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.Assert.*

class StreamValidationTest {
    @Test fun disabledDoesNotProbe() = runBlocking {
        val result = validateAndRecover("original", false, true,
            { error("unexpected probe") }, { error("unexpected refresh") }, { error("unexpected window") })
        assertEquals("original", result)
    }
    @Test fun successAndInconclusiveKeepOriginal() = runBlocking {
        for (status in ValidationStatus.values().filter { it != ValidationStatus.HTTP_403 }) {
            val result = validateAndRecover("original", true, true, { status },
                { error("unexpected refresh") }, { error("unexpected window") })
            assertEquals("original", result)
        }
    }
    @Test fun validationOnlyDoesNotRecover() = runBlocking {
        val result = validateAndRecover("original", true, false, { ValidationStatus.HTTP_403 },
            { error("unexpected refresh") }, { error("unexpected window") })
        assertEquals("original", result)
    }
    @Test fun recoversExactlyOnce() = runBlocking {
        var probes = 0
        var refreshes = 0
        val result = validateAndRecover("original", true, true,
            { probes++; if (it == "original") ValidationStatus.HTTP_403 else ValidationStatus.OK },
            { refreshes++; "fresh" }, { it() })
        assertEquals("fresh", result)
        assertEquals(2, probes)
        assertEquals(1, refreshes)
    }
    @Test fun persistent403FailsWithoutLoop() = runBlocking {
        var refreshes = 0
        try {
            validateAndRecover("original", true, true, { ValidationStatus.HTTP_403 },
                { refreshes++; "fresh" }, { it() })
            fail("Expected a validation failure")
        } catch (_: IllegalStateException) {}
        assertEquals(1, refreshes)
    }
    @Test fun timeoutFailsWithoutReturningForbiddenSource() = runBlocking {
        try {
            validateAndRecover("original", true, true, { ValidationStatus.HTTP_403 },
                { delay(1000); "fresh" }, { block -> withTimeoutOrNull(10) { block() } })
            fail("Expected a validation failure")
        } catch (_: IllegalStateException) {}
    }
    @Test fun callerCancellationPropagates() = runBlocking {
        var refreshes = 0
        try {
            withTimeout(20) {
                validateAndRecover("original", true, true, { delay(1000); ValidationStatus.HTTP_403 },
                    { refreshes++; "fresh" }, { it() })
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {}
        assertEquals(0, refreshes)
    }
    @Test fun callerCancellationDuringRecoveryPropagates() = runBlocking {
        try {
            withTimeout(30) {
                validateAndRecover("original", true, true, { ValidationStatus.HTTP_403 },
                    { delay(1000); "fresh" }, { block -> withTimeoutOrNull(1000) { block() } })
            }
            fail("Expected caller cancellation")
        } catch (_: CancellationException) {}
    }
}
