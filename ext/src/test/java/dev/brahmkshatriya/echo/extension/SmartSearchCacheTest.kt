package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.search.SmartSearchCache
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SmartSearchCacheTest {
    @Test fun hitExpiryAndLru() = runBlocking {
        var clock = 0L
        var calls = 0
        val metrics = mutableListOf<String>()
        val cache = SmartSearchCache<String, List<Int>>({ null }, { it.size }, { metrics.add(it) }, { clock },
            ttlMs = 100, emptyTtlMs = 10, maxEntries = 2, maxItems = 3)
        suspend fun get(k: String, data: List<Int>) = cache.get(k) { calls++; data }
        assertEquals(listOf(1), get("a", listOf(1)))
        assertEquals(listOf(1), get("a", listOf(9)))
        assertEquals(1, calls)
        get("empty", emptyList())
        clock = 11
        get("empty", emptyList())
        assertEquals(3, calls)
        get("a", listOf(9)) // a most recently used
        get("b", listOf(2, 3)) // evict empty
        assertTrue("EVICTED" in metrics)
        get("a", listOf(9))
        assertEquals(4, calls)
        clock = 101
        assertEquals(listOf(9), get("a", listOf(9)))
        assertEquals(5, calls)
        assertTrue("EXPIRED" in metrics)
    }

    @Test fun sharedRequestSurvivesFirstConsumerCancellation() = runBlocking {
        var calls = 0
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val joined = CompletableDeferred<Unit>()
        val cache = SmartSearchCache<String, String>({ null }, { 1 }, { if (it == "JOIN") joined.complete(Unit) })
        suspend fun request() = cache.get("q") { calls++; started.complete(Unit); release.await(); "result" }
        withTimeout(3000) {
            val first = async { request() }
            started.await()
            val second = async { request() }
            joined.await()
            first.cancelAndJoin()
            release.complete(Unit)
            assertEquals("result", second.await())
            assertEquals(1, calls)
            assertEquals("result", request())
            assertEquals(1, calls)
        }
    }

    @Test fun cancelledOrFailedRequestsNeverPopulateCache() = runBlocking {
        val cache = SmartSearchCache<String, String>({ null }, { 1 })
        val started = CompletableDeferred<Unit>()
        val ended = CompletableDeferred<Unit>()
        withTimeout(3000) {
            val first = async {
                cache.get("q") {
                    started.complete(Unit)
                    try { awaitCancellation() } finally { ended.complete(Unit) }
                }
            }
            started.await()
            first.cancelAndJoin()
            ended.await()
            try {
                cache.get("q") { throw IllegalStateException("test") }
                fail("Expected failure")
            } catch (_: IllegalStateException) {}
            assertEquals("fresh", cache.get("q") { "fresh" })
            assertEquals("fresh", cache.get("q") { "wrong" })
        }
    }

    @Test fun scopesAndExplicitInvalidation() = runBlocking {
        var account: Any? = null
        val cache = SmartSearchCache<String, String>({ account }, { 1 })
        assertEquals("guest", cache.get("q") { "guest" })
        account = Any()
        assertEquals("account A", cache.get("q") { "account A" })
        account = Any()
        assertEquals("account B", cache.get("q") { "account B" })
        cache.invalidate()
        assertEquals("fresh B", cache.get("q") { "fresh B" })
        account = null
        assertEquals("new guest", cache.get("q") { "new guest" })
    }

    @Test fun accountChangeCancelsOldFlight() = runBlocking {
        var account: Any? = Any()
        val cache = SmartSearchCache<String, String>({ account }, { 1 })
        val started = CompletableDeferred<Unit>()
        val ended = CompletableDeferred<Unit>()
        withTimeout(3000) {
            val old = async {
                cache.get("q") {
                    started.complete(Unit)
                    try { awaitCancellation() } finally { ended.complete(Unit) }
                }
            }
            started.await()
            account = Any()
            cache.invalidate()
            assertEquals("new", cache.get("q") { "new" })
            ended.await()
            try { old.await(); fail("Old scope must not complete") } catch (_: CancellationException) {}
            assertEquals("new", cache.get("q") { "wrong" })
        }
    }

    @Test fun repeatedTabsUseFiveRemoteCallsInsteadOfThirteen() = runBlocking {
        var calls = 0
        val cache = SmartSearchCache<String, List<Int>>({ null }, { it.size })
        val all = listOf("song", "video", "album", "artist", "playlist")
        suspend fun category(type: String) = cache.get("exact query/$type") {
            calls++
            if (type == "album") emptyList() else listOf(1)
        }
        suspend fun aggregate() = coroutineScope { all.map { async { category(it) } }.awaitAll() }
        category("song")
        aggregate() // default
        aggregate() // all
        category("video")
        category("album")
        assertEquals(5, calls)
    }

    @Test fun oversizedResponsesBypassRetention() = runBlocking {
        var calls = 0
        val cache = SmartSearchCache<String, List<Int>>({ null }, { it.size }, maxItems = 1)
        repeat(2) { assertEquals(listOf(1, 2), cache.get("q") { calls++; listOf(1, 2) }) }
        assertEquals(2, calls)
    }
}
