package dev.brahmkshatriya.echo.extension.streaming

import dev.brahmkshatriya.echo.common.models.NetworkRequest
import dev.brahmkshatriya.echo.common.models.Streamable
import dev.brahmkshatriya.echo.extension.YouTubeDiagnostics
import dev.brahmkshatriya.echo.extension.utils.throwIfCancelled
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Bounded parallel probes of candidate sources. Does not change the URLs or the host selection. */
internal class StreamValidator {
    companion object {
        const val PROBE_MS = 1000L
        private val client by lazy {
            OkHttpClient.Builder()
                .callTimeout(PROBE_MS, TimeUnit.MILLISECONDS)
                .connectTimeout(PROBE_MS, TimeUnit.MILLISECONDS)
                .readTimeout(PROBE_MS, TimeUnit.MILLISECONDS)
                .writeTimeout(PROBE_MS, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .build()
        }

    }

    private data class ProbeResult(val status: ValidationStatus, val detail: String, val redirect: HttpUrl? = null)
    private data class ProbeGroup(val status: ValidationStatus, val detail: String, val statuses: Map<Int, ValidationStatus>)

    private fun safeDestination(url: HttpUrl): Boolean = isSafeCdnDestination(
        url.scheme, url.host, url.port, url.username.isNotEmpty() || url.password.isNotEmpty())

    private fun formatKey(candidate: Streamable.Source): SourceFormatKey? {
        val source = candidate as? Streamable.Source.Http ?: return null
        if (source.isVideo || source.isLive || source.decryption != null ||
            source.type != Streamable.SourceType.Progressive || source.request.method != NetworkRequest.Method.GET) return null
        val url = try { Request.Builder().url(source.request.url).build().url }
            catch (_: IllegalArgumentException) { return null }
        if (!safeDestination(url)) return null
        val itag = url.queryParameter("itag")?.toIntOrNull()?.takeIf { it in 1..100000 } ?: return null
        return SourceFormatKey(itag, source.quality, source.title)
    }

    suspend fun validate(media: Streamable.Media, videoId: String, extractor: String,
                         resolutionDeadline: Long): Map<Int, ValidationStatus> {
        throwIfCancelled()
        val result = YouTubeDiagnostics.observe("stream.validation", videoId,
            classify = { value: ProbeGroup -> value.status.name },
            describe = { value: ProbeGroup -> value.detail }) {
            val server = media as? Streamable.Media.Server
            if (server == null || server.merged) ProbeGroup(ValidationStatus.SKIPPED, "unsupported_media", emptyMap())
            else probeCandidates(server, videoId, extractor, selectProbeIndices(server.sources.map { it.quality }),
                "initial_get", resolutionDeadline)
        }
        throwIfCancelled()
        return result.statuses
    }

    /** Re-probe only unique matches of explicitly rejected formats; leave all other indices unchanged. */
    suspend fun repair(original: Streamable.Media, refreshed: Streamable.Media, rejected: Set<Int>,
                       videoId: String, extractor: String, deadline: Long): SourceRepair<Streamable.Media> {
        val before = original as? Streamable.Media.Server
        val after = refreshed as? Streamable.Media.Server
        if (before == null || after == null || before.merged || after.merged)
            return SourceRepair(original, rejected.size, 0)
        val matches = matchRecoveryIndices(before.sources.map(::formatKey), after.sources.map(::formatKey), rejected)
        if (matches.isEmpty()) return SourceRepair(original, rejected.size, 0)
        val result = YouTubeDiagnostics.observe("stream.recovery.verify", videoId,
            classify = { value: ProbeGroup -> aggregateProbeStatuses(matches.size, value.statuses.values.toList()).name },
            describe = { value: ProbeGroup -> value.detail + " | targetMap=" + matches.entries.joinToString(",") { "${it.key}:${it.value}" } }) {
            val ordered = prioritizeProbeIndices(matches.keys.toList(), before.sources.map { it.quality })
                .mapNotNull { matches[it] }
            probeCandidates(after, videoId, extractor, ordered, "refresh_get",
                deadline - RETURN_RESERVE_MS * 1_000_000L, ordered.firstOrNull())
        }
        throwIfCancelled()
        val count = matches.values.count { result.statuses[it] == ValidationStatus.OK }
        val merged = mergeConfirmedSources(before.sources, after.sources, matches, result.statuses)
        return SourceRepair(before.copy(sources = merged), rejected.size, count)
    }

    private suspend fun probeCandidates(server: Streamable.Media.Server, videoId: String, extractor: String,
                                        indices: List<Int>, profile: String, phaseDeadline: Long,
                                        priorityIndex: Int? = null): ProbeGroup = coroutineScope {
        val qualities = server.sources.map { it.quality }
        val ordered = if (profile == "refresh_get") indices.distinct() else prioritizeProbeIndices(indices, qualities)
        val deadline = minOf(phaseDeadline, deadlineAfterMs(System.nanoTime(), PROBE_MS))
        suspend fun runProbe(index: Int): ProbeResult = YouTubeDiagnostics.observe("stream.probe", videoId,
            classify = { value: ProbeResult -> value.status.name },
            describe = { value: ProbeResult -> value.detail }) {
            probe(server.sources[index], extractor, index, deadline, videoId, profile)
        }
        val collected = if (profile == "refresh_get") {
            collectRecoveryProbes(ordered, deadline, priorityIndex, { it.status == ValidationStatus.OK }, ::runProbe)
        } else {
            val results = ordered.map { index -> async { index to runProbe(index) } }.awaitAll().toMap()
            CollectedProbes(results, "complete")
        }
        throwIfCancelled()
        val statuses = collected.results.mapValues { it.value.status }
        val inventory = qualities.take(12).mapIndexed { i, q -> "$i:$q" }.joinToString(",")
        val outcomes = ordered.joinToString(",") { i -> "$i:${statuses[i]?.name ?: "NOT_COMPLETED"}" }
        ProbeGroup(aggregateProbeStatuses(server.sources.size, statuses.values.toList()),
            "extractor=$extractor | profile=$profile | sourceCount=${server.sources.size} sampled=${ordered.size}" +
                " | qualities(index:kbps)=$inventory | outcomes=$outcomes" +
                " | completed=${statuses.size} | coverageComplete=${statuses.size == server.sources.size}" +
                " | stop=${collected.stop}" + (priorityIndex?.let { " | priorityIndex=$it" } ?: ""), statuses)
    }

    private suspend fun probe(candidate: Streamable.Source, extractor: String, index: Int, deadline: Long,
                              videoId: String, profile: String): ProbeResult {
        val source = candidate as? Streamable.Source.Http
        if (source == null || source.isVideo || source.isLive ||
            source.decryption != null || source.type != Streamable.SourceType.Progressive ||
            source.request.method != NetworkRequest.Method.GET) {
            return ProbeResult(ValidationStatus.SKIPPED, "index=$index | unsupported_source")
        }
        val builder = try { Request.Builder().url(source.request.url) }
            catch (_: IllegalArgumentException) { return ProbeResult(ValidationStatus.SKIPPED, "index=$index | invalid_url") }
        val base = builder.build().url
        if (!safeDestination(base)) {
            return ProbeResult(ValidationStatus.SKIPPED, "index=$index | unsupported_host")
        }
        val headerNames = source.request.headers.keys.map { it.lowercase(Locale.ROOT) }.toSet()
        if ("range" in headerNames || "host" in headerNames) {
            return ProbeResult(ValidationStatus.SKIPPED, "index=$index | custom_range_or_host")
        }
        val expiry = base.queryParameter("expire")?.toLongOrNull()?.takeIf { it in 1..4102444800L }
        val expirySeconds = expiry?.minus(System.currentTimeMillis() / 1000L)
        val itag = base.queryParameter("itag")?.toIntOrNull()?.takeIf { it in 1..100000 }
        val codec = when {
            source.title?.contains("opus", true) == true -> "opus"
            source.title?.contains("m4a", true) == true || source.title?.contains("aac", true) == true -> "aac"
            else -> "unknown"
        }
        // No raw URL, token, IP, cookie, header value or response body in diagnostics.
        val detail = "extractor=$extractor | index=$index | profile=$profile | source=${YouTubeDiagnostics.streamFingerprint(source.request.url)}" +
            " | itag=${itag ?: "unknown"} codec=$codec kbps=${source.quality}" +
            " | cdn=${base.host} expiryRemainingSec=${expirySeconds ?: "unknown"}" +
            " | signaturePresent=${listOf("sig", "signature", "lsig").any { base.queryParameter(it) != null }}" +
            " nPresent=${base.queryParameter("n") != null} potPresent=${base.queryParameter("pot") != null}" +
            " urlRangePresent=${base.queryParameter("range") != null}" +
            " | explicitUA=${"user-agent" in headerNames} explicitReferer=${"referer" in headerNames}" +
            " explicitOrigin=${"origin" in headerNames} explicitAuth=${"authorization" in headerNames}" +
            " explicitCookie=${"cookie" in headerNames}"
        val request = try {
            source.request.headers.forEach { (name, value) -> builder.header(name, value) }
            // Match an initial open-ended GET more closely; do not inject a Range header.
            if ("accept-encoding" !in headerNames) builder.header("Accept-Encoding", "identity")
            builder.get().build()
        } catch (_: IllegalArgumentException) {
            return ProbeResult(ValidationStatus.SKIPPED, "$detail | invalid_headers")
        }
        // A local timeout is inconclusive; parent cancellation is never swallowed.
        val remainingMs = (deadline - System.nanoTime()) / 1_000_000L
        if (remainingMs <= 0) return ProbeResult(ValidationStatus.TIMEOUT, "$detail | budget_exhausted")
        return withTimeoutOrNull(remainingMs) {
            val first = execute(request, detail, headerNames)
            val target = first.redirect
            if (first.status != ValidationStatus.REDIRECT || target == null || target == request.url) first
            else YouTubeDiagnostics.observe("stream.redirect", videoId,
                classify = { value: ProbeResult -> value.status.name },
                describe = { value: ProbeResult -> value.detail }) {
                // One ordinary redirect only; never modify a signed URL or forward unknown headers cross-host.
                val redirected = request.newBuilder().url(target).build()
                execute(redirected, "$detail | redirectFollowed=true | redirectDestination=${target.host}", headerNames)
            }
        } ?: ProbeResult(ValidationStatus.TIMEOUT, "$detail | probe_timeout")
    }

    private suspend fun execute(request: Request, detail: String, explicitHeaders: Set<String>): ProbeResult =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resume(ProbeResult(
                        if (e is InterruptedIOException) ValidationStatus.TIMEOUT else ValidationStatus.IO,
                        "$detail | transport_failure=${transportCategory(e)}"))
                }
                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use { r ->
                            try {
                                if (!continuation.isActive) return
                                val mime = r.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
                                val type = when {
                                    mime == null -> "unknown"
                                    mime.startsWith("audio/") -> "audio"
                                    mime.startsWith("video/") -> "video"
                                    mime == "application/octet-stream" -> "binary"
                                    mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") -> "text"
                                    else -> "other"
                                }
                                val rangeValid = isInitialContentRange(r.header("Content-Range"))
                                val status = when (r.code) {
                                    403 -> ValidationStatus.HTTP_403
                                    429 -> ValidationStatus.HTTP_429
                                    in 300..399 -> ValidationStatus.REDIRECT
                                    200, 206 -> {
                                        if (type == "text" || (r.code == 206 && !rangeValid)) ValidationStatus.INVALID_RESPONSE
                                        else if ((r.body?.byteStream()?.read() ?: -1) >= 0) ValidationStatus.OK
                                        else ValidationStatus.INVALID_RESPONSE
                                    }
                                    else -> ValidationStatus.HTTP_OTHER
                                }
                                val destination = if (status == ValidationStatus.REDIRECT)
                                    r.header("Location")?.let { r.request.url.resolve(it) }?.takeIf(::safeDestination) else null
                                val follow = destination?.takeIf {
                                    mayFollowCdnRedirect(r.code, r.request.url.host, it.host, explicitHeaders)
                                }
                                val redirectHost = if (status == ValidationStatus.REDIRECT) destination?.host ?: "unreported" else "none"
                                ProbeResult(status, "$detail | http=${r.code} contentType=$type rangeValid=$rangeValid" +
                                    " protocol=${r.protocol} redirectHost=$redirectHost", follow)
                            } finally {
                                // Stop immediately, even for an open-ended 206; never drain the body.
                                call.cancel()
                            }
                        }
                    } catch (e: IOException) {
                        ProbeResult(if (e is InterruptedIOException) ValidationStatus.TIMEOUT else ValidationStatus.IO,
                            "$detail | response_read_failure=${transportCategory(e)}")
                    } catch (_: RuntimeException) {
                        ProbeResult(ValidationStatus.IO, "$detail | response_failure")
                    }
                    if (continuation.isActive) continuation.resume(result)
                }
            })
        }
}
