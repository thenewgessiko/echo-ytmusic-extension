package dev.brahmkshatriya.echo.extension.streaming

import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** The actual host source index is not exposed to the extension. Sample without reordering. */
internal const val MAX_PROBE_SOURCES = 5

internal fun selectProbeIndices(qualities: List<Int>): List<Int> {
    if (qualities.isEmpty()) return emptyList()
    val indices = linkedSetOf(0)
    qualities.indices.maxByOrNull { qualities[it] }?.let { indices.add(it) }
    qualities.indices.minByOrNull { qualities[it] }?.let { indices.add(it) }
    for (index in qualities.indices) {
        if (indices.size >= MAX_PROBE_SOURCES) break
        indices.add(index)
    }
    return indices.take(MAX_PROBE_SOURCES)
}

/** Group status is for diagnostics only; recovery uses the individual outcomes. */
internal fun aggregateProbeStatuses(totalSources: Int, statuses: List<ValidationStatus>): ValidationStatus {
    if (totalSources <= 0 || statuses.isEmpty()) return ValidationStatus.SKIPPED
    if (statuses.size != totalSources) {
        return if (statuses.all { it == ValidationStatus.OK }) ValidationStatus.PARTIAL else ValidationStatus.MIXED
    }
    return if (statuses.all { it == statuses.first() }) statuses.first() else ValidationStatus.MIXED
}

private val initialRange = Regex("bytes 0-([0-9]+)/([1-9][0-9]*|\\*)", RegexOption.IGNORE_CASE)

/** A 206 for an initial GET must begin at zero; it need not be a one-byte range. */
internal fun isInitialContentRange(value: String?): Boolean {
    val match = initialRange.matchEntire(value?.trim().orEmpty()) ?: return false
    val end = match.groupValues[1].toLongOrNull() ?: return false
    val total = match.groupValues[2]
    return total == "*" || (total.toLongOrNull()?.let { end < it } == true)
}

/** Fixed categories only. Never include a Throwable message or raw destination. */
internal fun transportCategory(error: IOException): String = when (error) {
    is SocketTimeoutException -> "socket_timeout"
    is UnknownHostException -> "dns"
    is SSLException -> "tls"
    is ConnectException -> "connect"
    is ProtocolException -> "protocol"
    is EOFException -> "eof"
    is SocketException -> "socket"
    is InterruptedIOException -> "interrupted_io"
    else -> "other_io"
}

/** Restrict diagnostic redirects to ordinary GET redirects, HTTPS CDN hosts, and safe headers. */
internal fun isSafeCdnDestination(scheme: String, host: String, port: Int, hasUserInfo: Boolean): Boolean =
    scheme == "https" && port == 443 && !hasUserInfo &&
        Regex("(?:[a-z0-9-]+\\.)*googlevideo\\.com").matches(host)

internal fun mayFollowCdnRedirect(code: Int, fromHost: String, toHost: String, explicitHeaders: Set<String>): Boolean =
    code in setOf(301, 302, 303, 307, 308) &&
        (fromHost == toHost || explicitHeaders.all { it in setOf("accept", "accept-encoding", "user-agent") })
