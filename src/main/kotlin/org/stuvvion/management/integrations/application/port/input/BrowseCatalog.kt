package org.stuvvion.management.integrations.application.port.input

import java.util.UUID
import org.stuvvion.management.integrations.application.result.CatalogEntry

interface BrowseCatalog {
    /** Catálogo filtrado por compatibilidad con la aplicación del token y elegibilidad de la organización. */
    suspend fun browse(organizationId: UUID, appKey: String): List<CatalogEntry>
}
