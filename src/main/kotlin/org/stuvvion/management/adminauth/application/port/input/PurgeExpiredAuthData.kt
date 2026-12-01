package org.stuvvion.management.adminauth.application.port.input

interface PurgeExpiredAuthData {
    /** @return filas eliminadas (sesiones + tokens) */
    suspend fun purge(): Long
}
