package org.stuvvion.management.shared

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.shared.adapter.cache.CacheProvider
import org.stuvvion.management.shared.adapter.cache.caffeine.CaffeineReactiveCache

class CaffeineReactiveCacheTest {
    @Test
    fun `loads once and serves from cache`() = runTest {
        val cache = CaffeineReactiveCache<String, String>(Duration.ofMinutes(1), 10)
        var loads = 0
        repeat(3) { assertEquals("v", cache.getOrLoad("k") { loads++; "v" }) }
        assertEquals(1, loads)
    }

    @Test
    fun `does not cache absence`() = runTest {
        val cache = CaffeineReactiveCache<String, String>(Duration.ofMinutes(1), 10)
        var loads = 0
        assertNull(cache.getOrLoad("k") { loads++; null })
        assertNull(cache.getOrLoad("k") { loads++; null })
        assertEquals(2, loads)
        assertEquals("now", cache.getOrLoad("k") { "now" })
    }

    @Test
    fun `invalidate forces reload`() = runTest {
        val cache = CaffeineReactiveCache<String, Int>(Duration.ofMinutes(1), 10)
        var n = 0
        assertEquals(1, cache.getOrLoad("k") { ++n })
        cache.invalidate("k")
        assertEquals(2, cache.getOrLoad("k") { ++n })
    }

    @Test
    fun `provider parsing is strict`() {
        assertEquals(CacheProvider.REDIS, CacheProvider.parse(" Redis "))
        kotlin.test.assertFailsWith<IllegalArgumentException> { CacheProvider.parse("memcached") }
    }
}