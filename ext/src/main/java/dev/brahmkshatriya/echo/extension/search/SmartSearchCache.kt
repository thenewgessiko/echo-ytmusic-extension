package dev.brahmkshatriya.echo.extension.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.LinkedHashMap

/** In-memory LRU of completed category responses. Shared workers live only while awaited. */
internal class SmartSearchCache<K : Any, V : Any>(
    private val currentScope: () -> Any?,
    private val itemCount: (V) -> Int,
    private val metric: (String) -> Unit = {},
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val ttlMs: Long = 90_000L,
    private val emptyTtlMs: Long = 10_000L,
    private val maxEntries: Int = 64,
    private val maxItems: Int = 1200,
    private val maxFlights: Int = 32
) {
    private data class Entry<V>(val value: V, val expires: Long, val weight: Int)
    private class Flight<V>(val deferred: Deferred<V>, var waiters: Int = 1)
    private val lock = Any()
    private val entries = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)
    private val flights = mutableMapOf<K, Flight<V>>()
    private var scope: Any? = currentScope()
    private var totalWeight = 0

    // lock held by caller; never retain an old account's responses after scope changes.
    private fun resetLocked(nextScope: Any?) {
        entries.clear()
        totalWeight = 0
        val old = flights.values.toList()
        flights.clear()
        scope = nextScope
        old.forEach { it.deferred.cancel(CancellationException("Search cache scope changed")) }
        metric("RESET")
    }

    fun invalidate() = synchronized(lock) { resetLocked(currentScope()) }

    private fun expireLocked(now: Long) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next().value
            if (entry.expires <= now) {
                totalWeight -= entry.weight
                iterator.remove()
                metric("EXPIRED")
            }
        }
    }

    private fun storeLocked(key: K, value: V) {
        val items = itemCount(value).coerceAtLeast(0)
        val weight = items.coerceAtLeast(1)
        if (weight > maxItems || maxEntries <= 0) {
            metric("OVERSIZE")
            return
        }
        val now = nowMs()
        expireLocked(now)
        entries.remove(key)?.let { totalWeight -= it.weight }
        entries[key] = Entry(value, now + if (items == 0) emptyTtlMs else ttlMs, weight)
        totalWeight += weight
        while (entries.size > maxEntries || totalWeight > maxItems) {
            val iterator = entries.entries.iterator()
            totalWeight -= iterator.next().value.weight
            iterator.remove()
            metric("EVICTED")
        }
        metric("STORED")
    }

    suspend fun get(key: K, load: suspend () -> V): V {
        val context = currentCoroutineContext()
        context.ensureActive()
        val requestScope = currentScope()
        val flight = synchronized(lock) {
            // A login change can happen between the initial read and the lock.
            if (currentScope() !== requestScope) throw CancellationException("Search scope changed")
            if (scope !== requestScope) resetLocked(requestScope)
            expireLocked(nowMs())
            entries[key]?.let {
                metric("HIT")
                return it.value
            }
            flights[key]?.let {
                it.waiters++
                metric("JOIN")
                return@synchronized it
            }
            metric("MISS")
            if (flights.size >= maxFlights) {
                metric("BYPASS")
                return@synchronized null
            }
            // Independent job: one consumer's timeout must not cancel other consumers.
            // The final consumer releases/cancels it in finally; no permanent scope.
            val workerScope = CoroutineScope(context.minusKey(Job))
            lateinit var created: Flight<V>
            val deferred = workerScope.async(start = CoroutineStart.LAZY) {
                try {
                    currentCoroutineContext().ensureActive()
                    if (currentScope() !== requestScope) throw CancellationException("Search scope changed")
                    val value = load()
                    currentCoroutineContext().ensureActive()
                    synchronized(lock) {
                        if (flights[key] === created && scope === requestScope && currentScope() === requestScope) {
                            storeLocked(key, value)
                        }
                    }
                    value
                } finally {
                    synchronized(lock) {
                        if (flights[key] === created) flights.remove(key)
                    }
                }
            }
            created = Flight(deferred)
            flights[key] = created
            deferred.invokeOnCompletion { workerScope.cancel() }
            created
        }
        if (flight == null) {
            val value = load()
            context.ensureActive()
            if (currentScope() !== requestScope) throw CancellationException("Search scope changed")
            return value
        }
        var cancellation: CancellationException? = null
        try {
            val value = flight.deferred.await()
            context.ensureActive()
            if (currentScope() !== requestScope) throw CancellationException("Search scope changed")
            return value
        } catch (e: CancellationException) {
            cancellation = e
            throw e
        } finally {
            synchronized(lock) {
                flight.waiters--
                if (flight.waiters == 0 && flights[key] === flight) {
                    flights.remove(key)
                    if (!flight.deferred.isCompleted) {
                        metric("LAST_WAITER_CANCELLED")
                        flight.deferred.cancel(cancellation ?: CancellationException("No search consumers"))
                    }
                }
            }
        }
    }
}
