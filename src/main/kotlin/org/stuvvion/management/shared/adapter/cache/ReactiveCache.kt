package org.stuvvion.management.shared.adapter.cache

interface ReactiveCache<K : Any, V : Any> {
    suspend fun getOrLoad(key: K, loader: suspend () -> V?): V?

    suspend fun invalidate(key: K)
}