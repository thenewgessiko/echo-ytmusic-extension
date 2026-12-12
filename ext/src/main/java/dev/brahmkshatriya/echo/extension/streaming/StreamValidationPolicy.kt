package dev.brahmkshatriya.echo.extension.streaming

import dev.brahmkshatriya.echo.extension.utils.throwIfCancelled

internal enum class ValidationStatus {
    OK, HTTP_403, HTTP_429, REDIRECT, HTTP_OTHER, INVALID_RESPONSE, TIMEOUT, IO, SKIPPED, MIXED, PARTIAL
}

/** A single ordinary refresh, only on an observed 403. No recursive retry. */
internal suspend fun <T : Any> validateAndRecover(
    initial: T,
    validationEnabled: Boolean,
    recoveryEnabled: Boolean,
    probe: suspend (T) -> ValidationStatus,
    extractAgain: suspend () -> T?,
    recoveryWindow: suspend (suspend () -> T?) -> T?
): T {
    throwIfCancelled()
    if (!validationEnabled) return initial
    val first = probe(initial)
    throwIfCancelled()
    // Observation-only mode and ambiguous probe results preserve normal playback behavior.
    if (first != ValidationStatus.HTTP_403 || !recoveryEnabled) return initial
    val refreshed = recoveryWindow {
        throwIfCancelled()
        val next = extractAgain() ?: return@recoveryWindow null
        throwIfCancelled()
        val result = probe(next)
        throwIfCancelled()
        if (result == ValidationStatus.OK) next else null
    }
    throwIfCancelled()
    return refreshed ?: throw IllegalStateException("Audio source validation: HTTP 403; ordinary refresh not confirmed")
}
