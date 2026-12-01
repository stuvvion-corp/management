package org.stuvvion.management.organizations.api

import java.util.UUID

interface OrganizationLookup {
    suspend fun exists(id: UUID): Boolean

    suspend fun isActive(id: UUID): Boolean
}