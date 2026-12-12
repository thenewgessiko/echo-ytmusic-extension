package dev.brahmkshatriya.echo.extension

import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.Locale

/** Session-only, bounded, privacy-safe diagnostics. Never retains raw errors or URLs. */
internal object YouTubeDiagnostics {
    private const val VERSION = "v1.0.0-dev.10"
    private const val LIMIT = 200
    private const val TRACK_LIMIT = 256
    @Volatile private var enabled = false
    private var generation = 0L
    private var streamSalt = java.util.UUID.randomUUID().toString()
    private var start = System.nanoTime()
    private var startEpochMs = System.currentTimeMillis()
    private var querySequence = 0
    private val queries = LinkedHashMap<String, Int>()
    private var active = 0
    private var peak = 0
    private var sequence = 0
    private var recoveries = 0
    private var signals = 0
    private val counters = linkedMapOf<String, Long>()
    private val events = ArrayDeque<String>()
    private val tracks = LinkedHashMap<String, Int>()
    private val failed = mutableSetOf<Int>()

    @Synchronized fun configure(value: Boolean) {
        if (value == enabled) return
        enabled = value
        generation++
        streamSalt = java.util.UUID.randomUUID().toString()
        start = System.nanoTime()
        startEpochMs = System.currentTimeMillis()
        querySequence = 0; queries.clear()
        active = 0; peak = 0; sequence = 0; recoveries = 0; signals = 0
        counters.clear(); events.clear(); tracks.clear(); failed.clear()
    }
    private fun elapsed() = (System.nanoTime() - start) / 1_000_000_000L
    private fun count(key: String) { counters[key] = (counters[key] ?: 0L) + 1L }
    private fun event(line: String) {
        if (events.size == LIMIT) events.removeFirst()
        events.addLast("+${elapsed()}s $line | epochMs=${System.currentTimeMillis()}")
    }
    private fun track(id: String?): Int? {
        if (id.isNullOrBlank()) return null
        tracks[id]?.let { return it }
        if (tracks.size == TRACK_LIMIT) {
            val entry = tracks.entries.first()
            failed.remove(entry.value)
            tracks.remove(entry.key)
        }
        return (++sequence).also { tracks[id] = it }
    }
    private fun queryRef(query: String?): Int? {
        if (query == null) return null
        queries[query]?.let { return it }
        if (queries.size == TRACK_LIMIT) queries.remove(queries.entries.first().key)
        return (++querySequence).also { queries[query] = it }
    }
    private data class Observation(val generation: Long, val stage: String, val track: Int?, val query: Int?, val started: Long)
    @Synchronized private fun begin(stage: String, id: String?, query: String?): Observation? {
        if (!enabled) return null
        active++
        peak = maxOf(peak, active)
        count("$stage.started")
        return Observation(generation, stage, track(id), queryRef(query), System.nanoTime())
    }
    @Synchronized private fun finish(o: Observation, outcome: String, detail: String = "") {
        if (!enabled || generation != o.generation) return
        active = (active - 1).coerceAtLeast(0)
        count("${o.stage}.$outcome")
        val suffix = o.track?.let { " | track#$it" }.orEmpty() + o.query?.let { " | query#$it" }.orEmpty()
        val ms = (System.nanoTime() - o.started) / 1_000_000L
        event("[$outcome] ${o.stage}$suffix | ${ms}ms" + if (detail.isEmpty()) "" else " | $detail")
        val n = o.track ?: return
        if (o.stage == "stream.resolve" && tracks.containsValue(n)) {
            if (outcome == "OK" && failed.remove(n)) {
                recoveries++
                event("[RECOVERED] stream.resolve | track#$n")
            } else if (outcome.startsWith("ERROR")) failed.add(n)
        }
    }
    suspend fun <T> observe(stage: String, id: String? = null, classify: (T) -> String = { "OK" }, searchQuery: String? = null, describe: (T) -> String = { "" }, block: suspend () -> T): T {
        val o = begin(stage, id, searchQuery) ?: return block()
        return try {
            val value = block()
            finish(o, classify(value), describe(value))
            value
        } catch (e: CancellationException) {
            finish(o, errorType(e)); throw e
        } catch (e: Throwable) {
            finish(o, errorType(e)); throw e
        }
    }
    private val statusPattern = Regex("""(?i)(?:HTTP(?: status)?|response code|status(?: code)?)\s*[:=]?\s*([45]\d\d)\b""")
    private val standaloneStatus = Regex("""\b(401|403|404|408|429|500|502|503|504)\b""")
    fun reasonType(reason: String?): String {
        val message = reason.orEmpty()
        val status = statusPattern.find(message)?.groupValues?.get(1)
            ?: standaloneStatus.matchEntire(message.trim())?.groupValues?.get(1)
        if (status != null) return "ERROR HTTP $status"
        val lower = message.lowercase(Locale.ROOT)
        return when {
            "timeout" in lower || "timed out" in lower -> "ERROR TIMEOUT"
            "restricted" in lower || "geo-blocked" in lower || "age-gated" in lower -> "ERROR RESTRICTED"
            "unavailable" in lower -> "ERROR UNAVAILABLE"
            "no audio" in lower || "no valid streams" in lower -> "ERROR EMPTY"
            else -> "ERROR EXTRACTOR"
        }
    }
    fun errorType(error: Throwable): String {
        val cancellation = dev.brahmkshatriya.echo.extension.utils.cancellationCause(error)
        if (cancellation is TimeoutCancellationException) return "TIMEOUT_CANCELLED"
        if (cancellation != null) return "CANCELLED"
        var e: Throwable? = error
        var fallback = "ERROR EXTRACTOR"
        repeat(8) {
            val item = e ?: return fallback
            if (item is TimeoutCancellationException) return "TIMEOUT_CANCELLED"
            if (item is CancellationException) return "CANCELLED"
            if (item is ResponseException) return "ERROR HTTP ${item.response.status.value}"
            if (item is SocketTimeoutException) fallback = "ERROR TIMEOUT"
            else if (item is IOException && fallback == "ERROR EXTRACTOR") fallback = "ERROR IO"
            val reason = reasonType(item.message)
            if (reason.startsWith("ERROR HTTP")) return reason
            if (reason != "ERROR EXTRACTOR") fallback = reason
            e = item.cause
        }
        return fallback
    }
    @Synchronized fun searchCacheMetric(outcome: String) {
        if (!enabled) return
        // Fixed vocabulary only; never log cache keys or credentials.
        if (outcome !in setOf("HIT", "MISS", "JOIN", "STORED", "EXPIRED", "EVICTED",
                "OVERSIZE", "BYPASS", "RESET", "LAST_WAITER_CANCELLED")) return
        count("search.cache.$outcome")
    }
    @Synchronized fun streamFingerprint(url: String): String {
        if (!enabled) return "n/a"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest((streamSalt + url).toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
    }
    @Synchronized fun httpStatus(status: Int) {
        if (!enabled) return
        count("newpipe.http.total")
        count("newpipe.http.$status")
        if (status >= 400) event("[HTTP $status] NewPipe downloader")
    }
    @Synchronized fun noteFailure(stage: String, error: Throwable?, id: String? = null) {
        if (!enabled || error == null) return
        val outcome = errorType(error)
        count("$stage.$outcome")
        event("[$outcome] $stage" + track(id)?.let { " | track#$it" }.orEmpty())
    }
    @Synchronized fun playbackSignal(id: String, playing: Boolean) {
        if (!enabled) return
        val n = tracks[id] ?: return
        if (playing) signals++
        count(if (playing) "player.playing" else "player.notPlaying")
        event("[${if (playing) "PLAYING" else "NOT_PLAYING"}] player.signal | track#$n")
    }
    @Synchronized fun report(signedIn: Boolean, locale: Locale,
        warmup: dev.brahmkshatriya.echo.extension.utils.StartupWarmup.Snapshot =
            dev.brahmkshatriya.echo.extension.utils.StartupWarmup.Snapshot(),
        validationEnabled: Boolean = true,
        recoveryEnabled: Boolean = true,
        audioPreference: dev.brahmkshatriya.echo.extension.streaming.AudioSourcePreference =
            dev.brahmkshatriya.echo.extension.streaming.AudioSourcePreference.from(null, null)
    ): String = buildString {
        if (!enabled) return@buildString
        appendLine("YouTube Music Diagnostic Report")
        appendLine("Version: $VERSION")
        appendLine("Diagnostics schema: 10")
        appendLine("Session start epoch ms: $startEpochMs")
        appendLine("Session seconds: ${elapsed()}")
        appendLine("Locale: ${locale.toLanguageTag()}")
        appendLine("Session: ${if (signedIn) "signed in" else "guest"}")
        appendLine("Diagnostic Mode: enabled")
        appendLine("Single Quality Preference: ${if (audioPreference.single) "enabled" else "disabled"}")
        appendLine("Selected audio ITAG: ${audioPreference.itag} (ignored in all-source or video-preferred mode)")
        appendLine("Audio source selections: ${counters["stream.sourceSelection.OK"] ?: 0}")
        appendLine("Audio source selections unavailable: ${counters["stream.sourceSelection.UNAVAILABLE"] ?: 0}")
        appendLine("Smart Stream Validation: ${if (validationEnabled) "enabled" else "disabled"}")
        appendLine("Smart Stream Recovery: ${if (!validationEnabled) "inactive (validation disabled)" else if (recoveryEnabled) "enabled" else "disabled"}")
        appendLine("Stream validation policy: up to 5 source indices (first/highest/lowest, then fill; priority scheduling); initial GET without injected Range; 1000ms shared probe budget; one safe HTTPS CDN redirect; 5900ms soft resolution target; 3500ms maximum recovery window; 250ms reserved for verification; up to 3 concurrent recovery probes; 100ms grace after priority confirmation")
        appendLine("Stream validation requests: ${counters["stream.validation.started"] ?: 0}")
        appendLine("Stream validation successes: ${counters["stream.validation.OK"] ?: 0}")
        appendLine("Stream validation HTTP 403: ${counters["stream.validation.HTTP_403"] ?: 0}")
        appendLine("Stream validation mixed outcomes: ${counters["stream.validation.MIXED"] ?: 0}")
        appendLine("Stream validation partial coverage: ${counters["stream.validation.PARTIAL"] ?: 0}")
        appendLine("Stream candidate probes: ${counters["stream.probe.started"] ?: 0}")
        appendLine("Stream candidate successes: ${counters["stream.probe.OK"] ?: 0}")
        appendLine("Stream candidate HTTP 403: ${counters["stream.probe.HTTP_403"] ?: 0}")
        appendLine("Stream candidate HTTP 429: ${counters["stream.probe.HTTP_429"] ?: 0}")
        appendLine("Stream candidate timeouts: ${counters["stream.probe.TIMEOUT"] ?: 0}")
        appendLine("Stream candidate I/O: ${counters["stream.probe.IO"] ?: 0}")
        appendLine("Stream candidate redirects: ${counters["stream.probe.REDIRECT"] ?: 0}")
        appendLine("Stream candidate skipped: ${counters["stream.probe.SKIPPED"] ?: 0}")
        appendLine("Stream candidate cancellations: ${(counters["stream.probe.CANCELLED"] ?: 0) + (counters["stream.probe.TIMEOUT_CANCELLED"] ?: 0)}")
        appendLine("Stream validation HTTP 429: ${counters["stream.validation.HTTP_429"] ?: 0}")
        appendLine("Stream validation timeouts: ${counters["stream.validation.TIMEOUT"] ?: 0}")
        appendLine("Stream validation cancellations: ${(counters["stream.validation.CANCELLED"] ?: 0) + (counters["stream.validation.TIMEOUT_CANCELLED"] ?: 0)}")
        appendLine("Stream recovery attempts: ${counters["stream.recovery.started"] ?: 0}")
        appendLine("Stream recovery successes: ${counters["stream.recovery.OK"] ?: 0}")
        appendLine("Stream recovery partial repairs: ${counters["stream.recovery.PARTIAL"] ?: 0}")
        appendLine("Stream recovery budget skips: ${counters["stream.recovery.BUDGET_SKIPPED"] ?: 0}")
        appendLine("Stream redirect follow attempts: ${counters["stream.redirect.started"] ?: 0}")
        appendLine("Stream redirect follow successes: ${counters["stream.redirect.OK"] ?: 0}")
        appendLine("Stream redirect follow HTTP 403: ${counters["stream.redirect.HTTP_403"] ?: 0}")
        appendLine("Stream recovery verification groups: ${counters["stream.recovery.verify.started"] ?: 0}")
        appendLine("Stream recovery unsuccessful or unconfirmed: ${counters["stream.recovery.FAILED"] ?: 0}")
        appendLine("Stream recovery cancellations: ${(counters["stream.recovery.CANCELLED"] ?: 0) + (counters["stream.recovery.TIMEOUT_CANCELLED"] ?: 0)}")
        appendLine("Smart Cancellation Handling: enabled")
        appendLine("Smart Startup Warmup: ${warmup.status.name}")
        appendLine("Startup warmup duration ms: ${warmup.durationMs?.toString() ?: "n/a"}")
        appendLine("Startup warmup policy: local initialization only; no prefetch")
        appendLine("Smart Search Cache: enabled")
        appendLine("Search cache policy: 64 entries / 1200 items / 32 shared flights; TTL 90s / empty 10s")
        appendLine("Search cache hits: ${counters["search.cache.HIT"] ?: 0}")
        appendLine("Search cache misses: ${counters["search.cache.MISS"] ?: 0}")
        appendLine("Search shared request joins: ${counters["search.cache.JOIN"] ?: 0}")
        appendLine("Search cache stores: ${counters["search.cache.STORED"] ?: 0}")
        appendLine("Search cache expired entries: ${counters["search.cache.EXPIRED"] ?: 0}")
        appendLine("Search cache evictions: ${counters["search.cache.EVICTED"] ?: 0}")
        appendLine("Search cache scope resets: ${counters["search.cache.RESET"] ?: 0}")
        appendLine("Search cache last-consumer cancellations: ${counters["search.cache.LAST_WAITER_CANCELLED"] ?: 0}")
        appendLine("Search cache bypasses: ${counters["search.cache.BYPASS"] ?: 0}")
        appendLine("Search cache oversize responses: ${counters["search.cache.OVERSIZE"] ?: 0}")
        appendLine("Track references assigned: $sequence")
        appendLine("Search references assigned: $querySequence")
        fun searchTotal(prefix: String, outcome: String): Long = counters.entries
            .filter { it.key.startsWith(prefix) && it.key.endsWith(".$outcome") }.sumOf { it.value }
        appendLine("Search endpoint calls: ${searchTotal("search.api.", "started")}")
        appendLine("Search endpoint successes: ${searchTotal("search.api.", "OK")}")
        appendLine("Search endpoint empty results: ${searchTotal("search.api.", "EMPTY")}")
        appendLine("Search endpoint timeout cancellations: ${searchTotal("search.api.", "TIMEOUT_CANCELLED")}")
        appendLine("Search endpoint other cancellations: ${searchTotal("search.api.", "CANCELLED")}")
        appendLine("Search endpoint errors: ${counters.entries.filter { it.key.startsWith("search.api.") && ".ERROR" in it.key }.sumOf { it.value }}")
        appendLine("Metadata track requests: ${counters["metadata.track.started"] ?: 0}")
        appendLine("Stream resolution requests: ${counters["stream.resolve.started"] ?: 0}")
        appendLine("Stream resolution successes: ${counters["stream.resolve.OK"] ?: 0}")
        appendLine("Stream resolution cancellations: ${counters["stream.resolve.CANCELLED"] ?: 0}")
        appendLine("Stream resolution timeout cancellations: ${counters["stream.resolve.TIMEOUT_CANCELLED"] ?: 0}")
        appendLine("Stream resolution errors: ${counters.entries.filter { it.key.startsWith("stream.resolve.ERROR") }.sumOf { it.value }}")
        appendLine("Stream resolution recoveries: $recoveries")
        appendLine("Playing signals: $signals")
        appendLine("Active observations: $active")
        appendLine("Peak active observations: $peak")
        appendLine("NewPipe HTTP 403 responses: ${counters["newpipe.http.403"] ?: 0}")
        appendLine("NewPipe HTTP 429 responses: ${counters["newpipe.http.429"] ?: 0}")
        appendLine("Operation counters:")
        counters.toSortedMap().forEach { (key, value) -> appendLine("$key: $value") }
        appendLine("Recent events (${events.size}/$LIMIT):")
        events.forEach { appendLine(it) }
        appendLine("Source preference applies before validation and to refreshed extraction. All mode returns all extracted audio sources; single mode returns only the selected ITAG or reports unavailable. Video preference takes precedence. Selection events include extracted/returned counts; they do not prove actual player playback.")
        appendLine("Player HTTP responses are not directly observable.")
        appendLine("A successful candidate probe means one byte was readable with an initial GET at that moment; it does not guarantee playback. The client may buffer additional bytes before cancellation.")
        appendLine("Up to five source indices are sampled without reordering; the actual player index is unknown. Group OK requires full coverage and all probes OK. PARTIAL means all sampled probes OK but incomplete coverage. MIXED may contain individual HTTP 403 outcomes.")
        appendLine("URL fingerprints are salted per diagnostics session; presence flags do not prove signature validity or explain HTTP 403.")
        appendLine("Validation uses a separate HTTP client; explicit source headers are preserved, but player defaults, cache positions, ranges, protocol and timing may differ. At most one ordinary HTTPS googlevideo.com redirect is followed within the same probe budget; unknown or sensitive explicit headers are never forwarded cross-host. Transport categories never contain exception messages.")
        appendLine("Recovery is eligible on any observed candidate HTTP 403, including mixed or incomplete groups. 429, redirect, timeout and other results alone do not trigger recovery.")
        appendLine("Recovery is one ordinary re-extraction by the same extractor, constrained by a soft resolution target measured from resolver entry. Only uniquely matching formats (itag, quality, title) with a successful fresh probe replace their original indices. Verification retains completed results at its own cutoff and may stop pending probes after priority confirmation. NOT_COMPLETED and intentional probe cancellation do not prove failure. All other sources stay unchanged; no additional player retries. Caller cancellation still propagates. Deadlines are cooperative and do not guarantee the host budget.")
        appendLine("A resolution recovery is not proof of playback recovery.")
        appendLine("Playback signals depend on host tracker callbacks.")
        appendLine("Nested operation counters may overlap; feed creation is not page retrieval.")
        appendLine("Track and query references are session-local and bounded; no raw identifiers or search text in report.")
        appendLine("Search endpoint timing includes API response and parsing; tab timing includes conversion and aggregation.")
        appendLine("TIMEOUT_CANCELLED does not identify which layer initiated the timeout.")
        appendLine("CANCELLED does not identify whether the user, host or another caller initiated cancellation.")
        appendLine("Search API counters describe actual remote calls, not cached results or shared consumers.")
        appendLine("A cancelled consumer may leave a shared call running for other consumers.")
        appendLine("Cache counters are session-local; completed cache entries may predate diagnostics activation.")
        appendLine("Startup warmup state is per component instance; duration includes scheduling and is not measured playback savings.")
    }
}
