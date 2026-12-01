package org.stuvvion.management.payments.domain.model

import java.time.Instant

/** Línea de un extracto de liquidación del proveedor (solo cobros; comisiones y otros tipos no se concilian aquí). */
data class SettlementLine(val providerReference: String, val amountMinor: Long, val currency: String, val occurredAt: Instant?)
