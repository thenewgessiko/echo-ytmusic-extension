package dev.brahmkshatriya.echo.extension.streaming

import dev.brahmkshatriya.echo.extension.utils.throwIfCancelled
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

// A soft local target, not a claim about the host's actual timeout.
internal const val RESOLUTION_TARGET_MS = 5900L
internal const val RECOVERY_WINDOW_MS = 3500L
internal const val VERIFY_RESERVE_MS = 250L
internal const val RETURN_RESERVE_MS = 40L
internal const val PRIORITY_GRACE_MS = 100L
internal const val RECOVERY_PARALLELISM = 3

internal fun deadlineAfterMs(now: Long, ms: Long): Long = now + ms * 1_000_000L
internal fun remainingBudgetMs(deadline: Long, now: Long = System.nanoTime()): Long =
    ((deadline - now) / 1_000_000L).coerceAtLeast(0L)
internal fun recoveryDeadline(resolutionDeadline: Long, now: Long): Long =
    minOf(resolutionDeadline, deadlineAfterMs(now, RECOVERY_WINDOW_MS))
internal fun extractionBudgetMs(deadline: Long, now: Long = System.nanoTime()): Long =
    (remainingBudgetMs(deadline, now) - VERIFY_RESERVE_MS).coerceAtLeast(0L)

/** Prioritize the first source, then highest quality, without modifying playback order. */
internal fun prioritizeProbeIndices(indices: List<Int>, qualities: List<Int>): List<Int> =
    indices.distinct().filter { it in qualities.indices }.sortedWith(
        compareBy<Int> { if (it == 0) 0 else 1 }.thenByDescending { qualities[it] }.thenBy { it })

internal data class CollectedProbes<T>(val results: Map<Int, T>, val stop: String)

/** Preserve completed results on our own soft cutoff. Never swallow caller cancellation.
 * Start preferred formats first, limit recovery traffic, and give other probes a short
 * grace period once the priority format is confirmed. Pending jobs are cancelled and joined.
 */
internal suspend fun <T : Any> collectRecoveryProbes(
    indices: List<Int>, deadline: Long, priorityIndex: Int?,
    isSuccess: (T) -> Boolean, probe: suspend (Int) -> T,
    graceMs: Long = PRIORITY_GRACE_MS
): CollectedProbes<T> = coroutineScope {
    throwIfCancelled()
    val order = indices.distinct()
    if (order.isEmpty()) return@coroutineScope CollectedProbes(emptyMap(), "complete")
    if (remainingBudgetMs(deadline) <= 0) return@coroutineScope CollectedProbes(emptyMap(), "deadline")
    val results = ConcurrentHashMap<Int, T>()
    val completions = Channel<Int>(Channel.UNLIMITED)
    val permits = Semaphore(RECOVERY_PARALLELISM)
    val jobs = order.map { index ->
        launch(start = CoroutineStart.UNDISPATCHED) {
            permits.withPermit {
                val result = probe(index)
                results[index] = result
                completions.trySend(index)
            }
        }
    }
    var cutoff = deadline
    var priorityConfirmed = false
    var stop = "complete"
    try {
        var received = 0
        while (received < order.size) {
            val budget = remainingBudgetMs(cutoff)
            val completed = if (budget > 0) withTimeoutOrNull(budget) { completions.receive() } else null
            if (completed == null) {
                stop = if (priorityConfirmed && cutoff < deadline) "priority_confirmed" else "deadline"
                break
            }
            received++
            if (completed == priorityIndex && results[completed]?.let(isSuccess) == true && !priorityConfirmed) {
                priorityConfirmed = true
                cutoff = minOf(cutoff, deadlineAfterMs(System.nanoTime(), graceMs))
            }
        }
    } finally {
        jobs.forEach { it.cancel() }
        jobs.joinAll()
        completions.close()
    }
    throwIfCancelled()
    val completed = order.mapNotNull { index -> results[index]?.let { index to it } }.toMap()
    CollectedProbes(completed, if (completed.size == order.size) "complete" else stop)
}
