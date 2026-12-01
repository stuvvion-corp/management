package org.stuvvion.management.catalog.adapter.output.cache

import org.stuvvion.management.catalog.application.port.output.ApplicationCatalogReader
import org.stuvvion.management.catalog.domain.model.CatalogApplication
import org.stuvvion.management.shared.adapter.cache.ReactiveCache

class CachingApplicationCatalogReader(
    private val delegate: ApplicationCatalogReader,
    private val cache: ReactiveCache<String, List<CatalogApplication>>,
) : ApplicationCatalogReader {
    override suspend fun findAll(): List<CatalogApplication> =
        cache.getOrLoad(KEY) { delegate.findAll() } ?: emptyList()

    private companion object {
        const val KEY = "all"
    }
}