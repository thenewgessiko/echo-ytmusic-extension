package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.utils.*
import kotlinx.coroutines.*
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Test
import org.junit.Assert.*

class StreamCancellationTest {
    @Test fun ordinaryFailureAndSuccess() = runBlocking {
        val failure = IOException("network")
        assertSame(failure, streamResult<Int> { throw failure }.exceptionOrNull())
        assertEquals(42, streamResult { 42 }.getOrThrow())
    }

    @Test fun directCancellationStopsFallback() = runBlocking {
        val stop = CancellationException("skip")
        var fallback = false
        try {
            streamResult<Int> { throw stop }.getOrElse { fallback = true; 1 }
            fail("Expected cancellation")
        } catch (e: CancellationException) { assertSame(stop, e) }
        assertFalse(fallback)
    }

    @Test fun wrappedCancellationStopsFallback() = runBlocking {
        val stop = CancellationException("stop")
        try {
            streamResult<Int> { throw IOException("wrapped", stop) }
            fail("Expected cancellation")
        } catch (e: CancellationException) { assertSame(stop, e) }
    }

    @Test fun resultFailureFromDependencyIsNotFallback() = runBlocking {
        val stop = CancellationException("dependency")
        try {
            val result = Result.failure<Int>(IOException("wrapped", stop))
            throwIfCancelled(result.exceptionOrNull())
            fail("Expected cancellation")
        } catch (e: CancellationException) { assertSame(stop, e) }
    }

    @Test fun parentCancellationCannotBeConvertedIntoSuccess() = runBlocking {
        var returned = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            streamResult {
                currentCoroutineContext().cancel()
                42
            }
            returned = true
        }
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(returned)
    }

    @Test fun timeoutPreservesItsType() = runBlocking {
        try {
            withTimeout(20) { streamResult { delay(1000); 42 } }
            fail("Expected timeout")
        } catch (e: TimeoutCancellationException) {
            assertSame(e, cancellationCause(IOException("wrapped", e)))
        }
    }

    @Test fun retryStillWorksForRealNetworkFailure() = runBlocking {
        var calls = 0
        val result = RetryUtils.retryWithBackoff(initialDelay = 1) {
            if (++calls == 1) throw SocketTimeoutException("timeout")
            42
        }
        assertEquals(42, result)
        assertEquals(2, calls)
    }

    @Test fun retryNeverRestartsCancellation() = runBlocking {
        var calls = 0
        try {
            RetryUtils.retryWithBackoff(initialDelay = 1) {
                calls++
                throw IOException("wrapped", CancellationException("stop"))
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {}
        assertEquals(1, calls)
    }
}
