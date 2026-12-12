package dev.brahmkshatriya.echo.extension.streaming

import dev.brahmkshatriya.echo.extension.utils.throwIfCancelled

internal enum class ValidationStatus {
    OK, HTTP_403, HTTP_429, REDIRECT, HTTP_OTHER, INVALID_RESPONSE, TIMEOUT, IO, SKIPPED, MIXED, PARTIAL
}

/** A stable format identity: never infer a match from the source index or bitrate alone. */
internal data class SourceFormatKey(val itag: Int, val quality: Int, val title: String?)

internal data class SourceRepair<T : Any>(val value: T, val requested: Int, val repaired: Int) {
    val outcome: String get() = when {
        repaired <= 0 -> "FAILED"
        repaired == requested -> "OK"
        else -> "PARTIAL"
    }
}

/** Map original indices to unique refreshed indices of exactly the same format. */
internal fun matchRecoveryIndices(
    original: List<SourceFormatKey?>,
    refreshed: List<SourceFormatKey?>,
    rejected: Set<Int>
): Map<Int, Int> = buildMap {
    for (index in rejected.sorted()) {
        val key = original.getOrNull(index) ?: continue
        if (original.count { it == key } != 1) continue
        val matches = refreshed.indices.filter { refreshed[it] == key }
        if (matches.size == 1) put(index, matches.single())
    }
}

/** Keep every original source and index except a rejected source with a confirmed replacement. */
internal fun <T> mergeConfirmedSources(
    original: List<T>, refreshed: List<T>, matches: Map<Int, Int>, statuses: Map<Int, ValidationStatus>
): List<T> = original.mapIndexed { index, value ->
    val next = matches[index]
    if (next != null && statuses[next] == ValidationStatus.OK) refreshed.getOrNull(next) ?: value else value
}

/** One ordinary refresh on an explicit 403; never retry due solely to redirect, timeout, or I/O.
 * Failed/incomplete recovery is fail-open: keep the original unresolved sources for the host's normal handling.
 */
internal suspend fun <T : Any> validateAndRecover(
    initial: T,
    validationEnabled: Boolean,
    recoveryEnabled: Boolean,
    probe: suspend (T) -> Map<Int, ValidationStatus>,
    extractAgain: suspend () -> T?,
    repair: suspend (T, T, Set<Int>) -> SourceRepair<T>,
    recoveryWindow: suspend (suspend () -> SourceRepair<T>) -> SourceRepair<T>?
): T {
    throwIfCancelled()
    if (!validationEnabled) return initial
    val statuses = probe(initial)
    throwIfCancelled()
    val rejected = statuses.filterValues { it == ValidationStatus.HTTP_403 }.keys.toSet()
    if (!recoveryEnabled || rejected.isEmpty()) return initial
    val result = recoveryWindow {
        throwIfCancelled()
        val next = extractAgain() ?: return@recoveryWindow SourceRepair(initial, rejected.size, 0)
        throwIfCancelled()
        val repaired = repair(initial, next, rejected)
        throwIfCancelled()
        repaired
    }
    throwIfCancelled()
    return if (result != null && result.repaired > 0) result.value else initial
}
