package dev.brahmkshatriya.echo.extension.utils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** One bounded, local-only preparation job per component instance. No persistent worker. */
internal class StartupWarmup(private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    enum class Status { NOT_STARTED, DISABLED, RUNNING, READY, FAILED, CANCELLED }
    data class Snapshot(val status: Status = Status.NOT_STARTED, val durationMs: Long? = null)

    @Volatile var snapshot = Snapshot()
        private set
    private var job: Job? = null
    private var startedNanos: Long? = null

    @Synchronized fun start(enabled: Boolean, prepare: suspend () -> Unit): Job? {
        if (snapshot.status != Status.NOT_STARTED) return job
        if (!enabled) {
            snapshot = Snapshot(Status.DISABLED)
            return null
        }
        val started = System.nanoTime()
        startedNanos = started
        snapshot = Snapshot(Status.RUNNING)
        // Catch ordinary preparation errors: normal lazy playback remains the fallback.
        val task = CoroutineScope(dispatcher).launch(start = CoroutineStart.LAZY) {
            try {
                currentCoroutineContext().ensureActive()
                prepare()
                currentCoroutineContext().ensureActive()
                finish(Status.READY, started)
            } catch (e: CancellationException) {
                finish(Status.CANCELLED, started)
                throw e
            } catch (_: Exception) {
                finish(Status.FAILED, started)
            } catch (_: LinkageError) {
                finish(Status.FAILED, started)
            }
        }
        job = task
        task.invokeOnCompletion { cause ->
            // Covers cancellation before the dispatcher starts executing the body.
            if (cause is CancellationException) finish(Status.CANCELLED, started)
            else if (cause != null) finish(Status.FAILED, started)
        }
        task.start()
        return task
    }

    @Synchronized private fun finish(status: Status, started: Long) {
        if (snapshot.status == Status.RUNNING) {
            snapshot = Snapshot(status, ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(0L))
        }
    }

    @Synchronized fun cancel() {
        // Publish the cancellation before job completion can wake joiners.
        startedNanos?.let { finish(Status.CANCELLED, it) }
        job?.cancel()
    }
}
