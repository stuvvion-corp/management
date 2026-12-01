package org.stuvvion.management.approvals.application.port.input

interface ExpireApprovals {
    /** Marca como EXPIRED las solicitudes vencidas; devuelve cuántas. */
    suspend fun expire(): Long
}
