package org.stuvvion.management.catalog.api

import org.stuvvion.management.catalog.api.model.ApplicationRef

interface ApplicationDirectory {
    suspend fun listActive(): List<ApplicationRef>
}
