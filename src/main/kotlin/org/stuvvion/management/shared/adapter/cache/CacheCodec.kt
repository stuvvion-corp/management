package org.stuvvion.management.shared.adapter.cache

interface CacheCodec<V : Any> {
    fun encode(value: V): String

    fun decode(raw: String): V
}