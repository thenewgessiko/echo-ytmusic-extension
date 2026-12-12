package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.streaming.*
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*

class StreamProbePolicyTest {
    @Test fun smallListsCoverEveryIndex() {
        assertEquals(emptyList<Int>(), selectProbeIndices(emptyList()))
        assertEquals(listOf(0), selectProbeIndices(listOf(160)))
        assertEquals(setOf(0,1), selectProbeIndices(listOf(160,128)).toSet())
        assertEquals(setOf(0,1,2), selectProbeIndices(listOf(128,160,64)).toSet())
    }
    @Test fun samplesFirstAndQualityExtremesWithoutReorderingMedia() {
        val qualities = listOf(128, 160, 96, 320, 64)
        assertEquals(listOf(0,3,4), selectProbeIndices(qualities))
        assertEquals(listOf(128,160,96,320,64), qualities)
        assertEquals(listOf(0,1,2), selectProbeIndices(listOf(128,128,128,128)))
    }
    @Test fun allSuccessfulWithFullCoverageIsOk() {
        assertEquals(ValidationStatus.OK, aggregateProbeStatuses(2, listOf(ValidationStatus.OK, ValidationStatus.OK)))
        assertEquals(ValidationStatus.PARTIAL, aggregateProbeStatuses(4, List(3) { ValidationStatus.OK }))
    }
    @Test fun onlyCompleteUnanimous403CanTriggerRecovery() {
        assertEquals(ValidationStatus.HTTP_403, aggregateProbeStatuses(2, List(2) { ValidationStatus.HTTP_403 }))
        assertEquals(ValidationStatus.MIXED, aggregateProbeStatuses(4, List(3) { ValidationStatus.HTTP_403 }))
        for (status in ValidationStatus.values().filter { it != ValidationStatus.HTTP_403 }) {
            assertEquals(ValidationStatus.MIXED, aggregateProbeStatuses(2, listOf(ValidationStatus.HTTP_403,status)))
        }
        assertEquals(ValidationStatus.SKIPPED, aggregateProbeStatuses(0, emptyList()))
    }
    @Test fun inconclusiveGroupsDoNotRefresh() = runBlocking {
        val statuses = listOf(ValidationStatus.MIXED, ValidationStatus.PARTIAL, ValidationStatus.IO, ValidationStatus.REDIRECT)
        for (status in statuses) {
            val result = validateAndRecover("original", true, true, { status },
                { error("unexpected refresh") }, { error("unexpected window") })
            assertEquals("original", result)
        }
    }
    @Test fun initialRangeSupportsOpenEndedResponses() {
        for (range in listOf("bytes 0-0/5", "bytes 0-999/1000", "bytes 0-999/*", "Bytes 0-1/5")) {
            assertTrue(isInitialContentRange(range))
        }
        for (range in listOf(null,"bytes 1-3/5","bytes 0-5/5","bytes 0-99999999999999999999999/*","bytes */5","invalid")) {
            assertFalse(isInitialContentRange(range))
        }
    }
    @Test fun transportCategoriesDoNotExposeMessages() {
        val secret = "https://example.invalid/?sig=private-secret"
        assertEquals("dns", transportCategory(UnknownHostException(secret)))
        assertEquals("tls", transportCategory(SSLException(secret)))
        assertEquals("socket_timeout", transportCategory(SocketTimeoutException(secret)))
        assertEquals("eof", transportCategory(EOFException(secret)))
        assertEquals("other_io", transportCategory(IOException(secret)))
    }
}
