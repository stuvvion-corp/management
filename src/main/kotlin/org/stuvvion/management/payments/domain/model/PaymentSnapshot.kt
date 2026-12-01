package org.stuvvion.management.payments.domain.model

import java.util.UUID

/** Lo mínimo de un cobro exitoso necesario para conciliarlo. */
data class PaymentSnapshot(val id: UUID, val providerReference: String?, val amountMinor: Long, val currency: String)
