package org.stuvvion.management.shared.adapter.cache

enum class CacheProvider {
    CAFFEINE,

    REDIS;

    companion object {
        fun parse(raw: String): CacheProvider =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
                ?: throw IllegalArgumentException("management.cache.provider must be one of ${entries.joinToString()}")
    }
}