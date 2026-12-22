package org.stuvvion.management.billing.application.port.input

interface ProcessTaxDocuments {
    /** Envía las pendientes y consulta las enviadas. Devuelve cuántas atendió. */
    suspend fun processDue(): Int
}
