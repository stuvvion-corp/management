package org.stuvvion.management.catalog.domain.model

import java.util.UUID

data class CatalogApplication(
    val id: UUID,
    val key: String,
    val name: String,
    val kind: ApplicationKind,
    val status: ApplicationStatus,
)
