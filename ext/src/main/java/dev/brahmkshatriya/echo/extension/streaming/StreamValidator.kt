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
        const val RECOVERY_MS = 3500L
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
        private val allowedHost = Regex("(?:[a-z0-9-]+\\.)*googlevideo\\.com")
    }

    private data class ProbeResult(val status: ValidationStatus, val detail: String)

    suspend fun validate(media: Streamable.Media, videoId: String, extractor: String): ValidationStatus {
        throwIfCancelled()
        val result = YouTubeDiagnostics.observe("stream.validation", videoId,
            classify = { value: ProbeResult -> value.status.name },
            describe = { value: ProbeResult -> value.detail }) {
            probeCandidates(media, videoId, extractor)
        }
        throwIfCancelled()
        return result.status
    }

    private suspend fun probeCandidates(media: Streamable.Media, videoId: String, extractor: String): ProbeResult = coroutineScope {
        val server = media as? Streamable.Media.Server
            ?: return@coroutineScope ProbeResult(ValidationStatus.SKIPPED, "unsupported_media")
        if (server.merged) return@coroutineScope ProbeResult(ValidationStatus.SKIPPED, "merged_sources")
        val qualities = server.sources.map { it.quality }
        val indices = selectProbeIndices(qualities)
        val deadline = System.nanoTime() + PROBE_MS * 1_000_000L
        val results = indices.map { index ->
            async {
                YouTubeDiagnostics.observe("stream.probe", videoId,
                    classify = { value: ProbeResult -> value.status.name },
                    describe = { value: ProbeResult -> value.detail }) {
                    probe(server.sources[index], extractor, index, deadline)
                }
            }
        }.awaitAll()
        throwIfCancelled()
        val statuses = results.map { it.status }
        val inventory = qualities.take(12).mapIndexed { i, q -> "$i:$q" }.joinToString(",")
        val outcomes = indices.zip(statuses).joinToString(",") { (i, status) -> "$i:${status.name}" }
        ProbeResult(aggregateProbeStatuses(server.sources.size, statuses),
            "extractor=$extractor | profile=initial_get | sourceCount=${server.sources.size} sampled=${indices.size}" +
                " | qualities(index:kbps)=$inventory | outcomes=$outcomes" +
                " | coverageComplete=${indices.size == server.sources.size}")
    }

    private suspend fun probe(candidate: Streamable.Source, extractor: String, index: Int, deadline: Long): ProbeResult {
        val source = candidate as? Streamable.Source.Http
        if (source == null || source.isVideo || source.isLive ||
            source.decryption != null || source.type != Streamable.SourceType.Progressive ||
            source.request.method != NetworkRequest.Method.GET) {
            return ProbeResult(ValidationStatus.SKIPPED, "index=$index | unsupported_source")
        }
        val builder = try { Request.Builder().url(source.request.url) }
            catch (_: IllegalArgumentException) { return ProbeResult(ValidationStatus.SKIPPED, "index=$index | invalid_url") }
        val base = builder.build().url
        if (!base.isHttps || !allowedHost.matches(base.host) || base.port != 443 ||
            base.username.isNotEmpty() || base.password.isNotEmpty()) {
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
        val detail = "extractor=$extractor | index=$index | profile=initial_get | source=${YouTubeDiagnostics.streamFingerprint(source.request.url)}" +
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
        return withTimeoutOrNull(remainingMs) { execute(request, detail) }
            ?: ProbeResult(ValidationStatus.TIMEOUT, "$detail | probe_timeout")
    }

    private suspend fun execute(request: Request, detail: String): ProbeResult =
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
                                val redirectHost = if (r.code in 300..399) {
                                    r.header("Location")?.let { r.request.url.resolve(it) }
                                        ?.takeIf { it.isHttps && allowedHost.matches(it.host) && it.port == 443 &&
                                            it.username.isEmpty() && it.password.isEmpty() }?.host ?: "unreported"
                                } else "none"
                                ProbeResult(status, "$detail | http=${r.code} contentType=$type rangeValid=$rangeValid" +
                                    " protocol=${r.protocol} redirectHost=$redirectHost")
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
