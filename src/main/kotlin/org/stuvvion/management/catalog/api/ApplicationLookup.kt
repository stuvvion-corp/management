package org.stuvvion.management.catalog.api

interface ApplicationLookup {
    suspend fun isActive(appKey: String): Boolean
}
