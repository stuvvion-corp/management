package org.stuvvion.management.impersonation.application.port.input

interface ExpireImpersonations {
    suspend fun expire(): Long
}
