package org.stuvvion.management.catalog.application.service

import org.stuvvion.management.catalog.api.ApplicationDirectory
import org.stuvvion.management.catalog.api.ApplicationLookup
import org.stuvvion.management.catalog.api.model.ApplicationRef
import org.stuvvion.management.catalog.application.port.input.ListApplications
import org.stuvvion.management.catalog.application.port.output.ApplicationCatalogReader
import org.stuvvion.management.catalog.domain.model.ApplicationStatus
import org.stuvvion.management.catalog.domain.model.CatalogApplication

class CatalogService(private val reader: ApplicationCatalogReader) : ListApplications, ApplicationLookup, ApplicationDirectory {
    override suspend fun listAll(): List<CatalogApplication> = reader.findAll()

    // The entire catalog is cached (few rows): no additional query required for validation.
    override suspend fun isActive(appKey: String): Boolean =
        reader.findAll().any { it.key == appKey && it.status == ApplicationStatus.ACTIVE }

    override suspend fun listActive(): List<ApplicationRef> =
        reader.findAll().filter { it.status == ApplicationStatus.ACTIVE }.map { ApplicationRef(it.key, it.name, it.kind.name) }
}
