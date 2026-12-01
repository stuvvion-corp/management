package org.stuvvion.management.catalog.application.port.input

import org.stuvvion.management.catalog.domain.model.CatalogApplication

interface ListApplications {
    suspend fun listAll(): List<CatalogApplication>
}