package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.utils.StartupWarmup
import dev.brahmkshatriya.echo.extension.utils.StartupWarmup.Status
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class StartupWarmupTest {
    @Test fun disabledDoesNotRun() = runBlocking {
        val warmup = StartupWarmup()
        val calls = AtomicInteger()
        assertNull(warmup.start(false) { calls.incrementAndGet() })
        assertEquals(Status.DISABLED, warmup.snapshot.status)
        assertEquals(0, calls.get())
    }

    @Test fun repeatedStartRunsOnce() = runBlocking {
        val warmup = StartupWarmup()
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val first = warmup.start(true) { gate.await(); calls.incrementAndGet() }!!
        val second = warmup.start(true) { calls.incrementAndGet() }
        assertSame(first, second)
        assertEquals(Status.RUNNING, warmup.snapshot.status)
        gate.complete(Unit)
        first.join()
        assertEquals(1, calls.get())
        assertEquals(Status.READY, warmup.snapshot.status)
        assertNotNull(warmup.snapshot.durationMs)
        assertSame(first, warmup.start(true) { calls.incrementAndGet() })
        assertEquals(1, calls.get())
    }

    @Test fun failureDoesNotEscapeOrRetry() = runBlocking {
        val warmup = StartupWarmup()
        val first = warmup.start(true) { throw IllegalStateException("test") }!!
        first.join()
        assertEquals(Status.FAILED, warmup.snapshot.status)
        assertFalse(first.isCancelled)
        assertSame(first, warmup.start(true) { error("must not retry") })
    }

    @Test fun cancellationStopsPreparation() = runBlocking {
        val warmup = StartupWarmup()
        val entered = CompletableDeferred<Unit>()
        val first = warmup.start(true) { entered.complete(Unit); awaitCancellation() }!!
        entered.await()
        warmup.cancel()
        first.join()
        assertEquals(Status.CANCELLED, warmup.snapshot.status)
        assertTrue(first.isCancelled)
    }

    @Test fun instancesAreIndependent() = runBlocking {
        val a = StartupWarmup()
        val b = StartupWarmup()
        a.start(false) { error("disabled") }
        b.start(true) {}!!.join()
        assertEquals(Status.DISABLED, a.snapshot.status)
        assertEquals(Status.READY, b.snapshot.status)
    }
}
