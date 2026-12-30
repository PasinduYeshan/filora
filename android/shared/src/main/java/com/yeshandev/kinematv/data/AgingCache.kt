package com.yeshandev.kinematv.data

/**
 * A [BoundedCache] that knows how old each entry is. One past [ttlMs] is still there to show
 * ([get]), so a page you come back to looks as it did; [fresh] no longer gives it, so it is
 * loaded again.
 */
class AgingCache<K : Any, V : Any>(max: Int, private val ttlMs: Long, private val now: () -> Long) {
    private val entries = BoundedCache<K, Pair<Long, V>>(max)

    /** The entry, however old. */
    operator fun get(key: K): V? = entries[key]?.second

    /** The entry while it is within its time. */
    fun fresh(key: K): V? = entries[key]?.takeIf { now() - it.first < ttlMs }?.second

    operator fun set(key: K, value: V) {
        entries[key] = now() to value
    }
}
