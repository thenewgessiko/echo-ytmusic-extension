package dev.brahmkshatriya.echo.extension.utils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Preserve cancellation even when an extractor wraps it in an ordinary exception. */
internal fun cancellationCause(error: Throwable?): CancellationException? {
    var cause = error
    repeat(16) {
        val current = cause ?: return null
        if (current is CancellationException) return current
        cause = current.cause
        if (cause === current) return null
    }
    return null
}

internal suspend fun throwIfCancelled(error: Throwable? = null) {
    cancellationCause(error)?.let { throw it }
    currentCoroutineContext().ensureActive()
}

/** Like runCatching for ordinary failures, but never returns cancellation as a Result. */
internal suspend fun <T> streamResult(block: suspend () -> T): Result<T> {
    throwIfCancelled()
    return try {
        val value = block()
        throwIfCancelled()
        Result.success(value)
    } catch (error: Throwable) {
        throwIfCancelled(error)
        Result.failure(error)
    }
}
