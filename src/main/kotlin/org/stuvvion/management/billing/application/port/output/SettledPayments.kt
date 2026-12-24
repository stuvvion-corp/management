package org.stuvvion.management.billing.application.port.output

import java.util.UUID

/** ¿La factura tiene un cobro por pasarela que todavía se puede reembolsar? Entonces solo se anula reembolsándolo. */
fun interface SettledPayments {
    suspend fun existsFor(invoiceId: UUID): Boolean
}
