package com.yeshandev.kinematv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgingCacheTest {
    private var clock = 0L
    private val cache = AgingCache<String, Int>(max = 2, ttlMs = 100) { clock }

    @Test
    fun anOldEntryIsStillShownButNoLongerFresh() {
        cache["row"] = 1
        clock = 99
        assertEquals(1, cache.fresh("row"))
        clock = 100
        assertNull(cache.fresh("row"))
        assertEquals(1, cache["row"])
    }

    @Test
    fun loadingAgainMakesItFresh() {
        cache["row"] = 1
        clock = 500
        cache["row"] = 2
        assertEquals(2, cache.fresh("row"))
        assertEquals(2, cache["row"])
    }

    @Test
    fun keepsOnlyTheMostRecentEntries() {
        cache["a"] = 1
        cache["b"] = 2
        cache["c"] = 3
        assertNull(cache["a"])
        assertEquals(3, cache["c"])
    }
}
