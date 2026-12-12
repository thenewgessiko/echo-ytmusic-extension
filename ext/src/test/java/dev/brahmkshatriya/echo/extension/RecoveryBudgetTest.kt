package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.streaming.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class RecoveryBudgetTest {
    @Test fun recoveryWindowRespectsWholeResolutionBudget() {
        val start = 10_000_000L
        val resolution = deadlineAfterMs(start, RESOLUTION_TARGET_MS)
        val now = deadlineAfterMs(start, 3437)
        val recovery = recoveryDeadline(resolution, now)
        assertEquals(2463L, remainingBudgetMs(recovery, now))
        assertEquals(2213L, extractionBudgetMs(recovery, now))
        assertEquals(3500L, remainingBudgetMs(recoveryDeadline(resolution, start), start))
        assertEquals(0L, extractionBudgetMs(resolution, resolution))
    }
    @Test fun preferredFormatFirstAndNoSourceListMutation() {
        val qualities = listOf(160,70,50,128,48)
        assertEquals(listOf(0,3,1,2,4), prioritizeProbeIndices(listOf(0,4,1,2,3), qualities))
        assertEquals(listOf(3,1,4), prioritizeProbeIndices(listOf(4,1,3), qualities))
        assertEquals(listOf(160,70,50,128,48), qualities)
    }
    @Test fun prioritySuccessStopsSlowProbesAndRetainsOtherResults() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val results = withTimeout(3000) {
            collectRecoveryProbes(listOf(0,3,1,2,4), deadlineAfterMs(System.nanoTime(), 2000), 0,
                { it == ValidationStatus.OK }, { index ->
                    when (index) {
                        0 -> { entered.await(); ValidationStatus.OK }
                        3 -> { entered.complete(Unit); ValidationStatus.OK }
                        else -> try { awaitCancellation() } finally { finished.complete(Unit) }
                    }
                })
        }
        assertEquals("priority_confirmed", results.stop)
        assertEquals(mapOf(0 to ValidationStatus.OK, 3 to ValidationStatus.OK), results.results)
        assertTrue(finished.isCompleted)
    }
    @Test fun softDeadlinePreservesAlreadyCompletedRepair() = runBlocking {
        val result = withTimeout(3000) {
            collectRecoveryProbes(listOf(0,3), deadlineAfterMs(System.nanoTime(), 200), 0,
                { it == ValidationStatus.OK }, { index -> if (index == 3) ValidationStatus.OK else awaitCancellation() })
        }
        assertEquals("deadline", result.stop)
        assertEquals(mapOf(3 to ValidationStatus.OK), result.results)
        assertEquals(listOf("old160", "new128"), mergeConfirmedSources(listOf("old160", "old128"),
            listOf("new160", "new128"), mapOf(1 to 1), mapOf(1 to result.results.getValue(3))))
    }
    @Test fun primaryFailureDoesNotStopOtherRepairs() = runBlocking {
        val result = collectRecoveryProbes(listOf(0,3,1), deadlineAfterMs(System.nanoTime(), 1500), 0,
            { it == ValidationStatus.OK }, { index -> if (index == 0) ValidationStatus.HTTP_403 else ValidationStatus.OK })
        assertEquals("complete", result.stop)
        assertEquals(3, result.results.size)
        assertEquals(ValidationStatus.OK, result.results[3])
    }
    @Test fun expiredBudgetDoesNotStartNetwork() = runBlocking {
        val result = collectRecoveryProbes<ValidationStatus>(listOf(0), System.nanoTime(), 0,
            { it == ValidationStatus.OK }, { error("must not probe") })
        assertTrue(result.results.isEmpty())
        assertEquals("deadline", result.stop)
    }
    @Test fun callerCancellationPropagates() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val parent = launch {
            collectRecoveryProbes<ValidationStatus>(listOf(0), deadlineAfterMs(System.nanoTime(), 2000), 0,
                { it == ValidationStatus.OK }, { entered.complete(Unit); try { awaitCancellation() } finally { finished.complete(Unit) } })
            fail("must propagate caller cancellation")
        }
        entered.await()
        parent.cancelAndJoin()
        assertTrue(parent.isCancelled)
        assertTrue(finished.isCompleted)
    }
    @Test fun recoveryParallelismIsBounded() = runBlocking {
        val active = AtomicInteger()
        val max = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val group = async {
            collectRecoveryProbes((0..4).toList(), deadlineAfterMs(System.nanoTime(), 2000), null,
                { it == ValidationStatus.OK }, {
                    val count = active.incrementAndGet()
                    max.updateAndGet { old -> maxOf(old, count) }
                    if (count == RECOVERY_PARALLELISM) started.complete(Unit)
                    try { gate.await(); ValidationStatus.OK } finally { active.decrementAndGet() }
                })
        }
        withTimeout(1000) { started.await() }
        gate.complete(Unit)
        assertEquals(5, group.await().results.size)
        assertEquals(RECOVERY_PARALLELISM, max.get())
        assertEquals(0, active.get())
    }
}
