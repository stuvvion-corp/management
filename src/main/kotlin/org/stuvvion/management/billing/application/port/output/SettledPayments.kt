package org.stuvvion.management.billing.application.port.output

import java.util.UUID

/** ¿La factura se cobró por una pasarela? Entonces solo se anula reembolsando ese cobro. */
fun interface SettledPayments {
    suspend fun existsFor(invoiceId: UUID): Boolean
}
