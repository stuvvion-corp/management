package org.stuvvion.management.tenantauth.application.port.input

interface PurgeExpiredTenantAuthData {
    suspend fun purge(): Long
}
