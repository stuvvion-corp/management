package org.stuvvion.management.catalog.application.port.output

import org.stuvvion.management.catalog.domain.model.CatalogApplication

interface ApplicationCatalogReader {
    suspend fun findAll(): List<CatalogApplication>
}