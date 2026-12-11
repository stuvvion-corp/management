package org.stuvvion.management.shared.adapter.cache.caffeine

import com.github.benmanes.caffeine.cache.AsyncCache
import com.github.benmanes.caffeine.cache.Caffeine
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.future.await
import kotlinx.coroutines.future.future
import org.stuvvion.management.shared.adapter.cache.ReactiveCache

class CaffeineReactiveCache<K : Any, V : Any>(ttl: Duration, maxSize: Long) : ReactiveCache<K, V> {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val cache: AsyncCache<K, V> = Caffeine.newBuilder()
        .expireAfterWrite(ttl)
        .maximumSize(maxSize)
        .buildAsync()

    override suspend fun getOrLoad(key: K, loader: suspend () -> V?): V? {
        val future = cache.get(key) { _, _ -> scope.future { loader() ?: throw CacheMissException() } }
        return try {
            future.await()
        } catch (_: CacheMissException) {
            // Caffeine drops a failed future in its own completion callback, which can run after this
            // continuation. Remove it here (only if it is still this future) so absence is never cached.
            cache.asMap().remove(key, future)
            null
        }
    }

    override suspend fun invalidate(key: K) {
        cache.synchronous().invalidate(key)
    }

    private class CacheMissException : RuntimeException("loader returned null", null, false, false)
}