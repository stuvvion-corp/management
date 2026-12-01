package org.stuvvion.management.organizations.api.model

import java.util.UUID

/** Vista pública mínima de una organización (tenant) para otros contextos. */
data class OrganizationRef(val id: UUID, val slug: String, val name: String, val active: Boolean)
