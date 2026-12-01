package org.stuvvion.management.integrations.application.result

import org.stuvvion.management.integrations.domain.model.Integration

/** Vista de catálogo para un tenant: condiciones económicas + si puede instalarla y por qué no. */
data class CatalogEntry(val integration: Integration, val eligible: Boolean, val reason: String?, val installed: Boolean)
